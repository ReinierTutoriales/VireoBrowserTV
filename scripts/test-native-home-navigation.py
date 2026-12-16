#!/usr/bin/env python3
"""Required Home/capsule D-pad checks on the disposable CI emulator."""
import sys
from pathlib import Path

from ui_control_contract import RemoteUi, adb, key

report, package, expected_pid = sys.argv[1:4]
ui = RemoteUi(Path(report), package, 'cold-focus')
root = ui.snapshot('start')

# Home is the root: Back exits it with or without the capsule. The Home
# command closes an already open capsule and returns focus to the search field.
if ui.has(root, 'menu_button'):
    ui.move_to(root, 'home_button', 'RIGHT', 4)
    key('DPAD_CENTER')
    root = ui.snapshot('home-from-capsule')
ui.home_search(root)
key('DPAD_RIGHT')
ui.require_focus(ui.snapshot('submit'), 'Right reaches Submit', 'home_submit')
key('DPAD_DOWN')
root = ui.snapshot('tile')
if not any(node.get('package') == package and node.get('resource-id', '').startswith('home_tile_')
           and node.get('focused') == 'true' for node in root.iter('node')):
    raise AssertionError('Down from Submit did not reach a Home shortcut')

ui.open_home_capsule(root)
if adb('shell', 'pidof', package) != expected_pid:
    raise AssertionError('The normal process restarted during D-pad navigation')
print('Native Home D-pad focus: Search, Submit, shortcuts and capsule')
