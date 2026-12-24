# Merging the two projects into `desktop`

The `desktop` branch is homelessbrian's Nuvio + IPTV (`dev`) merged with Nuvio Desktop (`Dev`), plus Mac work of our own. The daily sync merges them in that order. When a merge conflicts, the [DX Mac mini job](../scripts/desktop-sync-resolve/README.md) uses Codex to follow this guide and open a draft pull request for review. You can also follow the guide to resolve a conflict by hand.

## Resolving

- Merge Nuvio + IPTV `dev` first ("Merge Nuvio + IPTV dev into desktop"), then Nuvio Desktop `Dev` ("Merge Nuvio Desktop Dev into desktop"), as two merge commits.
- Keep both sides' features. Where they disagree about shared mobile behaviour, take upstream's, except for the Mac work listed below.
- When upstream rewrote a function or screen we had changed, start from upstream's new version and re-apply our change to it, rather than keeping our old copy.
- Files under `.github/`: keep `desktop`'s version of a conflicting file, and leave files we deleted deleted. Then check whether upstream's change is worth taking.
- String resource files: keep every key from both sides, with no duplicate keys.
- The result must build: `./gradlew :composeApp:compileKotlinDesktop`.

## Our Mac work that must survive

Our own commits are the non-merge commits on `desktop` that are in neither project (`git log --no-merges HEAD ^<iptv dev> ^<desktop Dev>`). The ones that touch shared code:

- The TV-style program guide and the adaptive Live TV and Sports layouts for wide windows (`LiveTvGuideScreen.kt`, `LiveTvAdaptive.kt`, `LiveTvGuideRenderer.kt`, `SportsScreen.kt`, `SportsFollowing.kt`).
- Pick your teams: following a whole league (`onToggleLeague`, the "Follow / Following ‹league›" chip). Offered upstream; drop ours once upstream has it.
- Desktop pointer input, home hero paging, app shell entries (`DesktopPointerInput.kt`, `HomeHeroSection.kt`, `AppShellComponents.kt`, `MainAppContent.kt`, `MainTabsDestination.kt`).
- The External player button (`PlayerScreenRuntimeUi.kt`).
- Mac updates: in-place install and iptv tag ordering (`AppUpdaterPlatform.desktop.kt`, `VersionUtils.kt`), versions as `<his release>.desktop.N` (formerly `.mac.N`) and the Setup Sync address (`composeApp/build.gradle.kts`, `LiveTvCloudSync.kt`).
- 8-bit SDR compositing in `player_bridge.mm`.
- Shared fork features (the `shared/nuvio-fork-features` submodule; see `AGENTS.md`). Upstream files keep upstream's code; only fork-owned files call the library. When upstream changes the language helpers in `PlayerLanguagePreferences.kt` or the TMDB language helpers, take upstream's change; if `SharedFixtureParityTest` then fails, note it in the resolution notes so the shared repository can be updated for all forks. Keep the submodule pointer from `desktop`.

Everything under `desktopMain` and `desktopTest` is ours or Nuvio Desktop's; neither project's mobile code touches it.

## Keeping conflicts rare

- Put Mac-only behaviour in `desktopMain` (an `expect`/`actual`, a desktop-only composable, or a parameter the desktop entry point passes) rather than editing shared files.
- Offer fixes that every platform wants to homelessbrian as pull requests, so they stop being differences.
