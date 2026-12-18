// Embedded WebView2 host. No browser process launching or native JavaScript bridge.
package main

import (
	"crypto/sha256"
	_ "embed"
	"fmt"
	"net/url"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"syscall"
	"unsafe"
)

//go:embed webview2/WebView2Loader.dll
var loader []byte

//go:embed webview2/LICENSE.txt
var license []byte

//go:embed webview2/NOTICE.txt
var notices []byte

var user = syscall.NewLazyDLL("user32.dll")
var ole = syscall.NewLazyDLL("ole32.dll")
var kernel = syscall.NewLazyDLL("kernel32.dll")
var memStream = syscall.NewLazyDLL("shlwapi.dll").NewProc("SHCreateMemStream")
var free = ole.NewProc("CoTaskMemFree")
var appWindow, environment, controller, view uintptr
var start *url.URL
var assets map[string]resource
var callbacks []*comHandler
var pins runtime.Pinner

type rect struct{ left, top, right, bottom int32 }
type point struct{ x, y int32 }
type message struct {
	hwnd           uintptr
	message        uint32
	wparam, lparam uintptr
	time           uint32
	pt             point
	private        uint32
}
type wc struct {
	size, style                        uint32
	proc                               uintptr
	cls, win                           int32
	instance, icon, cursor, background uintptr
	menu, class                        *uint16
	smallIcon                          uintptr
}

func w(s string) *uint16             { p, _ := syscall.UTF16PtrFromString(s); return p }
func ptr[T any](p *T) unsafe.Pointer { return unsafe.Pointer(p) }

// Pin Go-owned memory across native calls, including synchronous callback reentry.
func nativeCall(fn uintptr, args ...any) uintptr {
	words := make([]uintptr, len(args))
	var pinner runtime.Pinner
	defer pinner.Unpin()
	for i, v := range args {
		switch a := v.(type) {
		case uintptr:
			words[i] = a
		case int:
			words[i] = uintptr(a)
		case unsafe.Pointer:
			if a != nil {
				pinner.Pin(a)
			}
			words[i] = uintptr(a)
		default:
			panic("unsupported Win32 argument")
		}
	}
	r, _, _ := syscall.SyscallN(fn, words...)
	return r
}
func api(d *syscall.LazyDLL, n string, args ...any) uintptr {
	return nativeCall(d.NewProc(n).Addr(), args...)
}
func bad(r uintptr) bool { return int32(r) < 0 }
func method(o uintptr, i int, args ...any) uintptr {
	vt := *(*uintptr)(unsafe.Pointer(o))
	fn := *(*uintptr)(unsafe.Pointer(vt + uintptr(i)*unsafe.Sizeof(vt)))
	return nativeCall(fn, append([]any{o}, args...)...)
}
func release(o uintptr) {
	if o != 0 {
		method(o, 2)
	}
}
func note(s string) { api(user, "MessageBoxW", appWindow, ptr(w(s)), ptr(w("CreatorApp")), 0x10) }
func stop(s string) { note(s); api(user, "DestroyWindow", appWindow) }
func bounds() {
	if controller != 0 {
		var b rect
		api(user, "GetClientRect", appWindow, ptr(&b))
		method(controller, 6, ptr(&b))
	}
}

type comHandler struct {
	table uintptr
	refs  uint32
}

func callback(iid syscall.GUID, invoke func(uintptr, uintptr) uintptr) uintptr {
	h := &comHandler{refs: 1}
	unknown := syscall.GUID{Data4: [8]byte{0xc0, 0, 0, 0, 0, 0, 0, 0x46}}
	table := &[4]uintptr{
		syscall.NewCallback(func(_ uintptr, id uintptr, out uintptr) uintptr {
			if id == 0 || out == 0 {
				return 0x80004003
			}
			dst := (*uintptr)(unsafe.Pointer(out))
			*dst = 0
			g := *(*syscall.GUID)(unsafe.Pointer(id))
			if g != iid && g != unknown {
				return 0x80004002
			}
			*dst = uintptr(ptr(h))
			h.refs++
			return 0
		}),
		syscall.NewCallback(func(_ uintptr) uintptr { h.refs++; return uintptr(h.refs) }),
		syscall.NewCallback(func(_ uintptr) uintptr {
			if h.refs > 0 {
				h.refs--
			}
			return uintptr(h.refs)
		}),
		syscall.NewCallback(func(_, a, b uintptr) uintptr { return invoke(a, b) }),
	}
	h.table = uintptr(ptr(table))
	pins.Pin(table)
	pins.Pin(h)
	callbacks = append(callbacks, h)
	return uintptr(ptr(h))
}
func nativeString(o uintptr, i int) string {
	var p *uint16
	if bad(method(o, i, ptr(&p))) || p == nil {
		return ""
	}
	defer nativeCall(free.Addr(), ptr(p))
	var n int
	for n < 32768 && *(*uint16)(unsafe.Add(unsafe.Pointer(p), 2*n)) != 0 {
		n++
	}
	return syscall.UTF16ToString(unsafe.Slice(p, n))
}
func same(s string) bool {
	u, e := url.Parse(s)
	return e == nil && start != nil && u.Scheme == "https" && u.User == nil && strings.EqualFold(u.Hostname(), start.Hostname()) && port(u) == port(start)
}
func port(u *url.URL) string {
	if u.Port() == "" {
		return "443"
	}
	return u.Port()
}
func event(slot int, iid syscall.GUID, handler func(uintptr, uintptr) uintptr) bool {
	var token int64
	return !bad(method(view, slot, callback(iid, handler), ptr(&token)))
}
func resourceRequest(_, args uintptr) uintptr {
	var req uintptr
	if bad(method(args, 3, ptr(&req))) || req == 0 {
		return 0x80004005
	}
	defer release(req)
	raw := nativeString(req, 3)
	if !same(raw) {
		return respond(args, 403, resource{"text/plain", []byte("Outside the saved site")})
	}
	u, _ := url.Parse(raw)
	if r, ok := assets[u.RequestURI()]; ok && nativeString(req, 5) == "GET" && cacheableHeaders(req) {
		return respond(args, 200, r)
	}
	// Preserve WebView2's own HTTPS, fetch, cookie, CORS and request-method semantics.
	return 0
}
func cacheableHeaders(req uintptr) bool {
	var headers uintptr
	if bad(method(req, 9, ptr(&headers))) || headers == 0 {
		return false
	}
	defer release(headers)
	for _, name := range []string{"Authorization", "Range"} {
		var contains int32
		if bad(method(headers, 5, ptr(w(name)), ptr(&contains))) || contains != 0 {
			return false
		}
	}
	return true
}
func respond(args uintptr, status int, r resource) uintptr {
	var p *byte
	if len(r.body) > 0 {
		p = &r.body[0]
	}
	stream := nativeCall(memStream.Addr(), ptr(p), uintptr(len(r.body)))
	runtime.KeepAlive(r.body)
	if stream == 0 {
		return 0x80004005
	}
	defer release(stream)
	var response uintptr
	reason := "OK"
	if status == 403 {
		reason = "Forbidden"
	}
	headers := "Content-Type: " + r.mime + "\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n"
	if r.mime == "text/html" {
		headers += "Content-Security-Policy: " + strings.NewReplacer("form-action 'none'", "form-action 'self'", "worker-src 'self' blob:", "worker-src 'none'").Replace(csp) + "\r\n"
	}
	hr := method(environment, 4, stream, uintptr(status), ptr(w(reason)), ptr(w(headers)), ptr(&response))
	if bad(hr) || response == 0 {
		return 0x80004005
	}
	defer release(response)
	return method(args, 5, response)
}
func controllerReady(hr, ctrl uintptr) uintptr {
	if appWindow == 0 {
		return 0
	}
	if bad(hr) || ctrl == 0 {
		stop(fmt.Sprintf("Could not initialize WebView2 (0x%08x).", uint32(hr)))
		return 0
	}
	controller = ctrl
	method(ctrl, 1)
	if bad(method(ctrl, 25, ptr(&view))) || view == 0 {
		stop("WebView2 content is unavailable.")
		return 0
	}
	var settings uintptr
	if !bad(method(view, 3, ptr(&settings))) && settings != 0 {
		for _, slot := range []int{6, 12, 16} {
			method(settings, slot, 0)
		}
		release(settings)
	}
	nav := syscall.GUID{0x9adbe429, 0xf36d, 0x432b, [8]byte{0x9d, 0xdc, 0xf8, 0x88, 0x1f, 0xbd, 0x76, 0xe3}}
	pop := syscall.GUID{0xd4c185fe, 0xc81c, 0x4989, [8]byte{0x97, 0xaf, 0x2d, 0x3f, 0xa7, 0xab, 0x56, 0x51}}
	perm := syscall.GUID{0x15e1c6a3, 0xc72a, 0x4df3, [8]byte{0x91, 0xd7, 0xd0, 0x97, 0xfb, 0xec, 0x6b, 0xfd}}
	if !event(7, nav, func(_, a uintptr) uintptr {
		if !same(nativeString(a, 3)) {
			return method(a, 8, 1)
		}
		return 0
	}) ||
		!event(44, pop, func(_, a uintptr) uintptr { return method(a, 6, 1) }) ||
		!event(23, perm, func(_, a uintptr) uintptr { return method(a, 7, 2) }) {
		stop("Could not configure WebView2.")
		return 0
	}
	if assets != nil {
		res := syscall.GUID{0xab00b74c, 0x15f1, 0x4646, [8]byte{0x80, 0xe8, 0xe7, 0x63, 0x41, 0xd2, 0x5d, 0x71}}
		ext := syscall.GUID{0xdb75dfc7, 0xa857, 0x4632, [8]byte{0xa3, 0x98, 0x69, 0x69, 0xdd, 0xe2, 0x6c, 0x0a}}
		var v22 uintptr
		if bad(method(view, 0, ptr(&ext), ptr(&v22))) || v22 == 0 {
			stop("Update WebView2 Runtime to open this saved site: https://developer.microsoft.com/microsoft-edge/webview2/")
			return 0
		}
		ok := !bad(method(v22, 123, ptr(w("*")), 0, 0xffffffff))
		release(v22)
		if !ok || !event(55, res, resourceRequest) {
			stop("Could not register the saved site's resources.")
			return 0
		}
	}
	bounds()
	method(controller, 4, 1)
	if bad(method(view, 5, ptr(w(start.String())))) {
		stop("Could not open this site.")
	}
	return 0
}
func envReady(hr, e uintptr) uintptr {
	if appWindow == 0 {
		return 0
	}
	if bad(hr) || e == 0 {
		stop(fmt.Sprintf("WebView2 Runtime failed (0x%08x). Install or update: https://developer.microsoft.com/microsoft-edge/webview2/", uint32(hr)))
		return 0
	}
	environment = e
	method(e, 1)
	iid := syscall.GUID{0x6c4819f3, 0xc9b7, 0x4260, [8]byte{0x81, 0x27, 0xc9, 0xf5, 0xbd, 0xe7, 0xf6, 0x8c}}
	if bad(method(environment, 3, appWindow, callback(iid, controllerReady))) {
		stop("Could not create an embedded WebView2 window.")
	}
	return 0
}
func main() {
	runtime.LockOSThread()
	self, e := os.Executable()
	if e != nil {
		note("Cannot find the launcher.")
		return
	}
	s, saved := payloadFromFile(self)
	if s == "" {
		note("The site address is missing or invalid.")
		return
	}
	start, e = url.Parse(s)
	if e != nil {
		return
	}
	if saved {
		assets, _, e = snapshot(filepath.Join(filepath.Dir(self), "offline"), s)
		if e != nil {
			note("Saved site could not open. Extract the whole ZIP again.")
			return
		}
	}
	base, e := os.UserCacheDir()
	if e != nil || !filepath.IsAbs(base) {
		note("Cannot find a private profile directory.")
		return
	}
	key := sha256.Sum256([]byte(s + "\x00" + fmt.Sprint(saved)))
	profile := filepath.Join(base, "CreatorApp", "WebView2", fmt.Sprintf("%x", key[:16]))
	if e = os.MkdirAll(profile, 0700); e != nil {
		note("Cannot create the WebView2 profile.")
		return
	}
	temp, e := os.MkdirTemp("", "CreatorApp-WebView2-")
	if e != nil {
		note("Cannot unpack WebView2 loader.")
		return
	}
	defer os.RemoveAll(temp)
	path := filepath.Join(temp, "WebView2Loader.dll")
	if os.WriteFile(path, loader, 0600) != nil || os.WriteFile(filepath.Join(temp, "LICENSE.txt"), license, 0600) != nil || os.WriteFile(filepath.Join(temp, "NOTICE.txt"), notices, 0600) != nil {
		note("Cannot unpack WebView2 loader.")
		return
	}
	dll, e := syscall.LoadDLL(path)
	if e != nil {
		note("Cannot load the embedded WebView2 loader.")
		return
	}
	defer dll.Release()
	create, e := dll.FindProc("CreateCoreWebView2EnvironmentWithOptions")
	if e != nil {
		note("Invalid WebView2 loader.")
		return
	}
	hr := api(ole, "CoInitializeEx", 0, 2)
	if bad(hr) {
		note("Could not initialize COM.")
		return
	}
	defer api(ole, "CoUninitialize")
	instance := api(kernel, "GetModuleHandleW", 0)
	class := w("CreatorAppWebView2")
	c := wc{proc: syscall.NewCallback(func(h, m, a, b uintptr) uintptr {
		switch m {
		case 5:
			bounds()
		case 2:
			appWindow = 0
			api(user, "PostQuitMessage", 0)
			return 0
		}
		return api(user, "DefWindowProcW", h, m, a, b)
	}), instance: instance, cursor: api(user, "LoadCursorW", 0, 32512), background: 6, class: class,
		icon: api(user, "LoadImageW", instance, 1, 1, 0, 0, 0x40)}
	c.size = uint32(unsafe.Sizeof(c))
	if api(user, "RegisterClassExW", ptr(&c)) == 0 {
		note("Cannot register the application window.")
		return
	}
	appWindow = api(user, "CreateWindowExW", 0, ptr(class), ptr(w(start.Hostname())), 0x00cf0000, 0x80000000, 0x80000000, 1024, 720, 0, 0, instance, 0)
	if appWindow == 0 {
		note("Cannot open the application window.")
		return
	}
	api(user, "ShowWindow", appWindow, 5)
	iid := syscall.GUID{0x4e8a3389, 0xc9d8, 0x4bd2, [8]byte{0xb6, 0xb5, 0x12, 0x4f, 0xee, 0x6c, 0xc1, 0x4d}}
	r := nativeCall(create.Addr(), 0, ptr(w(profile)), 0, callback(iid, envReady))
	if bad(r) {
		stop(fmt.Sprintf("WebView2 Runtime unavailable (0x%08x). Install or update: https://developer.microsoft.com/microsoft-edge/webview2/", uint32(r)))
	}
	var msg message
	for int32(api(user, "GetMessageW", ptr(&msg), 0, 0, 0)) > 0 {
		api(user, "TranslateMessage", ptr(&msg))
		api(user, "DispatchMessageW", ptr(&msg))
	}
	if controller != 0 {
		method(controller, 24)
	}
	release(view)
	release(controller)
	release(environment)
}
