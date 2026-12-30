#!/usr/bin/env python3
import importlib.util
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location('ci_scope', Path(__file__).with_name('ci-scope.py'))
scope = importlib.util.module_from_spec(spec)
spec.loader.exec_module(scope)


def gate(number, conclusion, slug='github-actions'):
    return {'id': number, 'name': 'ci-gate', 'conclusion': conclusion, 'app': {'slug': slug}}


class ScopeTest(unittest.TestCase):
    def answers(self, tree='same', checks=(gate(1, 'success'),), merged='2026-12-30'):
        def api(path):
            if path.endswith('/pulls'):
                return [{'number': 7, 'merged_at': merged, 'head': {'sha': 'head'}}]
            return {'tree': {'sha': tree}} if path.startswith('git/') else {'check_runs': list(checks)}
        return scope.already_tested('commit', 'same', api)

    def test_only_documents_skip_the_emulators(self):
        self.assertTrue(scope.only_documents(['docs/ROADMAP.md', 'AGENTS.md', '.agents/skills/tv-ui/SKILL.md']))
        for file in ('app/build.gradle.kts', '.github/workflows/ci.yml', 'scripts/test-remote-journeys.py',
                     'gradle.properties', 'NOTICE.md', 'LICENSE.md', 'app/README.md', 'native/docs/a.rs'):
            self.assertFalse(scope.only_documents(['docs/ROADMAP.md', file]), file)
        self.assertFalse(scope.only_documents([]))

    def test_a_merge_is_not_repeated_only_if_the_same_files_passed(self):
        self.assertEqual(7, self.answers())
        self.assertIsNone(self.answers(tree='other'))
        self.assertIsNone(self.answers(merged=None))
        self.assertIsNone(self.answers(checks=()))
        self.assertIsNone(self.answers(checks=[gate(1, 'success'), gate(2, 'failure')]))
        self.assertIsNone(self.answers(checks=[gate(1, 'success'), gate(2, None)]))
        self.assertIsNone(self.answers(checks=[gate(1, 'success', 'another-app')]))
        self.assertEqual(7, self.answers(checks=[gate(2, 'success'), gate(1, 'failure')]))


if __name__ == '__main__':
    unittest.main()
