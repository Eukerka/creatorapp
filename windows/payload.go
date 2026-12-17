package main

import (
	"encoding/binary"
	"io"
	"net/url"
	"os"
	"strings"
)

func urlFromFile(path string) string {
	f, e := os.Open(path)
	if e != nil {
		return ""
	}
	defer f.Close()
	st, e := f.Stat()
	if e != nil || st.Size() < 12 {
		return ""
	}
	var end [12]byte
	if _, e = f.ReadAt(end[:], st.Size()-12); e != nil || string(end[4:]) != "SITEURL1" {
		return ""
	}
	n := int64(binary.LittleEndian.Uint32(end[:4]))
	if n < 8 || n > 2048 || n+12 > st.Size() {
		return ""
	}
	b := make([]byte, n)
	if _, e = f.ReadAt(b, st.Size()-12-n); e != nil && e != io.EOF {
		return ""
	}
	s := string(b)
	u, e := url.ParseRequestURI(s)
	if e != nil || u.Scheme != "https" || u.Hostname() == "" || u.User != nil || strings.ContainsAny(s, "\\\r\n\x00\"") {
		return ""
	}
	return s
}
