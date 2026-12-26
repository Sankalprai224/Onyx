//go:build windows

package main

import (
	"encoding/base64"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"sync/atomic"
	"syscall"
	"time"
	"unicode/utf16"
	"unsafe"
)

const (
	runKey     = `HKCU\Software\Microsoft\Windows\CurrentVersion\Run`
	ruleName   = "Padlink Phone"
	noWindow   = 0x08000000 // CREATE_NO_WINDOW
	burrowCIDR = "100.64.0.0/10"
)

// hidden runs a helper without flashing a console window.
func hidden(name string, args ...string) *exec.Cmd {
	c := exec.Command(name, args...)
	c.SysProcAttr = &syscall.SysProcAttr{HideWindow: true, CreationFlags: noWindow}
	return c
}

// openWindow shows the app window: Edge (always on Windows 10/11) or Chrome in app mode, so it looks
// like a program and not a web page; the default browser if neither is there.
func openWindow(url string) {
	for _, env := range []string{"ProgramFiles(x86)", "ProgramFiles", "LocalAppData"} {
		base := os.Getenv(env)
		if base == "" {
			continue
		}
		for _, rel := range []string{
			`Microsoft\Edge\Application\msedge.exe`,
			`Google\Chrome\Application\chrome.exe`,
		} {
			exe := filepath.Join(base, rel)
			if _, err := os.Stat(exe); err == nil {
				c := exec.Command(exe, "--app="+url, "--window-size=440,480")
				if c.Start() == nil {
					return
				}
			}
		}
	}
	openURL(url)
}

func openURL(url string) {
	_ = hidden("rundll32", "url.dll,FileProtocolHandler", url).Start()
}

func showError(msg string) {
	user32 := syscall.NewLazyDLL("user32.dll")
	t, _ := syscall.UTF16PtrFromString("Onyx")
	m, _ := syscall.UTF16PtrFromString(msg)
	user32.NewProc("MessageBoxW").Call(0, uintptr(unsafe.Pointer(m)), uintptr(unsafe.Pointer(t)), 0x10)
}

// Our own rule is "Padlink Phone". Windows also makes its own rules named "Padlink" when it asks
// "allow this app?": an Allow if the user agreed, but a Block if the question was dismissed or could
// not be shown, and a Block beats any Allow. So "ok" means our Allow exists and no Block does.
const checkScript = `$r = @(Get-NetFirewallRule -DisplayName 'Padlink*' -ErrorAction SilentlyContinue | Where-Object { $_.Enabled -eq 'True' -and $_.Direction -eq 'Inbound' });` +
	`$b = @($r | Where-Object { $_.Action -eq 'Block' }).Count;` +
	`$a = @($r | Where-Object { $_.DisplayName -eq 'Padlink Phone' -and $_.Action -eq 'Allow' }).Count;` +
	`if ($b -eq 0 -and $a -gt 0) { 'OK' } else { 'NO' }`

var fwState atomic.Bool

// watchFirewall keeps the answer fresh without slowing the window: asking PowerShell takes a moment.
func watchFirewall() {
	for {
		out, err := hidden("powershell", "-NoProfile", "-NonInteractive", "-Command", checkScript).Output()
		fwState.Store(err == nil && strings.Contains(string(out), "OK"))
		time.Sleep(4 * time.Second)
	}
}

func firewallOK() bool { return fwState.Load() }

// fixFirewall removes Windows' own "Padlink" rules (including the blocks) and adds ours. That needs
// administrator rights, so Windows asks the user first. Only the local network and Burrow's range
// can reach the ports.
func fixFirewall(port int) {
	exe, _ := os.Executable()
	inner := fmt.Sprintf(`netsh advfirewall firewall delete rule name=Padlink | Out-Null
netsh advfirewall firewall delete rule name="%s" | Out-Null
netsh advfirewall firewall add rule name="%s" dir=in action=allow protocol=UDP localport=%d,%d profile=any remoteip=LocalSubnet,%s program="%s" enable=yes`,
		ruleName, ruleName, port, discoPort, burrowCIDR, exe)
	outer := fmt.Sprintf(`Start-Process -FilePath powershell -Verb RunAs -WindowStyle Hidden -Wait -ArgumentList '-NoProfile','-EncodedCommand','%s'`, encodePS(inner))
	_ = hidden("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-EncodedCommand", encodePS(outer)).Run()
}

func encodePS(s string) string {
	u := utf16.Encode([]rune(s))
	b := make([]byte, 0, len(u)*2)
	for _, c := range u {
		b = append(b, byte(c), byte(c>>8))
	}
	return base64.StdEncoding.EncodeToString(b)
}

func autostartOn() bool {
	return hidden("reg", "query", runKey, "/v", "Padlink").Run() == nil
}

func setAutostart(on bool) {
	if !on {
		_ = hidden("reg", "delete", runKey, "/v", "Padlink", "/f").Run()
		return
	}
	exe, _ := os.Executable()
	_ = hidden("reg", "add", runKey, "/v", "Padlink", "/t", "REG_SZ", "/d", `"`+exe+`" -background`, "/f").Run()
}

// firstRunSetup makes a fresh install work with no clicks: start with Windows, and one administrator prompt that opens the
// firewall and installs the controller driver together. Anything that is already fine is left alone, and anything that
// fails just leaves the usual checklist in the window for the user.
func firstRunSetup(e *Engine) {
	setAutostart(true)
	time.Sleep(6 * time.Second) // let the first firewall check land
	e.be.try()
	driverOK, _ := e.be.status()
	needFW, needDrv := !firewallOK(), !driverOK
	if !needFW && !needDrv {
		return
	}
	exe, _ := os.Executable()
	var inner strings.Builder
	inner.WriteString("$ErrorActionPreference='SilentlyContinue'\n")
	if needFW {
		inner.WriteString(fmt.Sprintf(`netsh advfirewall firewall delete rule name=Padlink | Out-Null
netsh advfirewall firewall delete rule name="%s" | Out-Null
netsh advfirewall firewall add rule name="%s" dir=in action=allow protocol=UDP localport=%d,%d profile=any remoteip=LocalSubnet,%s program="%s" enable=yes | Out-Null
`, ruleName, ruleName, e.port, discoPort, burrowCIDR, exe))
	}
	if needDrv {
		inner.WriteString(`[Net.ServicePointManager]::SecurityProtocol=[Net.SecurityProtocolType]::Tls12
$rel = Invoke-RestMethod 'https://api.github.com/repos/nefarius/ViGEmBus/releases/latest' -Headers @{'User-Agent'='onyx'}
$a = $rel.assets | Where-Object { $_.name -like '*.exe' } | Select-Object -First 1
if ($a) {
  $f = Join-Path $env:TEMP $a.name
  Invoke-WebRequest $a.browser_download_url -OutFile $f -Headers @{'User-Agent'='onyx'}
  Start-Process -FilePath $f -ArgumentList '/quiet','/norestart' -Wait
}
`)
	}
	outer := fmt.Sprintf(`Start-Process -FilePath powershell -Verb RunAs -WindowStyle Hidden -Wait -ArgumentList '-NoProfile','-EncodedCommand','%s'`, encodePS(inner.String()))
	e.logf("first run: setting up the firewall and driver (Windows will ask once)")
	_ = hidden("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-EncodedCommand", encodePS(outer)).Run()
}
