<div align="center">

# Nuvio + IPTV Desktop

**An unofficial desktop build of homelessbrian's [Nuvio + IPTV](https://github.com/homelessbrian/NuvioPlusIPTV-Mobile) for Mac, Windows and Linux: Live TV with a full program guide, Sports, Multiview, catch-up, recordings and On Demand, running on [Nuvio Desktop](https://github.com/NuvioMedia/NuvioDesktop) with layouts made for a computer window.**

[![Latest build](https://img.shields.io/github/v/release/tacodong/NuvioPlusIPTV-Desktop?include_prereleases&label=latest%20build&style=for-the-badge)](https://github.com/tacodong/NuvioPlusIPTV-Desktop/releases)
[![License](https://img.shields.io/badge/license-GPL--3.0-blue?style=for-the-badge)](https://github.com/tacodong/NuvioPlusIPTV-Desktop/blob/desktop/LICENSE)
[![Based on Nuvio + IPTV](https://img.shields.io/badge/based%20on-Nuvio%20%2B%20IPTV-8A2BE2?style=for-the-badge)](https://github.com/homelessbrian/NuvioPlusIPTV-Mobile)

</div>

> **Beta for testers.** Not signed by Apple or Microsoft, and a few features are still missing (see below). Nuvio Desktop, which this is built on, is itself alpha software.

## Download and install

Get the installer for your computer from the [latest release](https://github.com/tacodong/NuvioPlusIPTV-Desktop/releases). Each release lists what's new.

| | Installer | Notes |
|---|---|---|
| **Mac** (Apple silicon) | `.dmg` | Drag **Nuvio+IPTV** to Applications. macOS blocks the first launch because it isn't signed: go to **System Settings → Privacy & Security** and click **Open Anyway**, once. See [MACOS.md](https://github.com/tacodong/NuvioPlusIPTV-Desktop/blob/desktop/MACOS.md). |
| **Windows** (x64) | `.msi` | Tested on Windows 11. Windows may warn that the installer isn't signed; choose **More info → Run anyway**. |
| **Linux** (amd64, Debian/Ubuntu) | `.deb` | `sudo apt install ./Nuvio+IPTV-Linux-amd64-<version>.deb`. Builds pass their tests, but haven't been tried on real hardware yet. |

Sign in to your Nuvio account. To bring your Live TV setup over from a TV or phone, use **Export backup file…** there and **Import backup file…** on the computer (Backup in Live TV settings). The app checks for new builds when it starts and updates itself from inside the app.

## What this build adds

Everything homelessbrian's app does on phones and TVs comes along. On top of that, this build adds:

### ✨ The Android TV look
- Live TV and Sports use the **Modern Interface** from homelessbrian's Android TV app: the same layout, sizes and colors, with mouse and keyboard controls added

### 📺 Live TV made for a big window
- A **program guide** laid out like the Android TV app, with a channel info panel on top and your groups on the left, that opens on the current half hour
- A **Channels** tab: groups, channels, and details for the one you pick, side by side
- A **Tools** drawer with search, display options, settings, recordings and Multiview
- **Live TV display** options in three tabs (Groups & channels, Guide, Look & filters). Changes show behind the panel as you make them
- Choose which tab and which group Live TV opens on
- **On Mac:** an optional **preview window** that plays the selected channel in the guide and the Channels tab
- The guide is stored on disk, so large playlists stay fast and light on memory

### 🖥️ Multiview
- Watch several channels at once, with **native video panes** on **Mac and Windows**
- Per-pane labels and a channel picker that stays on top of the video

### 🏆 Sports
- **My Sports** for the teams and leagues you follow, and **All Events** sorted into Live matches, This week, Upcoming events and Finished
- Click a game to open its details and channels in a **drawer over the list**, so you keep your place
- League tables, League Networks, hide scores and Multiview are in the top bar
- A **Pick your teams** picker that works with a mouse, and can follow a whole league, as on TV

### 🎬 Playing
- **External players on Mac:** an External button in the player bar hands the stream to IINA, VLC, mpv or Infuse
- Lower GPU and memory use: lighter video compositing on Mac, a 1 GB memory cap, and previews that pause when idle

### 💾 Your setup, kept safe
- **Automatic backups** of your Live TV setup, as on the TV, including one taken before any sync that would remove groups or favorites. Restore them from Backups in Live TV settings.
- **Setup Sync between computers** (for now only for accounts on an allow-list; see below)

### 👥 Switch Nuvio accounts
- Keep several **Nuvio accounts** signed in and switch between them in **Settings → Account**, without signing out. Each account keeps its own Live TV setup, settings and backups.

### 🖱️ Mouse, keyboard and trackpad
- Right-click menus, sideways scrolling and trackpad swipes throughout, including paging the Home hero with arrows or swipes
- Live TV and Sports in the desktop sidebar

### 🔄 Updates
- The app checks this repository for new builds and updates itself
- Every build is tagged after homelessbrian's release it's based on (for example `1.1.0-beta.3-iptv.3.desktop.10`), and his new releases are merged in automatically

## Not there yet

- **Setup Sync with your TV and phone.** homelessbrian's sync service only accepts builds with his app key, which this build doesn't have yet. Meanwhile, use backup export and import. Computers sync with each other through a temporary stand-in service that only accepts listed accounts ([details](https://github.com/tacodong/NuvioPlusIPTV-Desktop/blob/desktop/sync-standin/README.md)).
- **Arrow keys in Sports** skip the sport icons, day buttons and game cards. Use the mouse there for now.
- **Multiview on Linux**
- **Intel Macs**
- **Signed builds** (Apple notarisation, Windows code signing)
- **Portal (Stalker) channels** that need the provider's own player

## More

- [MACOS.md](https://github.com/tacodong/NuvioPlusIPTV-Desktop/blob/desktop/MACOS.md): full details, version numbers, building it yourself
- Problems with the desktop build: [open an issue here](https://github.com/tacodong/NuvioPlusIPTV-Desktop/issues). For features and bugs on every platform, see [Nuvio + IPTV](https://github.com/homelessbrian/NuvioPlusIPTV-Mobile).

## Credits

All the IPTV features are homelessbrian's [Nuvio + IPTV](https://github.com/homelessbrian/NuvioPlusIPTV-Mobile) (with ghbarker's VPN, Multiview and portal work), built on [Nuvio Mobile](https://github.com/NuvioMedia/NuvioMobile) and [Nuvio Desktop](https://github.com/NuvioMedia/NuvioDesktop) by NuvioMedia. This repository adds the desktop builds and the features above. If you enjoy it, consider [supporting homelessbrian](https://ko-fi.com/homelessbrian).

Licensed under GPL-3.0, like the projects it's built on.
