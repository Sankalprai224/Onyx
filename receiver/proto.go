package main

import (
	"crypto/hmac"
	"crypto/sha256"
	"encoding/binary"
	"strings"
)

// Wire format, little endian, 25 bytes. See PROTOCOL.md.
//
//	0      magic 0xA7
//	1      type: 1 state, 2 ping, 3 pong
//	2..3   seq (u16, wraps)
//	4..5   buttons (XInput bit layout)         | ping/pong: 4..11 client timestamp (opaque)
//	6      left trigger  7  right trigger
//	8..15  LX LY RX RY (i16 each)
//	16     slot (0-3)
//	17..24 first 8 bytes of HMAC-SHA256(key, bytes 0..16)
const (
	magic  = 0xA7
	pktLen = 25
	macOff = 17

	tState  = 1
	tPing   = 2
	tPong   = 3
	tRumble = 4 // PC to phone: the game wants vibration. Bytes 6, 7 carry the large and small motor
)

type Report struct {
	Buttons        uint16
	LT, RT         uint8
	LX, LY, RX, RY int16
}

type Packet struct {
	Type byte
	Seq  uint16
	Slot byte
	Rep  Report
}

// DeriveKey turns the pairing code into the MAC key. Case and dashes are ignored.
func DeriveKey(code string) []byte {
	c := strings.ToUpper(strings.NewReplacer("-", "", " ", "").Replace(code))
	h := sha256.Sum256([]byte("padlink-v1:" + c))
	return h[:]
}

func mac(key, b []byte) []byte {
	m := hmac.New(sha256.New, key)
	m.Write(b[:macOff])
	return m.Sum(nil)[:8]
}

// Parse checks length, magic and MAC. It returns false for anything not from a paired phone.
func Parse(key, b []byte) (p Packet, ok bool) {
	if len(b) != pktLen || b[0] != magic {
		return p, false
	}
	if !hmac.Equal(mac(key, b), b[macOff:pktLen]) {
		return p, false
	}
	p.Type = b[1]
	p.Seq = binary.LittleEndian.Uint16(b[2:])
	p.Slot = b[16]
	if p.Slot > 3 {
		return p, false
	}
	if p.Type == tState || p.Type == tRumble || p.Type == tTelemetry {
		p.Rep = Report{
			Buttons: binary.LittleEndian.Uint16(b[4:]),
			LT:      b[6], RT: b[7],
			LX: int16(binary.LittleEndian.Uint16(b[8:])),
			LY: int16(binary.LittleEndian.Uint16(b[10:])),
			RX: int16(binary.LittleEndian.Uint16(b[12:])),
			RY: int16(binary.LittleEndian.Uint16(b[14:])),
		}
	}
	return p, true
}

// Encode builds a state packet (used by tests and the self-test tool).
func Encode(key []byte, typ byte, seq uint16, slot byte, r Report) []byte {
	b := make([]byte, pktLen)
	b[0], b[1] = magic, typ
	binary.LittleEndian.PutUint16(b[2:], seq)
	binary.LittleEndian.PutUint16(b[4:], r.Buttons)
	b[6], b[7] = r.LT, r.RT
	binary.LittleEndian.PutUint16(b[8:], uint16(r.LX))
	binary.LittleEndian.PutUint16(b[10:], uint16(r.LY))
	binary.LittleEndian.PutUint16(b[12:], uint16(r.RX))
	binary.LittleEndian.PutUint16(b[14:], uint16(r.RY))
	b[16] = slot
	copy(b[macOff:], mac(key, b))
	return b
}

// Pong turns a ping into its reply in place: same payload, new type, fresh MAC.
func Pong(key, ping []byte) []byte {
	out := make([]byte, pktLen)
	copy(out, ping)
	out[1] = tPong
	copy(out[macOff:], mac(key, out))
	return out
}

// newer reports whether sequence a is later than b, allowing for wrap-around.
func newer(a, b uint16) bool { return a != b && uint16(a-b) < 0x8000 }
