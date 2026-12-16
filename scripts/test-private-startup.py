#!/usr/bin/env python3
"""Open Incognito with D-pad/OK and verify the private Home and process on API 28+."""
import re
import sys
import time
from pathlib import Path

from ui_control_contract import RemoteUi, adb, key

report, package, normal_pid = sys.argv[1:4]
ui = RemoteUi(Path(report), package, 'cold-private')
if adb('shell', 'pidof', package) != normal_pid:
    raise AssertionError('Normal process changed before opening Incognito')

root = ui.snapshot('start')
if not ui.has(root, 'menu_button'):
    # Back opens the capsule even when a Home tile (not the Search field) is focused.
    key('BACK')
    root = ui.snapshot('capsule')
ui.move_to(root, 'menu_button', 'RIGHT', 6)
key('DPAD_CENTER')
root = ui.snapshot('menu')
ui.require_focus(root, 'initial app menu', 'menu_history')
ui.move_to(root, 'menu_incognito', 'DOWN', 3)
key('DPAD_CENTER')

private_pid = ''
private_process = package + ':incognito'
for _ in range(20):
    private_pid = adb('shell', 'pidof', private_process, check=False)
    if (re.fullmatch(r'[0-9]+', private_pid) and private_pid != normal_pid
            and not adb('shell', 'pidof', package, check=False)):
        break
    time.sleep(1)
else:
    raise AssertionError('Incognito did not replace the normal activity with a separate process')

notice_dismissed = False
for attempt in range(6):
    if adb('shell', 'pidof', private_process) != private_pid:
        raise AssertionError('The private process restarted before rendering Home')
    root = ui.snapshot(f'private-window-{attempt}')
    if ui.has(root, 'home_page_search') and ui.has(root, 'home_tile_add'):
        break
    if not notice_dismissed and ui.has(root, 'dialog_button_-1'):
        # First-use privacy notice; close via Back rather than a tap or a localized label.
        key('BACK')
        notice_dismissed = True
else:
    raise AssertionError('Private process started but did not render Private Home')
print(f'Private Home started in isolated process {private_pid}')
