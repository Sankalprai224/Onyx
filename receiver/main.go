// Onyx turns a phone into a game controller. This is the PC side: run it, open the app on the
// phone, and the phone finds this PC by itself. It shows a small window with the pairing code and
// the state of everything it needs.
package main

import (
	"flag"
	"fmt"
	"net"
	"net/http"
	"os"
	"time"
)

// windowURL carries a tag that changes whenever the icon does: the browser keeps an app window's icon per
// address, so a new tag makes it fetch the current one instead of showing an old icon.
const windowURL = "http://" + uiAddr + "/?icon=4"

func main() {
	port := flag.Int("port", defaultPort, "UDP port for controller packets")
	dry := flag.Bool("dry", false, "print input instead of creating a gamepad (for testing)")
	newCode := flag.Bool("newcode", false, "make a new pairing code")
	background := flag.Bool("background", false, "start without opening the window (used by Start with Windows)")
	flag.Parse()

	// A second launch only brings the window back.
	if running() {
		if !*background {
			openWindow(windowURL)
		}
		return
	}

	e := newEngine(*port, *dry, *newCode)
	if err := e.listen(); err != nil {
		fatal("Onyx cannot listen on UDP port %d: %v\nIs another copy running, or another program using that port?", *port, err)
	}
	if err := e.discover(); err != nil {
		e.logf("discovery unavailable: %v", err) // phones can still connect by typing an address
	}
	tuneProcess()
	go watchFirewall()
	if e.firstRun {
		go firstRunSetup(e)
	}

	ln, err := net.Listen("tcp", uiAddr)
	if err != nil {
		fatal("Onyx cannot open its window on %s: %v", uiAddr, err)
	}
	e.serveUI(ln)

	e.logf("Onyx %s ready: %s, code %s, port %d", e.version, e.name, pretty(e.Code()), e.port)
	for _, a := range localAddrs() {
		e.logf("address %s (%s)", a.IP, a.Kind)
	}
	if !*background {
		openWindow(windowURL)
	}
	e.run()
}

// running reports whether another Onyx already owns the window port.
func running() bool {
	c := http.Client{Timeout: 700 * time.Millisecond}
	resp, err := c.Get("http://" + uiAddr + "/api/state")
	if err != nil {
		return false
	}
	resp.Body.Close()
	return resp.StatusCode == http.StatusOK
}

func fatal(format string, a ...any) {
	msg := fmt.Sprintf(format, a...)
	fmt.Fprintln(os.Stderr, msg)
	showError(msg)
	os.Exit(1)
}
