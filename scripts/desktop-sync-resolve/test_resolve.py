import argparse
from datetime import datetime, timedelta, timezone
from pathlib import Path
import plistlib
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch

import resolve


class PureTests(unittest.TestCase):
    def test_codex_argv(self):
        self.assertEqual(resolve.codex_argv(Path("/bin/codex"), Path("/work tree"),
                                            Path("/gradle"), Path("/tools"), Path("/last message")),
                         ["/bin/codex", "exec", "--cd", "/work tree", "--sandbox", "workspace-write",
                          "-c", "sandbox_workspace_write.network_access=true",
                          "--add-dir", "/gradle", "--add-dir", "/tools", "-c", 'model_reasoning_effort="high"',
                          "-c", 'approval_policy="never"', "--output-last-message", "/last message", "-"])

    def test_edit_only_prompts(self):
        merge = resolve.merge_prompt("Nuvio + IPTV dev", "abc123", ["edited path", "deleted"])
        fix = resolve.fix_prompt("compileAndroidMain", "compiler failure line")
        for prompt in (merge, fix):
            for rule in ("Edit files only", "Git metadata is read-only", "do not run Git commands that write",
                         "status, diff, log, show, ls-files, merge-base and grep"):
                self.assertIn(rule, prompt)
        for detail in ("Nuvio + IPTV dev", "abc123", "merge is in progress", '"edited path"', '"deleted"',
                       "filesystem rm", resolve.REPORT):
            self.assertIn(detail, merge)
        self.assertIn("compileAndroidMain", fix)
        self.assertIn("compiler failure line", fix)

    def test_branch_uses_utc_date(self):
        local = datetime(2026, 12, 5, 19, 4, 58, tzinfo=timezone(timedelta(hours=-8)))
        self.assertEqual(resolve.branch_name(local), "sync/resolve-20261206-0304")

    def test_github_gate(self):
        pr = ("sync/resolve-20261206-0304", "https://example.invalid/pull/1")
        other = ("feature", "https://example.invalid/pull/2")
        self.assertEqual(resolve.gate_decision([], [pr]), ("nothing_to_do", None))
        self.assertEqual(resolve.gate_decision([1], [other, pr]), ("waiting_for_review", pr[1]))
        self.assertEqual(resolve.gate_decision([1], [other]), (None, None))

    def test_pair_gate(self):
        failure = {"step": "codex"}
        self.assertEqual(resolve.pair_decision(True, True, failure, True), "already_merged")
        self.assertEqual(resolve.pair_decision(True, False, failure, False), "skip_failed_pair")
        self.assertIsNone(resolve.pair_decision(False, True, failure, True))
        self.assertIsNone(resolve.pair_decision(False, False, None, False))

    def test_plist_renders_paths_and_schedule(self):
        template = Path(__file__).with_name(resolve.TEMPLATE).read_text(encoding="utf-8")
        root = Path("/example/Work & <data> ${LOG}")
        data = resolve.render_plist(template, root, Path("/example/Home & User"), 3, 30)
        plist = plistlib.loads(data)
        self.assertIn(resolve.INSTALL_MARKER, data)
        self.assertEqual(plist["Label"], resolve.LABEL)
        self.assertEqual(plist["StartCalendarInterval"], {"Hour": 3, "Minute": 30})
        self.assertEqual(plist["ProgramArguments"], ["/usr/bin/python3", str(root / "bin/resolve.py"),
                                                   "run", "--root", str(root), "--apply"])
        self.assertEqual(plist["WorkingDirectory"], str(root))
        self.assertEqual(plist["StandardOutPath"], str(root / "logs/launchd.log"))
        self.assertEqual(plist["StandardOutPath"], plist["StandardErrorPath"])
        self.assertEqual(plist["EnvironmentVariables"]["PATH"],
                         "/example/Home & User/.local/bin:/opt/homebrew/bin:/usr/bin:/bin")


class GitTests(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.repo = self.root / "repo"
        self.repo.mkdir()
        self.git = resolve.git_command(self.repo, self.root / "git.log")
        # Do not run any globally configured hooks or sign any of the fixture commits.
        self.git("init", "--initial-branch=base", "--template=")
        for key, value in (("user.name", "Fixture"), ("user.email", "fixture@example.invalid"),
                           ("core.hooksPath", "/dev/null"), ("commit.gpgsign", "false")):
            self.git("config", "--local", key, value)
        self.origin = self.commit("initial", "initial\n")

    @property
    def head(self):
        return resolve.output(self.git("rev-parse", "HEAD"))

    def commit(self, path, text):
        (self.repo / path).write_text(text, encoding="utf-8")
        self.git("add", "-f", "--", path)
        self.git("commit", "-m", "fixture")
        return self.head

    def test_ancestor_and_first_parent(self):
        base = self.commit("base-file", "base\n")
        self.git("switch", "-c", "iptv", self.origin)
        iptv = self.commit("iptv-file", "iptv\n")
        self.git("switch", "-c", "desktop", self.origin)
        desktop = self.commit("desktop-file", "desktop\n")
        self.assertFalse(resolve.is_ancestor(self.git, iptv, base))
        self.git("switch", "-c", "sync/resolve-good", base)
        self.git("merge", "--no-ff", "-m", "iptv", iptv)
        self.git("merge", "--no-ff", "-m", "desktop", desktop)
        self.assertTrue(resolve.is_ancestor(self.git, desktop, self.head))
        self.assertEqual(resolve.verify(self.git, base, iptv, desktop, "sync/resolve-good"), self.head)
        self.git("switch", "-c", "sync/resolve-wrong-parent", iptv)
        self.git("merge", "--no-ff", "-m", "wrong side", base)
        self.git("merge", "--no-ff", "-m", "desktop", desktop)
        self.assertTrue(resolve.is_ancestor(self.git, base, self.head))
        with self.assertRaisesRegex(resolve.JobError, "first-parent"):
            resolve.verify(self.git, base, iptv, desktop, "sync/resolve-wrong-parent")

    def test_marker_scan_is_limited_to_changed_committed_paths(self):
        base = self.commit("unchanged", "<<<<<<< old\n=======\n>>>>>>> old\n")
        self.commit("README.md", "Heading\n=======\n")
        self.assertEqual(resolve.marker_files(self.git, base, self.head), [])
        self.commit("odd: name\n.txt", "<<<<<<< HEAD\nfirst\n=======\nsecond\n>>>>>>> theirs\n")
        self.commit("closing", "one\n>>>>>>> theirs\n")
        self.commit("opening", "<<<<<<< HEAD\none\n")
        self.assertCountEqual(resolve.marker_files(self.git, base, self.head),
                              ["closing", "opening", "odd: name\n.txt"])
        self.git("rm", "--", "closing")
        self.git("commit", "-m", "remove closing")
        self.assertCountEqual(resolve.marker_files(self.git, base, self.head), ["opening", "odd: name\n.txt"])

    def job(self):
        job = resolve.Run(argparse.Namespace(root=self.root))
        job.log_dir = self.root
        return job

    def conflicted_sources(self):
        for path in ("shared", "modify-delete", "delete-modify"):
            self.commit(path, "original\n")
        common = self.head
        self.git("switch", "-c", "iptv")
        self.commit("shared", "IPTV\n")
        self.commit("delete-modify", "IPTV restored this\n")
        self.git("rm", "--", "modify-delete")
        self.git("commit", "-m", "upstream deleted a modified file")
        iptv = self.head
        self.git("switch", "-c", "desktop", common)
        desktop = self.commit("desktop source", "Desktop\n")
        self.git("switch", "-c", "proposal", common)
        self.commit("shared", "local\n")
        self.git("rm", "--", "delete-modify")
        self.git("commit", "-m", "local deletion")
        base = self.commit("modify-delete", "local kept this\n")
        return base, iptv, desktop

    def test_wrapper_commits_conflicted_then_clean_source(self):
        base, iptv, desktop = self.conflicted_sources()
        job = self.job()
        def edit(worktree, env, step, prompt):
            self.assertEqual(step, "codex-resolve-iptv")
            self.assertCountEqual(resolve.conflict_paths(self.git), ["shared", "modify-delete", "delete-modify"])
            for path in ("shared", "modify-delete", "delete-modify"):
                self.assertIn(f'"{path}"', prompt)
            (worktree / "shared").write_text("local and IPTV\n=======\n")
            (worktree / "modify-delete").unlink()
            (worktree / resolve.REPORT).write_text("Resolution notes\n")
        with patch.object(job, "edit_with_codex", side_effect=edit) as codex:
            job.merge_sources(self.repo, {}, iptv, desktop)
            job.merge_sources(self.repo, {}, iptv, desktop)  # Both now ancestors.
        codex.assert_called_once()
        self.assertEqual(resolve.output(self.git("log", "--reverse", "--first-parent", "--format=%s", f"{base}..HEAD")),
                         "Merge Nuvio + IPTV dev into desktop\nMerge Nuvio Desktop Dev into desktop")
        self.assertEqual(resolve.verify(self.git, base, iptv, desktop, "proposal"), self.head)
        self.assertFalse((self.repo / "modify-delete").exists())

    def test_conflict_markers_block_staging_and_commit(self):
        base, iptv, desktop = self.conflicted_sources()
        job = self.job()
        with patch.object(job, "edit_with_codex") as codex:
            with self.assertRaisesRegex(resolve.JobError, "Conflict markers remain.*shared"):
                job.merge_sources(self.repo, {}, iptv, desktop)
        codex.assert_called_once()
        self.assertEqual(job.status["step"], "resolve-iptv")
        self.assertEqual(self.head, base)
        self.assertIn("shared", resolve.conflict_paths(self.git))

    def test_rerere_autoupdated_paths_still_get_review(self):
        base, iptv, desktop = self.conflicted_sources()
        self.git("config", "rerere.enabled", "true")
        self.git("config", "rerere.autoupdate", "true")
        self.git("merge", "--no-ff", "--no-commit", iptv, allowed=(1,))
        (self.repo / "shared").write_text("reused resolution\n")
        self.git("rerere")
        self.git("merge", "--abort")
        self.git("merge", "--no-ff", "--no-commit", iptv, allowed=(1,))
        self.assertNotIn(b"shared\0", self.git("diff", "--name-only", "--diff-filter=U", "-z").stdout)
        self.assertIn("shared", resolve.conflict_paths(self.git))

    def test_fix_round_limit_restarts_checks_and_commits(self):
        job = self.job()
        cwd = self.repo
        git_command = resolve.command
        events = []
        def fake_runner(argv, worktree, log, **kwargs):
            if argv[0] == "git":
                return git_command(argv, worktree, log, **kwargs)
            if argv[0] == "./gradlew":
                task = argv[-1].split(":")[-1]
                events.append(task)
                log.write_text("old-line\n" * 201 + f"latest failure in {task}\n")
                if task == "desktopTest":
                    if kwargs.get("allowed", ()) is None:
                        return subprocess.CompletedProcess(argv, -11)
                    raise resolve.JobError("desktop tests failed again")
                return subprocess.CompletedProcess(argv, 0)
            self.assertEqual(Path(argv[0]).name, "codex")
            events.append("fix")
            prompt = kwargs["input_text"]
            self.assertIn("latest failure in desktopTest", prompt)
            self.assertEqual(prompt.count("old-line"), 199)
            self.assertEqual(kwargs["env"]["GIT_OPTIONAL_LOCKS"], "0")
            (cwd / "build-repair").write_text(str(events.count("fix")))
        with patch.object(resolve, "command", side_effect=fake_runner), patch("builtins.print"):
            with self.assertRaisesRegex(resolve.CheckFailed, "desktop tests failed again"):
                job.check_and_repair(cwd, {}, self.origin, self.origin, self.origin, "base")
        checks = [*resolve.CHECKS[:3], "desktopTest"]
        self.assertEqual(events, checks + ["fix"] + checks + ["fix"] + checks)
        self.assertEqual(job.status["step"], "desktopTest")
        self.assertTrue(job.status["desktop_test_retried"])
        self.assertEqual(resolve.output(self.git("log", "--format=%s", f"{self.origin}..HEAD")).splitlines(),
                         [resolve.FIX_MESSAGE, resolve.FIX_MESSAGE])

    def test_verify_tracked_changes_and_local_properties(self):
        head = self.commit("source", "committed\n")
        (self.repo / "source").write_text("dirty\n")
        with self.assertRaisesRegex(resolve.JobError, "uncommitted"):
            resolve.verify(self.git, self.origin, head, head, "base")
        self.git("restore", "--", "source")
        (self.repo / "local.properties").write_text("untracked\n")
        self.assertEqual(resolve.verify(self.git, self.origin, head, head, "base"), head)
        self.commit("local.properties", "tracked\n")
        with self.assertRaisesRegex(resolve.JobError, "local.properties"):
            resolve.verify(self.git, self.origin, head, head, "base")


class RunTests(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.args = argparse.Namespace(root=self.root, force=False, no_publish=False, base=None,
                                       iptv=None, desktop=None)
        self.job = resolve.Run(self.args)

    def test_lock_contention_preserves_active_run_status(self):
        with resolve.root_lock(self.root) as locked:
            self.assertTrue(locked)
            with patch("builtins.print") as printed:
                self.assertEqual(self.job.apply(), 0)
            printed.assert_called_once_with("already running")
        self.assertFalse((self.root / "state/status.json").exists())

    def test_nothing_to_do_writes_status_without_fetch(self):
        with patch.object(self.job, "open_issues", return_value=[]), \
                patch.object(self.job, "fetch_refs") as fetch, patch("builtins.print"):
            self.assertEqual(self.job.apply(), 0)
        fetch.assert_not_called()
        self.assertEqual(resolve.read_json(self.root / "state/status.json")["outcome"], "nothing_to_do")

    def mock_resolution(self, codex_error=None):
        base, iptv, desktop = (letter * 40 for letter in "abd")
        git = Mock()
        def merge_sources(job, worktree, env, *shas):
            job.status["step"] = "resolve-iptv"
            if codex_error:
                raise codex_error
            (worktree / resolve.REPORT).write_text("Resolution details.\n")
        def worktree(*args, **kwargs):
            if args[:2] == ("worktree", "add"):
                Path(args[4]).mkdir()
            return git.return_value
        git.side_effect = worktree
        for mock in (patch.object(resolve.Run, "fetch_refs", return_value=(git, base, iptv, desktop)),
                     patch.object(resolve.Run, "check_and_repair", return_value="verified-head"),
                     patch.object(resolve.Run, "merge_sources", autospec=True, side_effect=merge_sources),
                     patch.object(resolve, "is_ancestor", return_value=False),
                     patch.object(resolve, "git_command", return_value=git), patch("builtins.print")):
            mock.start()
            self.addCleanup(mock.stop)
        return git

    def test_no_publish_base_never_calls_gh_or_push(self):
        self.args.no_publish = True
        self.args.base = "old-desktop"
        git = self.mock_resolution()
        with patch.object(self.job, "gh") as gh:
            self.assertEqual(self.job.apply(), 0)
        gh.assert_not_called()
        self.job.check_and_repair.assert_called_once()
        self.assertFalse(any(call.args[0] == "push" for call in git.call_args_list))
        self.assertEqual(resolve.read_json(self.root / "state/status.json")["outcome"], "no_publish_ok")

    def test_publish_uses_draft_and_cleans_up_after_push(self):
        self.args.base = "old-desktop"
        git = self.mock_resolution()
        url = "https://example.invalid/pull/1"
        with patch.object(self.job, "open_issues", return_value=[19, 31]), \
                patch.object(self.job, "gh", side_effect=[url, "", ""]) as gh:
            self.assertEqual(self.job.apply(), 0)
        status = resolve.read_json(self.root / "state/status.json")
        branch = status["branch"]
        self.assertEqual((status["outcome"], status["pr_url"]), ("opened_pr", url))
        calls = [call.args for call in git.call_args_list]
        push = calls.index(("push", "--no-verify", "origin", f"HEAD:refs/heads/{branch}"))
        self.assertEqual(calls[push + 1][:3], ("worktree", "remove", "--force"))
        self.assertEqual(calls[push + 2], ("update-ref", "-d", f"refs/heads/{branch}", "verified-head"))
        pr, *comments = [call.args for call in gh.call_args_list]
        self.assertEqual(pr[:9], ("pr", "create", "--repo", resolve.FORK, "--draft", "--base", "desktop",
                                  "--head", branch))
        body = Path(pr[-1]).read_text()
        self.assertIn("Resolution details.", body)
        self.assertTrue(body.rstrip().endswith("Merged by Codex on the DX Mac mini; reviewed by a person before merge."))
        self.assertEqual([(args[2], args[-1]) for args in comments],
                         [(n, f"Proposed merge for review: {url}") for n in ("19", "31")])

    def test_codex_failure_notifies_at_most_once_even_with_force(self):
        self.args.base = "old-desktop"
        git = self.mock_resolution(resolve.JobError("failure detail must stay local"))
        with patch.object(resolve.Run, "open_issues", return_value=[19]), \
                patch.object(resolve.Run, "gh") as gh:
            self.assertEqual(self.job.apply(), 1)
            self.args.force = True
            with patch.object(resolve, "utc_now", return_value=resolve.utc_now() + timedelta(minutes=1)):
                self.assertEqual(resolve.Run(self.args).apply(), 1)
        gh.assert_called_once_with("issue", "comment", "19", "--repo", resolve.FORK, "--body",
                                   "The automatic merge on the DX Mac mini failed at resolve-iptv; it needs a person."
                                   " Details are in its log on DX.")
        self.assertFalse(any(call.args[:2] == ("worktree", "remove") for call in git.call_args_list))
        self.job.check_and_repair.assert_not_called()

    def test_failed_pair_is_not_retried_or_notified_again(self):
        self.args.base = "old-desktop"
        base, iptv, desktop = (letter * 40 for letter in "abd")
        states = self.root / "state"
        states.mkdir()
        resolve.write_json(states / f"failed-{iptv}-{desktop}.json",
                           {"branch": "sync/resolve-old", "step": "codex", "pr_url": None,
                            "comment_attempts": [1]})
        with patch.object(self.job, "fetch_refs", return_value=(Mock(), base, iptv, desktop)), \
                patch.object(self.job, "gh") as gh, patch.object(resolve, "is_ancestor", return_value=False), \
                patch.object(resolve, "git_command") as work, patch("builtins.print"):
            self.assertEqual(self.job.apply(), 1)
        gh.assert_not_called()
        work.assert_not_called()
        status = resolve.read_json(states / "status.json")
        self.assertEqual((status["outcome"], status["step"], status["branch"]),
                         ("failed", "codex", "sync/resolve-old"))

    def test_desktop_test_retries_once_on_signal_then_continues(self):
        codes = iter((0, 0, -11, 0, 0))
        def fake_command(argv, *args, **kwargs):
            return subprocess.CompletedProcess(argv, next(codes))
        with patch.object(resolve, "command", side_effect=fake_command) as command, patch("builtins.print"):
            self.job.gradle_checks(self.root, {}, 0)
        self.assertEqual([call.args[0][-1] for call in command.call_args_list],
                         [f":composeApp:{task}" for task in (*resolve.CHECKS[:3], "desktopTest", resolve.CHECKS[3])])
        self.assertTrue(self.job.status["desktop_test_retried"])
        self.assertTrue(self.job.status["desktop_test_passed_on_retry"])

    def test_gradle_stops_at_first_non_retryable_failure(self):
        with patch.object(resolve, "command", side_effect=resolve.JobError("failure")) as command:
            with self.assertRaisesRegex(resolve.JobError, "failure"):
                self.job.gradle_checks(self.root, {}, 0)
        command.assert_called_once()
        self.assertEqual(self.job.status["step"], "checkDuplicateStrings")


if __name__ == "__main__":
    unittest.main()
