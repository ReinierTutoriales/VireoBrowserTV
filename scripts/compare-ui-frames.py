#!/usr/bin/env python3
"""Alternates builds on one emulator and compares cold starts and frame phases of the same D-pad walk."""
import statistics as st, subprocess, sys, time

pkg, rounds, variants = sys.argv[1], int(sys.argv[2]), sys.argv[3:]
comp = pkg + '/.activity.main.MainActivity'

def sh(cmd):
    return subprocess.run(['adb', 'shell', cmd], capture_output=True, text=True).stdout

def keys(*names, gap=0.35):
    sh('; '.join(f'input keyevent KEYCODE_{n}; sleep {gap}' for n in names))

PHASES = (('input', 'HandleInputStart', 'AnimationStart'), ('compose', 'AnimationStart', 'PerformTraversalsStart'),
          ('layout', 'PerformTraversalsStart', 'DrawStart'), ('record', 'DrawStart', 'SyncQueued'),
          ('sync', 'SyncStart', 'IssueDrawCommandsStart'), ('render', 'IssueDrawCommandsStart', 'FrameCompleted'))

def frames():
    out, head = [], None
    inside = False
    for line in sh(f'dumpsys gfxinfo {pkg} framestats').splitlines():
        if line.startswith('---PROFILEDATA---'):
            inside = not inside; head = None; continue
        if not inside: continue
        cells = line.strip().strip(',').split(',')
        if head is None: head = cells; continue
        row = dict(zip(head, map(int, cells)))
        if row.get('Flags', 0) != 0 or row['FrameCompleted'] <= 0: continue
        f = {n: (row[b] - row[a]) / 1e6 for n, a, b in PHASES}
        f['total'] = (row['FrameCompleted'] - row['HandleInputStart']) / 1e6
        if 0 < f['total'] < 5000: out.append(f)
    return out

SEGMENTS = {
    'capsula': lambda: keys(*['DPAD_LEFT'] * 4, *['DPAD_RIGHT'] * 7),
    'menu': lambda: (keys('DPAD_CENTER', gap=1), keys(*['DPAD_DOWN'] * 6, *['DPAD_UP'] * 6), keys('BACK', gap=1)),
    'ajustes': lambda: (keys('DPAD_CENTER', gap=1), keys(*['DPAD_DOWN'] * 4), keys('DPAD_CENTER', gap=1.5),
                        keys(*['DPAD_DOWN'] * 5, 'DPAD_RIGHT', *['DPAD_DOWN'] * 5), keys('BACK', gap=1)),
    'inicio': lambda: (keys('DPAD_DOWN', 'DPAD_DOWN', 'DPAD_DOWN', gap=0.6),
                       keys(*['DPAD_LEFT', 'DPAD_RIGHT', 'DPAD_RIGHT', 'DPAD_LEFT'] * 3)),
}
data = {v: {s: [] for s in SEGMENTS} for v in variants}
starts = {v: [] for v in variants}
for r in range(rounds):
    for v in (variants if r % 2 == 0 else variants[::-1]):
        print(subprocess.run(['adb', 'install', '-r', '-g', f'{v}.apk'], capture_output=True, text=True).stdout.strip(), v, flush=True)
        sh(f'cmd package compile -m speed -f {pkg}')
        sh(f'am start -W -n {comp}'); time.sleep(12)
        if 'dialog_button_-2' in sh('uiautomator dump /sdcard/w.xml >/dev/null; cat /sdcard/w.xml'): keys('DPAD_CENTER', gap=2)
        for _ in range(6):
            sh(f'am force-stop {pkg}'); time.sleep(1.5)
            t = [l for l in sh(f'am start -W -n {comp}').splitlines() if l.startswith('TotalTime')]
            starts[v].append(int(t[0].split()[1])); time.sleep(3)
        time.sleep(4)
        for name, walk in SEGMENTS.items():
            sh(f'dumpsys gfxinfo {pkg} reset'); walk(); time.sleep(0.5)
            got = frames(); data[v][name].append(got)
            print('ROUND', r, v, name, len(got), round(st.median(f['total'] for f in got), 1) if got else '-', flush=True)

print('RESULT start', {v: (st.median(s), min(s), max(s), len(s)) for v, s in starts.items()})
for name in SEGMENTS:
    for v in variants:
        fs = [f for g in data[v][name] for f in g]
        if not fs: print('RESULT', name, v, 'sin datos'); continue
        tot = sorted(f['total'] for f in fs)
        print(f'RESULT {name:8} {v:8} n={len(fs)} p50={st.median(tot):.1f} p90={tot[int(len(tot)*.9)]:.1f} '
              f'suma/ronda={sum(tot)/rounds:.0f} rondas={[round(st.median(f["total"] for f in g),1) for g in data[v][name] if g]} | '
              + ' '.join(f'{p}={st.mean(f[p] for f in fs):.1f}' for p, *_ in PHASES), flush=True)
