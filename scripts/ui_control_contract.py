"""Read fresh UIAutomator hierarchies and drive the TV UI with D-pad and Back."""
import subprocess
import xml.etree.ElementTree as ET


def matches_control(node, package, name):
    return node.get('resource-id') in (name, f'{package}:id/{name}')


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

    def require_focus(self, root, label, *names):
        for name in names:
            node = find_control(root, self.package, name)
            if node is not None and node.get('focused') == 'true':
                return
        raise AssertionError(f'{self.scenario}/{label}: expected visible focus on {names}')

    def move_to(self, root, name, direction, max_moves):
        for moves in range(max_moves + 1):
            node = find_control(root, self.package, name)
            if node is not None and node.get('focused') == 'true':
                return
            if moves < max_moves:
                key(f'DPAD_{direction}')
                root = self.snapshot(f'{name}-{moves + 1}')
        raise AssertionError(f'{self.scenario}: D-pad did not reach {name}')
