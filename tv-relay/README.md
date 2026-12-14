# Android TV setup relay

This experimental bridge pulls IPTV settings into Desktop while the app is open. One dedicated stock Nuvio + IPTV Android TV instance follows the same account as the household TVs through the TV app’s Setup Sync. The [phone backup screen](https://github.com/homelessbrian/NuvioPlusIPTV/blob/8c9373130/app/src/main/java/com/nuvio/tv/livetv/crash/BackupPhoneServer.kt) generates a fresh backup for each request. The relay reads it on demand. No modification to the household TVs or private service key is needed.

## Requirements

Use an isolated host with a single authorized Android device or emulator, Python 3, Android platform tools and OpenSSH. Keep the Android network private. The stock phone backup endpoint serves unencrypted data and its URL grants access to a full backup, potentially including IPTV, VPN and network share credentials. Never publish that endpoint or ADB, including to an untrusted LAN. The SSH connection carries the entire backup in memory. Treat the relay user and Desktop as equally trusted.

## Pair once per backup session

1. Sign the dedicated Android instance into the same Nuvio account as Desktop. Turn on Setup Sync there, confirm the expected setup and check that the desired categories are enabled. Keep the device awake. The helper expects the stock TV package and a single ADB target.
2. On the relay host, install [backup.py](backup.py) as an executable named `nuvio-tv-backup` for a dedicated user with access to that target. Keep the executable outside directories writable by the connecting client. From an interactive terminal as the relay user, run `nuvio-tv-backup --pair` with the account email visible in **Settings → Account → Profiles & Sync → Setup Sync**. Enter the same email at the hidden prompt. When prompted, open **Backups → Back Up or Restore with Your Phone** on that Android instance and leave the dialog open.
3. Configure the Desktop user's OpenSSH alias `nuvio-tv-relay` for that relay user. Pin the server host key through a trusted channel and use a dedicated key restricted on the server to the installed command, for example the authorized key options `restrict,command="/usr/local/bin/nuvio-tv-backup"`. Desktop uses batch mode with forwarding disabled. No SSH server is needed on a TV.
4. On Desktop open the **Backups** section of Live TV settings or Profiles & Sync, select **Sync from Android TV**, review the counts and select **Turn on**. Use the same row to sync immediately or stop. Desktop polls on sign-in and every 15 minutes. The TV client's own cloud check can add another 15 minutes.

The relay checks the visible email at pairing and binds to that particular phone backup dialog. The file itself contains no verified account identity. If the dialog closes, the device restarts or the account changes, stop Desktop sync, verify the correct account again, remove only that relay user’s stale `~/.nuvio-tv-account` pairing file and repeat pairing. No automatic sign-in or unattended recovery from a closed dialog is attempted.

## What changes

Desktop combines playlists and guides by ID, keeps local-only sources, and combines favorites and groups. Other enabled portable IPTV options, including Sports, Calendar and Home rows, take the incoming values. This is additive for source and favorite lists. Removing one on TV does not delete it on Desktop. Device layout, parental PIN, VPN and recording share configuration stay local. Existing Desktop sync choices apply, including any onward sharing through Desktop Setup Sync or Drive. Disable unwanted sharing before enabling this bridge. The relay has no TV restore or cloud upload operation.

An empty source list, wrong account, expired session or failed safety backup stops the update. Before changing preferences Desktop saves a local recovery copy in **Automatic backups**. Stop the bridge before restoring a previous copy. For a single transfer, the normal backup export and import remain available.

## Verification

Run `python3 -B -m unittest discover -s tv-relay` and `./gradlew :composeApp:desktopTest --tests '*TvRelayTest*'`. For a live check, change a test favorite on the source TV, let the dedicated instance receive it, then choose **Sync now** on Desktop. Confirm it appears on the correct profile, survives restart, and a Desktop-only source remains. Close the relay dialog and verify that the next pull pauses without changing preferences.
