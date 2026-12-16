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

root = ui.open_home_capsule(root)
ui.move_to(root, 'menu_button', 'RIGHT', 6)
key('DPAD_CENTER')
root = ui.snapshot('app-menu')
ui.require_focus(root, 'App menu opens on its first item', 'menu_history')
ui.move_to(root, 'menu_settings', 'DOWN', 4)
key('DPAD_CENTER')
root = ui.snapshot('settings')
ui.require_focus(root, 'Settings opens on General', 'general_page_tab')
if ui.has(root, 'menu_settings'):
    raise AssertionError('The app menu remained visible behind Settings')
key('DPAD_DOWN')
ui.require_focus(ui.snapshot('settings-search'), 'Down reaches Search engine', 'spEngine')
key('DPAD_DOWN')
ui.require_focus(ui.snapshot('settings-home'), 'Down reaches Home page', 'spHomePage')
key('BACK')
root = ui.snapshot('settings-back')
if ui.has(root, 'general_page_tab'):
    raise AssertionError('Back did not close Settings')
ui.require_focus(root, 'Back from Settings restores the menu button', 'menu_button')

if adb('shell', 'pidof', package) != expected_pid:
    raise AssertionError('The normal process restarted during D-pad navigation')
print('Native Home D-pad focus: Search, Submit, shortcuts, capsule, app menu and Settings')
