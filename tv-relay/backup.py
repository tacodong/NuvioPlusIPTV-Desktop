#!/usr/bin/env python3
"""Read a stock Nuvio + IPTV phone backup from one dedicated Android instance."""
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
    return adb("shell", "-tt", "uiautomator", "dump", "/dev/tty")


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
    pair = json.loads(PAIR.read_text())
    owner = pair["owner"]
    requested = sys.stdin.buffer.readline(66).strip()
    if not hmac.compare_digest(requested, owner.encode()):
        raise ValueError("Account mismatch")
    address = endpoint(screen())
    if not hmac.compare_digest(session(address, pair["salt"]), pair["session"]):
        raise ValueError("Backup screen changed. Pair again.")
    data = read_backup(address)
    sys.stdout.buffer.write(owner.encode() + b"\n" + data)


if __name__ == "__main__":
    try:
        main()
    except Exception:
        sys.exit("TV backup unavailable. Check pairing and the phone backup screen.")
