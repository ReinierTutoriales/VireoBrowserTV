#!/usr/bin/env python3
"""Enter or leave Incognito using D-pad/OK; require Home in the expected process."""
import argparse
import re
import time
from pathlib import Path

from ui_control_contract import RemoteUi, adb, key


def switch_mode(report, package, previous_pid, leaving):
    current_process, next_process = (package, package + ':incognito')
    if leaving:
        current_process, next_process = next_process, current_process
    ui = RemoteUi(report, package, 'cold-private-exit' if leaving else 'cold-private')
    if adb('shell', 'pidof', current_process) != previous_pid:
        raise AssertionError(f'{current_process} changed before switching mode')

    root = ui.open_home_capsule(ui.snapshot('start'))
    ui.move_to(root, 'menu_button', 'RIGHT', 6)
    key('DPAD_CENTER')
    root = ui.snapshot('menu')
    ui.require_focus(root, 'initial app menu', 'menu_history')
    # Back returns from the menu to its invoker; on Home it would leave the app.
    key('BACK')
    ui.require_focus(ui.snapshot('menu-back'), 'Back returns from app menu', 'menu_button')
    key('DPAD_CENTER')
    root = ui.snapshot('menu-reopened')
    ui.require_focus(root, 'reopened app menu', 'menu_history')
    ui.move_to(root, 'menu_incognito', 'DOWN', 3)
    key('DPAD_CENTER')

    for _ in range(20):
        pid = adb('shell', 'pidof', next_process, check=False)
        if re.fullmatch(r'[0-9]+', pid) and pid != previous_pid and not adb(
                'shell', 'pidof', current_process, check=False):
            break
        time.sleep(1)
    else:
        raise AssertionError(f'{next_process} did not replace {current_process}')

    notice_dismissed = False
    for attempt in range(6):
        if adb('shell', 'pidof', next_process) != pid:
            raise AssertionError(f'{next_process} restarted before rendering Home')
        root = ui.snapshot(f'window-{attempt}')
        if ui.has(root, 'home_page_search') and ui.has(root, 'home_tile_add'):
            print(f'Home rendered in {next_process} (pid {pid}); previous process exited')
            return
        if not leaving and not notice_dismissed and ui.has(root, 'dialog_button_-1'):
            # First-use privacy notice; close via Back, not touch or a localized label.
            key('BACK')
            notice_dismissed = True
    raise AssertionError(f'{next_process} started but did not render Home')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('report', type=Path)
    parser.add_argument('package')
    parser.add_argument('previous_pid')
    parser.add_argument('--leave', action='store_true')
    options = parser.parse_args()
    switch_mode(options.report, options.package, options.previous_pid, options.leave)
