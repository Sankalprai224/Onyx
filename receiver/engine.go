package main

import (
	"crypto/rand"
	"encoding/hex"
	"fmt"
	"net"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

const (
	defaultPort = 7777 // controller packets
	discoPort   = 7778 // "who is there?" answers
	uiAddr      = "127.0.0.1:7780"
)

type slotState struct {
	mu        sync.Mutex
	plugged   bool
	addr      string
	seq       uint16
	have      bool
	last      Report
	udp       *net.UDPAddr // where the phone is, for replies
	rumbleL   uint8
	rumbleS   uint8
	plugErrAt time.Time
	rumbleTo  time.Time // keep repeating the last rumble (even zero) until this moment
	lastSeen  time.Time // last state packet
	contact   time.Time // last packet of any kind (ping or state)
	packets   uint64
}

// Engine is the whole receiver: it owns the pairing code, the sockets and the virtual pads.
type Engine struct {
	id      [8]byte
	name    string
	port    int
	version string

	key  atomic.Pointer[[]byte]
	code atomic.Pointer[string]

	be    *lazyBackend
	conn  *net.UDPConn
	slots [4]slotState

	logMu sync.Mutex
	lines []string

	rumbleSeq atomic.Uint32
	tele      *telemetryHub
	firstRun  bool         // no pairing code existed yet: this is the first time Onyx runs here
	pairUntil atomic.Int64 // unix nanoseconds; while in the future, discovery answers carry the pairing code
}

func newEngine(port int, dry bool, renew bool) *Engine {
	e := &Engine{port: port, version: "1.5.0"}
	_, err := os.Stat(filepath.Join(configDir(), "code"))
	e.firstRun = err != nil
	e.name, _ = os.Hostname()
	if e.name == "" {
		e.name = "This PC"
	}
	e.id = loadID()
	e.setCode(loadCode(renew))
	if e.firstRun {
		e.openPairing(15 * time.Minute) // a brand new install: the first phone can pair with a tap
	}
	debugf = e.logf
	e.be = &lazyBackend{dry: dry, onRumble: e.rumble}
	e.be.try()
	return e
}

func (e *Engine) setCode(c string) {
	k := DeriveKey(c)
	e.key.Store(&k)
	e.code.Store(&c)
}

func (e *Engine) Code() string { return *e.code.Load() }

// newCode replaces the pairing code. Every phone has to enter the new one.
func (e *Engine) newCode() string {
	c := loadCode(true)
	e.setCode(c)
	e.logf("pairing code changed")
	return c
}

// openPairing lets a phone on the local network pair with one tap for a while: the discovery answer carries the code.
// The code only travels while the window is open, and the window closes as soon as a phone connects.
func (e *Engine) openPairing(d time.Duration) {
	e.pairUntil.Store(time.Now().Add(d).UnixNano())
	e.logf("pairing open for %d s", int(d.Seconds()))
}

// busyMask has bit i set while player i+1 has a phone talking to this PC, so a new phone can take the first free player.
func (e *Engine) busyMask() byte {
	var m byte
	for i := range e.slots {
		s := &e.slots[i]
		s.mu.Lock()
		if !s.contact.IsZero() && time.Since(s.contact) < 3*time.Second {
			m |= 1 << uint(i)
		}
		s.mu.Unlock()
	}
	return m
}

func (e *Engine) closePairing() { e.pairUntil.Store(0) }

func (e *Engine) pairingLeft() time.Duration {
	d := time.Until(time.Unix(0, e.pairUntil.Load()))
	if d < 0 {
		return 0
	}
	return d
}

func (e *Engine) logf(format string, a ...any) {
	line := time.Now().Format("15:04:05 ") + fmt.Sprintf(format, a...)
	e.logMu.Lock()
	e.lines = append(e.lines, line)
	if len(e.lines) > 40 {
		e.lines = e.lines[len(e.lines)-40:]
	}
	e.logMu.Unlock()
	fmt.Println(line)
}

func (e *Engine) listen() error {
	conn, err := net.ListenUDP("udp", &net.UDPAddr{Port: e.port})
	if err != nil {
		return err
	}
	_ = conn.SetReadBuffer(1 << 16)
	e.conn = conn
	return nil
}

// run is the hot loop: parse, check the signature, apply. It never returns.
func (e *Engine) run() {
	go e.watchdog()
	e.startTelemetry()
	go e.rumbleLoop()
	runtime.LockOSThread() // keep the hot loop on one thread
	buf := make([]byte, 64)
	for {
		n, from, err := e.conn.ReadFromUDP(buf)
		if err != nil {
			continue
		}
		key := *e.key.Load()
		p, ok := Parse(key, buf[:n])
		if !ok {
			continue
		}
		if e.pairUntil.Load() != 0 { // a phone with the right code is talking: the one-tap window has done its job
			e.closePairing()
		}
		s := &e.slots[p.Slot]
		if p.Type == tPing {
			s.mu.Lock()
			s.contact = time.Now()
			if s.addr == "" {
				s.addr = from.String()
				s.udp = from
			}
			s.mu.Unlock()
			_, _ = e.conn.WriteToUDP(Pong(key, buf[:n]), from)
			continue
		}
		if p.Type == tState {
			e.handleState(s, int(p.Slot), p, from.String())
		}
	}
}

func (e *Engine) handleState(s *slotState, slot int, p Packet, from string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if from != s.addr { // a new phone or a restarted app: start its sequence afresh
		s.addr, s.have = from, false
		s.udp, _ = net.ResolveUDPAddr("udp", from)
		e.logf("player %d: %s connected", slot+1, from)
	}
	if s.have && !newer(p.Seq, s.seq) {
		return // late or duplicate: never apply an older state over a newer one
	}
	now := time.Now()
	s.have, s.seq, s.lastSeen, s.contact = true, p.Seq, now, now
	s.packets++
	if !s.plugged {
		if err := e.be.Plug(slot); err != nil {
			if time.Since(s.plugErrAt) > 5*time.Second { // say so, but not on every packet
				s.plugErrAt = time.Now()
				e.logf("player %d: cannot create the virtual controller: %v", slot+1, err)
			}
			return // the window says what is missing, and we retry on the next packet
		}
		s.plugged = true
	}
	if p.Rep != s.last {
		s.last = p.Rep
		_ = e.be.Submit(slot, p.Rep)
	}
}

// watchdog neutralises a slot whose phone went quiet, so no button stays held.
func (e *Engine) watchdog() {
	for range time.Tick(250 * time.Millisecond) {
		e.be.try() // keeps looking for the driver until it shows up
		for i := range e.slots {
			s := &e.slots[i]
			s.mu.Lock()
			if s.plugged && s.last != (Report{}) && time.Since(s.lastSeen) > time.Second {
				s.last = Report{}
				_ = e.be.Submit(i, s.last)
				e.logf("player %d: phone went quiet, inputs released", i+1)
			}
			if !s.contact.IsZero() && time.Since(s.contact) > 5*time.Second {
				s.addr, s.have, s.contact = "", false, time.Time{}
			}
			s.mu.Unlock()
		}
	}
}

// releaseAll lets go of every button, for a clean exit.
func (e *Engine) releaseAll() {
	for i := range e.slots {
		s := &e.slots[i]
		s.mu.Lock()
		if s.plugged {
			_ = e.be.Submit(i, Report{})
		}
		s.mu.Unlock()
	}
	e.be.Close()
}

// ---- backend that can appear later ----

// lazyBackend wraps the real backend, which may not be available yet: ViGEmBus can be installed
// while the app is already running, and the app picks it up without a restart.
type lazyBackend struct {
	mu      sync.Mutex
	be      Backend
	err     error
	dry     bool
	checked time.Time

	onRumble func(slot int, large, small uint8)
}

func (l *lazyBackend) try() {
	l.mu.Lock()
	defer l.mu.Unlock()
	if l.be != nil || time.Since(l.checked) < 2*time.Second {
		return
	}
	l.checked = time.Now()
	if l.dry {
		l.be = dryBackend{}
		return
	}
	b, err := openBackend()
	if err != nil {
		l.err = err
		return
	}
	if r, ok := b.(Rumbler); ok && l.onRumble != nil {
		r.SetRumble(l.onRumble)
	}
	l.be, l.err = b, nil
}

func (l *lazyBackend) get() Backend {
	l.mu.Lock()
	defer l.mu.Unlock()
	return l.be
}

func (l *lazyBackend) status() (ok bool, msg string) {
	l.mu.Lock()
	defer l.mu.Unlock()
	if l.be != nil {
		return true, ""
	}
	if l.err != nil {
		return false, l.err.Error()
	}
	return false, "not checked yet"
}

func (l *lazyBackend) Plug(slot int) error {
	b := l.get()
	if b == nil {
		return fmt.Errorf("no virtual controller driver")
	}
	return b.Plug(slot)
}

func (l *lazyBackend) Submit(slot int, r Report) error {
	b := l.get()
	if b == nil {
		return fmt.Errorf("no virtual controller driver")
	}
	return b.Submit(slot, r)
}

func (l *lazyBackend) Close() {
	if b := l.get(); b != nil {
		b.Close()
	}
}

// ---- identity and pairing code ----

const alphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

func configDir() string {
	dir, _ := os.UserConfigDir()
	d := filepath.Join(dir, "padlink")
	_ = os.MkdirAll(d, 0700)
	return d
}

func loadID() (id [8]byte) {
	path := filepath.Join(configDir(), "id")
	if b, err := os.ReadFile(path); err == nil {
		if raw, err := hex.DecodeString(strings.TrimSpace(string(b))); err == nil && len(raw) == 8 {
			copy(id[:], raw)
			return id
		}
	}
	_, _ = rand.Read(id[:])
	_ = os.WriteFile(path, []byte(hex.EncodeToString(id[:])), 0600)
	return id
}

func loadCode(renew bool) string {
	path := filepath.Join(configDir(), "code")
	if b, err := os.ReadFile(path); err == nil && !renew && len(strings.TrimSpace(string(b))) == 8 {
		return strings.TrimSpace(string(b))
	}
	raw := make([]byte, 8)
	_, _ = rand.Read(raw)
	for i := range raw {
		raw[i] = alphabet[int(raw[i])%len(alphabet)]
	}
	code := string(raw)
	_ = os.WriteFile(path, []byte(code), 0600)
	return code
}

func pretty(c string) string { return c[:4] + "-" + c[4:] }

type addrInfo struct {
	IP   string `json:"ip"`
	Kind string `json:"kind"` // "lan" or "burrow"
}

func localAddrs() (out []addrInfo) {
	ifs, _ := net.Interfaces()
	for _, ifc := range ifs {
		if ifc.Flags&net.FlagUp == 0 || ifc.Flags&net.FlagLoopback != 0 || virtualIface(ifc.Name) {
			continue
		}
		addrs, _ := ifc.Addrs()
		for _, a := range addrs {
			ipn, ok := a.(*net.IPNet)
			if !ok || ipn.IP.To4() == nil || ipn.IP.IsLinkLocalUnicast() {
				continue
			}
			kind := "lan"
			if ip4 := ipn.IP.To4(); ip4[0] == 100 && ip4[1] >= 64 && ip4[1] < 128 {
				kind = "burrow"
			}
			out = append(out, addrInfo{ipn.IP.String(), kind})
		}
	}
	return out
}

// virtualIface skips adapters made by Docker, WSL, Hyper-V and VM tools: a phone is never on those.
func virtualIface(name string) bool {
	n := strings.ToLower(name)
	for _, p := range []string{"docker", "br-", "veth", "vethernet", "vmware", "vmnet", "virtualbox", "vboxnet", "wsl", "virbr"} {
		if strings.HasPrefix(n, p) || strings.Contains(n, "(wsl") || strings.Contains(n, "hyper-v") {
			return true
		}
	}
	return false
}

// ---- rumble: from the game back to the phone ----

// rumble is called when a game sets the motors. The phone also gets it repeated, so a lost packet only
// delays the change and a vibration can never get stuck on.
func (e *Engine) rumble(slot int, large, small uint8) {
	if slot < 0 || slot >= len(e.slots) {
		return
	}
	s := &e.slots[slot]
	s.mu.Lock()
	s.rumbleL, s.rumbleS = large, small
	s.rumbleTo = time.Now().Add(time.Second)
	to := s.udp
	s.mu.Unlock()
	if to == nil {
		e.logf("rumble for player %d but no phone address known yet", slot+1)
	}
	e.sendRumble(slot, to, large, small)
}

func (e *Engine) sendRumble(slot int, to *net.UDPAddr, large, small uint8) {
	if to == nil || e.conn == nil {
		return
	}
	key := *e.key.Load()
	seq := uint16(e.rumbleSeq.Add(1))
	_, _ = e.conn.WriteToUDP(Encode(key, tRumble, seq, byte(slot), Report{LT: large, RT: small}), to)
}

// rumbleLoop repeats a running rumble ten times a second, and a stop for a second after it.
func (e *Engine) rumbleLoop() {
	for range time.Tick(100 * time.Millisecond) {
		for i := range e.slots {
			s := &e.slots[i]
			s.mu.Lock()
			l, sm, to, udp := s.rumbleL, s.rumbleS, s.rumbleTo, s.udp
			active := l != 0 || sm != 0 || time.Now().Before(to)
			s.mu.Unlock()
			if active {
				e.sendRumble(i, udp, l, sm)
			}
		}
	}
}
