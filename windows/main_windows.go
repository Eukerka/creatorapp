// A fixed, auditable launcher. No command interpreter, downloaded code, elevation or installer.
package main

import (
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
	s := urlFromFile(self)
	if s == "" {
		note("The site address is missing or invalid.")
		return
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
				if exec.Command(browser, "--app="+s).Start() == nil {
					return
				}
			}
		}
	}
	note("Install Microsoft Edge or Google Chrome to open this site in its own window.")
}
