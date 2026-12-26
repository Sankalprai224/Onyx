//go:build !windows

package main

import (
	"fmt"
	"os"
	"os/exec"
)

func openWindow(url string) { openURL(url) }

func openURL(url string) {
	for _, o := range []string{"xdg-open", "open"} {
		if p, err := exec.LookPath(o); err == nil {
			_ = exec.Command(p, url).Start()
			return
		}
	}
	fmt.Println("Open this address in your browser:", url)
}

func showError(msg string) { fmt.Fprintln(os.Stderr, msg) }
func firewallOK() bool     { return true }
func watchFirewall()       {}
func fixFirewall(port int) {}
func autostartOn() bool    { return false }
func setAutostart(on bool) {}

func firstRunSetup(e *Engine) {}
