#!/usr/bin/env python3
"""Walks the native screens of an installed build with D-pad keys and prints each screenshot as base64 JPEG."""
import base64, io, re, subprocess, sys, time
import xml.etree.ElementTree as ET
from PIL import Image

variant, pkg = sys.argv[1], sys.argv[2]

def sh(*args):
    return subprocess.run(['adb', 'shell', *args], capture_output=True, text=True).stdout

def key(name, wait=0.7):
    sh('input', 'keyevent', 'KEYCODE_' + name); time.sleep(wait)

def nodes():
    for _ in range(3):
        sh('uiautomator', 'dump', '/sdcard/w.xml')
        raw = sh('cat', '/sdcard/w.xml')
        try: return list(ET.fromstring(raw[raw.index('<'):]).iter('node'))
        except Exception: time.sleep(1)
    return []

def focused():
    return [n.get('resource-id').split('/')[-1] for n in nodes() if n.get('focused') == 'true']

def go(pattern, name, limit=14):
    for _ in range(limit):
        f = focused()
        if any(re.fullmatch(pattern, x) for x in f): return True
        key(name)
    print('NOT REACHED', pattern, focused(), flush=True)
    return False

def shot(name):
    time.sleep(0.8)
    png = subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout
    image = Image.open(io.BytesIO(png)).convert('RGB'); image.thumbnail((1280, 720))
    out = io.BytesIO(); image.save(out, 'JPEG', quality=80)
    data = base64.b64encode(out.getvalue()).decode()
    for i in range(0, len(data), 3000): print(f'SHOT {variant} {name} {data[i:i+3000]}')
    print(f'SEEN {name} focus={focused()}', flush=True)

def ids():
    return {(n.get('resource-id') or '').split('/')[-1] for n in nodes()}

def capsule():
    for i in range(6):
        if 'menu_button' in ids(): return True
        print('CAPSULE', i, 'windows', sh('dumpsys window | grep -E "mCurrentFocus"').strip(), flush=True)
        key('BACK' if 'home_page_search' not in ids() else 'DPAD_UP', 2)
    return False

def menu(entry):
    capsule()
    if not any('menu_button' == x for x in focused()):
        if not any(x.endswith('_button') for x in focused()): key('DPAD_UP')
        go('menu_button', 'DPAD_RIGHT')
    key('DPAD_CENTER', 1.5)
    if entry: go('menu_' + entry, 'DPAD_DOWN'); key('DPAD_CENTER', 2.5)

component = sh('cmd', 'package', 'resolve-activity', '--brief', '-c', 'android.intent.category.LEANBACK_LAUNCHER', pkg).split()[-1]
print('COMPONENT', component, sh('wm', 'size'), sh('wm', 'density'), sh('dumpsys', 'uimode')[:400])
sh('input', 'keyevent', 'KEYCODE_DPAD_UP')
sh('am', 'start', '-n', component); time.sleep(12)
f = focused()
if 'dialog_button_-2' in f: shot('00-aviso'); key('DPAD_CENTER', 2)
shot('01-inicio')
go('home_tile_youtube', 'DPAD_DOWN', 4); shot('02-inicio-tarjeta')
key('DPAD_UP', 1)
for _ in range(3):
    if any(x in ('home_button', 'back_button') for x in focused()): break
    key('DPAD_UP', 1.2)
shot('03-capsula')
menu(None); shot('04-menu'); key('BACK', 1.2)
menu('settings'); shot('05-ajustes')
for i in range(4): key('DPAD_DOWN')
shot('06-ajustes-filas')
go('general_page_tab', 'DPAD_UP')
for i in (1, 2, 3):
    key('DPAD_RIGHT'); before = focused(); key('DPAD_CENTER', 1.5); shot(f'07-ajustes-pestana{i}')
key('BACK', 1.5)
for url in ('https://example.com/', 'https://www.wikipedia.org/', 'https://developer.android.com/tv'):
    sh('am', 'start', '-a', 'android.intent.action.VIEW', '-d', url, '-n', component); time.sleep(9)
shot('08-pagina')
def state(label):
    print('STATE', label, sorted(x for x in ids() if x), sh('dumpsys input_method | grep -iE "mInputShown|mIsInputViewShown|mImeWindowVis"').split(),
          sh('dumpsys window | grep -iE "imeInputTarget|imeLayeringTarget"').split(), flush=True)

state('page'); sh('logcat', '-c')
for i, hold in enumerate((0, 60, 120, 200, 300, 0, 300)):
    seen = 'menu_button' in ids()
    sh('input', 'keyevent', '--duration', str(hold), 'KEYCODE_BACK') if hold else sh('input', 'keyevent', 'KEYCODE_BACK')
    time.sleep(1.5); now = 'menu_button' in ids()
    print(f'BACK {i} hold={hold}ms capsule {seen} -> {now}', flush=True)
    if now and not seen: shot('09-pagina-capsula')
    if now: key('DPAD_DOWN'); key('DPAD_DOWN'); time.sleep(1)
print('LOGCAT', sh('logcat -d -v brief | grep -iE "BackPresses|AndroidRuntime|OnBackInvoked|WindowOnBack|BackNav|CoreBack" | tail -60'), flush=True)

def restart():
    sh('am', 'force-stop', pkg); time.sleep(1); sh('am', 'start', '-n', component); time.sleep(8); state('restart')

restart(); shot('10-pagina-capsula')
for i in range(3):
    if 'home_search' in focused(): break
    go('home_search', 'DPAD_LEFT', 6)
key('DPAD_CENTER', 2); sh('input', 'text', 'e'); time.sleep(2); shot('10-sugerencias')
for entry, name in (('history', '11-historial'), ('favorites', '13-favoritos'), ('downloads', '14-descargas')):
    restart(); menu(entry); shot(name)
    if entry == 'history': key('DPAD_DOWN'); key('DPAD_DOWN'); shot('12-historial-fila')
print(sh('dumpsys', 'gfxinfo', pkg)[:1500])
