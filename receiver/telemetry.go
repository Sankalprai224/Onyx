package main

import (
	"encoding/binary"
	"math"
	"net"
	"sync"
	"sync/atomic"
	"time"
)

// Racing telemetry. A game on this PC sends its numbers (speed, rpm, gear, what the wheels touch) to a UDP port; Onyx reads
// them, and forwards a small summary to the phone, which shows a dashboard and can buzz over kerbs, under wheelspin and at
// the rev limiter. Supported: Forza (Data Out, port 5300), the F1 games (20777) and OutGauge, used by BeamNG and Live for
// Speed (4444). Only packets that come from this PC itself are accepted.
const tTelemetry = 5 // PC to phone: one telemetry frame, see Telem.Report

var telemetryPorts = []struct {
	port int
	name string
}{{5300, "Forza"}, {20777, "F1"}, {4444, "OutGauge"}}

// Telem is what the phone needs, whatever the game.
type Telem struct {
	Source string
	Speed  float32 // km/h
	Gear   int8    // -1 reverse, 0 neutral, 1.. forward
	RPM    float32
	MaxRPM float32
	Kerb   uint8 // 0..255, a wheel is on a rumble strip or rough surface
	Slip   uint8 // 0..255, a tyre is beyond its grip
	Shift  uint8 // 0..255, how close to the shift point or the limiter
}

// Report packs a frame into the 25-byte packet's fields.
func (t Telem) Report() Report {
	speed := int(math.Round(float64(t.Speed)))
	if speed < 0 {
		speed = 0
	}
	if speed > 65535 {
		speed = 65535
	}
	rpm10, max10 := int16(clampF(t.RPM/10, 0, 32767)), int16(clampF(t.MaxRPM/10, 0, 32767))
	return Report{
		Buttons: uint16(speed), LT: byte(t.Gear), RT: t.Shift,
		LX: rpm10, LY: max10, RX: int16(uint16(t.Kerb) | uint16(t.Slip)<<8), RY: 0,
	}
}

func clampF(v, lo, hi float32) float32 {
	if v < lo {
		return lo
	}
	if v > hi {
		return hi
	}
	return v
}

func f32(b []byte, off int) float32 { return math.Float32frombits(binary.LittleEndian.Uint32(b[off:])) }

func shiftFrom(rpm, max float32) uint8 {
	if max <= 0 {
		return 0
	}
	return uint8(clampF((rpm/max-0.78)/0.2, 0, 1) * 255)
}

// parseForza reads the Sled part (232 bytes) and, when present, the Dash part. Horizon games put 12 extra bytes between them.
func parseForza(b []byte) (Telem, bool) {
	if len(b) < 232 {
		return Telem{}, false
	}
	if int32(binary.LittleEndian.Uint32(b[0:])) == 0 { // not in a race
		return Telem{Source: "Forza"}, true
	}
	t := Telem{Source: "Forza", MaxRPM: f32(b, 8), RPM: f32(b, 16)}
	var kerb, slip float32
	for i := 0; i < 4; i++ {
		if binary.LittleEndian.Uint32(b[116+4*i:]) != 0 {
			kerb = 1
		}
		if r := f32(b, 148+4*i); r > kerb {
			kerb = r
		}
		if s := f32(b, 180+4*i); s > slip {
			slip = s
		}
	}
	t.Kerb = uint8(clampF(kerb, 0, 1) * 255)
	t.Slip = uint8(clampF(slip/2, 0, 1) * 255)
	t.Shift = shiftFrom(t.RPM, t.MaxRPM)
	shift := 0
	if len(b) == 324 {
		shift = 12
	}
	if len(b) >= 311+shift {
		t.Speed = f32(b, 244+shift) * 3.6
		g := int(b[307+shift])
		switch {
		case g == 0:
			t.Gear = -1
		case g > 10:
			t.Gear = 0
		default:
			t.Gear = int8(g)
		}
	} else { // Sled only: no speed or gear, so take the speed from the velocity vector
		vx, vy, vz := f32(b, 32), f32(b, 36), f32(b, 40)
		t.Speed = float32(math.Sqrt(float64(vx*vx+vy*vy+vz*vz))) * 3.6
	}
	return t, true
}

// parseOutGauge reads the OutGauge packet (92 or 96 bytes).
func parseOutGauge(b []byte) (Telem, bool) {
	if len(b) != 92 && len(b) != 96 {
		return Telem{}, false
	}
	t := Telem{Source: "OutGauge", Speed: f32(b, 12) * 3.6, RPM: f32(b, 16)}
	switch g := int(b[10]); g {
	case 0:
		t.Gear = -1
	case 1:
		t.Gear = 0
	default:
		t.Gear = int8(g - 1)
	}
	if binary.LittleEndian.Uint32(b[44:])&1 != 0 { // the SHIFT light
		t.Shift = 255
	}
	return t, true
}

// parseF1 reads the car telemetry packet of the F1 games (2020 on) for the player's car.
func parseF1(b []byte) (Telem, bool) {
	if len(b) < 24 {
		return Telem{}, false
	}
	format := int(binary.LittleEndian.Uint16(b[0:]))
	if format < 2020 || format > 2030 {
		return Telem{}, false
	}
	hdr, idOff, carOff := 24, 5, 22
	if format >= 2023 {
		hdr, idOff, carOff = 29, 6, 27
	}
	if len(b) < hdr || b[idOff] != 6 { // 6 is car telemetry
		return Telem{}, false
	}
	const size = 60
	i := int(b[carOff])
	base := hdr + i*size
	if base+size > len(b) {
		return Telem{}, false
	}
	e := b[base:]
	t := Telem{Source: "F1", Speed: float32(binary.LittleEndian.Uint16(e[0:])), Gear: int8(e[15]), RPM: float32(binary.LittleEndian.Uint16(e[16:])), Shift: uint8(int(e[19]) * 255 / 100)}
	for w := 0; w < 4; w++ {
		if s := e[56+w]; s == 1 || s == 11 { // rumble strip, ridged
			t.Kerb = 255
		}
	}
	return t, true
}

// telemetryHub listens on the game ports and keeps the latest frame.
type telemetryHub struct {
	mu     sync.Mutex
	last   Telem
	at     time.Time
	maxRPM float32
	active atomic.Bool
}

func isLocal(ip net.IP) bool {
	if ip.IsLoopback() {
		return true
	}
	addrs, _ := net.InterfaceAddrs()
	for _, a := range addrs {
		if n, ok := a.(*net.IPNet); ok && n.IP.Equal(ip) {
			return true
		}
	}
	return false
}

func (h *telemetryHub) feed(t Telem) {
	h.mu.Lock()
	if t.MaxRPM <= 0 { // OutGauge and F1 do not say: learn it from the highest rpm seen
		if t.RPM > h.maxRPM {
			h.maxRPM = t.RPM
		}
		t.MaxRPM = h.maxRPM
		if t.Shift == 0 {
			t.Shift = shiftFrom(t.RPM, t.MaxRPM)
		}
	}
	h.last, h.at = t, time.Now()
	h.mu.Unlock()
}

func (h *telemetryHub) latest() (Telem, bool) {
	h.mu.Lock()
	defer h.mu.Unlock()
	return h.last, !h.at.IsZero() && time.Since(h.at) < 1500*time.Millisecond
}

// listen opens each game port that is free; a port someone else uses is simply skipped.
func (h *telemetryHub) listen() {
	for _, p := range telemetryPorts {
		conn, err := net.ListenUDP("udp", &net.UDPAddr{Port: p.port})
		if err != nil {
			continue
		}
		go func(conn *net.UDPConn, name string) {
			buf := make([]byte, 2048)
			for {
				n, from, err := conn.ReadFromUDP(buf)
				if err != nil {
					continue
				}
				if !isLocal(from.IP) {
					continue
				}
				var t Telem
				var ok bool
				switch name {
				case "Forza":
					t, ok = parseForza(buf[:n])
				case "F1":
					t, ok = parseF1(buf[:n])
				default:
					t, ok = parseOutGauge(buf[:n])
				}
				if ok {
					h.feed(t)
				}
			}
		}(conn, p.name)
	}
}

// startTelemetry forwards the latest frame to every connected phone about 30 times a second while a game is sending.
func (e *Engine) startTelemetry() {
	e.tele = &telemetryHub{}
	e.tele.listen()
	go func() {
		var seq uint16
		for range time.Tick(33 * time.Millisecond) {
			t, ok := e.tele.latest()
			e.tele.active.Store(ok)
			if !ok || e.conn == nil {
				continue
			}
			key := *e.key.Load()
			seq++
			for i := range e.slots {
				s := &e.slots[i]
				s.mu.Lock()
				to := s.udp
				live := !s.contact.IsZero() && time.Since(s.contact) < 3*time.Second
				s.mu.Unlock()
				if to != nil && live {
					_, _ = e.conn.WriteToUDP(Encode(key, tTelemetry, seq, byte(i), t.Report()), to)
				}
			}
		}
	}()
}
