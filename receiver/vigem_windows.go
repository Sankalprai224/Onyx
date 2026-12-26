//go:build windows

package main

import (
	"encoding/binary"
	"errors"
	"fmt"
	"sync"
	"sync/atomic"
	"syscall"
	"time"
	"unsafe"
)

// A minimal ViGEmBus client written straight against the driver's IOCTL interface
// (ViGEmClient/include/ViGEm/km/BusShared.h), so there is no DLL to ship.

var (
	setupapi = syscall.NewLazyDLL("setupapi.dll")
	kernel32 = syscall.NewLazyDLL("kernel32.dll")

	pGetClassDevs      = setupapi.NewProc("SetupDiGetClassDevsW")
	pEnumInterfaces    = setupapi.NewProc("SetupDiEnumDeviceInterfaces")
	pInterfaceDetail   = setupapi.NewProc("SetupDiGetDeviceInterfaceDetailW")
	pDestroyDevInfo    = setupapi.NewProc("SetupDiDestroyDeviceInfoList")
	pDeviceIoControl   = kernel32.NewProc("DeviceIoControl")
	pSetPriorityClass  = kernel32.NewProc("SetPriorityClass")
	pGetCurrentProcess = kernel32.NewProc("GetCurrentProcess")
	pSetProcessInfo    = kernel32.NewProc("SetProcessInformation")
	pCreateEvent       = kernel32.NewProc("CreateEventW")
	pResetEvent        = kernel32.NewProc("ResetEvent")
	pGetOverlapped     = kernel32.NewProc("GetOverlappedResult")
)

// GUID_DEVINTERFACE_BUSENUM_VIGEM
var busGUID = syscall.GUID{Data1: 0x96E42B22, Data2: 0xF5E9, Data3: 0x42F8,
	Data4: [8]byte{0xB0, 0x43, 0xED, 0x0F, 0x93, 0x2F, 0x01, 0x4F}}

const (
	// CTL_CODE(FILE_DEVICE_BUS_EXTENDER 0x2A, 0x801+n, METHOD_BUFFERED, FILE_WRITE_DATA)
	ioctlPlugin        = 0x2AA004 // IOCTL_VIGEM_PLUGIN_TARGET
	ioctlCheckVer      = 0x2AA00C // IOCTL_VIGEM_CHECK_VERSION
	ioctlWaitReady     = 0x2AA010 // IOCTL_VIGEM_WAIT_DEVICE_READY
	ioctlXusbSubmit    = 0x2AA808 // IOCTL_XUSB_SUBMIT_REPORT
	ioctlXusbNotify    = 0x2AE804 // IOCTL_XUSB_REQUEST_NOTIFICATION (read and write access): completes when the game sets rumble
	vigemCommonVer     = 1
	targetXbox360      = 0
	vidXbox360         = 0x045E
	pidXbox360         = 0x028E
	digcfPresent       = 0x2
	digcfInterface     = 0x10
	errInvalidParam    = 87
	maxTargets         = 16
	aboveNormalClass   = 0x8000
	fileFlagOverlapped = 0x40000000
	errIoPending       = 997
)

type interfaceData struct {
	Size     uint32
	Class    syscall.GUID
	Flags    uint32
	Reserved uintptr
}

type vigem struct {
	mu       sync.Mutex
	bus      syscall.Handle
	noti     syscall.Handle // second handle, opened for overlapped I/O, only for waiting on rumble
	serial   [4]uint32
	onRumble func(slot int, large, small uint8)
	closed   atomic.Bool
}

func (v *vigem) SetRumble(f func(slot int, large, small uint8)) { v.onRumble = f }

func (v *vigem) ioctl(code uint32, in []byte) error {
	var ret uint32
	var p *byte
	if len(in) > 0 {
		p = &in[0]
	}
	r, _, e := pDeviceIoControl.Call(uintptr(v.bus), uintptr(code), uintptr(unsafe.Pointer(p)),
		uintptr(len(in)), 0, 0, uintptr(unsafe.Pointer(&ret)), 0)
	if r == 0 {
		return e
	}
	return nil
}

func openBackend() (Backend, error) {
	set, _, e := pGetClassDevs.Call(uintptr(unsafe.Pointer(&busGUID)), 0, 0, digcfPresent|digcfInterface)
	if set == ^uintptr(0) {
		return nil, fmt.Errorf("device list: %v", e)
	}
	defer pDestroyDevInfo.Call(set)

	var d interfaceData
	d.Size = uint32(unsafe.Sizeof(d))
	if r, _, _ := pEnumInterfaces.Call(set, 0, uintptr(unsafe.Pointer(&busGUID)), 0, uintptr(unsafe.Pointer(&d))); r == 0 {
		return nil, errors.New("ViGEmBus driver not found")
	}
	var need uint32
	pInterfaceDetail.Call(set, uintptr(unsafe.Pointer(&d)), 0, 0, uintptr(unsafe.Pointer(&need)), 0)
	if need < 6 {
		return nil, errors.New("ViGEmBus: bad interface detail")
	}
	buf := make([]byte, need)
	if unsafe.Sizeof(uintptr(0)) == 8 {
		binary.LittleEndian.PutUint32(buf, 8)
	} else {
		binary.LittleEndian.PutUint32(buf, 6)
	}
	if r, _, e := pInterfaceDetail.Call(set, uintptr(unsafe.Pointer(&d)), uintptr(unsafe.Pointer(&buf[0])),
		uintptr(need), 0, 0); r == 0 {
		return nil, fmt.Errorf("ViGEmBus path: %v", e)
	}
	path := (*[1 << 15]uint16)(unsafe.Pointer(&buf[4]))[: (need-4)/2 : (need-4)/2]
	name, err := syscall.UTF16PtrFromString(syscall.UTF16ToString(path))
	if err != nil {
		return nil, err
	}
	h, err := syscall.CreateFile(name, syscall.GENERIC_READ|syscall.GENERIC_WRITE,
		syscall.FILE_SHARE_READ|syscall.FILE_SHARE_WRITE, nil, syscall.OPEN_EXISTING,
		syscall.FILE_ATTRIBUTE_NORMAL, 0)
	if err != nil {
		return nil, fmt.Errorf("open ViGEmBus: %v", err)
	}
	v := &vigem{bus: h}
	ver := make([]byte, 8)
	binary.LittleEndian.PutUint32(ver, 8)
	binary.LittleEndian.PutUint32(ver[4:], vigemCommonVer)
	if err := v.ioctl(ioctlCheckVer, ver); err != nil {
		syscall.CloseHandle(h)
		return nil, fmt.Errorf("ViGEmBus version check failed (driver too old or new?): %v", err)
	}
	// A request that waits for rumble stays pending until the game vibrates. On a plain handle it would
	// block every other request, so waiting gets a handle of its own.
	if n, err := syscall.CreateFile(name, syscall.GENERIC_READ|syscall.GENERIC_WRITE,
		syscall.FILE_SHARE_READ|syscall.FILE_SHARE_WRITE, nil, syscall.OPEN_EXISTING,
		syscall.FILE_ATTRIBUTE_NORMAL|fileFlagOverlapped, 0); err == nil {
		v.noti = n
	}
	return v, nil
}

// Plug adds a virtual Xbox 360 controller. The bus numbers targets itself, so take the
// first free serial; a controller another program already plugged in keeps its own.
func (v *vigem) Plug(slot int) error {
	v.mu.Lock()
	defer v.mu.Unlock()
	for serial := uint32(slot + 1); serial <= maxTargets; serial++ {
		b := make([]byte, 16)
		binary.LittleEndian.PutUint32(b[0:], 16)
		binary.LittleEndian.PutUint32(b[4:], serial)
		binary.LittleEndian.PutUint32(b[8:], targetXbox360)
		binary.LittleEndian.PutUint16(b[12:], vidXbox360)
		binary.LittleEndian.PutUint16(b[14:], pidXbox360)
		if v.ioctl(ioctlPlugin, b) != nil {
			continue // serial in use
		}
		w := make([]byte, 8)
		binary.LittleEndian.PutUint32(w, 8)
		binary.LittleEndian.PutUint32(w[4:], serial)
		if err := v.ioctl(ioctlWaitReady, w); err != nil {
			if en, ok := err.(syscall.Errno); !ok || en != errInvalidParam { // old driver: no such request
				return fmt.Errorf("controller did not start: %v", err)
			}
		}
		v.serial[slot] = serial
		if v.noti != 0 {
			go v.watchRumble(slot, serial)
		}
		return nil
	}
	return errors.New("no free controller slot on ViGEmBus")
}

func (v *vigem) Submit(slot int, r Report) error {
	v.mu.Lock()
	defer v.mu.Unlock()
	if v.serial[slot] == 0 {
		return errors.New("slot not plugged")
	}
	var b [20]byte
	binary.LittleEndian.PutUint32(b[0:], 20)
	binary.LittleEndian.PutUint32(b[4:], v.serial[slot])
	binary.LittleEndian.PutUint16(b[8:], r.Buttons)
	b[10], b[11] = r.LT, r.RT
	binary.LittleEndian.PutUint16(b[12:], uint16(r.LX))
	binary.LittleEndian.PutUint16(b[14:], uint16(r.LY))
	binary.LittleEndian.PutUint16(b[16:], uint16(r.RX))
	binary.LittleEndian.PutUint16(b[18:], uint16(r.RY))
	return v.ioctl(ioctlXusbSubmit, b[:])
}

// watchRumble waits for the game to set the rumble motors on one controller and reports each change.
// debugf is set by the engine so driver problems show up in the window's details.
var debugf = func(string, ...any) {}

func (v *vigem) watchRumble(slot int, serial uint32) {
	size := uint32(12)                        // size u32, serial u32, three bytes, padded to 4
	ev, _, _ := pCreateEvent.Call(0, 1, 0, 0) // manual reset, not signalled
	if ev == 0 {
		return
	}
	defer syscall.CloseHandle(syscall.Handle(ev))
	ov := new(syscall.Overlapped)
	ov.HEvent = syscall.Handle(ev)
	buf := make([]byte, 12) // size u32, serial u32, large motor, small motor, led
	for !v.closed.Load() {
		binary.LittleEndian.PutUint32(buf[0:], size)
		binary.LittleEndian.PutUint32(buf[4:], serial)
		buf[8], buf[9], buf[10] = 0, 0, 0
		*ov = syscall.Overlapped{HEvent: syscall.Handle(ev)}
		pResetEvent.Call(ev)
		var n uint32
		r, _, e := pDeviceIoControl.Call(uintptr(v.noti), ioctlXusbNotify, uintptr(unsafe.Pointer(&buf[0])), uintptr(size),
			uintptr(unsafe.Pointer(&buf[0])), uintptr(size), uintptr(unsafe.Pointer(&n)), uintptr(unsafe.Pointer(ov)))
		if r == 0 {
			if en, ok := e.(syscall.Errno); !ok || en != errIoPending {
				debugf("rumble request for player %d failed (size %d): %v", slot+1, size, e)
				if en == errInvalidParam && size == 12 {
					size = 11 // the packed struct size, on builds that expect it
				}
				time.Sleep(500 * time.Millisecond) // driver refused (unplugged?): try again shortly
				continue
			}
		}
		if r, _, e2 := pGetOverlapped.Call(uintptr(v.noti), uintptr(unsafe.Pointer(ov)), uintptr(unsafe.Pointer(&n)), 1); r == 0 {
			if v.closed.Load() {
				return
			}
			debugf("rumble wait for player %d failed (size %d): %v", slot+1, size, e2)
			if en, ok := e2.(syscall.Errno); ok && en == errInvalidParam && size == 12 {
				size = 11
			}
			time.Sleep(500 * time.Millisecond)
			continue
		}
		debugf("rumble from game: player %d large=%d small=%d", slot+1, buf[8], buf[9])
		if f := v.onRumble; f != nil {
			f(slot, buf[8], buf[9])
		}
	}
}

// Close drops the bus handle, which makes the driver unplug our controllers.
func (v *vigem) Close() {
	v.closed.Store(true)
	if v.noti != 0 {
		syscall.CloseHandle(v.noti)
	}
	syscall.CloseHandle(v.bus)
}

// tuneProcess keeps Windows from slowing the receiver down when it is in the background.
func tuneProcess() {
	h, _, _ := pGetCurrentProcess.Call()
	pSetPriorityClass.Call(h, aboveNormalClass)
	// Opt out of power throttling (EcoQoS): version 1, control mask 1, state 0.
	st := [3]uint32{1, 1, 0}
	pSetProcessInfo.Call(h, 4, uintptr(unsafe.Pointer(&st[0])), unsafe.Sizeof(st))
}
