package main

import (
	"bytes"
	"testing"
	"time"
)

func TestRoundTrip(t *testing.T) {
	key := DeriveKey("abcd-2345")
	want := Report{Buttons: 0x1011, LT: 200, RT: 9, LX: -32768, LY: 32767, RX: 5, RY: -5}
	p, ok := Parse(key, Encode(key, tState, 513, 2, want))
	if !ok || p.Rep != want || p.Seq != 513 || p.Slot != 2 || p.Type != tState {
		t.Fatalf("got %+v ok=%v", p, ok)
	}
}

func TestRejects(t *testing.T) {
	key := DeriveKey("ABCD2345")
	if _, ok := Parse(DeriveKey("WRONGKEY"), Encode(key, tState, 1, 0, Report{})); ok {
		t.Fatal("accepted a packet from a different pairing code")
	}
	b := Encode(key, tState, 1, 0, Report{})
	b[4] ^= 1 // tampered payload
	if _, ok := Parse(key, b); ok {
		t.Fatal("accepted a tampered packet")
	}
	if _, ok := Parse(key, b[:20]); ok {
		t.Fatal("accepted a short packet")
	}
	if _, ok := Parse(key, Encode(key, tState, 1, 9, Report{})); ok {
		t.Fatal("accepted slot 9")
	}
}

func TestCodeFormatIgnored(t *testing.T) {
	if string(DeriveKey("abcd-2345")) != string(DeriveKey("ABCD 2345")) {
		t.Fatal("case, dashes and spaces must not matter")
	}
}

func TestNewer(t *testing.T) {
	cases := []struct {
		a, b uint16
		want bool
	}{{2, 1, true}, {1, 2, false}, {5, 5, false}, {0, 65535, true}, {65535, 0, false}, {100, 30000, false}, {100, 40000, true}}
	for _, c := range cases {
		if newer(c.a, c.b) != c.want {
			t.Errorf("newer(%d,%d) != %v", c.a, c.b, c.want)
		}
	}
}

func TestPong(t *testing.T) {
	key := DeriveKey("ABCD2345")
	ping := Encode(key, tPing, 7, 0, Report{Buttons: 0xBEEF})
	p, ok := Parse(key, Pong(key, ping))
	if !ok || p.Type != tPong || p.Seq != 7 {
		t.Fatalf("bad pong %+v ok=%v", p, ok)
	}
}

type recBackend struct{ got []Report }

func (r *recBackend) Plug(int) error { return nil }
func (r *recBackend) Submit(_ int, x Report) error {
	r.got = append(r.got, x)
	return nil
}
func (r *recBackend) Close() {}

func TestStateOrderingAndDedupe(t *testing.T) {
	var s slotState
	be := &recBackend{}
	e := &Engine{be: &lazyBackend{be: be}}
	send := func(seq uint16, b uint16, from string) {
		e.handleState(&s, 0, Packet{Type: tState, Seq: seq, Rep: Report{Buttons: b}}, from)
	}
	send(10, 1, "p:1")
	send(11, 1, "p:1") // identical state: not resubmitted
	send(9, 2, "p:1")  // late: ignored
	send(12, 3, "p:1")
	if len(be.got) != 2 || be.got[0].Buttons != 1 || be.got[1].Buttons != 3 {
		t.Fatalf("got %+v", be.got)
	}
	send(1, 4, "p:2") // new sender restarts its sequence
	if len(be.got) != 3 || be.got[2].Buttons != 4 {
		t.Fatalf("new sender not accepted: %+v", be.got)
	}
}

func TestDiscoveryAnswer(t *testing.T) {
	e := &Engine{name: "Gaming PC", port: 7777, id: [8]byte{1, 2, 3, 4, 5, 6, 7, 8}}
	a := e.answer()
	if string(a[:3]) != "PLA" || a[3] != 1 || a[4] != 1 || a[11] != 8 {
		t.Fatalf("bad header % x", a[:14])
	}
	if port := int(a[12]) | int(a[13])<<8; port != 7777 {
		t.Fatalf("port %d", port)
	}
	if n := int(a[14]); string(a[15:15+n]) != "Gaming PC" {
		t.Fatalf("name %q", a[15:])
	}
}

func TestRumblePacket(t *testing.T) {
	key := DeriveKey("ABCD2345")
	b := Encode(key, tRumble, 5, 2, Report{LT: 200, RT: 30})
	p, ok := Parse(key, b)
	if !ok || p.Type != tRumble || p.Slot != 2 || p.Rep.LT != 200 || p.Rep.RT != 30 {
		t.Fatalf("bad rumble %+v ok=%v", p, ok)
	}
	if _, ok := Parse(DeriveKey("WRONG234"), b); ok {
		t.Fatal("rumble accepted with the wrong code")
	}
}

func TestDiscoveryAnswerCarriesCodeOnlyWhilePairingIsOpen(t *testing.T) {
	e := &Engine{port: 7777, name: "pc"}
	e.setCode("ABCD-EFGH")
	if b := e.answer(); len(b) > 15+2 && b[len(b)-9-2] == 'K' {
		t.Fatal("code leaked while pairing is closed")
	}
	e.openPairing(time.Minute)
	b := e.answer()
	want := append([]byte{'K', 9}, []byte("ABCD-EFGH")...)
	if !bytes.HasSuffix(b, want) {
		t.Fatalf("answer %q does not end with the code while pairing is open", b)
	}
	e.closePairing()
	if bytes.HasSuffix(e.answer(), want) {
		t.Fatal("code still sent after pairing closed")
	}
}
