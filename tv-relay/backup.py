#!/usr/bin/env python3
"""Read a stock Nuvio + IPTV phone backup from one dedicated Android instance."""
import fcntl
import getpass
import hashlib
import hmac
import http.client
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET

LIMIT = 8 * 1024 * 1024
PAIR = Path.home() / ".nuvio-tv-account"
ADDRESS = re.compile(r"(?<![.\d])(?:\d{1,3}\.){3}\d{1,3}:(\d{1,5})/([abcdefghjkmnpqrstuvwxyz23456789]{8})(?!\w)")


def adb(*args):
    # adb refuses ambiguous targets. The host must be dedicated to this one instance.
    return subprocess.run(["adb", *args], check=True, stdout=subprocess.PIPE,
                          stderr=subprocess.DEVNULL, timeout=15).stdout


def hierarchy(xml):
    return ET.fromstring(xml[:xml.rindex(b"</hierarchy>") + len(b"</hierarchy>")])


def endpoint(xml):
    matches = [match.groups() for node in hierarchy(xml).iter("node")
               if node.get("package") == "com.nuvio.livetv"
               for match in ADDRESS.finditer(node.get("text", ""))]
    if len(matches) != 1:
        raise ValueError("Open the phone backup screen")
    port, code = matches[0]
    if not 1024 <= int(port) <= 65535:
        raise ValueError("Invalid port")
    return int(port), code


def screen():
    # The stock accessibility dump can miss its idle window while the guide is loading.
    for attempt in range(2):
        try:
            xml = adb("shell", "-tt", "uiautomator", "dump", "/dev/tty")
            if b"</hierarchy>" in xml:
                return xml
        except subprocess.CalledProcessError:
            if attempt:
                raise
        time.sleep(0.3)
    raise ValueError("No complete TV screen")


PHONE = "Back Up or Restore with Your Phone"
SYNC = "Sync to your other devices"
PACKAGE = "com.nuvio.livetv"
BACKUPS = "Backups"
SAVE = "Save a Backup on This TV"
RESTORE = "Restore from This TV"
UP, DOWN, SELECT = "19", "20", "23"
# Only the two headers and the phone row may be selected. Save and Restore
# are landmarks to move past if the TV did not consume all directional keys.
ROWS = (SYNC, BACKUPS, SAVE, RESTORE, PHONE)


def focused(xml):
    root = hierarchy(xml)
    rows = [n for n in root.iter("node") if n.get("focused") == "true"]
    if len(rows) != 1 or rows[0].get("package") != PACKAGE:
        raise ValueError("No unique focus in the TV app")
    return {n.get("text") for n in rows[0].iter("node") if n.get("package") == PACKAGE}


def navigate(*keys):
    # Send separate key events so a scrolling Compose list can settle between moves.
    for key in keys:
        adb("shell", "input", "keyevent", key)
        time.sleep(0.20)
    time.sleep(0.35)
    return screen()


def position(xml):
    row = focused(xml)
    matches = row.intersection(ROWS)
    if len(matches) != 1:
        raise ValueError("Unknown or ambiguous TV settings row")
    label = matches.pop()
    if label in (SYNC, BACKUPS) and len(row.intersection({"Open", "Closed"})) != 1:
        raise ValueError("Cannot verify section state")
    if label in (SAVE, RESTORE):
        # A standalone restore action or confirmation is never a navigation anchor.
        labels = {n.get("text") for n in hierarchy(xml).iter("node") if n.get("package") == PACKAGE}
        if not labels.intersection({PHONE, BACKUPS}):
            raise ValueError("Outside the backup list")
    return label, row


def move_to(xml, target):
    # Recalculate distance from actual focus after each batch. Never send SELECT
    # here, even if we land on a different control or a key is dropped.
    stalled = False
    for attempt in range(5):
        label, row = position(xml)
        if label == target:
            return xml
        if label == BACKUPS and "Open" not in row:
            raise ValueError("Backups section is collapsed")
        if label == SYNC and "Closed" not in row:
            raise ValueError("Sync section is expanded")
        if attempt == 4:
            break
        distance = ROWS.index(target) - ROWS.index(label)
        direction = DOWN if distance > 0 else UP
        xml = navigate(*([direction] * abs(distance)))
        same_row = position(xml)[0] == label
        if same_row and stalled:
            raise ValueError("TV focus did not advance")
        stalled = same_row
    raise ValueError("TV navigation did not converge")


def recover(pair, xml):
    label, row = position(xml)
    if label == BACKUPS and "Closed" in row:
        if not any(n.get("package") == PACKAGE and n.get("text") == SYNC
                   for n in hierarchy(xml).iter("node")):
            raise ValueError("Cannot verify Profiles & Sync")
        xml = navigate(SELECT)
        label, row = position(xml)
        if label != BACKUPS or "Open" not in row:
            raise ValueError("Cannot confirm the expanded backup section")
    xml = move_to(xml, SYNC)
    if "Closed" in focused(xml):
        xml = navigate(SELECT)
    if position(xml)[0] != SYNC or "Open" not in focused(xml):
        raise ValueError("Setup Sync is not open")
    accounts = [n for n in hierarchy(xml).iter("node")
                if n.get("package") == PACKAGE and n.get("focusable") == "true"
                and any(child.get("text") == "Account" for child in n.iter("node"))]
    if len(accounts) != 1 or not any(
            n.get("package") == PACKAGE and "@" in n.get("text", "") and
            hmac.compare_digest(hashlib.sha256(n.get("text").strip().lower().encode()).hexdigest(),
                                pair["owner"]) for n in accounts[0].iter("node")):
        raise ValueError("Cannot verify the paired Setup Sync account")
    # Only collapse the same verified header. Check again before moving past
    # the save/restore actions. No account approval survives a failed pull.
    xml = navigate(SELECT)
    label, row = position(xml)
    if label != SYNC or "Closed" not in row:
        raise ValueError("Cannot confirm the collapsed sync section")
    xml = move_to(xml, PHONE)
    return endpoint(navigate(SELECT))


def fetch(pair, xml):
    try:
        address = endpoint(xml)
    except ValueError:
        address = recover(pair, xml)
    else:
        if not hmac.compare_digest(session(address, pair["salt"]), pair["session"]):
            raise ValueError("Unknown backup dialog. Verify the account before pairing.")
        return read_backup(address)

    data = read_backup(address)
    # Publish only after a valid download. A failed recovery keeps the old binding.
    salt = secrets.token_hex(32)
    updated = dict(owner=pair["owner"], salt=salt, session=session(address, salt))
    with tempfile.NamedTemporaryFile(mode="w", dir=PAIR.parent, delete=False) as tmp:
        try:
            json.dump(updated, tmp)
            tmp.flush()
            os.fsync(tmp.fileno())
            os.replace(tmp.name, PAIR)
        finally:
            Path(tmp.name).unlink(missing_ok=True)
    return data


def session(address, salt):
    port, code = address
    return hmac.new(salt.encode(), f"{port}/{code}".encode(), hashlib.sha256).hexdigest()


def read_backup(address):
    port, code = address
    local = int(adb("forward", "tcp:0", f"tcp:{port}").strip())
    try:
        connection = http.client.HTTPConnection("127.0.0.1", local, timeout=15)
        try:
            connection.request("GET", f"/{code}/backup")
            response = connection.getresponse()
            if response.status != 200 or response.headers.get_content_type() != "application/octet-stream":
                raise ValueError("Backup unavailable")
            data = response.read(LIMIT + 1)
            if len(data) > LIMIT or len(data) != int(response.headers["Content-Length"]):
                raise ValueError("Invalid length")
            result = json.loads(data)
            if result["format"] != "nuvio-plus-iptv-backup" or result["version"] != 1:
                raise ValueError("Unsupported backup")
            return data
        finally:
            connection.close()
    finally:
        adb("forward", "--remove", f"tcp:{local}")


def main():
    if sys.argv[1:] == ["--pair"] and sys.stdin.isatty():
        email = getpass.getpass("Nuvio email signed in on this dedicated relay: ").strip().lower()
        if not email or "@" not in email:
            raise ValueError("Invalid account")
        if not any(node.get("package") == "com.nuvio.livetv"
                   and node.get("text", "").strip().lower() == email
                   for node in hierarchy(screen()).iter("node")):
            raise ValueError("Open the account's Setup Sync screen")
        input("Open Back Up or Restore with Your Phone on that device, then press Enter: ")
        address = endpoint(screen())
        salt = secrets.token_hex(32)
        os.umask(0o077)
        with PAIR.open("x") as output:
            json.dump({"owner": hashlib.sha256(email.encode()).hexdigest(),
                       "salt": salt, "session": session(address, salt)}, output)
        return
    if sys.argv[1:] or sys.stdout.isatty():
        raise ValueError("Only pipe to Desktop")
    requested = sys.stdin.buffer.readline(66).strip()
    os.umask(0o077)
    with PAIR.with_suffix(".lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        pair = json.loads(PAIR.read_text())
        owner = pair["owner"]
        if not hmac.compare_digest(requested, owner.encode()):
            raise ValueError("Account mismatch")
        data = fetch(pair, screen())
    sys.stdout.buffer.write(owner.encode() + b"\n" + data)


if __name__ == "__main__":
    try:
        main()
    except Exception:
        sys.exit("TV backup unavailable. Check pairing and the phone backup screen.")
