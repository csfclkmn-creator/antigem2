//go:build !windows

package term

import (
	"os"
	"os/exec"
	"runtime"
	"sync"
	"syscall"
	"time"

	"github.com/creack/pty"
)

type unixProc struct {
	cmd  *exec.Cmd
	f    *os.File
	wait sync.Once
	code int
}

// defaultShell: the person's login shell ($SHELL), else bash or sh. macOS terminals start it as a login shell.
func defaultShell() (string, []string) {
	shell := os.Getenv("SHELL")
	if shell == "" || !executable(shell) {
		shell = "/bin/sh"
		for _, s := range []string{"/bin/bash", "/usr/bin/bash", "/bin/zsh", "/system/bin/sh"} {
			if executable(s) {
				shell = s
				break
			}
		}
	}
	if runtime.GOOS == "darwin" {
		return shell, []string{"-l"}
	}
	return shell, nil
}

func executable(p string) bool {
	st, err := os.Stat(p)
	return err == nil && !st.IsDir() && st.Mode()&0o111 != 0
}

func startProc(shell string, args []string, cwd string, env []string, cols, rows int) (proc, error) {
	cmd := exec.Command(shell, args...)
	cmd.Dir = cwd
	cmd.Env = append(env, "PWD="+cwd)
	// pty.Start makes the shell a session leader with the terminal as its controlling terminal
	f, err := pty.StartWithSize(cmd, &pty.Winsize{Cols: uint16(cols), Rows: uint16(rows)})
	if err != nil {
		return nil, err
	}
	return &unixProc{cmd: cmd, f: f}, nil
}

func (p *unixProc) Read(b []byte) (int, error)  { return p.f.Read(b) }
func (p *unixProc) Write(b []byte) (int, error) { return p.f.Write(b) }
func (p *unixProc) Pid() int                    { return p.cmd.Process.Pid }

func (p *unixProc) Resize(cols, rows int) error {
	return pty.Setsize(p.f, &pty.Winsize{Cols: uint16(cols), Rows: uint16(rows)})
}

func (p *unixProc) Wait() int {
	p.wait.Do(func() {
		err := p.cmd.Wait()
		p.code = 0
		if err != nil {
			p.code = -1
			if ee, ok := err.(*exec.ExitError); ok {
				if ws, ok := ee.Sys().(syscall.WaitStatus); ok && ws.Signaled() {
					p.code = 128 + int(ws.Signal())
				} else {
					p.code = ee.ExitCode()
				}
			}
		}
	})
	return p.code
}

// Kill hangs up on the shell's process group (as closing a terminal window does), then kills what is left.
func (p *unixProc) Kill() {
	pid := p.cmd.Process.Pid
	_ = syscall.Kill(-pid, syscall.SIGHUP)
	_ = syscall.Kill(pid, syscall.SIGHUP)
	go func() {
		time.Sleep(3 * time.Second)
		_ = syscall.Kill(-pid, syscall.SIGKILL)
		_ = p.cmd.Process.Kill()
	}()
	_ = p.f.Close()
}

func (p *unixProc) Close() error { return p.f.Close() }
