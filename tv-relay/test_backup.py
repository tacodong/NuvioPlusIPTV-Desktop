import unittest
from unittest.mock import patch

import backup

PAGE = b'<hierarchy><node package="com.nuvio.livetv" text="10.0.2.15:8696/abcde234"/></hierarchy>dumped'
DATA = b'{"format":"nuvio-plus-iptv-backup","version":1,"data":{}}'


class RelayTest(unittest.TestCase):
    def test_only_one_stock_app_address(self):
        self.assertEqual(backup.endpoint(PAGE), (8696, "abcde234"))
        for bad in [PAGE.replace(b"com.nuvio.livetv", b"other"), PAGE.replace(b"8696", b"22"),
                    PAGE.replace(b"abcde234", b"incomplete"), PAGE.replace(b"<node", b'<node package="com.nuvio.livetv" text="10.0.2.15:8696/abcde234"/><node')]:
            with self.assertRaises(ValueError):
                backup.endpoint(bad)

    def test_forward_is_private_and_removed_on_success_and_failure(self):
        for status, length in [(200, len(DATA)), (302, 0), (200, len(DATA) + 1)]:
            with patch.object(backup, "adb", side_effect=[b"43210", b""]) as adb, \
                    patch.object(backup.http.client, "HTTPConnection") as http:
                response = http.return_value.getresponse.return_value
                response.status = status
                response.headers.get_content_type.return_value = "application/octet-stream"
                response.headers.__getitem__.return_value = str(length)
                response.read.return_value = DATA
                if status == 200 and length == len(DATA):
                    self.assertEqual(backup.read_backup(backup.endpoint(PAGE)), DATA)
                else:
                    with self.assertRaises(ValueError):
                        backup.read_backup(backup.endpoint(PAGE))
                http.assert_called_once_with("127.0.0.1", 43210, timeout=15)
                http.return_value.request.assert_called_once_with("GET", "/abcde234/backup")
                adb.assert_called_with("forward", "--remove", "tcp:43210")

    def test_pairing_binds_the_visible_account_and_the_backup_session(self):
        from pathlib import Path
        from tempfile import TemporaryDirectory
        import io
        import hashlib

        email = "pilot@example.invalid"
        owner = hashlib.sha256(email.encode()).hexdigest().encode()
        account = PAGE.replace(b"10.0.2.15:8696/abcde234", email.encode())
        with TemporaryDirectory() as directory, patch.object(backup, "PAIR", Path(directory) / "pair"), \
                patch.object(backup.sys, "stdin") as stdin, patch.object(backup.sys, "stdout") as stdout, \
                patch.object(backup.getpass, "getpass", return_value=email), patch("builtins.input"), \
                patch.object(backup, "screen") as screen, patch.object(backup, "read_backup", return_value=DATA) as read:
            stdin.isatty.return_value = True
            stdout.isatty.return_value = False
            stdout.buffer = io.BytesIO()
            with patch.object(backup.sys, "argv", ["backup.py", "--pair"]):
                screen.side_effect = [PAGE, account, PAGE]
                with self.assertRaises(ValueError):
                    backup.main()
                backup.main()
                self.assertEqual(backup.PAIR.stat().st_mode & 0o777, 0o600)
                self.assertNotIn("abcde234", backup.PAIR.read_text())
            with patch.object(backup.sys, "argv", ["backup.py"]):
                stdin.buffer = io.BytesIO(b"wrong\n" + (owner + b"\n") * 2)
                screen.side_effect = [PAGE.replace(b"abcde234", b"abcde235"), PAGE]
                with self.assertRaises(ValueError):
                    backup.main()
                with self.assertRaises(ValueError):
                    backup.main()
                read.assert_not_called()
                backup.main()
                self.assertEqual(stdout.buffer.getvalue(), owner + b"\n" + DATA)


def screen_with_focus(label, *extra):
    from xml.etree import ElementTree as ET
    root = ET.Element("hierarchy")
    for name in (label,) + extra:
        row = ET.SubElement(root, "node", package="com.nuvio.livetv",
                            focused="true" if name == label else "false", focusable="true")
        for text in name.split("|"):
            ET.SubElement(row, "node", package="com.nuvio.livetv", text=text)
    return ET.tostring(root)


class RecoveryTest(unittest.TestCase):
    def setUp(self):
        import hashlib
        import tempfile
        from pathlib import Path
        import json
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.path = Path(temp.name) / "pair"
        self.pair = dict(owner=hashlib.sha256(b"pilot@example.invalid").hexdigest(),
                         salt="fixture", session="expired")
        self.path.write_text(json.dumps(self.pair))
        self.closed = screen_with_focus("Back Up or Restore with Your Phone", "Profiles & Sync")
        self.sync = screen_with_focus("Sync to your other devices|Closed", "Backups|Open")
        self.account = screen_with_focus("Sync to your other devices|Open", "Account|pilot@example.invalid")

    def test_closed_screen_rechecks_account_then_rotates_only_the_session(self):
        import json
        with patch.object(backup, "PAIR", self.path), patch.object(backup, "adb"), patch.object(backup, "navigate",
                side_effect=[self.sync, self.account, self.sync, self.closed, PAGE]) as nav, \
                patch.object(backup, "read_backup", return_value=DATA) as read:
            self.assertEqual(backup.fetch(self.pair, self.closed), DATA)
            read.assert_called_once_with((8696, "abcde234"))
            self.assertEqual(nav.call_count, 5)
            saved = json.loads(self.path.read_text())
            self.assertEqual(saved["owner"], self.pair["owner"])
            self.assertEqual(saved["session"], backup.session((8696, "abcde234"), saved["salt"]))
            self.assertEqual(self.path.stat().st_mode & 0o777, 0o600)
            self.assertEqual(backup.fetch(saved, PAGE), DATA)
            self.assertEqual(nav.call_count, 5)

    def test_wrong_account_unexpected_focus_and_failed_download_do_not_repair(self):
        old = self.path.read_bytes()
        wrong = self.account.replace(b"pilot@", b"other@")
        for steps in [[self.sync, wrong], [screen_with_focus("Delete saved setup")],
                      [self.sync, self.account, screen_with_focus("Restore from This TV")],
                      [self.sync, self.account, self.sync, self.closed, PAGE]]:
            with patch.object(backup, "PAIR", self.path), patch.object(backup, "adb"), patch.object(backup, "navigate",
                    side_effect=steps), patch.object(backup, "read_backup", side_effect=OSError) as read:
                with self.assertRaises((ValueError, OSError)):
                    backup.fetch(self.pair, self.closed)
                self.assertEqual(self.path.read_bytes(), old)
                if len(steps) < 5:
                    read.assert_not_called()

    def test_unrelated_app_or_pin_never_gets_input(self):
        with patch.object(backup, "navigate") as nav, patch.object(backup, "read_backup") as read:
            for xml in [self.closed.replace(b"com.nuvio.livetv", b"other"), screen_with_focus("Enter PIN"),
                        screen_with_focus("Restore from This TV"), PAGE]:
                with self.assertRaises(ValueError):
                    backup.fetch(self.pair, xml)
            nav.assert_not_called()
            read.assert_not_called()

    def test_expanded_backups_header_is_a_valid_recovery_position(self):
        with patch.object(backup, "navigate", side_effect=[
                self.sync, self.account, self.sync, self.closed, PAGE]) as nav:
            start = screen_with_focus("Backups|Open", "Sync to your other devices|Closed")
            self.assertEqual(backup.recover(self.pair, start), (8696, "abcde234"))
            self.assertEqual([c.args for c in nav.call_args_list],
                             [("19",), ("23",), ("23",), ("20",) * 4, ("23",)])

    def test_missed_key_in_each_direction_resumes_without_selecting_restore(self):
        backups = screen_with_focus("Backups|Open", "Sync to your other devices|Closed")
        restore = screen_with_focus("Restore from This TV", "Back Up or Restore with Your Phone")
        with patch.object(backup, "navigate", side_effect=[
                backups, self.sync, self.account, self.sync, restore, self.closed, PAGE]) as nav:
            self.assertEqual(backup.recover(self.pair, self.closed), (8696, "abcde234"))
            self.assertEqual([c.args for c in nav.call_args_list],
                             [("19",) * 4, ("19",), ("23",), ("23",), ("20",) * 4, ("20",), ("23",)])

    def test_repeated_focus_failure_stops_without_selecting_a_different_row(self):
        stuck = screen_with_focus("Backups|Open", "Sync to your other devices|Closed")
        with patch.object(backup, "navigate", return_value=stuck) as nav:
            with self.assertRaises(ValueError):
                backup.recover(self.pair, stuck)
            self.assertIn(nav.call_count, (1, 2))
            self.assertTrue(all(c.args == ("19",) for c in nav.call_args_list))

    def test_cannot_use_an_unverified_header_or_a_different_account(self):
        with patch.object(backup, "navigate") as nav:
            for xml in (screen_with_focus("Backups"), screen_with_focus("Backups|Closed"),
                        screen_with_focus("Sync to your other devices|Open", "Account|other@example.invalid")):
                with self.assertRaises(ValueError):
                    backup.recover(self.pair, xml)
            nav.assert_not_called()

    def test_collapsed_heading_and_one_ignored_move(self):
        closed = screen_with_focus("Backups|Closed", "Sync to your other devices|Closed")
        opened = screen_with_focus("Backups|Open", "Sync to your other devices|Closed")
        with patch.object(backup, "navigate", side_effect=[
                opened, opened, self.sync, self.account, self.sync, self.closed, PAGE]) as nav:
            self.assertEqual(backup.recover(self.pair, closed), (8696, "abcde234"))
            self.assertEqual([c.args for c in nav.call_args_list[:3]], [("23",), ("19",), ("19",)])

    def test_never_selects_a_save_or_restore_row_even_after_an_interruption(self):
        for label, count in [("Save a Backup on This TV", 2), ("Restore from This TV", 3)]:
            start = screen_with_focus(label, "Backups|Open")
            with patch.object(backup, "navigate", side_effect=[
                    self.sync, self.account, self.sync, self.closed, PAGE]) as nav:
                self.assertEqual(backup.recover(self.pair, start), (8696, "abcde234"))
                self.assertEqual(nav.call_args_list[0].args, ("19",) * count)

    def test_account_check_still_required_on_resume_from_open_sync(self):
        with patch.object(backup, "navigate", side_effect=[self.sync, self.closed, PAGE]) as nav:
            self.assertEqual(backup.recover(self.pair, self.account), (8696, "abcde234"))
            self.assertEqual(nav.call_args_list[0].args, ("23",))
