package claude

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"testing"
)

func TestAPITimeoutPatchPreservesConcurrentProviderImport(t *testing.T) {
	m := &Manager{HomeDir: t.TempDir()}
	initial := json.RawMessage(`{"env":{"ANTHROPIC_BASE_URL":"https://example.invalid","KEEP":"yes"},"model":"sonnet"}`)
	if err := writeJSONFile(m.settingsPath(), initial); err != nil {
		t.Fatal(err)
	}

	start := make(chan struct{})
	responses := make(chan *httptest.ResponseRecorder, 2)
	for _, request := range []*http.Request{
		httptest.NewRequest(http.MethodPatch, "/api/claude/settings", strings.NewReader(`{"api_timeout_sec":180}`)),
		httptest.NewRequest(http.MethodPost, "/api/claude/providers/import-settings", nil),
	} {
		go func() {
			<-start
			rec := httptest.NewRecorder()
			m.ServeHTTP(rec, request)
			responses <- rec
		}()
	}
	close(start)
	for range 2 {
		rec := <-responses
		if rec.Code != http.StatusOK {
			t.Errorf("got status %d: %s", rec.Code, rec.Body)
		}
	}
	checkSettings := func(wantTimeout string) {
		t.Helper()
		settings, err := readSettingsFile(m.settingsPath())
		if err != nil {
			t.Fatal(err)
		}
		var env map[string]string
		if err := json.Unmarshal(settings["env"], &env); err != nil {
			t.Fatal(err)
		}
		if env["ANTHROPIC_BASE_URL"] != "" || env["API_TIMEOUT_MS"] != wantTimeout || env["KEEP"] != "yes" || string(settings["model"]) != `"sonnet"` {
			t.Fatalf("unexpected settings after timeout and import: %s, env=%v", settings["model"], env)
		}
	}
	checkSettings("180000")

	rec := httptest.NewRecorder()
	m.ServeHTTP(rec, httptest.NewRequest(http.MethodPatch, "/api/claude/settings", strings.NewReader(`{"api_timeout_sec":0}`)))
	if rec.Code != http.StatusOK {
		t.Fatalf("clearing timeout: got status %d: %s", rec.Code, rec.Body)
	}
	checkSettings("")
}

func TestAPITimeoutPatchLeavesInvalidSettingsIntact(t *testing.T) {
	m := &Manager{HomeDir: t.TempDir()}
	initial := json.RawMessage(`{"env":[],"model":"sonnet"}`)
	if err := writeJSONFile(m.settingsPath(), initial); err != nil {
		t.Fatal(err)
	}
	rec := httptest.NewRecorder()
	m.ServeHTTP(rec, httptest.NewRequest(http.MethodPatch, "/api/claude/settings", strings.NewReader(`{"api_timeout_sec":180}`)))
	if rec.Code != http.StatusInternalServerError {
		t.Fatalf("got status %d: %s", rec.Code, rec.Body)
	}
	settings, err := os.ReadFile(m.settingsPath())
	if err != nil {
		t.Fatal(err)
	}
	var compact bytes.Buffer
	if err := json.Compact(&compact, settings); err != nil {
		t.Fatal(err)
	}
	if compact.String() != string(initial) {
		t.Fatalf("invalid env was replaced: %s", settings)
	}
}
