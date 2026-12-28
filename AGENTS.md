# Agent guide: NuvioPlusIPTV-Desktop

For Claude Code, Codex and any other coding agent working in this fork. `CLAUDE.md` imports this file. This file belongs to the fork only: leave it out of pull requests to the upstream projects.

`desktop` is homelessbrian's Nuvio + IPTV (`dev`) merged with Nuvio Desktop (`Dev`), plus our own Mac and Live TV work. Upstream merges follow [.github/desktop-sync-merge-guide.md](.github/desktop-sync-merge-guide.md).

## Features shared with the other forks

`shared/nuvio-fork-features` is a git submodule of [tacodong/nuvio-fork-features](https://github.com/tacodong/nuvio-fork-features). It holds the features this fork shares with the Android TV fork (`tacodong/NuvioPlusIPTV`) and the Smart TV fork (`tacodong/NuvioPlusIPTV-SmartTV`): a spec, fixtures and tokens for each feature, pure Kotlin logic, and master strings. `commonMain` compiles its Kotlin for this fork's own files, and `desktopTest` runs its fixture tests and checks this fork's code against the fixtures (`SharedFixtureParityTest`).

- After cloning: `git submodule update --init`. The Gradle build stops with that hint if the submodule is missing.
- Before changing a shared feature, read `shared/nuvio-fork-features/FEATURES.md`, that feature's `spec.md`, and `shared/nuvio-fork-features/AGENTS.md`. Today the shared features are multi-language (language list and codes, TMDB language settings, original-language titles, date skeletons), voice search languages, the Modern Interface reference (Live TV, full-screen player, Sports; a written reference and tokens, no fixtures), and the TiviMate-style guide (on hold).
- Change shared behaviour in the shared repository first, then update the submodule here (`git submodule update --remote shared/nuvio-fork-features`) in this fork's own PR. Don't edit files inside `shared/nuvio-fork-features` from this repository.
- Upstream files keep their own code and never call the library, so a feature can still go to homelessbrian as an ordinary PR. Only fork-owned files call it (today `TmdbLanguageRow.desktop.kt` and `DateSkeletonDisplay.desktop.kt`). When this fork's code disagrees with the fixtures, `SharedFixtureParityTest` says where: fix this fork's code, or the shared fixture if the fork is right.
- If you build something here that the other forks could use, say so and offer to write it up in the shared repository.

## Checks

```bash
./gradlew :composeApp:checkDuplicateStrings :composeApp:compileKotlinDesktop
./gradlew :composeApp:prepareMacosPlayerAppResources :composeApp:prepareAppResources :composeApp:desktopTest
./gradlew :composeApp:compileAndroidMain -Pnuvio.android.distribution=full
```
