package hub

import (
	"bufio"
	"context"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"testing"
	"time"
)

func TestClearcutProxyRejectsBeforeDial(t *testing.T) {
	const auth = "Basic test-credentials"
	filter := clearcutProxy{authorization: auth, upstream: func(*url.URL) (*url.URL, error) {
		t.Fatal("rejected request reached upstream selection")
		return nil, nil
	}}
	for _, test := range []struct {
		destination string
		credential  string
		status      int
	}{
		{"example.org:443", "", http.StatusProxyAuthRequired},
		{"example.org:443", "Basic wrong", http.StatusProxyAuthRequired},
		{"PLAY.GOOGLEAPIS.COM.:443", auth, http.StatusForbidden},
		{"[::ffff:127.0.0.1]:443", auth, http.StatusForbidden},
		{"10.0.0.1:443", auth, http.StatusForbidden},
		{"example.org:0", auth, http.StatusBadRequest},
	} {
		request := httptest.NewRequest(http.MethodConnect, test.destination, nil)
		request.Header.Set("Proxy-Authorization", test.credential)
		response := httptest.NewRecorder()
		filter.ServeHTTP(response, request)
		if response.Code != test.status {
			t.Errorf("CONNECT %s returned %d, want %d", test.destination, response.Code, test.status)
		}
	}
}

func TestClearcutProxyExclusions(t *testing.T) {
	for _, noProxy := range []string{"*", "*.googleapis.com,PLAY.GOOGLEAPIS.COM:443", "googleapis.com"} {
		if got := clearcutProxyExclusions(noProxy + ",example.org"); got != "localhost,127.0.0.1,::1,example.org" {
			t.Errorf("NO_PROXY from %q = %q", noProxy, got)
		}
	}
}

func TestClearcutProxyRelaysThroughConfiguredUpstream(t *testing.T) {
	const destination = "example.org:443"
	upstreamAuth := url.UserPassword("upstream", "test-password")
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodConnect || r.RequestURI != destination || r.Header.Get("Proxy-Authorization") != proxyBasicCredentials(upstreamAuth) {
			t.Error("upstream did not receive the original destination and its own credentials")
			w.WriteHeader(http.StatusBadRequest)
			return
		}
		conn, rw, err := http.NewResponseController(w).Hijack()
		if err != nil {
			t.Error(err)
			return
		}
		defer conn.Close()
		_ = conn.SetDeadline(time.Now().Add(5 * time.Second))
		_, _ = rw.WriteString("HTTP/1.1 200 Connection Established\r\n\r\n")
		if err := rw.Flush(); err != nil {
			t.Error(err)
			return
		}
		// Echo the tunneled bytes until cancel closes the proxy's upstream connection.
		_, _ = io.Copy(conn, rw)
	}))
	defer upstream.Close()
	original, err := url.Parse(upstream.URL)
	if err != nil {
		t.Fatal(err)
	}
	original.User = upstreamAuth
	t.Setenv("HTTPS_PROXY", original.String())
	t.Setenv("NO_PROXY", "*.googleapis.com")
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	env, redact, err := startClearcutProxy(ctx, cancel)
	if err != nil {
		t.Fatal(err)
	}
	var local *url.URL
	for _, variable := range env {
		if value, ok := strings.CutPrefix(variable, "HTTPS_PROXY="); ok {
			local, err = url.Parse(value)
			if err != nil {
				t.Fatal(err)
			}
			break
		}
	}
	if local == nil || local.Hostname() != "127.0.0.1" || local.User == nil {
		t.Fatal("expected an authenticated loopback proxy")
	}
	password, _ := local.User.Password()
	if password == "" || strings.Contains(redact(local.String()), password) {
		t.Fatal("proxy credential was not generated or redacted")
	}
	conn, err := net.DialTimeout("tcp", local.Host, time.Second)
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	_ = conn.SetDeadline(time.Now().Add(5 * time.Second))
	request := &http.Request{Method: http.MethodConnect, URL: &url.URL{Host: destination}, Header: make(http.Header)}
	request.Header.Set("Proxy-Authorization", proxyBasicCredentials(local.User))
	if err := request.Write(conn); err != nil {
		t.Fatal(err)
	}
	reader := bufio.NewReader(conn)
	response, err := http.ReadResponse(reader, request)
	if err != nil {
		t.Fatal(err)
	}
	if response.StatusCode != http.StatusOK {
		t.Fatalf("CONNECT status = %d", response.StatusCode)
	}
	const payload = "tunneled payload"
	if _, err := io.WriteString(conn, payload); err != nil {
		t.Fatal(err)
	}
	buffer := make([]byte, len(payload))
	if _, err := io.ReadFull(reader, buffer); err != nil || string(buffer) != payload {
		t.Fatalf("tunnel response = %q, %v", buffer, err)
	}
	cancel()
	if _, err := reader.ReadByte(); err != io.EOF {
		t.Fatalf("expected tunnel to close with the hub, got %v", err)
	}
}
