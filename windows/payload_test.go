package main

import (
	"encoding/binary"
	"os"
	"path/filepath"
	"testing"
)

func TestDecodesGeneratedTrailer(t *testing.T) {
	for _, c := range []struct {
		s  string
		ok bool
	}{{"https://example.com/a?q=a%26b#hi", true}, {"javascript:alert(1)", false}, {"https://user:pass@example.com/", false}, {"http://example.com", false}, {"https://example.com/\"cmd", false}} {
		raw := append([]byte("MZ sample stub"), []byte(c.s)...)
		var size [4]byte
		binary.LittleEndian.PutUint32(size[:], uint32(len(c.s)))
		raw = append(raw, size[:]...)
		raw = append(raw, []byte("SITEURL1")...)
		p := filepath.Join(t.TempDir(), "launcher.exe")
		if err := os.WriteFile(p, raw, 0600); err != nil {
			t.Fatal(err)
		}
		got := urlFromFile(p)
		if (c.ok && got != c.s) || (!c.ok && got != "") {
			t.Errorf("url %q → %q", c.s, got)
		}
	}
}
func TestRejectsTruncation(t *testing.T) {
	p := filepath.Join(t.TempDir(), "bad")
	if err := os.WriteFile(p, []byte("MZ"), 0600); err != nil {
		t.Fatal(err)
	}
	if urlFromFile(p) != "" {
		t.Fail()
	}
}
