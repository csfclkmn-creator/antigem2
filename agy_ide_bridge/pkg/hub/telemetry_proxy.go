package hub

import (
	"bufio"
	"context"
	"crypto/rand"
	"crypto/subtle"
	"crypto/tls"
	"encoding/base64"
	"errors"
	"fmt"
	"io"
	"log"
	"net"
	"net/http"
	"net/netip"
	"net/url"
	"os"
	"strconv"
	"strings"
	"syscall"
	"time"

	"golang.org/x/net/http/httpproxy"
	"golang.org/x/net/netutil"
	"golang.org/x/net/proxy"
)

const clearcutHost = "play.googleapis.com"

// clearcutProxy is the managed hub's outbound HTTPS proxy. It sees the CONNECT destination and relays the
// encrypted stream. Authentication is independent of the bridge's API token.
type clearcutProxy struct {
	authorization string
	upstream      func(*url.URL) (*url.URL, error)
}

func startClearcutProxy(ctx context.Context, cancel context.CancelFunc) ([]string, func(string) string, error) {
	secret := rand.Text()
	credentials := url.UserPassword("agy", secret)
	auth := proxyBasicCredentials(credentials)
	listener, err := net.Listen("tcp4", "127.0.0.1:0")
	if err != nil {
		return nil, nil, err
	}

	// Snapshot the bridge's proxy settings before giving the hub its own proxy URL. Allowed tunnels follow the
	// original HTTPS route, including any NO_PROXY exclusions and credentials for an upstream proxy.
	config := httpproxy.FromEnvironment()
	if config.HTTPSProxy == "" {
		config.HTTPSProxy = os.Getenv("ALL_PROXY")
		if config.HTTPSProxy == "" {
			config.HTTPSProxy = os.Getenv("all_proxy")
		}
	}
	server := &http.Server{
		Handler:           &clearcutProxy{authorization: auth, upstream: config.ProxyFunc()},
		ReadHeaderTimeout: 5 * time.Second,
		IdleTimeout:       5 * time.Second,
		MaxHeaderBytes:    16 << 10,
		BaseContext:       func(net.Listener) context.Context { return ctx },
	}
	context.AfterFunc(ctx, func() { _ = server.Close() })
	go func() {
		if err := server.Serve(netutil.LimitListener(listener, 64)); err != nil && !errors.Is(err, http.ErrServerClosed) {
			log.Printf("[Hub] Clearcut proxy stopped: %v", err)
			cancel()
		}
	}()
	proxyURL := (&url.URL{Scheme: "http", User: credentials, Host: listener.Addr().String()}).String()
	noProxy := clearcutProxyExclusions(config.NoProxy)
	env := []string{"HTTPS_PROXY=" + proxyURL, "https_proxy=" + proxyURL, "NO_PROXY=" + noProxy, "no_proxy=" + noProxy}
	redact := strings.NewReplacer(secret, "<proxy password>", strings.TrimPrefix(auth, "Basic "), "<proxy credentials>").Replace
	return env, redact, nil
}

// Preserve exemptions in the hub's environment except for entries that would let Clearcut bypass the filter.
// The proxy still uses those entries when deciding whether to chain other HTTPS requests upstream.
func clearcutProxyExclusions(noProxy string) string {
	target := &url.URL{Scheme: "https", Host: clearcutHost}
	entries := []string{"localhost", "127.0.0.1", "::1"}
	for entry := range strings.SplitSeq(noProxy, ",") {
		entry = strings.TrimSpace(entry)
		if entry == "" {
			continue
		}
		config := httpproxy.Config{HTTPSProxy: "http://127.0.0.1", NoProxy: entry}
		if selected, _ := config.ProxyFunc()(target); selected != nil {
			entries = append(entries, entry)
		}
	}
	return strings.Join(entries, ",")
}

func (p *clearcutProxy) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if subtle.ConstantTimeCompare([]byte(r.Header.Get("Proxy-Authorization")), []byte(p.authorization)) != 1 {
		w.Header().Set("Proxy-Authenticate", `Basic realm="AntiGem AGY"`)
		w.Header().Set("Connection", "close")
		http.Error(w, "Proxy authentication required", http.StatusProxyAuthRequired)
		return
	}
	if r.Method != http.MethodConnect {
		w.Header().Set("Allow", http.MethodConnect)
		http.Error(w, "Use CONNECT for HTTPS", http.StatusMethodNotAllowed)
		return
	}
	host, port, err := net.SplitHostPort(r.RequestURI)
	portNumber, portErr := strconv.ParseUint(port, 10, 16)
	host = strings.TrimRight(strings.ToLower(host), ".")
	if err != nil || portErr != nil || portNumber == 0 || host == "" || strings.ContainsAny(host, "/\\@?#") {
		http.Error(w, "Invalid CONNECT destination", http.StatusBadRequest)
		return
	}
	ip, ipErr := netip.ParseAddr(host)
	if host == clearcutHost || host == "localhost" || strings.HasSuffix(host, ".localhost") || (ipErr == nil && !isPublicProxyIP(ip)) {
		http.Error(w, "CONNECT destination blocked", http.StatusForbidden)
		return
	}

	ctx, cancel := context.WithTimeout(r.Context(), 15*time.Second)
	upstream, err := p.dial(ctx, net.JoinHostPort(host, port))
	cancel()
	if err != nil {
		http.Error(w, "CONNECT destination unavailable", http.StatusBadGateway)
		return
	}
	defer upstream.Close()
	client, rw, err := http.NewResponseController(w).Hijack()
	if err != nil {
		return
	}
	defer client.Close()
	stop := context.AfterFunc(r.Context(), func() {
		_ = client.Close()
		_ = upstream.Close()
	})
	defer stop()
	_ = client.SetWriteDeadline(time.Now().Add(5 * time.Second))
	_, _ = rw.WriteString("HTTP/1.1 200 Connection Established\r\n\r\n")
	if err := rw.Flush(); err != nil {
		return
	}
	_ = client.SetDeadline(time.Time{})
	clientDone := make(chan struct{})
	go func() {
		_, _ = io.Copy(upstream, rw.Reader)
		closeProxyWrite(upstream)
		close(clientDone)
	}()
	_, _ = io.Copy(client, upstream)
	_ = client.Close()
	_ = upstream.Close()
	<-clientDone
}

func isPublicProxyIP(ip netip.Addr) bool {
	ip = ip.Unmap()
	return ip.IsGlobalUnicast() && !ip.IsPrivate()
}

func (p *clearcutProxy) dial(ctx context.Context, addr string) (net.Conn, error) {
	u, err := p.upstream(&url.URL{Scheme: "https", Host: addr})
	if err != nil {
		return nil, err
	}
	var dialer net.Dialer
	if u == nil {
		// ControlContext receives the resolved IP that will be dialed. Check it here so a DNS name cannot tunnel
		// through this proxy to a loopback, link-local, or private address.
		dialer.ControlContext = func(_ context.Context, _, address string, _ syscall.RawConn) error {
			destination, err := netip.ParseAddrPort(address)
			if err != nil || !isPublicProxyIP(destination.Addr()) {
				return errors.New("CONNECT destination is not a public address")
			}
			return nil
		}
		return dialer.DialContext(ctx, "tcp", addr)
	}
	switch u.Scheme {
	case "http", "https":
		return dialUpstreamHTTPProxy(ctx, &dialer, u, addr)
	case "socks5", "socks5h":
		socks, err := proxy.FromURL(u, &dialer)
		if err != nil {
			return nil, err
		}
		return socks.(proxy.ContextDialer).DialContext(ctx, "tcp", addr)
	default:
		return nil, errors.New("unsupported upstream proxy scheme")
	}
}

func dialUpstreamHTTPProxy(ctx context.Context, dialer *net.Dialer, upstream *url.URL, target string) (net.Conn, error) {
	port := upstream.Port()
	if port == "" {
		port = "80"
		if upstream.Scheme == "https" {
			port = "443"
		}
	}
	conn, err := dialer.DialContext(ctx, "tcp", net.JoinHostPort(upstream.Hostname(), port))
	if err != nil {
		return nil, err
	}
	connected := false
	defer func() {
		if !connected {
			_ = conn.Close()
		}
	}()
	if upstream.Scheme == "https" {
		conn = tls.Client(conn, &tls.Config{ServerName: upstream.Hostname(), MinVersion: tls.VersionTLS12})
	}
	stop := context.AfterFunc(ctx, func() { _ = conn.Close() })
	defer stop()
	request := &http.Request{Method: http.MethodConnect, URL: &url.URL{Host: target}, Header: make(http.Header)}
	if upstream.User != nil {
		request.Header.Set("Proxy-Authorization", proxyBasicCredentials(upstream.User))
	}
	if err := request.Write(conn); err != nil {
		return nil, err
	}
	reader := bufio.NewReader(conn)
	response, err := http.ReadResponse(reader, request)
	if err != nil {
		return nil, err
	}
	if response.StatusCode < 200 || response.StatusCode >= 300 {
		return nil, fmt.Errorf("upstream proxy refused CONNECT (%d)", response.StatusCode)
	}
	connected = true
	if reader.Buffered() == 0 {
		return conn, nil
	}
	return &bufferedProxyConn{Conn: conn, reader: reader}, nil
}

func proxyBasicCredentials(user *url.Userinfo) string {
	password, _ := user.Password()
	return "Basic " + base64.StdEncoding.EncodeToString([]byte(user.Username()+":"+password))
}

type bufferedProxyConn struct {
	net.Conn
	reader *bufio.Reader
}

func (c *bufferedProxyConn) Read(p []byte) (int, error) { return c.reader.Read(p) }
func (c *bufferedProxyConn) CloseWrite() error          { return closeProxyWrite(c.Conn) }

func closeProxyWrite(conn net.Conn) error {
	if conn, ok := conn.(interface{ CloseWrite() error }); ok {
		return conn.CloseWrite()
	}
	return conn.Close()
}
