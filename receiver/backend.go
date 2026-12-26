package main

import "fmt"

// Backend presents a slot to the operating system as a gamepad.
type Backend interface {
	Plug(slot int) error
	Submit(slot int, r Report) error
	Close()
}

// dryBackend prints changes instead of creating a device (for testing without a driver).
type dryBackend struct{}

func (dryBackend) Plug(slot int) error { fmt.Printf("  [dry] slot %d plugged\n", slot); return nil }
func (dryBackend) Submit(slot int, r Report) error {
	fmt.Printf("  [dry] slot %d  buttons=%04x LT=%3d RT=%3d  L=(%6d,%6d) R=(%6d,%6d)\n",
		slot, r.Buttons, r.LT, r.RT, r.LX, r.LY, r.RX, r.RY)
	return nil
}
func (dryBackend) Close() {}

// Rumbler is implemented by backends that can hear the game ask for vibration.
type Rumbler interface {
	SetRumble(f func(slot int, large, small uint8))
}
