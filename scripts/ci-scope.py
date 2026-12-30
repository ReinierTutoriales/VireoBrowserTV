#!/usr/bin/env python3
"""Decide whether this CI run needs the emulators. In any doubt, it does."""
import json
import os
import re
import subprocess

# Nothing here reaches the APK or the tests.
DOCUMENTS = re.compile(r'(docs|\.agents|\.claude|\.github/ISSUE_TEMPLATE)/.+|\.github/pull_request_template\.md|'
                       r'(AGENTS|CLAUDE|PRIVACY|README|RELEASE_NOTES)\.md')


def git(*args):
    return subprocess.run(['git', *args], check=True, capture_output=True, text=True).stdout


def api(path):
    repository = os.environ['GITHUB_REPOSITORY']
    return json.loads(subprocess.run(['gh', 'api', f'repos/{repository}/{path}'],
                                     check=True, capture_output=True, text=True).stdout)


def only_documents(files):
    return bool(files) and all(DOCUMENTS.fullmatch(file) for file in files)


def gate_passed(checks):
    """The last ci-gate is the one that counts: an earlier green one does not hide a later red one."""
    gates = [check for check in checks if check['name'] == 'ci-gate' and check['app']['slug'] == 'github-actions']
    return bool(gates) and max(gates, key=lambda gate: gate['id'])['conclusion'] == 'success'


def already_tested(commit, tree, api):
    """The pull request that brought this commit, if it had exactly these files and passed."""
    for pull in api(f'commits/{commit}/pulls'):
        head = pull['head']['sha']
        if pull['merged_at'] and api(f'git/commits/{head}')['tree']['sha'] == tree and \
                gate_passed(api(f'commits/{head}/check-runs?check_name=ci-gate&per_page=100')['check_runs']):
            return pull['number']
    return None


def decide(event):
    if event == 'pull_request':
        # Checked out as the merge of the pull request: its first parent is master.
        files = git('diff', '--name-only', '--no-renames', 'HEAD^1', 'HEAD').splitlines()
        if only_documents(files):
            return False, 'only documents change'
    elif event == 'push':
        number = already_tested(git('rev-parse', 'HEAD').strip(), git('rev-parse', 'HEAD^{tree}').strip(), api)
        if number:
            return False, f'pull request {number} passed with exactly these files'
    return True, 'the app, its tests or its build may have changed'


if __name__ == '__main__':
    try:
        needed, reason = decide(os.environ['GITHUB_EVENT_NAME'])
    except (subprocess.CalledProcessError, KeyError, TypeError, ValueError) as error:
        needed, reason = True, f'it could not be decided: {error}'
    print(f'Emulators needed: {needed}, {reason}')
    with open(os.environ['GITHUB_OUTPUT'], 'a', encoding='utf-8') as output:
        output.write(f'emulators={str(needed).lower()}\n')
