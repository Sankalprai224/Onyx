package main

import (
	"encoding/binary"
	"net"
)

// Discovery lets a phone find this PC without typing an address. The phone broadcasts a query on the
// local network; every receiver answers it directly. Nothing secret is in the answer: sending
// controller input still needs the pairing code.
//
//	query   'P' 'L' 'Q' 1
//	answer  'P' 'L' 'A' 1, id[8], port u16 LE, name length u8, name (UTF-8),
//	        then optional extensions, each 'tag', length u8, data:
//	        'K' pairing code (ASCII), only while pairing is open;
//	        'O' one byte, bit i set while player i+1 is taken
func (e *Engine) discover() error {
	conn, err := net.ListenUDP("udp", &net.UDPAddr{Port: discoPort})
	if err != nil {
		return err
	}
	go func() {
		buf := make([]byte, 64)
		for {
			n, from, err := conn.ReadFromUDP(buf)
			if err != nil {
				continue
			}
			if n < 4 || buf[0] != 'P' || buf[1] != 'L' || buf[2] != 'Q' || buf[3] != 1 {
				continue
			}
			_, _ = conn.WriteToUDP(e.answer(), from)
		}
	}()
	return nil
}

func (e *Engine) answer() []byte {
	name := []byte(e.name)
	if len(name) > 60 {
		name = name[:60]
	}
	b := []byte{'P', 'L', 'A', 1}
	b = append(b, e.id[:]...)
	b = binary.LittleEndian.AppendUint16(b, uint16(e.port))
	b = append(b, byte(len(name)))
	b = append(b, name...)
	if e.pairingLeft() > 0 {
		code := []byte(e.Code())
		b = append(b, 'K', byte(len(code)))
		b = append(b, code...)
	}
	b = append(b, 'O', 1, e.busyMask())
	return b
}
