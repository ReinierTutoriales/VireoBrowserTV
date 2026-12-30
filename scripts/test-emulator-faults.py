#!/usr/bin/env python3
"""A lost emulator is tried again; a failure of the app never is. Runs the real scripts with a false adb."""
import importlib.util
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

SCRIPTS = Path(__file__).resolve().parent
sys.path.insert(0, str(SCRIPTS))
spec = importlib.util.spec_from_file_location('journeys', SCRIPTS / 'test-remote-journeys.py')
journeys = importlib.util.module_from_spec(spec)
spec.loader.exec_module(journeys)
SLOW = subprocess.TimeoutExpired('adb', 25)


class JourneyTest(unittest.TestCase):
    def run_journey(self, *results, clear=(), crash=''):
        """What each attempt at the journey raises, what each `pm clear` raises, and the crash log."""
        attempts, clears = list(results), list(clear)
        self.tried = 0

        def adb(*args, check=True):
            if 'clear' in args and clears:
                raise clears.pop(0)
            return crash if 'crash' in args else ''

        def journey(ui):
            self.tried += 1
            result = attempts.pop(0)
            if result:
                raise result
        folder = Path(tempfile.mkdtemp())
        self.addCleanup(os.chdir, os.getcwd())
        os.chdir(folder)
        with mock.patch.multiple(journeys, adb=adb, key=mock.Mock(), launch=mock.Mock(), screenshot=mock.Mock(),
                                 JOURNEYS=[journey], ONLINE=[], ThreadingHTTPServer=mock.Mock()), \
                mock.patch.object(journeys.time, 'sleep'), mock.patch.object(sys, 'argv', ['x', 'report']):
            code = journeys.main()
        return code, Path('emulator-fault').exists()

    def test_a_slow_preparation_is_tried_again(self):
        self.assertEqual((0, False), self.run_journey(None, clear=[SLOW, SLOW]))
        self.assertEqual(1, self.tried)

    def test_a_journey_is_repeated_once_when_the_emulator_is_lost(self):
        self.assertEqual((0, False), self.run_journey(SLOW, None))
        self.assertEqual((1, True), self.run_journey(SLOW, SLOW))
        lost = subprocess.CalledProcessError(1, 'adb', stderr="adb: device 'emulator-5554' not found")
        self.assertEqual((0, False), self.run_journey(lost, None))

    def test_a_failure_of_the_app_is_never_repeated(self):
        for error in (AssertionError('focus'), subprocess.CalledProcessError(1, 'pidof', stderr='')):
            self.assertEqual((1, False), self.run_journey(error, None))
            self.assertEqual(1, self.tried)
        crash = f'E AndroidRuntime: Process: {journeys.PACKAGE}, PID: 1'
        self.assertEqual((1, False), self.run_journey(SLOW, None, crash=crash))
        self.assertEqual(1, self.tried)


class VerdictTest(unittest.TestCase):
    def verdict(self, command, answers=True):
        folder = Path(tempfile.mkdtemp())
        adb = folder / 'adb'
        adb.write_text(f'#!/bin/sh\nexit {0 if answers else 1}\n')
        adb.chmod(0o755)
        done = subprocess.run(['bash', SCRIPTS / 'run-on-emulator.sh', 'sh', '-c', command], cwd=folder,
                              env={**os.environ, 'PATH': f'{folder}:{os.environ["PATH"]}'})
        return done.returncode, (folder / 'app-verdict').exists()

    def test_only_a_failure_of_the_app_leaves_a_verdict(self):
        self.assertEqual((0, False), self.verdict('exit 0'))
        self.assertEqual((3, True), self.verdict('exit 3'))
        self.assertEqual((3, False), self.verdict('touch emulator-fault; exit 3'))
        self.assertEqual((3, False), self.verdict('exit 3', answers=False))


if __name__ == '__main__':
    unittest.main()
