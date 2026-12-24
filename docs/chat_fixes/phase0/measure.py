#!/usr/bin/env python3
"""Phase 0.2/0.3 measurement on ai.antidev (docs/chat_fixes): cold open + re-open of one chat, CHAT_PERF lines and
meminfo at each step, two scroll passes. Usage: measure.py "Tab/title substring" <out prefix> ["Tab/other chat"]"""
import re, subprocess, sys, time, json
PKG = 'ai.antidev'
title, out = sys.argv[1], sys.argv[2]
other = sys.argv[3] if len(sys.argv) > 3 else None
res = {'chat': title, 'steps': []}
def sh(*a, timeout=120):
    return subprocess.run(['adb', 'shell', *a], capture_output=True, text=True, timeout=timeout).stdout
def mem(label):
    pid = sh('pidof', PKG).strip().split()[0] if sh('pidof', PKG).strip() else PKG
    m = sh('dumpsys', 'meminfo', pid)
    g = lambda k: (re.search(k + r'\s+(\d+)', m) or [None, None])[1]
    r = {'label': label, 'java_kb': g('Java Heap:'), 'native_kb': g('Native Heap:'), 'total_pss_kb': g('TOTAL PSS:')}
    res['steps'].append(r); print(r, flush=True); return r
def dump():
    for _ in range(4):
        sh('uiautomator', 'dump', '/sdcard/ui.xml'); x = sh('cat', '/sdcard/ui.xml')
        if '<hierarchy' in x: return x
        time.sleep(1)
    return ''
def center_of(x, pred):
    for m in re.finditer(r'<node [^>]*>', x):
        n = m.group(0)
        if pred(n):
            b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
            if b:
                x1, y1, x2, y2 = map(int, b.groups()); return (x1 + x2) // 2, (y1 + y2) // 2
def text_of(n):
    t = re.search(r' text="([^"]*)"', n); return t.group(1) if t else ''
def tap(c): sh('input', 'tap', str(c[0]), str(c[1]))
def open_chat(spec):
    """spec = "Tab/Title substring" (the drawer's agent tab, then the chat)."""
    tab, sub = spec.split('/', 1)
    x = dump()
    c = center_of(x, lambda n: 'content-desc="Open Drawer"' in n)
    if not c: raise SystemExit('no drawer button (not on the chat screen?)')
    tap(c); time.sleep(1.5)
    x = dump()
    c = center_of(x, lambda n: text_of(n) == tab)
    if not c: raise SystemExit(f'no tab "{tab}"')
    tap(c); time.sleep(1.2)
    x = dump()
    c = center_of(x, lambda n: sub in text_of(n))
    if not c: raise SystemExit(f'chat "{sub}" not in tab {tab}')
    subprocess.run(['adb', 'logcat', '-c'])
    tap(c)
def perf(label, wait=12):
    time.sleep(wait)
    lines = subprocess.run(['adb', 'logcat', '-d', '-s', 'CHAT_PERF'], capture_output=True, text=True).stdout.splitlines()
    lines = [l.split('CHAT_PERF', 1)[-1].lstrip(': ') for l in lines if 'CHAT_PERF' in l]
    res['steps'].append({'label': label, 'perf': lines}); print(label, *lines, sep='\n  ', flush=True)
def scroll_pass():
    for _ in range(60): sh('input', 'swipe', '620', '900', '620', '2300', '60'); time.sleep(0.15)
    time.sleep(2)
    for _ in range(60): sh('input', 'swipe', '620', '2300', '620', '900', '60'); time.sleep(0.15)
    time.sleep(2)
# 1. cold start, nothing open
sh('am', 'force-stop', PKG); time.sleep(2)
sh('am', 'start', '-n', f'{PKG}/ai.antigem.MainActivity'); time.sleep(25)
mem('empty app (25 s after cold start)')
# 2. open the chat (first open after a cold start)
open_chat(title); perf('open (cold)'); mem('after open')
# 3. re-open: another chat, then this one again
if other:
    open_chat(other); time.sleep(8)
    open_chat(title); perf('re-open', wait=8); mem('after re-open')
# 4. two scroll passes (top and back)
scroll_pass(); scroll_pass(); mem('after 2 scroll passes')
json.dump(res, open(out + '.json', 'w'), indent=1)
