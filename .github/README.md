<div align="center">

# Nuvio + IPTV for Mac

**An unofficial macOS build of homelessbrian's [Nuvio + IPTV](https://github.com/homelessbrian/NuvioPlusIPTV-Mobile): Live TV with a full program guide, Sports, catch-up, recordings and On Demand, running on [Nuvio Desktop](https://github.com/NuvioMedia/NuvioDesktop) with layouts made for a Mac window.**

[![Latest Mac build](https://img.shields.io/github/v/release/tacodong/NuvioPlusIPTV-Desktop?include_prereleases&label=latest%20mac%20build&style=for-the-badge)](https://github.com/tacodong/NuvioPlusIPTV-Desktop/releases)
[![License](https://img.shields.io/badge/license-GPL--3.0-blue?style=for-the-badge)](https://github.com/tacodong/NuvioPlusIPTV-Desktop/blob/desktop/LICENSE)
[![Based on Nuvio + IPTV](https://img.shields.io/badge/based%20on-Nuvio%20%2B%20IPTV-8A2BE2?style=for-the-badge)](https://github.com/homelessbrian/NuvioPlusIPTV-Mobile)

</div>

> **Beta for testers.** Apple silicon Macs only, not signed by Apple, and some features are still missing (see below). Nuvio Desktop, which this is built on, is itself alpha software.

## Download and install

1. Download the `.dmg` from the [latest release](https://github.com/tacodong/NuvioPlusIPTV-Desktop/releases). It needs an Apple silicon Mac: Apple menu → About This Mac shows an "Apple M…" chip.
2. Open the `.dmg` and drag **Nuvio+IPTV** to Applications.
3. Open it once. macOS blocks it because it isn't signed by Apple: go to **System Settings → Privacy & Security** and click **Open Anyway**. You only do this once; updates install from inside the app.
4. Sign in to your Nuvio account. To bring your Live TV setup over from a TV or phone, use **Export backup file…** there and **Import backup file…** on the Mac.

The app checks for new builds each time it starts and installs them itself.

## What's different on Mac

- A **Live TV guide** laid out like the Android TV app, with an optional live preview
- **Sports** league cards in a grid, and a Pick your teams picker
- **External players:** hand streams to IINA, VLC, mpv or Infuse
- **Mouse and trackpad** support throughout: right-click menus, sideways scrolling, swipes

## Not there yet

- **Setup Sync** with your TV and phone (waiting on access to homelessbrian's sync service; use backup export and import meanwhile)
- Multiview
- Intel Macs
- Signed, notarised builds
- Portal (Stalker) channels that need the provider's own player

## More

- [MACOS.md](https://github.com/tacodong/NuvioPlusIPTV-Desktop/blob/desktop/MACOS.md): full details, version numbers, building it yourself
- Problems with the Mac build: [open an issue here](https://github.com/tacodong/NuvioPlusIPTV-Desktop/issues). For features and bugs on every platform, see [Nuvio + IPTV](https://github.com/homelessbrian/NuvioPlusIPTV-Mobile).

## Credits

All the IPTV features are homelessbrian's [Nuvio + IPTV](https://github.com/homelessbrian/NuvioPlusIPTV-Mobile) (with ghbarker's VPN, Multiview and portal work), built on [Nuvio Mobile](https://github.com/NuvioMedia/NuvioMobile) and [Nuvio Desktop](https://github.com/NuvioMedia/NuvioDesktop) by NuvioMedia. This repository only adds the Mac build. If you enjoy it, consider [supporting homelessbrian](https://ko-fi.com/homelessbrian).

Licensed under GPL-3.0, like the projects it's built on.
