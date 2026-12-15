# Android TV setup relay

This experimental bridge pulls IPTV settings into Desktop while the app is open. One dedicated stock Nuvio + IPTV Android TV instance follows the same account as the household TVs through the TV app’s Setup Sync. The [phone backup screen](https://github.com/homelessbrian/NuvioPlusIPTV/blob/8c9373130/app/src/main/java/com/nuvio/tv/livetv/crash/BackupPhoneServer.kt) generates a fresh backup for each request. The relay reads it on demand. No modification to the household TVs or private service key is needed.

## Requirements

Use an isolated host with a single authorized Android device or emulator, Python 3, Android platform tools and OpenSSH. Keep the Android network private. The stock phone backup endpoint serves unencrypted data and its URL grants access to a full backup, potentially including IPTV, VPN and network share credentials. Never publish that endpoint or ADB, including to an untrusted LAN. The SSH connection carries the entire backup in memory. Treat the relay user and Desktop as equally trusted.

## Pair the dedicated TV

1. Sign the dedicated Android instance into the same Nuvio account as Desktop. Turn on Setup Sync there, confirm the expected setup and check that the desired categories are enabled. Keep the device awake. The helper expects the stock TV package and a single ADB target.
2. On the relay host, install [backup.py](backup.py) as an executable named `nuvio-tv-backup` for a dedicated user with access to that target. Keep the executable outside directories writable by the connecting client. From an interactive terminal as the relay user, run `nuvio-tv-backup --pair` with the account email visible in **Settings → Account → Profiles & Sync → Setup Sync**. Enter the same email at the hidden prompt. When prompted, open **Backups → Back Up or Restore with Your Phone** on that Android instance and leave the dialog open.
3. Configure the Desktop user's OpenSSH alias `nuvio-tv-relay` for that relay user. Pin the server host key through a trusted channel and use a dedicated key restricted on the server to the installed command, for example the authorized key options `restrict,command="/usr/local/bin/nuvio-tv-backup"`. Desktop uses batch mode with forwarding disabled. No SSH server is needed on a TV.
4. On Desktop open the **Backups** section of Live TV settings or Profiles & Sync, select **Sync from Android TV**, review the counts and select **Turn on**. Use the same row to sync immediately or stop. Desktop polls on sign-in and every 15 minutes. The TV client's own cloud check can add another 15 minutes.

The file itself contains no verified account identity. The relay checks the visible email when you pair and binds to that phone backup dialog. If the dialog closes, the next pull can resume from the phone row, the Backups heading, recognizable rows within that list, or the sync heading. It checks the focused label after each group of directional keys and corrects short moves. It opens the sync section, verifies the same account, then returns to the phone row. It never selects the save or restore actions. It replaces the session binding only after a successful download. Recovery uses the English TV controls. It will not accept a different open dialog, enter a PIN, sign in, or choose a restore action.

Allow time for the TV to report focus. On the private deployment, the guest command has 90 seconds, its SSH gateway 100 seconds, and Desktop 115 seconds. Open sessions still need just one screen read. If the TV is on an unrelated screen, return it to the **Back Up or Restore with Your Phone** row with the dialog closed, then select **Sync now** on Desktop. After a device restart, start the stock app and confirm the correct profile first. To deliberately change accounts, stop sync, remove only the relay user’s stale `~/.nuvio-tv-account` pairing file and repeat pairing.

## Switching to native Setup Sync

A Desktop build configured with the official Live TV cloud URL and Brian’s app key clears the local relay opt-in at startup, hides the relay controls and makes no relay SSH requests. A stand-in URL or a missing key keeps the pilot path available. The app key is sent only to the official endpoint. Desktop treats the previous stand-in baseline separately from the native one.

Release operators should set `LIVETV_APP_KEY`, remove `LIVETV_SYNC_URL` and publish the approved build. Existing native Setup Sync choices still apply. If sync was off, enable it and review the saved setup in **Profiles & Sync**. Confirm a real change from TV reaches Desktop before retiring the relay guest or stand-in. The guard checks build configuration, not service health. A rejected key will not reactivate the relay automatically. A rollback to a relay-capable build requires opting back in.

## What changes

Desktop combines playlists and guides by ID, keeps local-only sources, and combines favorites and groups. Other enabled portable IPTV options, including Sports, Calendar and Home rows, take the incoming values. This is additive for source and favorite lists. Removing one on TV does not delete it on Desktop. Device layout, parental PIN, VPN and recording share configuration stay local. Existing Desktop sync choices apply, including any onward sharing through Desktop Setup Sync or Drive. Disable unwanted sharing before enabling this bridge. The relay has no TV restore or cloud upload operation.

An empty source list, wrong account, expired session or failed safety backup stops the update. Before changing preferences Desktop saves a local recovery copy in **Automatic backups**. Stop the bridge before restoring a previous copy. For a single transfer, the normal backup export and import remain available.

## Verification

Run `python3 -B -m unittest discover -s tv-relay` and `./gradlew :composeApp:desktopTest --tests '*TvRelayTest*'`. For a live check, change a test favorite on the source TV, let the dedicated instance receive it, then choose **Sync now** on Desktop. Confirm it appears on the correct profile, survives restart, and a Desktop-only source remains. Close the relay dialog on the dedicated instance, move focus to the Backups heading, and verify that a pull restores the session. Repeat from the phone row on Desktop startup. A wrong account or unrelated screen must leave Desktop unchanged.
