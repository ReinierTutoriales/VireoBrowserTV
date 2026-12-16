#!/usr/bin/env python3
"""Required Home/capsule D-pad checks on the disposable CI emulator."""
import sys
from pathlib import Path

from ui_control_contract import RemoteUi, adb, key

report, package, expected_pid = sys.argv[1:4]
ui = RemoteUi(Path(report), package, 'cold-focus')
root = ui.snapshot('start')

# Startup intentionally opens the capsule; close it before testing Up from Search.
if ui.has(root, 'menu_button'):
    key('BACK')
else:
    # If the notice was dismissed by touch, the first directional key restores focus.
    search = next((node for node in root.iter('node') if node.get('resource-id') == 'home_page_search'), None)
    if search is None or search.get('focused') != 'true':
        key('DPAD_DOWN')
ui.require_focus(ui.snapshot('home'), 'initial Home', 'home_page_search')

key('DPAD_UP')
ui.require_focus(ui.snapshot('capsule'), 'Up opens capsule', 'back_button', 'home_button')
key('BACK')
ui.require_focus(ui.snapshot('search'), 'Back restores Search', 'home_page_search')
key('DPAD_RIGHT')
ui.require_focus(ui.snapshot('submit'), 'Right reaches Submit', 'home_submit')
key('DPAD_DOWN')
root = ui.snapshot('tile')
if not any(node.get('package') == package and node.get('resource-id', '').startswith('home_tile_')
           and node.get('focused') == 'true' for node in root.iter('node')):
    raise AssertionError('Down from Submit did not reach a Home shortcut')

if adb('shell', 'pidof', package) != expected_pid:
    raise AssertionError('The normal process restarted during D-pad navigation')
print('Native Home D-pad focus: Search, capsule, Back, Submit and shortcuts')
