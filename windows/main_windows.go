// A fixed, auditable launcher. No command interpreter, downloaded code, elevation or installer.
package main

import (
	"net/url"
	"os"
	"os/exec"
	"path/filepath"
	"syscall"
	"unsafe"
)

func note(msg string) {
	a, _ := syscall.UTF16PtrFromString(msg)
	b, _ := syscall.UTF16PtrFromString("CreatorApp")
	syscall.NewLazyDLL("user32.dll").NewProc("MessageBoxW").Call(0, uintptr(unsafe.Pointer(a)), uintptr(unsafe.Pointer(b)), 0x10)
}
func main() {
	self, err := os.Executable()
	if err != nil {
		note("Cannot find the launcher.")
		return
	}
	s, offline := payloadFromFile(self)
	if s == "" {
		note("The site address is missing or invalid.")
		return
	}
	var profile string
	dir := filepath.Join(filepath.Dir(self), "offline")
	if offline {
		srv, address, err := serveOffline(dir, s)
		if err != nil {
			note("Offline copy could not open. Extract the whole ZIP again.")
			return
		}
		defer srv.Close()
		profile, err = os.MkdirTemp("", "CreatorApp-offline-")
		if err != nil {
			note("Cannot create isolated browser profile.")
			return
		}
		defer os.RemoveAll(profile)
		s = address
	}
	// Native browser app window, not a bundled browser. Use installed, known browser locations only.
	for _, name := range []string{"ProgramFiles(x86)", "ProgramFiles", "LOCALAPPDATA"} {
		dir := os.Getenv(name)
		if !filepath.IsAbs(dir) {
			continue
		}
		for _, sub := range []string{"Microsoft/Edge/Application/msedge.exe", "Google/Chrome/Application/chrome.exe"} {
			browser := filepath.Join(dir, filepath.FromSlash(sub))
			if a, e := os.Stat(browser); e == nil && !a.IsDir() {
				args := []string{"--app=" + s}
				if profile != "" {
					args = append(args, "--user-data-dir="+profile, "--no-first-run", "--disable-background-networking", "--disable-quic", "--force-webrtc-ip-handling-policy=disable_non_proxied_udp")
					if local, err := url.Parse(s); err == nil {
						args = append(args, "--proxy-server=http://"+local.Host, "--proxy-bypass-list=<-loopback>;"+local.Host)
					}
				}
				cmd := exec.Command(browser, args...)
				if cmd.Start() == nil {
					if profile != "" {
						cmd.Wait()
					}

					return
				}
			}
		}
	}
	note("Install Microsoft Edge or Google Chrome to open this site in its own window.")
}
