# Desktop sync resolver

The GitHub workflow syncs `desktop` daily at 09:00 UTC, though GitHub often starts it 5 to 10 hours late. A logged-in user LaunchAgent on the DX Mac mini runs at 03:30 local time (`America/New_York`), so it usually picks up a conflict the following night, and looks for open `sync-conflict` issues. The Python wrapper starts and commits each merge (IPTV first, Desktop second). For conflicts, Codex follows the [merge guide](../../.github/desktop-sync-merge-guide.md), edits files only, and appends an untracked resolution report. The wrapper resolves conflicts under `.github/` itself by keeping `desktop`'s version, and lists those files in the report; Codex never edits them. A merge that is clean but changes workflow files also gets an issue, because GitHub does not let the sync's token push those; this job's SSH login can. The wrapper checks for conflict markers before staging. It verifies the result and runs the Gradle checks before it opens a **draft** PR and links it on the open issues. It does not merge the PR. Normal runs leave an existing proposal alone.

The wrapper allows one retry of `desktopTest` per check pass. If a check still fails, Codex gets the last 200 lines of its log and can fix only breakage caused by combining the two upstreams. For an environment or unrelated failure, Codex reports `ENVIRONMENT:` without editing; the job stops and records the reason in local `state/status.json`, not in GitHub comments. Otherwise, the wrapper commits the repair and restarts the checks, up to two repair rounds. The draft PR lists every file touched by repair commits under “Changed beyond the conflicts.”

## Setup and replay

`R` is the job's task-data folder on DX. It contains `repo/`, a clone of the Desktop fork with remotes `origin` (fork), `upstream` (homelessbrian's IPTV repo) and `nuviodesktop` (Nuvio Desktop). It also contains `toolchains/jdk/Contents/Home` and `toolchains/android-sdk`. The job uses a dedicated `gradle-home/`, `worktrees/`, `logs/`, and `state/`. It uses the logged-in user's Git identity, SSH and `~/.local/bin/gh` login, plus `~/.local/bin/codex` and its existing authentication. Keep a `local.properties` at the root (blank values are fine for checks); the wrapper copies it into the worktree without staging it. Install Go and Git LFS on DX. The wrapper includes `/opt/homebrew/bin` on `PATH`, and before checking the merge it runs `git submodule update --init` (for `shared/nuvio-fork-features`) and `git lfs pull`. Do not put credentials or runtime paths in Git. Gradle is limited to two workers and a 3 GiB heap.

From this script directory, use `/opt/homebrew/bin/python3 resolve.py install --root R` to preview. Add `--apply` to install or update (optional `--hour H --minute M`). It installs the script and template under `R/bin/`, writes its own plist under `~/Library/LaunchAgents/`, and bootstraps it in the user's GUI domain. Checkout edits do not change the installed copy; rerun the installer to update it.

`/opt/homebrew/bin/python3 resolve.py run --root R` previews a run. To replay a past conflict without GitHub issues, PRs or a push, run:

```sh
/opt/homebrew/bin/python3 resolve.py run --root R --apply --base <old-desktop-sha> --iptv <sha> --no-publish
```

Add `--desktop <sha>` to pin the second upstream too. The replay still fetches all three branches; it leaves its worktree for inspection. Failed worktrees before push are also retained. A failed upstream pair is not tried again without `--force`; replay failures are recorded separately from scheduled failures. `--force` also bypasses the issue/PR gate, so use `--no-publish` for testing.

The Codex 0.163 invocation assumes `exec --cd WORKTREE --sandbox workspace-write -c sandbox_workspace_write.network_access=true --add-dir GRADLE_HOME --add-dir TOOLCHAINS -c 'model_reasoning_effort="high"' -c 'approval_policy="never"' --output-last-message FILE -`. It uses DX's existing Codex-LB configuration and reads the prompt on stdin. Git metadata stays out of the writable roots: Codex can inspect Git history and status, but the wrapper owns Git writes. A linked Git worktree should not need `--skip-git-repo-check`. Confirm these flags and the file-only workflow with a replay on DX; the argv lives in `codex_argv()`.

## Monitoring and retirement

Use `/opt/homebrew/bin/python3 R/bin/resolve.py status --root R` for the last applied run, `~/Library/Logs/nuvio-sync-resolve/launchd.log` for scheduler output (launchd can't open a log on the external drive itself), and the per-branch logs for command output. Preflight commands log to `R/logs/preflight.log`. xyOps's DX native-job report catalogues the LaunchAgent and its last exit code; confirm the entry and a real run after installation. Resolution failures notify open `sync-conflict` issues once per upstream pair and return a non-zero exit. Details stay in local logs. If publication fails after the push, use the pushed branch and logs to recover the draft or issue links manually. To retire, boot out and delete the LaunchAgent plist, then delete `R` after preserving any worktrees or logs still needed.

<!-- automation-workflow:v1
{"owner":"tacodong","outcome":"Vikunja #189 (macOS Live TV and Sports)","source":"scripts/desktop-sync-resolve/ on the fork's desktop branch","scheduler":"launchd","schedule":"daily 03:30","timezone":"America/New_York","failure":"sync-conflict issue comment on GitHub plus non-zero launchd exit visible in xyOps","missed_run":{"reason":"no heartbeat; a missed run leaves the conflict issue open without a proposed merge","owner":"tacodong","expires":"2027-01-31T00:00:00Z"},"catalogue":"xyops"}
-->

Two DX specifics: the LaunchAgent runs Homebrew's `/opt/homebrew/bin/python3`, because macOS only lets launchd jobs reach the external drive through a program that has been given that access (DX's other jobs use the same Python); and `desktopTest` runs after `prepareMacosPlayerAppResources` and `prepareAppResources`, because the player tests load the native player library from the app resources, which a fresh checkout doesn't have.
