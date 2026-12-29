# Nuvio + IPTV for Mac

An unofficial macOS build of [Nuvio + IPTV](https://github.com/homelessbrian/NuvioPlusIPTV-Mobile): homelessbrian's Live TV, guide, Sports, catch-up, recordings and On Demand, running on the [Nuvio Desktop](https://github.com/NuvioMedia/NuvioDesktop) app, with layouts made for a Mac window.

This `desktop` branch follows both projects. homelessbrian's `dev` and Nuvio Desktop's `Dev` are merged in as they change, so new features from either side arrive here without being redone.

## What's different on Mac

- **Live TV:** the Android TV app's Modern Interface, with Guide and Channels tabs, channel numbers and logos, an info panel, a Tools drawer, and a Live TV display panel for the layout.
- **Live preview (off by default):** click a channel to preview it, muted, in the info panel; click it again for full screen. Turn on **Preview window** under Live TV display. It uses noticeably more CPU, memory and battery while a preview plays.
- **Sports:** the Android TV app's My Sports and All Events pages, a drawer with each game's details and channels, and a Pick your teams picker (sport, league, teams, search).
- **External players:** open streams in IINA, VLC, mpv or Infuse. Choose it under Settings → Playback → Player, or hand off a stream that's already playing with the **External** button in the player bar.
- **NuTube and Music:** GHBarker's desktop pages, played by the app's own player. Turn them on under Settings, NuTube and Music.
- **Playback VPN:** import a WireGuard or OpenVPN profile under Settings, VPN. It covers this app only, needs no admin password, and stops playback if the tunnel drops. It can also cover playlists, guides and the app's own web requests. External players, torrents, Usenet and hero trailers are blocked while it is on.
- **Mouse and trackpad:** right-click for channel options, scroll the guide sideways, and swipe or use the arrows on the Home hero.
- **Lighter on resources:** the guide is kept on disk rather than in memory, and normal (SDR) video is drawn without HDR compositing.

Phones and tablets keep their own layouts: the wide ones only switch on in the desktop app (one setting, `LiveTvWideLayoutsOnTablets`, turns them on for tablets). The one change they share is the Pick your teams picker, which replaces a dead end on mobile.

## Versions

Each desktop pre-release is homelessbrian's release plus a `.desktop.N` build number, and carries the Mac, Windows and Linux installers. **1.1.0-beta.3-iptv.3.desktop.9** is his 1.1.0-beta.3-iptv.3 with the ninth desktop build on top. Builds up to 1.1.0-beta.3-iptv.3.mac.8 were tagged `.mac.N`; the number carries on from there, so those apps still see later builds as updates. New upstream releases normally trigger a `.desktop.1` pre-release. The app checks this repo's releases each time it starts (and from Settings → Check for updates); accept the update and it installs itself and reopens.

## Install

1. Download the `.dmg` from the [latest release](https://github.com/tacodong/NuvioPlusIPTV-Desktop/releases) (Apple silicon: Apple menu → About This Mac shows an "Apple M…" chip).
2. Open the .dmg and drag **Nuvio+IPTV** to Applications.
3. The app isn't notarised by Apple yet, so macOS blocks it the first time. Open it once, then go to **System Settings → Privacy & Security** and click **Open Anyway**. Or, in Terminal:

   ```bash
   xattr -dr com.apple.quarantine "/Applications/Nuvio+IPTV.app"
   ```

   You only do this once: updates installed from inside the app replace it in place and open without the prompt. A `.dmg` downloaded again in a browser is blocked again, so repeat this step if you reinstall that way.
4. Open it and sign in to your Nuvio account. To bring your Live TV setup over from a TV or phone, use **Export backup file…** there and **Import backup file…** on the Mac (Backup in Live TV settings); Setup Sync with TV and phone isn't available on desktop yet, see below.

Nuvio+IPTV keeps its own data separate from the regular Nuvio app, so you can have both installed.

## Windows and Linux

Download the installer for your platform from [Releases](https://github.com/tacodong/NuvioPlusIPTV-Desktop/releases):

- **Windows x64:** open the `.msi`. Tested on Windows 11: Live TV, the guide and Multiview work.
- **Linux amd64 (Debian/Ubuntu):** install the downloaded package with `sudo apt install ./Nuvio+IPTV-Linux-amd64-<version>.deb` (use the actual filename). The package and desktop tests are checked in CI, but it has not been tested on real Linux hardware.

## Not there yet

- Multiview on Linux (it works on Mac and Windows)
- Intel Macs (Apple silicon only for now)
- Notarised builds: releases are signed with this fork's own certificate, not an Apple one, which is why the first launch needs **Open Anyway**
- Setup Sync with TV and phone: homelessbrian's sync service only accepts builds with his app key, which the desktop builds (Mac, Windows and Linux) don't have yet. Move a setup over from TV or phone with Live TV backup export and import instead. Meanwhile, desktop release builds sync through a temporary stand-in, [sync-standin/](sync-standin/README.md): a Cloudflare Worker, set by the `LIVETV_SYNC_URL` repo secret, that keeps an encrypted copy of each setup and only accepts listed accounts. It syncs desktop installs with each other, not with TV or phone; for accounts not on its list, turning Setup Sync on says it isn't available. At cutover the key goes in the `LIVETV_APP_KEY` secret, `LIVETV_SYNC_URL` is removed, the next build syncs with TV and phone, and the stand-in is deleted.
- The playback VPN on Linux and in this repo's Windows builds (the app code is there, the tunnel helper is only bundled on Mac)
- Portal (Stalker) channels that need the provider's own authenticated player

## Building it yourself

The same as Nuvio Desktop: JDK 17 (and Go, for the playback VPN), then `./gradlew :composeApp:createDistributable` (the app lands in `composeApp/build/compose/binaries/main/app/`) or `scripts/build-mac-release.sh`, which builds the release `.dmg` with the version set as above. Sign-in needs `NUVIO_SUPABASE_URL` and `NUVIO_SUPABASE_ANON_KEY` in `local.properties`.
