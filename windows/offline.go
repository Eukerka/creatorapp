package main

import (
	"bufio"
	"bytes"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"time"
)

const csp = "default-src 'self'; script-src 'self' 'unsafe-inline' 'unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data:; media-src 'self' blob:; connect-src 'self'; object-src 'none'; frame-src 'none'; worker-src 'self' blob:; form-action 'none'; base-uri 'self'; frame-ancestors 'none'"

var assetName = regexp.MustCompile(`^files/f[0-9]{4}$`)
var mimeType = regexp.MustCompile(`^[a-zA-Z0-9!#$&^_.+-]+/[a-zA-Z0-9!#$&^_.+-]+$`)

type resource struct {
	mime string
	body []byte
}

func readLimited(path string, max int64) ([]byte, error) {
	f, e := os.Open(path)
	if e != nil {
		return nil, e
	}
	defer f.Close()
	b, e := io.ReadAll(io.LimitReader(f, max+1))
	if int64(len(b)) > max {
		return nil, errors.New("file too large")
	}
	return b, e
}
func snapshot(dir, start string) (map[string]resource, string, error) {
	u, e := url.Parse(start)
	if e != nil || u.Host == "" || u.Scheme != "https" || u.User != nil {
		return nil, "", errors.New("invalid origin")
	}
	index, e := readLimited(filepath.Join(dir, "index.tsv"), 240<<10)
	if e != nil {
		return nil, "", e
	}
	colors, e := readLimited(filepath.Join(dir, "colors.css"), 32768)
	if e != nil && !os.IsNotExist(e) {
		return nil, "", e
	}
	if bytes.ContainsAny(colors, "<@\\") || strings.Contains(strings.ToLower(string(colors)), "url(") {
		return nil, "", errors.New("invalid colors")
	}
	data := map[string]resource{}
	var total int
	sc := bufio.NewScanner(bytes.NewReader(index))
	for sc.Scan() {
		parts := strings.Split(sc.Text(), "\t")
		if len(parts) != 3 || len(data) >= 128 || !assetName.MatchString(parts[2]) || !mimeType.MatchString(parts[1]) {
			return nil, "", errors.New("invalid snapshot index")
		}
		r, e := url.Parse(parts[0])
		if e != nil || r.Scheme != "https" || !strings.EqualFold(r.Host, u.Host) || r.User != nil || r.Fragment != "" {
			return nil, "", errors.New("invalid snapshot origin")
		}
		key := r.RequestURI()
		if _, found := data[key]; found {
			return nil, "", errors.New("duplicate resource")
		}
		b, e := readLimited(filepath.Join(dir, filepath.FromSlash(parts[2])), 2<<20)
		if e != nil {
			return nil, "", e
		}
		total += len(b)
		if total > 16<<20 {
			return nil, "", errors.New("snapshot too large")
		}
		if parts[1] == "text/html" && len(colors) > 0 {
			style := []byte("<style>" + string(colors) + "</style>")
			lower := bytes.ToLower(b)
			if p := bytes.Index(lower, []byte("</head>")); p >= 0 {
				b = append(append(append([]byte{}, b[:p]...), style...), b[p:]...)
			} else {
				b = append(b, style...)
			}
		}
		data[key] = resource{parts[1], b}
	}
	if e = sc.Err(); e != nil {
		return nil, "", e
	}
	if r, ok := data[u.RequestURI()]; !ok || r.mime != "text/html" {
		return nil, "", errors.New("missing initial HTML")
	}
	return data, u.RequestURI(), nil
}
func offlineHandler(host string, data map[string]resource) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Host != host || (r.Method != "GET" && r.Method != "HEAD") {
			http.Error(w, "Not allowed", 403)
			return
		}
		v, ok := data[r.URL.RequestURI()]
		if !ok {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Content-Type", v.mime)
		w.Header().Set("Content-Security-Policy", csp)
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("Cache-Control", "no-store")
		w.Header().Set("Content-Length", fmt.Sprint(len(v.body)))
		if r.Method == "GET" {
			w.Write(v.body)
		}
	})
}
func serveOffline(dir, start string) (*http.Server, string, error) {
	data, path, e := snapshot(dir, start)
	if e != nil {
		return nil, "", e
	}
	ln, e := net.Listen("tcp4", "127.0.0.1:0")
	if e != nil {
		return nil, "", e
	}
	host := ln.Addr().String()
	srv := &http.Server{Handler: offlineHandler(host, data), ReadHeaderTimeout: 4 * time.Second, WriteTimeout: 10 * time.Second}
	go srv.Serve(ln)
	if u, e := url.Parse(start); e == nil && u.Fragment != "" {
		path += "#" + u.EscapedFragment()
	}
	return srv, "http://" + host + path, nil
}
