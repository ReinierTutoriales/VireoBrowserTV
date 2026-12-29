#!/usr/bin/env python3
"""Switches between two tabs with the D-pad: time to the restored page, what it keeps, memory left.

Usage: medir-pestanas.py name=app.apk [name=app.apk ...]. Fails when a round has missing switches."""
import importlib.util
import json
import statistics
import sys
import threading
import time
from http.server import ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qsl, urlsplit

sys.path.insert(0, str(Path(__file__).parent))
spec = importlib.util.spec_from_file_location('journeys', Path(__file__).parent / 'test-remote-journeys.py')
j = importlib.util.module_from_spec(spec)
spec.loader.exec_module(j)
seen = []  # (time, page, what, details)
SWITCHES = 5
HTML = '''<!doctype html><meta name=viewport content="width=device-width"><title>Pagina %(n)s</title>
<body style="margin:0;font:30px sans-serif">Pagina %(n)s<br><input id=i value="">%(body)s<script>
function say(w,d){fetch('/dato?p=%(n)s&w='+w+(d||''),{cache:'no-store'})}
addEventListener('pageshow',function(){requestAnimationFrame(function(){requestAnimationFrame(function(){say('pintada')})});
if(!localStorage['%(n)s'])setTimeout(function(){localStorage['%(n)s']=1;scrollTo(0,2400);i.value='escrito';say('preparada')},1500);
else setTimeout(function(){say('estado','&y='+Math.round(scrollY)+'&v='+i.value+'&h='+history.length)},2500)});
for(var k=0;k<24;k++){var c=document.createElement('canvas');c.width=960;c.height=540;var g=c.getContext('2d');
g.fillStyle='hsl('+k*15+',70%%,50%%)';g.fillRect(0,0,960,540);document.body.append(c)}</script>'''


class Pages(j.Site):
    def do_GET(self):
        address = urlsplit(self.path)
        now = time.monotonic()
        if address.path == '/dato':
            data = dict(parse_qsl(address.query))
            seen.append((now, data.pop('p'), data.pop('w'), data))
            self.send_response(204)
            self.end_headers()
        elif address.path in ('/p', '/q', '/r'):
            n = address.path[1:].upper()
            seen.append((now, n, 'pedida', {}))
            html = (HTML % {'n': n, 'body': '<p>Texto de prueba.' * 400}).encode()
            self.send_response(200)
            self.send_header('Content-Type', 'text/html')
            self.send_header('Content-Length', str(len(html)))
            self.end_headers()
            self.wfile.write(html)
        else:
            super().do_GET()


def event(page, what, start, seconds=25):
    return j.wait(lambda: next((e for e in seen if e[0] >= start and e[1:3] == (page, what)), None), seconds,
                  f'{page} {what}: {[e[1:] for e in seen if e[0] >= start]}')


def memory():
    rows = [line.split() for line in j.adb('shell', 'ps', '-A', '-o', 'PID,NAME').splitlines()]
    app = renderer = renderers = 0
    for pid, name in (r for r in rows if len(r) == 2):
        page = 'sandboxed_process' in name
        if not (page or name == j.PACKAGE):
            continue
        text = j.adb('shell', 'cat', f'/proc/{pid}/smaps_rollup', check=False)
        kb = next((int(line.split()[1]) for line in text.splitlines() if line.startswith('Pss:')), 0)
        if page and kb:
            renderer += kb
            renderers += 1
        elif not page:
            app += kb
    return {'appMB': round(app / 1024), 'paginaMB': round(renderer / 1024), 'procesosDePagina': renderers}


def open_page(page):
    start = time.monotonic()
    j.adb('shell', 'am', 'start', '-W', '-a', 'android.intent.action.VIEW', '-d', f'{j.SITE}/{page.lower()}', '-n', j.MAIN)
    event(page, 'pintada', start, 40)
    event(page, 'preparada', start, 10)


def measure(name, turn, report):
    j.adb('shell', 'pm', 'clear', j.PACKAGE)
    j.adb('shell', 'pm', 'grant', j.PACKAGE, 'android.permission.POST_NOTIFICATIONS', check=False)
    j.adb('logcat', '-b', 'all', '-c', check=False)
    ui = j.Remote(report, j.PACKAGE, 'pestanas')
    first = ui.capsule

    def capsule():
        try:
            return first()
        except AssertionError:
            return first()  # The first Back after an outside link can be lost.
    ui.capsule = capsule
    j.launch()
    time.sleep(40)  # The lists compile on the first start.
    open_page('P')
    start = time.monotonic()
    ui.write_address(f'{j.SITE}/q')
    event('Q', 'preparada', start, 40)
    time.sleep(6)  # Chromium hands the scroll and the form over about a second later.
    one = memory()
    open_page('R')
    time.sleep(4)
    results, memories = [], [memory()]
    for n in range(SWITCHES * 2):
        page = 'QR'[n % 2]
        ui.preview(f'Pagina {page}')
        start = time.monotonic()
        j.key('DPAD_CENTER')
        painted = event(page, 'pintada', start)
        state = event(page, 'estado', start)[3]
        asked = next((e[0] for e in seen if e[0] >= start and e[1:3] == (page, 'pedida')), None)
        results.append({'pagina': page, 'ms': round((painted[0] - start) * 1000), 'pideRed': asked is not None, **state})
        time.sleep(2)
        memories.append(memory())
    ui.preview('Pagina Q')
    start = time.monotonic()
    j.key('DPAD_CENTER')
    event('Q', 'pintada', start)
    time.sleep(3)
    ui.capsule()
    start = time.monotonic()
    ui.press('back_button')
    back = event('P', 'pintada', start)
    time.sleep(10)
    print('@@', json.dumps({'version': name, 'vuelta': turn, 'cambios': results, 'unaPestana': one, 'memoria': memories,
                            'final': memory(), 'atrasVuelveAP': bool(back), 'cierres': j.crashes()}, ensure_ascii=False), flush=True)
    return [r['ms'] for r in results]


def main():
    apps = [a.split('=', 1) for a in sys.argv[1:]]
    report = Path('informe')
    report.mkdir(exist_ok=True)
    server = ThreadingHTTPServer(('127.0.0.1', j.PORT), Pages)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    times, failed = {}, False
    for turn in range(2):
        for name, apk in apps if turn % 2 == 0 else apps[::-1]:
            j.adb('uninstall', j.PACKAGE, check=False)
            j.subprocess.run(['adb', 'install', '-g', apk], check=True, timeout=120)
            j.adb('reverse', f'tcp:{j.PORT}', f'tcp:{j.PORT}')
            try:
                times.setdefault(name, []).extend(measure(name, turn, report))
            except Exception as error:
                failed = True
                print(f'@@ FALLO {name} {turn}: {type(error).__name__}: {str(error)[:600]}', flush=True)
                j.screenshot(f'{name}-{turn}')
    for name, values in times.items():
        print(f'@@ {name}: mediana {statistics.median(values):.0f} ms, máximo {max(values)} ms, {len(values)} cambios')
    return 1 if failed or not times else 0


if __name__ == '__main__':
    sys.exit(main())
