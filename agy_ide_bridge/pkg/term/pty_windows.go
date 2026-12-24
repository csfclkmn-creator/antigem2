//go:build windows

package term

import (
	"errors"
	"os"
	"os/exec"
	"strings"
	"sync"
	"unsafe"

	"golang.org/x/sys/windows"
)

// A shell in a Windows pseudo console (ConPTY, Windows 10 1809 and newer).
type winProc struct {
	hpc     windows.Handle
	process windows.Handle
	pid     int
	in      *os.File
	out     *os.File
	wait    sync.Once
	code    int
	close   sync.Once
}

// defaultShell: PowerShell 7 when installed, else Windows PowerShell, else cmd.
func defaultShell() (string, []string) {
	if p, err := exec.LookPath("pwsh.exe"); err == nil {
		return p, []string{"-NoLogo"}
	}
	if p, err := exec.LookPath("powershell.exe"); err == nil {
		return p, []string{"-NoLogo"}
	}
	if c := os.Getenv("COMSPEC"); c != "" {
		return c, nil
	}
	return `C:\Windows\System32\cmd.exe`, nil
}

func startProc(shell string, args []string, cwd string, env []string, cols, rows int) (proc, error) {
	var inR, inW, outR, outW windows.Handle
	if err := windows.CreatePipe(&inR, &inW, nil, 0); err != nil {
		return nil, err
	}
	if err := windows.CreatePipe(&outR, &outW, nil, 0); err != nil {
		windows.CloseHandle(inR)
		windows.CloseHandle(inW)
		return nil, err
	}
	var hpc windows.Handle
	size := windows.Coord{X: int16(cols), Y: int16(rows)}
	if err := windows.CreatePseudoConsole(size, inR, outW, 0, &hpc); err != nil {
		for _, h := range []windows.Handle{inR, inW, outR, outW} {
			windows.CloseHandle(h)
		}
		return nil, errors.New("this Windows has no pseudo console (needs Windows 10 1809 or newer): " + err.Error())
	}
	// the pseudo console holds its own copies of these
	windows.CloseHandle(inR)
	windows.CloseHandle(outW)

	fail := func(err error) (proc, error) {
		windows.ClosePseudoConsole(hpc)
		windows.CloseHandle(inW)
		windows.CloseHandle(outR)
		return nil, err
	}
	attrs, err := windows.NewProcThreadAttributeList(1)
	if err != nil {
		return fail(err)
	}
	defer attrs.Delete()
	// the attribute's value is the console handle itself (not a pointer to it)
	if err := attrs.Update(windows.PROC_THREAD_ATTRIBUTE_PSEUDOCONSOLE, *(*unsafe.Pointer)(unsafe.Pointer(&hpc)), unsafe.Sizeof(hpc)); err != nil {
		return fail(err)
	}
	si := &windows.StartupInfoEx{}
	si.Cb = uint32(unsafe.Sizeof(*si))
	// no standard handles of the bridge's own (its output goes to a log file): the shell uses the pseudo console
	si.Flags = windows.STARTF_USESTDHANDLES
	si.ProcThreadAttributeList = attrs.List()

	cmdLine, err := windows.UTF16PtrFromString(windows.ComposeCommandLine(append([]string{shell}, args...)))
	if err != nil {
		return fail(err)
	}
	dir, err := windows.UTF16PtrFromString(cwd)
	if err != nil {
		return fail(err)
	}
	block, err := envBlock(env)
	if err != nil {
		return fail(err)
	}
	var pi windows.ProcessInformation
	flags := uint32(windows.EXTENDED_STARTUPINFO_PRESENT | windows.CREATE_UNICODE_ENVIRONMENT)
	if err := windows.CreateProcess(nil, cmdLine, nil, nil, false, flags, &block[0], dir, &si.StartupInfo, &pi); err != nil {
		return fail(err)
	}
	windows.CloseHandle(pi.Thread)
	return &winProc{
		hpc:     hpc,
		process: pi.Process,
		pid:     int(pi.ProcessId),
		in:      os.NewFile(uintptr(inW), "conpty-in"),
		out:     os.NewFile(uintptr(outR), "conpty-out"),
	}, nil
}

// envBlock: NAME=value\0 ... \0 as UTF-16.
func envBlock(env []string) ([]uint16, error) {
	var b strings.Builder
	for _, kv := range env {
		if strings.IndexByte(kv, 0) >= 0 {
			continue
		}
		b.WriteString(kv)
		b.WriteByte(0)
	}
	b.WriteByte(0)
	return windows.UTF16FromString(b.String())
}

func (p *winProc) Read(b []byte) (int, error)  { return p.out.Read(b) }
func (p *winProc) Write(b []byte) (int, error) { return p.in.Write(b) }
func (p *winProc) Pid() int                    { return p.pid }

func (p *winProc) Resize(cols, rows int) error {
	return windows.ResizePseudoConsole(p.hpc, windows.Coord{X: int16(cols), Y: int16(rows)})
}

func (p *winProc) Wait() int {
	p.wait.Do(func() {
		_, _ = windows.WaitForSingleObject(p.process, windows.INFINITE)
		var code uint32
		if err := windows.GetExitCodeProcess(p.process, &code); err != nil {
			p.code = -1
		} else {
			p.code = int(code)
		}
	})
	return p.code
}

func (p *winProc) Kill() {
	_ = windows.TerminateProcess(p.process, 1)
	_ = p.Close()
}

func (p *winProc) Close() error {
	p.close.Do(func() {
		// closing the pseudo console ends what still runs in it and lets the output pipe end
		windows.ClosePseudoConsole(p.hpc)
		_ = p.in.Close()
		_ = p.out.Close()
	})
	return nil
}
