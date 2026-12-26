//go:build !windows

package main

import "errors"

func openBackend() (Backend, error) {
	return nil, errors.New("virtual gamepads are only supported on Windows")
}
func tuneProcess() {}

var debugf = func(string, ...any) {}
