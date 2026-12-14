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
