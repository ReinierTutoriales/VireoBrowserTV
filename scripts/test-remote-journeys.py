#!/usr/bin/env python3
"""Use the installed app as a person with a remote does and check what really happened.

Only for disposable, rootable emulators: every journey clears the app's data. The pages come from a
local server that records what each one loads and reports, so a result never depends on the interface
alone. Usage: test-remote-journeys.py REPORT_DIR [journey ...]
"""
import base64
import io
import json
import re
import subprocess
import sys
import threading
import time
import traceback
import urllib.error
import urllib.request
import uuid
import wave
import xml.etree.ElementTree as ET
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlencode, urlsplit

from ui_control_contract import RemoteUi, adb, key

PACKAGE = 'com.reiniertutoriales.vireobrowsertv'
MAIN = f'{PACKAGE}/.activity.main.MainActivity'
PORT = 8765
SITE = f'http://localhost:{PORT}'
events = []  # (page, what)
cookies = []  # (page, Cookie header)
answer_downloads = threading.Event()
page_asks = [0]  # Requests of the file that are still the page's own.

PAGE = '''<!doctype html><meta name=viewport content="width=device-width"><title>Pagina %(name)s</title>
<body style="margin:0;background:#246;color:#fff;font:40px sans-serif">Pagina %(name)s%(body)s<script>
function say(what){fetch('/event?page=%(name)s&what='+what+'&t='+Date.now(),{cache:'no-store'})}
addEventListener('pageshow',function(){say('show')});</script>%(script)s'''
VIDEO = '''<div id=box style="position:fixed;top:0;right:0;bottom:0;left:0"><video id=v muted style="width:100%;height:100%"></video></div>'''
VIDEO_SCRIPT = '''<script>
var c=document.createElement('canvas'),g=c.getContext('2d'),n=0;c.width=320;c.height=180;
setInterval(function(){g.fillStyle='hsl('+(n+=5)+',80%,50%)';g.fillRect(0,0,320,180)},100);
v.srcObject=c.captureStream(10);v.play();
// WebView before 71 only knows the prefixed names.
function full(){return document.fullscreenElement||document.webkitFullscreenElement}
box.onclick=function(){if(!full())(v.requestFullscreen||v.webkitRequestFullscreen).call(v)};
document.addEventListener(v.requestFullscreen?'fullscreenchange':'webkitfullscreenchange',function(){say(full()?'full':'window')});</script>'''
TICKS = "<script>setInterval(function(){say('tick')},500)</script>"
# The window it opens is blank, so the browser keeps it hidden while it finds out whether it is an ad.
HIDDEN_DIALOG = '''<script>document.body.onclick=function(){
var w=window.open('');if(!w)return say('refused');say('opened');
setTimeout(function(){w.alert('Aviso oculto');say('answered')},700)}</script>'''
# Each press asks once; the page tells how the browser answered.
LOCATION = '''<script>document.body.onclick=function(){say('asked');navigator.geolocation.getCurrentPosition(
function(){say('allowed')},function(e){say(e.code==1?'denied':'allowed')},{timeout:8000})}</script>'''
MICROPHONE = '''<script>document.body.onclick=function(){say('asked');navigator.mediaDevices.getUserMedia({audio:true}).then(
function(){say('allowed')},function(e){say(e.name=='NotAllowedError'?'denied':'allowed')})}</script>'''
TALL = '<div style="height:90vh"></div>'
FILE_LINK = '<a id=f href="/file.bin" download style="position:fixed;top:0;right:0;bottom:0;left:0;background:#363">Descargar</a>'


class Site(BaseHTTPRequestHandler):
    def do_GET(self):
        address = urlsplit(self.path)
        if address.path == '/event':
            query = parse_qs(address.query)
            events.append((query['page'][0], query['what'][0]))
            self.send_response(204)
            self.end_headers()
        elif address.path == '/file.bin':
            # No length, and nothing at all for a while: the state in which a size is not known.
            # The page's own request is answered at once: its headers are what makes it a download.
            events.append(('file', 'asked'))
            page_asks[0] -= 1
            if page_asks[0] < 0:
                answer_downloads.wait(90)  # As long as the journey needs, like a site that builds the file on request.
            self.send_response(200)
            self.send_header('Content-Type', 'application/octet-stream')
            self.send_header('Content-Disposition', 'attachment; filename="prueba.bin"')
            self.end_headers()
            try:
                for _ in range(12):
                    self.wfile.write(b'x' * 50_000)
                    time.sleep(1)
            except OSError:
                return  # The page hands the request over to the download service.
            events.append(('file', 'sent'))
        elif address.path == '/tone.wav':
            data = tone()
            start = int((re.match(r'bytes=(\d+)-', self.headers.get('Range', '')) or [0, 0])[1])
            self.send_response(206 if start else 200)
            if start:
                self.send_header('Content-Range', f'bytes {start}-{len(data) - 1}/{len(data)}')
            self.send_header('Accept-Ranges', 'bytes')
            self.send_header('Content-Type', 'audio/wav')
            self.send_header('Content-Length', str(len(data) - start))
            self.end_headers()
            try:
                self.wfile.write(data[start:])
            except OSError:
                pass
        elif re.fullmatch(r'/[a-z]', address.path):
            name = address.path[1:].upper()
            cookies.append((name, self.headers.get('Cookie', '')))
            body, script = {'V': (VIDEO, VIDEO_SCRIPT), 'D': (FILE_LINK, ''), 'E': (FILE_LINK.replace(' download ', ' '), ''), 'T': ('', TICKS), 'W': (TALL, HIDDEN_DIALOG),
                            'G': (TALL, LOCATION), 'M': (TALL, MICROPHONE)}.get(name, ('', ''))
            html = (PAGE % {'name': name, 'body': body, 'script': script}).encode()
            self.send_response(200)
            self.send_header('Content-Type', 'text/html')
            self.send_header('Set-Cookie', f'visited_{name}=1; Max-Age=86400')
            self.send_header('Content-Length', str(len(html)))
            self.end_headers()
            self.wfile.write(html)
        else:
            self.send_error(404)

    def log_message(self, *args):
        pass


def tone():
    """Forty quiet seconds of sound."""
    out = io.BytesIO()
    with wave.open(out, 'wb') as sound:
        sound.setnchannels(1), sound.setsampwidth(2), sound.setframerate(8000)
        sound.writeframes(b''.join((200 if n // 10 % 2 else -200).to_bytes(2, 'little', signed=True) for n in range(320_000)))
    return out.getvalue()


def wait(condition, seconds, message):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        value = condition()
        if value:
            return value
        time.sleep(0.3)
    raise AssertionError(message() if callable(message) else message)


def expect(condition, message):
    if not condition:
        raise AssertionError(message)


def count(page, what='show', since=0):
    return sum(event == (page, what) for event in events[since:])


def shown(page, since, seconds=20):
    wait(lambda: count(page, since=since), seconds, f'Page {page} did not load; events: {events[since:]}')


def text_of(node):
    return ' '.join(filter(None, (part.get('text') for part in node.iter('node'))))


def middle(node):
    x1, y1, x2, y2 = map(int, re.findall(r'\d+', node.get('bounds')))
    return (x1 + x2) / 2, (y1 + y2) / 2


class Remote(RemoteUi):
    """Looks at the screen and presses keys; it never touches the app in any other way."""

    def look(self):
        for _ in range(5):
            root = self.snapshot('screen')
            if not any(node.get('text', '').startswith('The page engine (Android System WebView)') for node in root.iter('node')):
                return root
            key('DPAD_CENTER')  # First-run notice of old emulator images; its only safe button has the focus.
            time.sleep(1.5)
        raise AssertionError('The notice about the page engine does not close')

    def find(self, root, name):
        """A control by its tag, or by a tag prefix ending in '*', or by a function."""
        for node in root.iter('node'):
            tag = node.get('resource-id', '').rsplit(':id/', 1)[-1]
            if name(node, tag) if callable(name) else tag.startswith(name[:-1]) if name.endswith('*') else tag == name:
                return node
        return None

    def wait_for(self, name, seconds=20):
        end = time.monotonic() + seconds
        while time.monotonic() < end:
            root = self.look()
            if self.find(root, name) is not None:
                return root
            time.sleep(0.5)
        raise AssertionError(f'{name} did not appear')

    def go(self, name, moves=20):
        for _ in range(moves):
            root = self.look()
            target = self.find(root, name)
            expect(target is not None, f'{name} is not on the screen')
            if target.get('focused') == 'true':
                return root
            # A Compose host is reported as focused together with the control inside it: the last is the control.
            focused = [n for n in root.iter('node') if n.get('focused') == 'true' and n.get('package') == PACKAGE][-1:]
            if focused and focused[0].get('resource-id', '').startswith('dialog_field_'):
                close_keyboard()  # It opens again with each field.
            if not focused:
                key('DPAD_DOWN')
                continue
            (x, y), (tx, ty) = middle(focused[0]), middle(target)
            if abs(ty - y) > 25:
                key('DPAD_DOWN' if ty > y else 'DPAD_UP')
            else:
                key('DPAD_RIGHT' if tx > x else 'DPAD_LEFT')
        raise AssertionError(f'The D-pad did not reach {name}')

    def press(self, name):
        self.go(name)
        key('DPAD_CENTER')
        time.sleep(1)

    def capsule(self):
        root = self.look()
        if self.find(root, 'menu_button') is not None:
            return root
        if self.find(root, 'home_page_search') is not None:
            return self.open_home_capsule(root)
        key('BACK')
        return self.wait_for('menu_button', 8)

    def address(self):
        return text_of(self.find(self.capsule(), 'home_search'))

    def titles(self):
        return [text_of(node) for node in self.capsule().iter('node')
                if re.match(r'tab_\d+_', node.get('resource-id', '').rsplit(':id/', 1)[-1])]

    def preview(self, title):
        """Focus the tab called [title] without opening it."""
        self.capsule()
        self.go(lambda node, tag: re.match(r'tab_\d+_', tag) and title in text_of(node))
        time.sleep(1.5)

    def menu(self, entry):
        self.capsule()
        self.press('menu_button')
        self.press(f'menu_{entry}')

    def write_address(self, address):
        self.capsule()
        self.press('home_search')
        adb('shell', 'input', 'keyevent', 'KEYCODE_MOVE_END', *['KEYCODE_DEL'] * 60)
        adb('shell', 'input', 'text', address)
        time.sleep(1)
        key('ENTER')

    def click_page(self, page, what, since):
        """OK on the middle of the page; the first press may only show a pointer that had faded."""
        for _ in range(3):
            key('DPAD_LEFT')
            key('DPAD_CENTER')
            for _ in range(12):
                if count(page, what, since):
                    return
                time.sleep(0.4)
        raise AssertionError(f'OK on the page had no effect; events: {events[since:]}')


def open_link(page):
    """Another app opens an address, which the browser shows in a new tab."""
    since = len(events)
    adb('shell', 'am', 'start', '-W', '-a', 'android.intent.action.VIEW', '-d', f'{SITE}/{page.lower()}', '-n', MAIN)
    shown(page, since, 40)
    time.sleep(1.5)


def launch():
    adb('shell', 'am', 'start', '-W', '-a', 'android.intent.action.MAIN', '-c', 'android.intent.category.LAUNCHER', '-n', MAIN)


def open_setting(ui, section, switch):
    """Settings, on [switch], which is in [section]."""
    ui.menu('settings')
    ui.wait_for('general_page_tab')
    ui.go(f'section_{section}')
    key('DPAD_RIGHT')
    for _ in range(14):
        node = ui.find(ui.look(), switch)
        if node is not None and node.get('focused') == 'true':
            return node
        key('DPAD_DOWN')
    raise AssertionError(f'The D-pad did not reach {switch}')


def http(address, body=None, headers=None):
    """(status, headers, text) of a request from the local network."""
    data = body.encode() if isinstance(body, str) else body
    try:
        with urllib.request.urlopen(urllib.request.Request(address, data, headers or {}), timeout=20) as answer:
            return answer.status, answer.headers, answer.read().decode()
    except urllib.error.HTTPError as error:
        return error.code, error.headers, error.read().decode()
    except OSError as error:
        return 0, {}, str(error)


def enable(ui, section, switch, description):
    """Turns [switch] on and returns to the page; the address of the server it starts."""
    open_setting(ui, section, switch)
    if lan_service(description) is None:
        key('DPAD_CENTER')
    time.sleep(1)
    key('BACK')
    time.sleep(1)
    # Down past the tabs closes the capsule; Back there would leave the app, as the page has no history.
    for _ in range(3):
        if ui.find(ui.look(), 'menu_button') is None:
            break
        key('DPAD_DOWN')
        time.sleep(1)
    server = wait(lambda: lan_service(description), 15, f'{switch} did not start')
    expect(ui.find(ui.look(), 'menu_button') is None, 'The capsule did not close')
    return server


def lan_service(description):
    """Address of the app's server that serves [description], or None."""
    uid = re.search(r'(?:userId|appId)=(\d+)', adb('shell', 'dumpsys', 'package', PACKAGE))[1]
    rows = [line.split() for line in adb('shell', 'cat', '/proc/net/tcp', '/proc/net/tcp6').splitlines()]
    ports = {int(row[1].rsplit(':', 1)[1], 16) for row in rows if len(row) > 7 and row[3] == '0A' and row[7] == uid}
    for port in ports:
        local = adb('forward', 'tcp:0', f'tcp:{port}')
        if http(f'http://127.0.0.1:{local}{description}')[0] == 200:
            return f'http://127.0.0.1:{local}'
    return None


def end_renderer():
    adb('shell', 'pkill', '-9', '-f', 'sandboxed_process', check=False)


def android_api():
    return int(adb('shell', 'getprop', 'ro.build.version.sdk'))


def hold_ok():
    if android_api() >= 30:
        adb('shell', 'input', 'keyevent', '--longpress', 'KEYCODE_DPAD_CENTER')
        return
    # The older command releases the key at once; the emulator's own keyboard can hold it.
    adb('emu', 'event', 'send', 'EV_KEY:28:1')
    time.sleep(1)
    adb('emu', 'event', 'send', 'EV_KEY:28:0')


def download_page():
    """WebView 69, the one in the Android 9 image, ignores links with the download attribute."""
    return 'D' if android_api() >= 30 else 'E'


def close_keyboard():
    """The keyboard of a TV takes the D-pad while it is open."""
    time.sleep(1.5)
    if 'mInputShown=true' in adb('shell', 'dumpsys', 'input_method'):
        key('BACK')
        time.sleep(1)


# Journeys

def reload_on_previewed_tab(ui):
    open_link('A'), open_link('B')
    ui.preview('Pagina A')
    expect('/a' in ui.address(), f'The preview shows {ui.address()}')
    since = len(events)
    ui.press('refresh_button')
    time.sleep(4)
    expect(count('A', since=since) and not count('B', since=since), f'Reload with A selected: {events[since:]}')
    expect('/a' in ui.address(), f'The shown page is {ui.address()}')


def home_on_previewed_tab(ui):
    open_link('A'), open_link('B')
    ui.preview('Pagina A')
    ui.press('home_button')
    ui.wait_for('home_page_search')
    expect('Pagina B' in ' '.join(ui.titles()), f'Home with A selected replaced B: {ui.titles()}')


def address_on_previewed_tab(ui):
    open_link('A'), open_link('B')
    ui.preview('Pagina A')
    since = len(events)
    ui.write_address(f'{SITE}/c')
    shown('C', since)
    time.sleep(1)
    titles = ui.titles()
    expect('Pagina B' in ' '.join(titles) and 'Pagina A' not in ' '.join(titles), f'Address typed with A selected: {titles}')


def remote_key_on_previewed_tab(ui):
    open_link('A'), open_link('B')
    ui.preview('Pagina A')
    since = len(events)
    key('REFRESH')
    time.sleep(4)
    expect(count('A', since=since) and not count('B', since=since), f'The Refresh key with A selected: {events[since:]}')


def background_tabs_are_silent(ui):
    open_link('T')
    wait(lambda: count('T', 'tick'), 10, 'The page does not run')
    open_link('B')
    time.sleep(1)
    since = len(events)
    time.sleep(5)
    expect(not count('T', 'tick', since), f"A tab in the background still ran: {count('T', 'tick', since)} times in 5 s")


def hidden_window_shows_no_dialog(ui):
    open_link('W')
    since = len(events)
    ui.click_page('W', 'opened', since)
    time.sleep(1)
    root = ui.look()
    expect(not any('Aviso oculto' in node.get('text', '') for node in root.iter('node')),
           'A window that is not shown put its dialog over the page')
    wait(lambda: count('W', 'answered', since), 5, 'The dialog was never answered')


def menu_closes_previewed_tab(ui):
    open_link('A'), open_link('B')
    ui.preview('Pagina A')
    ui.menu('close_tab')
    titles = ' '.join(ui.titles())
    expect('Pagina B' in titles and 'Pagina A' not in titles, f'Close with A selected left: {titles}')


def back_returns_only_from_the_capsule(ui):
    open_link('A')
    since = len(events)
    ui.write_address(f'{SITE}/c')
    shown('C', since)
    time.sleep(1)
    since = len(events)
    key('BACK')
    root = ui.wait_for('menu_button', 8)
    ui.require_focus(root, 'Back opens the capsule', 'back_button')
    expect(not count('A', since=since), 'The Back key left the page')
    key('DPAD_CENTER')
    shown('A', since)
    expect('/a' in ui.address(), f'After Back: {ui.address()}')
    since = len(events)
    ui.press('forward_button')
    shown('C', since)


def the_remote_works_after_a_pointer(ui):
    """A mouse or an air remote puts Android in touch mode, where controls cannot take the focus."""
    open_link('A')
    ui.look()  # Past the notice about an old page engine, which would take the click.
    adb('shell', 'input', 'tap', '960', '700')
    time.sleep(1)
    key('BACK')
    ui.wait_for('menu_button', 8)
    key('DPAD_DOWN')
    time.sleep(1)
    root = ui.look()
    expect(ui.find(root, 'menu_button') is not None, 'The first press closed the capsule')
    ui.require_focus(root, 'The first press gives the capsule the focus', 'back_button', 'home_button')
    ui.press('menu_button')
    ui.wait_for('menu_settings')


def fullscreen_video(ui):
    open_link('V')
    for _ in range(2):
        since = len(events)
        ui.click_page('V', 'full', since)
        time.sleep(1.5)
        key('BACK')
        wait(lambda: count('V', 'window', since), 8, 'Back did not leave fullscreen')
        root = ui.wait_for('menu_button', 8)
        ui.require_focus(root, 'Leaving fullscreen shows the capsule', 'back_button', 'home_button')
        expect(not count('V', since=since), 'Leaving fullscreen loaded the page again')
        key('BACK')
        time.sleep(1.5)
        expect(ui.find(ui.look(), 'menu_button') is None, 'Back did not close the capsule')


def probe_hold(ui):
    """Temporary: what holding OK does on a download in Android 9."""
    answer_downloads.clear()
    page_asks[0] = 1
    open_link(download_page())
    ui.click_page('file', 'asked', len(events))
    if android_api() < 30:
        allow_in_android(ui)
    time.sleep(3)
    ui.menu('downloads')
    ui.wait_for('download_row_*')
    ui.go('download_row_*')
    def center(): adb('shell', 'input', 'keyevent', '--longpress', 'KEYCODE_DPAD_CENTER')
    def enter():
        print('EMU', adb('emu', 'event', 'send', 'EV_KEY:28:1'))
        time.sleep(1)
        adb('emu', 'event', 'send', 'EV_KEY:28:0')
    def root():
        device = adb('shell', 'getevent', '-pl')
        node = [part.split()[0] for part in device.split('add device ')[1:] if 'KEY_ENTER' in part]
        print('NODES', node)
        path = node[0] if node[0].startswith('/dev') else node[0]
        path = re.search(r'/dev/input/event\d+', device[device.index('KEY_ENTER') - 4000 if device.index('KEY_ENTER') > 4000 else 0:device.index('KEY_ENTER')][::1]) and re.findall(r'/dev/input/event\d+', device[:device.index('KEY_ENTER')])[-1]
        print('PATH', path)
        adb('shell', f'sendevent {path} 1 28 1; sendevent {path} 0 0 0; sleep 1; sendevent {path} 1 28 0; sendevent {path} 0 0 0')
    for press in (center, enter, root):
        adb('logcat', '-c')
        press()
        for step in range(3):
            screenshot(f'{press.__name__}{step}')
        print('PROBE', press.__name__, [n.get('resource-id') for n in ui.look().iter('node') if 'dialog' in n.get('resource-id', '')])
        print('FOCUS', re.findall(r'mCurrentFocus=.*', adb('shell', 'dumpsys', 'window')))
        for line in adb('logcat', '-d', '-v', 'time').splitlines():
            if re.search(r'KeyEvent|vireo|WindowManager|ActivityManager', line):
                print('LOG', line[:220])
        if 'dialog_item' in str([n.get('resource-id') for n in ui.look().iter('node')]):
            key('BACK')
            time.sleep(1)


def download_of_unknown_size(ui):
    answer_downloads.clear()
    page_asks[0] = 1
    open_link(download_page())
    since = len(events)
    ui.click_page('file', 'asked', since)
    if android_api() < 30:
        allow_in_android(ui)  # Saving to the shared folder needs its permission there.
    wait(lambda: count('file', 'asked', since) > 1, 15, 'The press on the link started no download')
    ui.menu('downloads')
    ui.wait_for('download_row_*')
    ui.go('download_row_*')
    hold_ok()
    root = ui.wait_for('dialog_item_0', 8)
    expect(count('file', 'asked', since) == 2, 'The app gave up on a slow server and asked again')
    options = [text_of(n) for n in root.iter('node') if 'dialog_item_' in n.get('resource-id', '')]
    expect(not count('file', 'sent', since) and len(options) == 1, f'A download that has not started offers {options}')
    key('BACK')
    # It ends while another app is in front.
    adb('shell', 'am', 'start', '-W', '-a', 'android.settings.SETTINGS')
    answer_downloads.set()
    wait(lambda: count('file', 'sent', since), 60, 'The download did not end')
    time.sleep(4)
    key('BACK')
    for _ in range(4):
        root = ui.look()
        if ui.find(root, 'download_row_*') is not None:
            break
        key('BACK')
        time.sleep(1)
    row = ui.find(root, 'download_row_*')
    expect(row is not None, 'The downloads screen did not come back')
    ui.go('download_row_*')
    hold_ok()
    root = ui.wait_for('dialog_item_0', 8)
    expect(ui.find(root, 'dialog_item_1') is not None, f'The ended download still offers to cancel: {text_of(row)}')


def history(ui):
    open_link('A')
    time.sleep(6)  # A visit is stored after 5 s; another one before that replaces it, as in a redirect.
    open_link('B')
    ui.menu('history')
    ui.wait_for('history_row_*')
    since = len(events)
    ui.press(lambda node, tag: tag.startswith('history_row_') and '/a' in text_of(node))
    shown('A', since)
    expect('/a' in ui.address(), f'History opened {ui.address()}')


def favorites(ui):
    open_link('A')
    ui.menu('favorites')
    ui.wait_for('favorites_add')
    ui.press('favorites_add')
    if android_api() < 30:
        # uiautomator waits for a still screen there, and the text cursor blinks.
        close_keyboard()
        for step in ('DPAD_DOWN', 'DPAD_DOWN', 'DPAD_RIGHT', 'DPAD_CENTER'):
            key(step)
            time.sleep(1)
    else:
        ui.wait_for('dialog_button_-1')
        ui.press('dialog_button_-1')
    ui.wait_for('favorite_row_*')
    key('BACK')
    time.sleep(1)
    open_link('B')
    ui.menu('favorites')
    ui.wait_for('favorite_row_*')
    since = len(events)
    ui.press('favorite_row_*')
    shown('A', since)


def settings_survive_a_restart(ui):
    def reach_switch():
        ui.wait_for('general_page_tab')
        for _ in range(8):
            root = ui.look()
            if ui.find(root, lambda node, tag: tag.startswith('section_') and node.get('focused') == 'true') is not None:
                break
            key('DPAD_DOWN')
        key('DPAD_RIGHT')
        return ui.go('llAdblock')

    open_link('A')
    ui.menu('settings')

    def state(root):
        node = ui.find(root, 'llAdblock')
        return node is not None and next((n.get('checked') for n in node.iter('node') if n.get('checkable') == 'true'), None)
    before = state(reach_switch())
    key('DPAD_CENTER')
    time.sleep(1)
    after = state(ui.look())
    expect(before != after, f'The switch did not change: {before}')
    key('BACK')
    time.sleep(1)
    if ui.find(ui.look(), 'dialog_button_-2') is not None:
        key('BACK')
        time.sleep(1)
    adb('shell', 'am', 'force-stop', PACKAGE)
    launch()
    time.sleep(6)
    ui.menu('settings')
    root = reach_switch()
    expect(state(root) == after, 'The switch was not saved')


def private_mode(ui):
    open_link('A')
    normal = adb('shell', 'pidof', PACKAGE)
    ui.menu('incognito')
    wait(lambda: adb('shell', 'pidof', f'{PACKAGE}:incognito', check=False), 25, 'Private mode did not start')
    time.sleep(6)
    if ui.find(ui.look(), 'dialog_button_-1') is not None:
        key('BACK')
        time.sleep(1)
    ui.wait_for('home_page_search')
    since = len(events)
    ui.write_address(f'{SITE}/p')
    shown('P', since)
    expect('visited_A' not in cookies[-1][1], f'Private mode sent the normal cookies: {cookies[-1]}')
    time.sleep(1)
    ui.menu('incognito')
    wait(lambda: adb('shell', 'pidof', PACKAGE, check=False) not in ('', normal), 30, 'The normal window did not come back')
    time.sleep(6)
    titles = ' '.join(ui.titles())
    expect('Pagina A' in titles and 'Pagina P' not in titles, f'Tabs after private mode: {titles}')
    ui.menu('history')
    root = ui.wait_for('history_row_*')
    expect('/p' not in text_of(root), 'The private visit is in the history')
    key('BACK')
    time.sleep(1)
    since = len(events)
    ui.write_address(f'{SITE}/p')
    shown('P', since)
    expect('visited_P' not in cookies[-1][1], 'The private cookie outlived private mode')


def leaving_and_process_death(ui):
    open_link('A'), open_link('B')
    since = len(events)
    ui.write_address(f'{SITE}/c')
    shown('C', since)
    time.sleep(3)
    since = len(events)
    key('HOME')
    time.sleep(3)
    launch()
    time.sleep(3)
    expect('/c' in ui.address(), f'After leaving and returning: {ui.address()}')
    expect(not count('C', since=since), 'Returning loaded the page again')
    before = ui.titles()
    key('HOME')
    time.sleep(4)
    adb('shell', 'am', 'kill', PACKAGE)
    wait(lambda: not adb('shell', 'pidof', PACKAGE, check=False), 15, 'Android did not end the process')
    launch()
    shown('C', since, 40)
    time.sleep(2)
    expect('/c' in ui.address() and ui.titles() == before, f'After process death: {ui.address()} {ui.titles()} was {before}')
    since = len(events)
    ui.press('back_button')
    shown('B', since)


def renderer_death(ui):
    open_link('B'), open_link('A')
    since = len(events)
    end_renderer()
    shown('A', since)
    time.sleep(2)
    since = len(events)
    end_renderer()
    time.sleep(8)
    expect(not count('A', since=since), 'The page was loaded again by itself after a second death')
    ui.wait_for('dialog_button_-1')
    ui.press('dialog_button_-1')
    shown('A', since)
    time.sleep(2)
    end_renderer()
    ui.wait_for('dialog_button_-2')
    since = len(events)
    ui.press('dialog_button_-2')
    ui.wait_for('home_page_search')
    titles = ' '.join(ui.titles())
    expect('Pagina A' in titles and 'Pagina B' in titles, f'Tabs after going Home: {titles}')
    expect(not count('A', since=since), 'Going Home loaded the page again')
    time.sleep(1)
    ui.preview('Pagina A')
    expect('/a' in ui.address(), f'The tab lost its address: {ui.address()}')


def cancelling_a_waiting_download(ui):
    answer_downloads.clear()
    page_asks[0] = 1
    open_link(download_page())
    since = len(events)
    ui.click_page('file', 'asked', since)
    if android_api() < 30:
        allow_in_android(ui)  # Saving to the shared folder needs its permission there.
    wait(lambda: count('file', 'asked', since) > 1, 15, 'The press on the link started no download')
    ui.menu('downloads')
    ui.wait_for('download_row_*')
    ui.go('download_row_*')
    hold_ok()
    ui.wait_for('dialog_item_0', 8)
    key('DPAD_CENTER')
    try:
        wait(lambda: PACKAGE not in adb('shell', 'dumpsys', 'activity', 'services', f'{PACKAGE}/.service.downloads.DownloadService')
             or 'isForeground=true' not in adb('shell', 'dumpsys', 'activity', 'services', PACKAGE), 8,
             'The cancelled download still waits for its server')
    finally:
        answer_downloads.set()


def soap(server, service, action, arguments=''):
    status, _, text = http(f'{server}/dlna/control/{service.lower()}',
                           f'<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:{action} '
                           f'xmlns:u="urn:schemas-upnp-org:service:{service}:1"><InstanceID>0</InstanceID>{arguments}'
                           f'</u:{action}></s:Body></s:Envelope>',
                           {'Content-Type': 'text/xml', 'SOAPACTION': f'"urn:schemas-upnp-org:service:{service}:1#{action}"'})
    expect(status == 200, f'{action} was answered {status}: {text}')
    return text


def field(text, name):
    return (re.search(f'<{name}>(.*?)</{name}>', text) or ['', ''])[1]


def dlna_orders(ui):
    open_link('A')
    server = enable(ui, 'Display', 'llDlnaRenderer', '/dlna/device.xml')
    port = server.rsplit(':', 1)[1]
    expect(http(f'{server}/dlna/device.xml', headers={'Host': f'evil.test:{port}'})[0] == 403, 'A web page could reach the player by name')
    time.sleep(1)
    since = len(events)
    state = lambda: field(soap(server, 'AVTransport', 'GetTransportInfo'), 'CurrentTransportState')

    def position():
        hours, minutes, seconds = field(soap(server, 'AVTransport', 'GetPositionInfo'), 'RelTime').split(':')
        return int(hours) * 3600 + int(minutes) * 60 + int(float(seconds))

    def load():
        soap(server, 'AVTransport', 'SetAVTransportURI', f'<CurrentURI>{SITE}/tone.wav</CurrentURI><CurrentURIMetaData></CurrentURIMetaData>')
        soap(server, 'AVTransport', 'Play', '<Speed>1</Speed>')
        wait(lambda: state() == 'PLAYING' and position() > 1, 25, f'It does not play: {state()} at {position()} s')
    load()
    soap(server, 'AVTransport', 'Pause')
    wait(lambda: state() == 'PAUSED_PLAYBACK', 8, 'Pause had no effect')
    paused = position()
    time.sleep(3)
    expect(position() - paused <= 1, 'It went on while paused')
    soap(server, 'AVTransport', 'Seek', '<Unit>REL_TIME</Unit><Target>00:00:20</Target>')
    soap(server, 'AVTransport', 'Play', '<Speed>1</Speed>')
    wait(lambda: state() == 'PLAYING' and position() >= 20, 10, f'Seek had no effect: {position()} s')
    soap(server, 'RenderingControl', 'SetVolume', '<Channel>Master</Channel><DesiredVolume>30</DesiredVolume>')
    wait(lambda: field(soap(server, 'RenderingControl', 'GetVolume'), 'CurrentVolume') == '30', 5, 'The volume did not change')
    soap(server, 'AVTransport', 'Stop')
    wait(lambda: state() == 'STOPPED', 8, 'Stop had no effect')
    load()
    key('BACK')
    wait(lambda: state() == 'STOPPED', 8, 'Back did not close the player')
    time.sleep(1)
    expect(ui.find(ui.look(), 'menu_button') is None, 'Closing the player opened the capsule')
    expect('/a' in ui.address() and not count('A', since=since), f'The page behind the player changed: {ui.address()}')
    key('HOME')
    wait(lambda: http(f'{server}/dlna/device.xml')[0] == 0, 10, 'The player still answers with the app in the background')


def phones_find_youtube_cast(ui):
    open_link('A')
    server = enable(ui, 'Display', 'llYouTubeCastReceiver', '/ssdp/device-desc.xml')
    expect('<state>running</state>' in http(f'{server}/apps/YouTube')[2], 'The phone finds no YouTube app')
    refused = http(f'{server}/apps/YouTube', 'pairingCode=x&theme=cl', {'Origin': 'https://evil.test', 'Content-Type': 'text/plain'})
    expect(refused[0] == 403, f'A web page could cast to the TV: {refused[0]}')
    key('HOME')
    wait(lambda: http(f'{server}/apps/YouTube')[0] == 0, 10, 'Cast still answers with the app in the background')
    launch()
    wait(lambda: lan_service('/ssdp/device-desc.xml'), 15, 'Cast did not come back with the app')


class Phone:
    """The sender's side of YouTube's lounge, through YouTube's own servers."""
    API = 'https://www.youtube.com/api/lounge'

    def __init__(self, dial):
        code = str(uuid.uuid4())

        def launched():
            return http(f'{dial}/apps/YouTube', urlencode({'pairingCode': code, 'theme': 'cl'}))[1].get('LOCATION')
        wait(launched, 60, 'The TV did not register the pairing code')
        screen = json.loads(self.post('pairing/get_screen', {'pairing_code': code}))['screen']
        self.common = {'device': 'REMOTE_CONTROL', 'id': str(uuid.uuid4()), 'name': 'Prueba', 'app': 'youtube-desktop',
                       'loungeIdToken': screen['loungeToken'], 'VER': 8, 'v': 2, 't': 1, 'mdx-version': 3}
        answer = self.post('bc/bind?' + urlencode({**self.common, 'RID': 1, 'CVER': 1}), {'count': 0})
        self.session = {'SID': re.search(r'\["c","([^"]+)"', answer)[1], 'gsessionid': re.search(r'\["S","([^"]+)"', answer)[1]}
        self.sent = 0

    def post(self, path, form):
        status, _, text = http(f'{self.API}/{path}', urlencode(form), {'Content-Type': 'application/x-www-form-urlencoded'})
        expect(status == 200, f'YouTube answered {status} to {path.split("?")[0]}')
        return text

    def order(self, name, **arguments):
        query = {**self.common, **self.session, 'RID': self.sent + 2, 'AID': 5}
        self.post('bc/bind?' + urlencode(query), {'count': 1, 'ofs': self.sent, 'req0__sc': name,
                                                  **{f'req0_{k}': v for k, v in arguments.items()}})
        self.sent += 1

    def play(self, video):
        self.order('setPlaylist', videoId=video, videoIds=video, currentTime=0, currentIndex=0)


def cast_orders_reach_only_their_tab(ui):
    """Needs YouTube's servers, which refuse GitHub's addresses (HTTP 403 to bc/bind): run it elsewhere."""
    open_link('A')
    server = enable(ui, 'Display', 'llYouTubeCastReceiver', '/ssdp/device-desc.xml')
    try:
        phone = Phone(server)
    except AssertionError:
        print(adb('logcat', '-d', '-s', 'LoungeSession', 'CastDialServer', check=False)[-3000:])
        raise
    first, second = 'aqz-KE-bpKQ', 'eRsGyueVLvQ'
    phone.play(first)
    wait(lambda: first in ui.address(), 40, 'The video did not open')
    expect('Pagina A' in ' '.join(ui.titles()), f'The video replaced the page: {ui.titles()}')
    tabs = len(ui.titles())
    since = len(events)
    open_link('B')
    for order in ('pause', 'play', 'pause'):
        phone.order(order)
        time.sleep(3)
    expect('/b' in ui.address(), f'An order from the phone left the page: {ui.address()}')
    phone.play(second)
    wait(lambda: second in ui.address(), 40, 'The second video did not open')
    titles = ui.titles()
    expect('Pagina A' in ' '.join(titles) and 'Pagina B' in ' '.join(titles) and len(titles) == tabs + 1,
           f'Tabs after casting again: {titles}')
    expect(count('B', since=since) == 1, 'Casting loaded another page again')


def revoke_permissions():
    for permission in ('ACCESS_COARSE_LOCATION', 'ACCESS_FINE_LOCATION', 'RECORD_AUDIO', 'CAMERA'):
        adb('shell', 'pm', 'revoke', PACKAGE, f'android.permission.{permission}', check=False)


def allow_in_android(ui):
    """Android's own dialog is not the app's: a tap is enough there."""
    def button():
        return ui.find(ui.look(), lambda node, tag: tag in ('permission_allow_foreground_only_button', 'permission_allow_button'))
    wait(lambda: button() is not None, 15, 'Android did not ask')
    x, y = middle(button())
    adb('shell', 'input', 'tap', str(int(x)), str(int(y)))


def permissions_are_answered(ui):
    revoke_permissions()
    adb('shell', 'cmd', 'location', 'set-location-enabled', 'true', check=False)
    for page in 'GM':
        open_link(page)
        since = len(events)
        ui.click_page(page, 'asked', since)
        ui.wait_for('dialog_button_-2')
        ui.press('dialog_button_-2')
        wait(lambda: count(page, 'denied', since), 10, f'{page}: refusing gave the page no answer: {events[since:]}')
        # Refusing may last as long as the page: reloading it is the way to be asked again.
        since = len(events)
        ui.capsule()
        ui.press('refresh_button')
        shown(page, since)
        time.sleep(1)
        since = len(events)
        ui.click_page(page, 'asked', since)
        ui.wait_for('dialog_button_-1')
        ui.press('dialog_button_-1')
        allow_in_android(ui)
        wait(lambda: count(page, 'allowed', since) or count(page, 'denied', since), 20,
             lambda: f'{page}: allowing gave the page no answer; asked {count(page, "asked", since)} times, '
                     f'question on the screen again: {ui.find(ui.look(), "dialog_button_-1") is not None}')
        expect(not count(page, 'denied', since), f'{page}: allowed by the user and by Android, but refused')


def a_question_leaves_with_its_page(ui):
    revoke_permissions()
    open_link('M')
    since = len(events)
    ui.click_page('M', 'asked', since)
    ui.wait_for('dialog_button_-1')
    open_link('B')
    root = ui.look()
    expect(ui.find(root, 'dialog_button_-1') is None, 'The question of another tab stays over the page shown')
    expect('/b' in ui.address(), f'The page shown is {ui.address()}')
    expect(not count('M', 'allowed', since), 'The other tab got the microphone')


ONLINE = [cast_orders_reach_only_their_tab, probe_hold]
JOURNEYS = [reload_on_previewed_tab, home_on_previewed_tab, address_on_previewed_tab, menu_closes_previewed_tab,
            remote_key_on_previewed_tab, background_tabs_are_silent, hidden_window_shows_no_dialog,
            back_returns_only_from_the_capsule, the_remote_works_after_a_pointer, fullscreen_video, download_of_unknown_size, history, favorites,
            settings_survive_a_restart, private_mode, leaving_and_process_death, renderer_death,
            cancelling_a_waiting_download, dlna_orders, phones_find_youtube_cast, permissions_are_answered,
            a_question_leaves_with_its_page]


def screenshot(name):
    """A small picture in the log, for runs whose artifacts cannot be opened."""
    try:
        from PIL import Image
        png = subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=30).stdout
        out = io.BytesIO()
        Image.open(io.BytesIO(png)).convert('RGB').resize((640, 360)).save(out, 'JPEG', quality=40)
        print(f'@@P {name} {base64.b64encode(out.getvalue()).decode()}')
    except Exception as error:
        print(f'No picture: {error}')


def crashes():
    log = adb('logcat', '-d', '-b', 'crash', check=False)
    main = adb('logcat', '-d', '-s', 'ActivityManager:E', check=False)
    return [line for line in log.splitlines() if f'Process: {PACKAGE}' in line] + \
           [line for line in main.splitlines() if f'ANR in {PACKAGE}' in line]


def main():
    report = Path(sys.argv[1])
    report.mkdir(parents=True, exist_ok=True)
    chosen = [j for j in JOURNEYS if len(sys.argv) < 3 or j.__name__ in sys.argv[2:]] + \
        [j for j in ONLINE if j.__name__ in sys.argv[2:]]
    server = ThreadingHTTPServer(('127.0.0.1', PORT), Site)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    failed = []
    # A freshly started emulator still brings its launcher to the front once: let that pass first.
    launch()
    time.sleep(12)
    key('HOME')
    time.sleep(5)
    for journey in chosen:
        name = journey.__name__
        started = time.monotonic()
        try:
            adb('reverse', f'tcp:{PORT}', f'tcp:{PORT}')
            adb('shell', 'pm', 'clear', PACKAGE)
            adb('shell', 'pm', 'grant', PACKAGE, 'android.permission.POST_NOTIFICATIONS', check=False)
            adb('logcat', '-b', 'all', '-c', check=False)
            time.sleep(1)
            journey(Remote(report, PACKAGE, name))
            expect(not crashes(), f'The app crashed: {crashes()}')
            result = 'OK'
        except Exception as error:
            result = f'FAILED {type(error).__name__}: {error}'
            failed.append(name)
            screenshot(name)
            if not isinstance(error, AssertionError):
                traceback.print_exc()
            for line in crashes():
                print(line)
            for tree in report.glob(f'{name}-screen.xml'):
                nodes = ET.fromstring(tree.read_text()).iter('node')
                print('On the screen:', [(n.get('resource-id', '').rsplit(':id/', 1)[-1], n.get('focused') == 'true')
                                         for n in nodes if n.get('resource-id') and n.get('package') == PACKAGE])
        print(f'JOURNEY {name} ({time.monotonic() - started:.0f} s): {result}', flush=True)
        key('HOME')
    print(f'{len(chosen) - len(failed)} of {len(chosen)} journeys passed')
    return 1 if failed else 0


if __name__ == '__main__':
    sys.exit(main())
