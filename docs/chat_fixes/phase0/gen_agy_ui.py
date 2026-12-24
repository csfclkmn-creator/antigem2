#!/usr/bin/env python3
"""Drives the open Antigravity chat in ai.antidev over adb: turns 2..20 of prompts.txt (docs/chat_fixes Phase 0.3)."""
import re, subprocess, time, sys, os
LOG = '/tmp/phonescripts/gen_agy.log'
prompts = [l.rstrip('\n') for l in open('/tmp/phonescripts/prompts.txt') if l.strip()]
def log(s):
    with open(LOG, 'a') as f: f.write(time.strftime('%H:%M:%S ') + s + '\n')
def adb(*a, timeout=60):
    return subprocess.run(['adb', 'shell', *a], capture_output=True, text=True, timeout=timeout).stdout
def dump():
    for _ in range(3):
        adb('uiautomator', 'dump', '/sdcard/ui.xml')
        x = adb('cat', '/sdcard/ui.xml')
        if '<hierarchy' in x: return x
        time.sleep(2)
    return ''
def nodes(x):
    for m in re.finditer(r'<node [^>]*>', x):
        n = m.group(0)
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        if not b: continue
        x1, y1, x2, y2 = map(int, b.groups())
        yield n, ((x1 + x2) // 2, (y1 + y2) // 2)
def find_desc(x, desc):
    for n, c in nodes(x):
        if f'content-desc="{desc}"' in n: return c
def edit(x):
    for n, c in nodes(x):
        if 'android.widget.EditText' in n:
            t = re.search(r' text="([^"]*)"', n)
            return c, (t.group(1) if t else '')
    return None, ''
start = int(sys.argv[1]) if len(sys.argv) > 1 else 2
for i in range(start, len(prompts) + 1):
    if os.path.exists('/tmp/phonescripts/gen_stop'): log('stopped'); sys.exit(0)
    # wait for the previous reply to end
    t0 = time.time()
    while True:
        x = dump()
        if re.search(r'content-desc="(Allow|Approve|Accept)[^"]*"', x) or re.search(r'text="(Allow|Approve|Accept)[^"]*"', x):
            log(f'turn {i}: an approval is waiting: STOP'); sys.exit(1)
        if x and 'content-desc="Stop"' not in x: break
        if time.time() - t0 > 1800: log(f'turn {i}: previous reply still running after 30 min: STOP'); sys.exit(1)
        time.sleep(10)
    log(f'=== turn {i - 1} done')
    time.sleep(3)
    P = prompts[i - 1]
    c, _ = edit(dump())
    if not c: log(f'turn {i}: no text box: STOP'); sys.exit(1)
    adb('input', 'tap', str(c[0]), str(c[1])); time.sleep(1)
    for k in range(0, len(P), 200):
        chunk = P[k:k + 200].replace(' ', '%s')
        adb(f"input text '{chunk}'"); time.sleep(0.8)
    time.sleep(1.5)
    x = dump(); c, typed = edit(x)
    if typed != P:
        log(f'turn {i}: typed text differs ({len(typed)} vs {len(P)}): STOP'); sys.exit(1)
    s = find_desc(x, 'Send')
    if not s: log(f'turn {i}: no Send button: STOP'); sys.exit(1)
    adb('input', 'tap', str(s[0]), str(s[1]))
    log(f'=== turn {i} sent')
    time.sleep(8)
# last turn
while 'content-desc="Stop"' in dump(): time.sleep(10)
log(f'=== turn {len(prompts)} done'); log('ALL DONE')
