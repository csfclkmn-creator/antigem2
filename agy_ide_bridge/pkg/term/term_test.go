//go:build !windows

package term

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/gorilla/websocket"
)

// read frames until [want] shows up in the output (or a JSON frame of that type when want starts with "{").
func readUntil(t *testing.T, c *websocket.Conn, want string) string {
	t.Helper()
	var out strings.Builder
	deadline := time.Now().Add(10 * time.Second)
	for time.Now().Before(deadline) {
		_ = c.SetReadDeadline(deadline)
		kind, data, err := c.ReadMessage()
		if err != nil {
			t.Fatalf("read: %v (so far %q)", err, out.String())
		}
		if kind == websocket.TextMessage {
			var m map[string]any
			_ = json.Unmarshal(data, &m)
			if strings.HasPrefix(want, "{") && strings.Contains(want, `"`+m["type"].(string)+`"`) {
				return string(data)
			}
			continue
		}
		out.Write(data)
		if !strings.HasPrefix(want, "{") && strings.Contains(out.String(), want) {
			return out.String()
		}
	}
	t.Fatalf("no %q in %q", want, out.String())
	return ""
}

func TestSessionRunsReattachesAndEnds(t *testing.T) {
	t.Setenv("SHELL", "/bin/sh")
	mux := http.NewServeMux()
	mux.HandleFunc("/api/term/ws", WSHandler)
	mux.HandleFunc("/api/term/list", ListHandler)
	srv := httptest.NewServer(mux)
	defer srv.Close()
	wsURL := "ws" + strings.TrimPrefix(srv.URL, "http") + "/api/term/ws?id=t1&cols=100&rows=30&cwd=" + t.TempDir()

	c, _, err := websocket.DefaultDialer.Dial(wsURL, nil)
	if err != nil {
		t.Fatal(err)
	}
	ready := readUntil(t, c, `{"ready"}`)
	if !strings.Contains(ready, `"created":true`) {
		t.Fatalf("ready: %s", ready)
	}
	_ = c.WriteMessage(websocket.BinaryMessage, []byte("stty size; echo HELLO_$((40+2))\r"))
	out := readUntil(t, c, "HELLO_42")
	if !strings.Contains(out, "30 100") {
		t.Fatalf("size not applied: %q", out)
	}
	_ = c.WriteMessage(websocket.TextMessage, []byte(`{"type":"resize","cols":120,"rows":40}`))
	_ = c.WriteMessage(websocket.BinaryMessage, []byte("stty size\r"))
	readUntil(t, c, "40 120")
	c.Close()

	// a page that comes back: the same shell, with the recent output
	c2, _, err := websocket.DefaultDialer.Dial(wsURL, nil)
	if err != nil {
		t.Fatal(err)
	}
	ready = readUntil(t, c2, `{"ready"}`)
	if !strings.Contains(ready, `"created":false`) {
		t.Fatalf("not reattached: %s", ready)
	}
	readUntil(t, c2, "HELLO_42")
	_ = c2.WriteMessage(websocket.BinaryMessage, []byte("exit 3\r"))
	ex := readUntil(t, c2, `{"exit"}`)
	if !strings.Contains(ex, `"code":3`) {
		t.Fatalf("exit: %s", ex)
	}
	c2.Close()
	if !Default.Kill("t1") {
		t.Fatal("session gone too early")
	}
}
