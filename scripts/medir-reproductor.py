"""Mide el vídeo que se ve en VireoBrowserTV preguntando al propio reproductor, por adb.

Uso en el ordenador:  python medir-reproductor.py [IP:PUERTO de la TV] [segundos]
Antes, en la app: Ajustes > General > depuración de páginas activada, y el vídeo en marcha.
Solo necesita Python 3 y adb. No guarda direcciones, títulos ni cuentas: solo los números de la tabla.
"""
import base64, json, os, re, socket, struct, subprocess, sys, time, urllib.request

PKG, PORT = "com.reiniertutoriales.vireobrowsertv", 9334
args = [a for a in sys.argv[1:] if a]
serial = next((a for a in args if not a.isdigit()), None)
seconds = int(next((a for a in args if a.isdigit()), 600))
OUT = "medicion-reproductor.txt"

# The largest video of each frame. Only numbers leave the page.
READ = """(() => { const v = [...document.querySelectorAll('video')].filter((x) => x.readyState || x.currentTime)
  .sort((a, b) => b.clientWidth * b.clientHeight - a.clientWidth * a.clientHeight)[0]; if (!v) return null;
  const q = v.getVideoPlaybackQuality(), b = v.buffered; let ahead = 0;
  for (let i = 0; i < b.length; i++) if (b.start(i) <= v.currentTime + 0.2 && b.end(i) > v.currentTime) ahead = b.end(i) - v.currentTime;
  return [v.clientWidth * v.clientHeight, v.currentTime, performance.now(), q.totalVideoFrames, q.droppedVideoFrames, ahead,
    v.videoWidth, v.videoHeight, v.paused ? 1 : 0, v.seeking ? 1 : 0, v.readyState, v.playbackRate]; })()"""
# What else the page moves on its own: running animations.
MOVING = "document.getAnimations ? document.getAnimations().filter((a) => a.playState === 'running').length : 0"


def adb(*command):
    base = ["adb"] + (["-s", serial] if serial else [])
    try:
        return subprocess.run(base + list(command), capture_output=True, text=True, errors="replace", timeout=20).stdout
    except subprocess.TimeoutExpired:
        return ""


class Page:
    """The browser's debugging protocol over a plain WebSocket."""

    def __init__(self, url):
        path = "/" + url.split("/", 3)[3]
        self.sock = socket.create_connection(("127.0.0.1", PORT), timeout=10)
        key = base64.b64encode(os.urandom(16)).decode()
        self.sock.sendall((f"GET {path} HTTP/1.1\r\nHost: 127.0.0.1:{PORT}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                           f"Sec-WebSocket-Key: {key}\r\nSec-WebSocket-Version: 13\r\n\r\n").encode())
        self.data = b""
        while b"\r\n\r\n" not in self.data:
            self.fill()
        head, self.data = self.data.split(b"\r\n\r\n", 1)
        if b" 101 " not in head.split(b"\r\n")[0]:
            raise OSError("la app rechaza la conexión")
        self.next, self.frames = 1, {}
        self.call("Runtime.enable")
        self.call("Performance.enable")
        self.call("Target.setAutoAttach", {"autoAttach": True, "waitForDebuggerOnStart": False, "flatten": True})

    def fill(self):
        part = self.sock.recv(65536)
        if not part:
            raise OSError("conexión cerrada")
        self.data += part

    def take(self, size):
        while len(self.data) < size:
            self.fill()
        part, self.data = self.data[:size], self.data[size:]
        return part

    def send(self, opcode, payload):
        mask, size = os.urandom(4), len(payload)
        head = bytes([0x80 | opcode]) + (bytes([0x80 | size]) if size < 126 else b"\xfe" + struct.pack(">H", size))
        self.sock.sendall(head + mask + bytes(c ^ mask[i % 4] for i, c in enumerate(payload)))

    def receive(self):
        text = b""
        while True:
            first, second = self.take(2)
            size = second & 127
            if size == 126:
                size = struct.unpack(">H", self.take(2))[0]
            elif size == 127:
                size = struct.unpack(">Q", self.take(8))[0]
            payload, opcode = self.take(size), first & 15
            if opcode == 9:
                self.send(10, payload)
            elif opcode == 8:
                raise OSError("conexión cerrada")
            elif opcode in (0, 1):
                text += payload
                if first & 128:
                    return json.loads(text)

    def call(self, method, params=None, session=None):
        number = self.next
        self.next += 1
        message = {"id": number, "method": method, "params": params or {}}
        if session:
            message["sessionId"] = session
        self.send(1, json.dumps(message).encode())
        while True:
            answer = self.receive()
            if answer.get("id") == number:
                return answer.get("result", {})
            self.event(answer)

    def event(self, message):
        kind, params, session = message.get("method"), message.get("params", {}), message.get("sessionId")
        if kind == "Runtime.executionContextCreated" and params["context"].get("auxData", {}).get("isDefault"):
            self.frames[(session, params["context"]["id"])] = True
        elif kind == "Runtime.executionContextDestroyed":
            self.frames.pop((session, params.get("executionContextId")), None)
        elif kind == "Runtime.executionContextsCleared":
            self.frames = {key: True for key in self.frames if key[0] != session}
        elif kind == "Target.attachedToTarget" and params["targetInfo"]["type"] == "iframe":
            self.call("Runtime.enable", session=params["sessionId"])

    def work(self):
        """Style recalculations and main thread seconds so far, and the animations running now."""
        values = {m["name"]: m["value"] for m in self.call("Performance.getMetrics").get("metrics", [])}
        moving = 0
        for session, context in list(self.frames):
            answer = self.call("Runtime.evaluate", {"expression": MOVING, "contextId": context, "returnByValue": True}, session)
            moving += answer.get("result", {}).get("value") or 0
        return values.get("RecalcStyleCount", 0), values.get("TaskDuration", 0), moving

    def video(self):
        best = None
        for session, context in list(self.frames):
            value = self.call("Runtime.evaluate", {"expression": READ, "contextId": context, "returnByValue": True}, session)
            value = value.get("result", {}).get("value")
            if value and (best is None or value[0] > best[1][0]):
                best = ((session, context), value)
        return best


def connect():
    pid = adb("shell", "pidof", PKG).split()
    if not pid:
        raise OSError("la app no está abierta")
    adb("forward", f"tcp:{PORT}", f"localabstract:webview_devtools_remote_{pid[0]}")
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    pages = [p for p in json.load(opener.open(f"http://127.0.0.1:{PORT}/json/list", timeout=10)) if p.get("type") == "page"]
    shown = [p for p in pages if '"visible":true' in p.get("description", "").replace(" ", "")] or pages
    if not shown:
        raise OSError("no hay ninguna página abierta")
    return Page(shown[0]["webSocketDebuggerUrl"])


def device():
    text = adb("shell", "cat /proc/net/dev; grep MemAvailable /proc/meminfo; dumpsys gfxinfo " + PKG + " | grep 'Total frames'")
    received = sum(int(m[1]) for m in re.finditer(r"^\s*(?!lo:|dummy|tun|p2p)\S+:\s*(\d+)", text, re.M))
    memory = re.search(r"MemAvailable:\s+(\d+)", text)
    return received, int(memory[1]) // 1024 if memory else 0, sum(int(n) for n in re.findall(r"Total frames rendered: (\d+)", text))


def main():
    log = open(OUT, "w", encoding="utf-8")

    def say(line):
        print(line, flush=True)
        log.write(line + "\n")
        log.flush()

    prop = lambda name: adb("shell", "getprop", name).strip()
    say("reproductor 1")
    say(f"tv {prop('ro.product.model')} / {prop('ro.board.platform')} / api {prop('ro.build.version.sdk')}")
    say("app " + "".join(re.findall(r"versionName=\S+", adb("shell", "dumpsys", "package", PKG))[:1]))
    say("webview " + "".join(re.findall(r"Current WebView package.*", adb("shell", "dumpsys", "webviewupdate"))[:1]))
    say("pantalla " + " ".join(re.findall(r"renderFrameRate [\d.]+", adb("shell", "dumpsys", "display"))[:1]))
    say("s;avance_s;fps;perdidos;guardado_s;calidad;estado;kbps;ram_libre_mb;fps_app;estilos_s;pagina_%;animaciones")
    page, last, begin, previous, before = None, None, time.time(), (time.time(), device()), None
    stalls, errors, watched, frames, lost = [], 0, 0.0, 0, 0
    while time.time() - begin < seconds:
        time.sleep(1)
        try:
            page = page or connect()
            found, work = page.video(), page.work()
            errors = 0
        except (OSError, ValueError, KeyError) as error:
            page, last, before, errors = None, None, None, errors + 1
            say(f"{time.time() - begin:.1f};sin conexión: {error}")
            if errors == 1:
                say("comprueba que la depuración de páginas está activada en la app")
            time.sleep(2)
            continue
        now, state = time.time(), device()
        kbps = max(0, state[0] - previous[1][0]) * 8 / 1000 / (now - previous[0])
        drawn = max(0, state[2] - previous[1][2]) / (now - previous[0])
        lapse = now - previous[0]
        extra = f"{state[1]};{drawn:.0f};" + (f"{max(0, work[0] - before[0]) / lapse:.0f};{max(0, work[1] - before[1]) * 100 / lapse:.0f};{work[2]}" if before else ";;")
        previous, before = (now, state), work
        second = now - begin
        if not found:
            last = None
            say(f"{second:.1f};;;;;;sin vídeo;{kbps:.0f};{extra}")
            continue
        where, (_, at, clock, total, dropped, ahead, width, height, paused, seeking, ready, rate) = found
        if last and last[0] == where and total >= last[3] and clock > last[2]:
            passed = (clock - last[2]) / 1000
            advance = at - last[1]
            new, missed = total - last[3], dropped - last[4]
            stopped = not paused and not seeking and 0 <= advance < passed * rate * 0.6
            name = "pausa" if paused else "salto" if seeking or advance < 0 or advance > passed * rate + 2 else "PARADO" if stopped else "ok"
            if name in ("ok", "PARADO"):
                watched, frames, lost = watched + passed, frames + new, lost + missed
            if name == "PARADO":
                stalls.append((second, passed - max(0, advance), last[5], ahead))
            say(f"{second:.1f};{advance:.2f};{new / passed:.1f};{missed};{ahead:.1f};{width}x{height};{name};{kbps:.0f};{extra}")
        last = (where, at, clock, total, dropped, ahead)
    empty = [s for s in stalls if min(s[2], s[3]) < 1]
    say("resumen")
    say(f"visto {watched:.0f} s; fotogramas {frames}; perdidos {lost}")
    say(f"parado {sum(s[1] for s in stalls):.1f} s en {len(stalls)} muestras; sin vídeo guardado en {len(empty)}, con vídeo guardado en {len(stalls) - len(empty)}")
    say("fin")
    adb("forward", "--remove", f"tcp:{PORT}")


if __name__ == "__main__":
    main()
