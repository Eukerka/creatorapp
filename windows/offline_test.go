package main

import (
	"io"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestOfflineLoopback(t *testing.T) {
	dir := t.TempDir()
	if e := os.Mkdir(filepath.Join(dir, "files"), 0755); e != nil {
		t.Fatal(e)
	}
	for path, body := range map[string]string{
		"index.tsv":   "https://example.com/calc/\ttext/html\tfiles/f0001\nhttps://example.com/calc/math.js\tapplication/javascript\tfiles/f0002\nhttps://example.com/calc/help.html\ttext/html\tfiles/f0003\n",
		"files/f0001": "<html><head></head><body><script src='math.js'></script></body></html>",
		"files/f0002": "window.answer=20+22;",
		"files/f0003": "<html><head></head><body><a href=./>Back</a><script src=math.js></script></body></html>",
		"colors.css":  "body { color: #5500ff; }",
	} {
		if e := os.WriteFile(filepath.Join(dir, path), []byte(body), 0600); e != nil {
			t.Fatal(e)
		}
	}
	server, address, e := serveOffline(dir, "https://example.com/calc/")
	if e != nil {
		t.Fatal(e)
	}
	defer server.Close()
	for suffix, expected := range map[string]string{"": "<style>body { color: #5500ff; }</style>", "math.js": "window.answer=20+22;", "help.html": "<a href=./>Back</a>"} {
		response, e := http.Get(address + suffix)
		if e != nil {
			t.Fatal(e)
		}
		b, _ := io.ReadAll(response.Body)
		response.Body.Close()
		if response.StatusCode != 200 || !strings.Contains(string(b), expected) || !strings.Contains(response.Header.Get("Content-Security-Policy"), "form-action 'none'") {
			t.Fatalf("bad response: %s %s", response.Status, b)
		}
	}
	r, e := http.Get(address + "not-saved.js")
	if e != nil {
		t.Fatal(e)
	}
	defer r.Body.Close()
	if r.StatusCode != 404 {
		t.Fatal(r.Status)
	}
}
