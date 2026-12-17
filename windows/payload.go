package main

import (
	"encoding/binary"
	"io"
	"net/url"
	"os"
	"strings"
)

func urlFromFile(path string) string { s, _ := payloadFromFile(path); return s }

func payloadFromFile(path string) (string, bool) {
	f, e := os.Open(path)
	if e != nil {
		return "", false
	}
	defer f.Close()
	st, e := f.Stat()
	if e != nil || st.Size() < 12 {
		return "", false
	}
	var end [12]byte
	if _, e = f.ReadAt(end[:], st.Size()-12); e != nil {
		return "", false
	}
	tag := string(end[4:])
	if tag != "SITEURL1" && tag != "SITEOFF1" {
		return "", false
	}
	n := int64(binary.LittleEndian.Uint32(end[:4]))
	if n < 8 || n > 2048 || n+12 > st.Size() {
		return "", false
	}
	b := make([]byte, n)
	if _, e = f.ReadAt(b, st.Size()-12-n); e != nil && e != io.EOF {
		return "", false
	}
	s := string(b)
	u, e := url.ParseRequestURI(s)
	if e != nil || u.Scheme != "https" || u.Hostname() == "" || u.User != nil || strings.ContainsAny(s, "\\\r\n\x00\"") {
		return "", false
	}
	return s, tag == "SITEOFF1"
}
