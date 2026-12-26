package main

import (
	_ "embed"
	"encoding/json"
	"net"
	"net/http"
	"os"
	"time"
)

//go:embed ui.html
var uiPage []byte

//go:embed icon.svg
var iconSVG []byte

type phoneInfo struct {
	Player  int    `json:"player"`
	Addr    string `json:"addr"`
	Playing bool   `json:"playing"`
	IdleMs  int64  `json:"idleMs"`
}

type uiState struct {
	Name      string      `json:"name"`
	Code      string      `json:"code"`
	Port      int         `json:"port"`
	Version   string      `json:"version"`
	Addrs     []addrInfo  `json:"addrs"`
	Driver    bool        `json:"driver"`
	DriverMsg string      `json:"driverMsg"`
	Firewall  bool        `json:"firewall"`
	Autostart bool        `json:"autostart"`
	Telemetry string      `json:"telemetry"` // the game that is sending racing data right now, or ""
	Pairing   int         `json:"pairing"`   // seconds left of the one-tap pairing window
	Phones    []phoneInfo `json:"phones"`
	Log       []string    `json:"log"`
	Listening bool        `json:"listening"`
	Dry       bool        `json:"dry"`
}

func (e *Engine) state() uiState {
	ok, msg := e.be.status()
	st := uiState{
		Name: e.name, Code: pretty(e.Code()), Port: e.port, Version: e.version,
		Addrs: localAddrs(), Driver: ok, DriverMsg: msg, Firewall: firewallOK(),
		Autostart: autostartOn(), Pairing: int(e.pairingLeft().Seconds()), Listening: e.conn != nil, Dry: e.be.dry,
		Phones: []phoneInfo{},
	}
	if e.tele != nil {
		if t, ok := e.tele.latest(); ok {
			st.Telemetry = t.Source
		}
	}
	for i := range e.slots {
		s := &e.slots[i]
		s.mu.Lock()
		if !s.contact.IsZero() && time.Since(s.contact) < 3*time.Second {
			st.Phones = append(st.Phones, phoneInfo{
				Player: i + 1, Addr: hostOnly(s.addr),
				Playing: time.Since(s.lastSeen) < 1500*time.Millisecond,
				IdleMs:  time.Since(s.contact).Milliseconds(),
			})
		}
		s.mu.Unlock()
	}
	e.logMu.Lock()
	st.Log = append([]string(nil), e.lines...)
	e.logMu.Unlock()
	return st
}

func hostOnly(a string) string {
	h, _, err := net.SplitHostPort(a)
	if err != nil {
		return a
	}
	return h
}

// serveUI runs the little local web page that is the app's window. It only answers on 127.0.0.1,
// only for that exact host name (a web page cannot reach it by DNS tricks), and changes only on
// requests that carry a custom header (a web page cannot send those across sites).
func (e *Engine) serveUI(ln net.Listener) {
	mux := http.NewServeMux()
	guard := func(post bool, f http.HandlerFunc) http.HandlerFunc {
		return func(w http.ResponseWriter, r *http.Request) {
			if r.Host != uiAddr && r.Host != "localhost:7780" {
				http.Error(w, "bad host", http.StatusForbidden)
				return
			}
			if post && (r.Method != http.MethodPost || r.Header.Get("X-Padlink") != "1") {
				http.Error(w, "not allowed", http.StatusForbidden)
				return
			}
			w.Header().Set("Cache-Control", "no-store")
			f(w, r)
		}
	}
	mux.HandleFunc("/", guard(false, func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/" {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		_, _ = w.Write(uiPage)
	}))
	mux.HandleFunc("/icon.svg", guard(false, func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "image/svg+xml")
		_, _ = w.Write(iconSVG)
	}))
	mux.HandleFunc("/api/state", guard(false, func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(e.state())
	}))
	mux.HandleFunc("/api/newcode", guard(true, func(w http.ResponseWriter, r *http.Request) {
		e.newCode()
		w.WriteHeader(http.StatusNoContent)
	}))
	mux.HandleFunc("/api/pair", guard(true, func(w http.ResponseWriter, r *http.Request) {
		e.openPairing(3 * time.Minute)
		w.WriteHeader(http.StatusNoContent)
	}))
	mux.HandleFunc("/api/firewall", guard(true, func(w http.ResponseWriter, r *http.Request) {
		go fixFirewall(e.port)
		w.WriteHeader(http.StatusNoContent)
	}))
	mux.HandleFunc("/api/driver", guard(true, func(w http.ResponseWriter, r *http.Request) {
		openURL("https://github.com/nefarius/ViGEmBus/releases/latest")
		w.WriteHeader(http.StatusNoContent)
	}))
	mux.HandleFunc("/api/autostart", guard(true, func(w http.ResponseWriter, r *http.Request) {
		setAutostart(r.URL.Query().Get("on") == "1")
		w.WriteHeader(http.StatusNoContent)
	}))
	mux.HandleFunc("/api/quit", guard(true, func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusNoContent)
		go func() {
			time.Sleep(150 * time.Millisecond)
			e.releaseAll()
			os.Exit(0)
		}()
	}))
	srv := &http.Server{Handler: mux, ReadHeaderTimeout: 5 * time.Second}
	go func() { _ = srv.Serve(ln) }()
}
