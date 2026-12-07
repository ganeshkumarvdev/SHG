"""Controller failure-path checks. No network, Docker or production data access."""
import contextlib
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('controller', str(Path(__file__).with_name('control.py')))
controller = importlib.util.module_from_spec(spec)
spec.loader.exec_module(controller)


@contextlib.contextmanager
def unlocked():
    yield


class ControllerTests(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        root = Path(self.temporary.name)
        self.patches = [patch.object(controller, 'ROOT', root), patch.object(controller, 'SHARED', root / 'shared'),
                        patch.object(controller, 'COMPOSE', root / 'compose.yml'), patch.object(controller, 'lock', unlocked)]
        for item in self.patches:
            item.start()
        controller.initialize()
        self.release = {'commit': 'a' * 40, 'backend': controller.IMAGE_PREFIX + 'backend@sha256:' + 'b' * 64,
                        'web': controller.IMAGE_PREFIX + 'web@sha256:' + 'c' * 64}

    def tearDown(self):
        for item in reversed(self.patches):
            item.stop()
        self.temporary.cleanup()

    def test_accepts_only_explicit_repository_digests(self):
        self.assertEqual(controller.validate_release(self.release), self.release)
        for bad in ('ghcr.io/other/backend@sha256:' + 'b' * 64, controller.IMAGE_PREFIX + 'backend:latest',
                    self.release['backend'] + ';echo injected'):
            value = dict(self.release, backend=bad)
            with self.assertRaises(ValueError):
                controller.validate_release(value)

    def test_extra_payload_fields_and_shell_commit_are_rejected(self):
        for value in (dict(self.release, command='sh'), dict(self.release, commit='../other')):
            with self.assertRaises(ValueError):
                controller.validate_release(value)

    def test_initialization_never_rotates_existing_passwords(self):
        password = (controller.SHARED / 'secrets/runtime_password').read_bytes()
        controller.initialize()
        self.assertEqual((controller.SHARED / 'secrets/runtime_password').read_bytes(), password)
        self.assertEqual(controller.read_config()['mode'], 'staging')

    def test_migration_failure_retains_previous_release_and_maintenance(self):
        previous = dict(self.release, commit='d' * 40)
        controller.atomic_json(controller.SHARED / 'current.json', previous)
        calls = []
        def failing(release, *args, **kwargs):
            calls.append(args)
            if args[:4] == ('run', '--rm', '--no-deps', 'migrate'):
                raise RuntimeError('Simulated migration failure')
        with patch.object(controller, 'compose', side_effect=failing), patch.object(controller, 'backup'), patch.object(controller, 'smoke'):
            with self.assertRaises(RuntimeError):
                controller.deploy(self.release)
        self.assertEqual(controller.current(), previous)
        self.assertTrue((controller.SHARED / 'control/maintenance').exists())
        self.assertFalse(any('down' in args or 'pg_restore' in args for args in calls))

    def test_success_records_previous_only_after_health_passes(self):
        previous = dict(self.release, commit='d' * 40)
        controller.atomic_json(controller.SHARED / 'current.json', previous)
        with patch.object(controller, 'compose'), patch.object(controller, 'backup'), patch.object(controller, 'smoke') as check:
            controller.deploy(self.release)
        check.assert_called_once()
        self.assertEqual(controller.current(), self.release)
        self.assertFalse((controller.SHARED / 'control/maintenance').exists())
        self.assertEqual(json.loads((controller.SHARED / 'previous.json').read_text()), previous)

    def test_backup_failure_preserves_private_export_without_false_success(self):
        with patch.object(controller.time, 'sleep'), patch.object(controller, 'compose', side_effect=RuntimeError('Simulated dump failure')):
            with self.assertRaises(RuntimeError):
                controller.backup(self.release, require_offsite=True)
        self.assertFalse((controller.SHARED / 'last-backup.json').exists())
        self.assertFalse((controller.SHARED / 'control/maintenance').exists())
        self.assertEqual(len(list((controller.SHARED / 'backup-work').iterdir())), 1)

    def test_production_cannot_silently_start_without_scanner_or_backup_policy(self):
        config = dict(controller.read_config(), mode='production')
        with self.assertRaises(RuntimeError):
            controller.assert_production_ready(config)

    def test_same_release_is_health_check_only(self):
        controller.atomic_json(controller.SHARED / 'current.json', self.release)
        with patch.object(controller, 'compose') as docker, patch.object(controller, 'smoke') as health:
            controller.deploy(self.release)
        docker.assert_not_called()
        health.assert_called_once()


if __name__ == '__main__':
    unittest.main()
