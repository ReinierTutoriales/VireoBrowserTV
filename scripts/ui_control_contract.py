"""Read fresh UIAutomator hierarchies and drive the TV UI with D-pad and Back."""
import subprocess
import xml.etree.ElementTree as ET


def matches_control(node, package, name):
    return node.get('package') == package and node.get('resource-id') in (name, f'{package}:id/{name}')


def find_control(root, package, name):
    return next((node for node in root.iter('node') if matches_control(node, package, name)), None)


def adb(*args, check=True):
    return subprocess.run(['adb', *args], check=check, capture_output=True, text=True, timeout=25).stdout.strip()


def key(name):
    adb('shell', 'input', 'keyevent', f'KEYCODE_{name}')


class RemoteUi:
    def __init__(self, report, package, scenario):
        self.report = report
        self.package = package
        self.scenario = scenario

    def snapshot(self, label):
        path = '/sdcard/vireo-remote-window.xml'
        for attempt in range(3):
            adb('shell', 'rm', '-f', path)
            try:
                adb('shell', 'uiautomator', 'dump', path, check=False)
                xml = adb('shell', 'cat', path, check=False)
                root = ET.fromstring(xml)
            except (ET.ParseError, subprocess.TimeoutExpired):
                continue
            (self.report / f'{self.scenario}-{label}.xml').write_text(xml)
            return root
        raise AssertionError(f'{self.scenario}: no fresh hierarchy after {label}')

    def has(self, root, name):
        return find_control(root, self.package, name) is not None

    def focused(self, root, name):
        node = find_control(root, self.package, name)
        return node is not None and node.get('focused') == 'true'

    def home_search(self, root):
        """Re-enter D-pad focus on Home without Back (Back exits Home by design)."""
        if not self.focused(root, 'home_page_search') and not self.focused(root, 'home_submit'):
            key('DPAD_UP' if any(
                node.get('package') == self.package and node.get('focused') == 'true' and
                node.get('resource-id', '').startswith('home_tile_')
                for node in root.iter('node')
            ) else 'DPAD_DOWN')
            root = self.snapshot('home-direction')
        if self.focused(root, 'home_submit'):
            key('DPAD_LEFT')
            root = self.snapshot('search-from-submit')
        self.require_focus(root, 'Home Search', 'home_page_search')
        return root

    def open_home_capsule(self, root):
        if self.has(root, 'menu_button'):
            return root
        self.home_search(root)
        key('DPAD_UP')
        root = self.snapshot('capsule')
        self.require_focus(root, 'Up opens capsule', 'back_button', 'home_button')
        return root

    def require_focus(self, root, label, *names):
        for name in names:
            if self.focused(root, name):
                return
        raise AssertionError(f'{self.scenario}/{label}: expected visible focus on {names}')

    def move_to(self, root, name, direction, max_moves):
        for moves in range(max_moves + 1):
            if self.focused(root, name):
                return
            if moves < max_moves:
                key(f'DPAD_{direction}')
                root = self.snapshot(f'{name}-{moves + 1}')
        raise AssertionError(f'{self.scenario}: D-pad did not reach {name}')
