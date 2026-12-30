#!/usr/bin/env python3
"""Automated end-to-end, concurrency, and patch-regression audit suite for gemini-neon-termux."""

from __future__ import annotations

import concurrent.futures
import os
import re
import subprocess
import sys
import tempfile
import time
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
REPO_ROOT = ROOT.parent.parent
CTL = ROOT / "agy-ctl"
PATCHER = REPO_ROOT / "apply_patches.py"


class AgyMeshAuditTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory(prefix="gnt_mesh_test_")
        self.base = Path(self.tmp.name)
        self.mesh_home = self.base / "mesh_home"
        self.repo = self.base / "demo-repo"
        self.repo.mkdir()

        self.env = os.environ.copy()
        self.env["AGY_MESH_HOME"] = str(self.mesh_home)

        self._git(self.repo, ["init", "-b", "main"])
        self._git(self.repo, ["config", "user.email", "test@example.com"])
        self._git(self.repo, ["config", "user.name", "Test User"])
        (self.repo / "README.md").write_text("# Demo\n", encoding="utf-8")
        self._git(self.repo, ["add", "README.md"])
        self._git(self.repo, ["commit", "-m", "init"])

    def tearDown(self) -> None:
        self.tmp.cleanup()

    def _git(self, cwd: Path, args: list[str]) -> subprocess.CompletedProcess[str]:
        return subprocess.run(["git", "-C", str(cwd), *args], text=True, capture_output=True, check=True)

    def _ctl(
        self,
        args: list[str],
        check: bool = True,
        cwd: Path | None = None,
        env: dict[str, str] | None = None,
    ) -> subprocess.CompletedProcess[str]:
        return subprocess.run(
            [sys.executable, str(CTL), *args],
            env=env or self.env,
            cwd=str(cwd) if cwd else None,
            text=True,
            capture_output=True,
            check=check,
        )

    def test_full_lifecycle_and_guard_and_merge(self) -> None:
        res = self._ctl(["init", str(self.repo)])
        self.assertIn("Initialized project 'demo-repo'", res.stdout)
        tags = self._git(self.repo, ["tag", "-l"]).stdout
        self.assertIn("backup/pre-session-", tags)

        self._ctl(["remember", "demo-repo", "--note", "Always use Python 3 stdlib"])
        self._ctl(["decide", "demo-repo", "--account", "A", "--title", "Use flock", "--why", "Prevents OOM builds"])
        self._ctl(["task-add", "demo-repo", "--id", "T1", "--owner", "A", "--title", "Core setup"])
        self._ctl(["task-set", "demo-repo", "--id", "T1", "--status", "done"])

        sp = self._ctl(["spawn", "demo-repo", "acc2", "--task", "Add module B"])
        wt_path = self.mesh_home / "worktrees" / "demo-repo" / "acc2"
        self.assertTrue(wt_path.is_dir())
        self.assertIn("Copy-paste starter prompt", sp.stdout)

        # Guard catches secrets & forbidden files
        (wt_path / ".env").write_text("SECRET=1\n", encoding="utf-8")
        fake_gh = "ghp_" + "1234567890abcdefghij1234567890abcd"
        (wt_path / "leak.py").write_text(f"TOK = '{fake_gh}'\n", encoding="utf-8")
        bad = self._ctl(["guard", str(wt_path)], check=False)
        self.assertEqual(bad.returncode, 2)
        self.assertIn("forbidden file", bad.stdout)
        self.assertIn("GitHub Classic Token", bad.stdout)

        (wt_path / ".env").unlink()
        (wt_path / "leak.py").unlink()
        (wt_path / "feature_b.txt").write_text("hello from acc2\n", encoding="utf-8")
        ok = self._ctl(["guard", str(wt_path)])
        self.assertIn("GUARD OK", ok.stdout)

        self._git(wt_path, ["add", "feature_b.txt"])
        self._git(wt_path, ["commit", "-m", "feat: add feature_b"])

        self._ctl([
            "handoff", "demo-repo",
            "--account", "acc2",
            "--task", "T2",
            "--summary", "Implemented feature_b.txt",
            "--files", "feature_b.txt",
            "--next", "Merge acc2 into main",
        ])

        # Auto-detect project from inside worktree + compact status
        brief = self._ctl(["brief"], cwd=wt_path).stdout
        self.assertIn("Always use Python 3 stdlib", brief)
        self.assertIn("Use flock", brief)
        self.assertIn("Implemented feature_b.txt", brief)

        compact = self._ctl(["status", "--compact"]).stdout
        self.assertIn("1 project(s), 1 active worktree(s)", compact)

        # Token cap check
        capped = self._ctl(["brief", "demo-repo", "--max-chars", "180"]).stdout
        self.assertIn("truncated", capped)

        self._ctl(["merge", "demo-repo", "acc2"])
        self.assertTrue((self.repo / "feature_b.txt").exists())
        self.assertFalse(wt_path.exists())

    def test_workspace_shared_hub_resolution(self) -> None:
        ws_env = os.environ.copy()
        ws_env.pop("AGY_MESH_HOME", None)
        ws_env["WORKSPACE"] = str(self.base)
        res = self._ctl(["init", str(self.repo)], env=ws_env)
        self.assertIn(str(self.base / ".agy-mesh" / "projects" / "demo-repo"), res.stdout)

    def test_concurrent_handoffs_no_data_loss(self) -> None:
        self._ctl(["init", str(self.repo)])

        def post(i: int) -> None:
            self._ctl([
                "handoff", "demo-repo",
                "--account", f"acc{i}",
                "--task", f"T{i}",
                "--summary", f"Parallel entry #{i}",
            ])

        with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
            futs = [pool.submit(post, i) for i in range(12)]
            for f in futs:
                f.result()

        text = (self.mesh_home / "projects" / "demo-repo" / "HANDOFF.md").read_text(encoding="utf-8")
        for i in range(12):
            self.assertIn(f"Parallel entry #{i}", text)

    def test_ram_build_lock_contention(self) -> None:
        self._ctl(["init", str(self.repo)])
        p1 = subprocess.Popen(
            [sys.executable, str(CTL), "build", "demo-repo", "--", sys.executable, "-c", "import time; time.sleep(1.5)"],
            env=self.env,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        try:
            time.sleep(0.35)
            p2 = self._ctl(
                ["build", "demo-repo", "--nowait", "--", sys.executable, "-c", "print('ok')"],
                check=False,
            )
            self.assertNotEqual(p2.returncode, 0)
            self.assertIn("BUSY", p2.stderr + p2.stdout)
        finally:
            p1.wait(timeout=10)
            if p1.stdout:
                p1.stdout.close()
            if p1.stderr:
                p1.stderr.close()
        self.assertEqual(p1.returncode, 0)

        p3 = self._ctl(["build", "demo-repo", "--nowait", "--", sys.executable, "-c", "print('clean')"])
        self.assertIn("clean", p3.stdout)

    def test_clean_unmerged_worker_and_secret_blocked_in_handoff(self) -> None:
        self._ctl(["init", str(self.repo)])
        self._ctl(["spawn", "demo-repo", "scratch"])
        wt_path = self.mesh_home / "worktrees" / "demo-repo" / "scratch"
        self.assertTrue(wt_path.exists())

        fake_google = "AIza" + "SyA1234567890123456789012345678901"
        bad_h = self._ctl(
            ["handoff", "demo-repo", "--account", "A", "--task", "T1", "--summary", f"key {fake_google}"],
            check=False,
        )
        self.assertNotEqual(bad_h.returncode, 0)
        self.assertIn("secret pattern detected", bad_h.stderr + bad_h.stdout)

        self._ctl(["clean", "demo-repo", "scratch", "--delete-branch", "--force"])
        self.assertFalse(wt_path.exists())

    def test_apply_patches_idempotent_and_scoped_guard_v4(self) -> None:
        mock_srv = self.base / "mock_server.py"
        mock_srv.write_text(
            "import os, re\n"
            "ROOT = '/tmp'\n"
            "HIDDEN = []\n"
            "FULL = False\n"
            "MAX_OUTPUT = 30_000\n"
            'BWRAP = system_binary("bwrap")\n'
            'INSTR = "base"\n'
            'INSTR = INSTR + " Prefer edit_file for small changes and read a file before editing it."\n'
            'def _under(a, b): return False\n'
            'def resolve(p): return p\n'
            'def check_path(full, path):\n'
            '    if FULL:\n'
            '        pass\n'
            '    elif full != ROOT and not full.startswith(ROOT + os.sep):\n'
            '        raise ValueError(f"\'{path}\' is outside the workspace")\n'
            'def list_files(path: str = ".", depth: int = 3) -> str:\n'
            '    out = []\n'
            '    if len(out) > 1000:\n'
            '        pass\n'
            '    return ""\n'
            'def read_file(path: str, offset: int = 1, limit: int = 2000) -> str:\n'
            '    return ""\n'
            'def search(pattern: str, path: str = ".", file_glob: str = "*", max_results: int = 200) -> str:\n'
            '    return ""\n'
            'def run_command(command: str, cwd: str = ".", timeout_seconds: int = 60):\n'
            '    timeout_seconds = max(1, min(timeout_seconds, 600))\n'
            '    if FULL:\n'
            '        argv, workdir = full_sandbox_argv(command, resolve(cwd)), None\n'
            '    else:\n'
            '        argv, workdir = sandbox_argv(command), None\n'
            '    return argv, workdir\n'
            'def main():\n'
            '    cfg = dict(session_idle_timeout=3 * 24 * 3600,)\n'
            '    uvicorn.run(logged, host="127.0.0.1", port=PORT, log_level="info", proxy_headers=True)\n',
            encoding="utf-8",
        )

        # First patch pass
        r1 = subprocess.run([sys.executable, str(PATCHER), str(mock_srv)], text=True, capture_output=True, check=True)
        self.assertIn("Syntax check passed.", r1.stdout)
        patched = mock_srv.read_text(encoding="utf-8")
        self.assertIn("PROOT_SAFETY_GUARD_V4", patched)
        self.assertIn("MESH_MODE", patched)
        self.assertIn("HANDOFF_MODE", patched)
        self.assertIn("agy-at-home/passphrase", patched)
        self.assertIn("STALE_SESSION_RESURRECTION", patched)

        # Second patch pass must be idempotent
        r2 = subprocess.run([sys.executable, str(PATCHER), str(mock_srv)], text=True, capture_output=True, check=True)
        self.assertIn("Already up to date", r2.stdout)

        # Verify scoped regex allows harmless word 'passphrase' but blocks credential file path
        m = re.search(r'r"\(\\\.ssh[^"]+"', patched)
        self.assertIsNotNone(m)
        pat_str = m.group(0)[2:-1]
        self.assertIsNone(re.search(pat_str, "git grep -n passphrase README.md"))
        self.assertIsNotNone(re.search(pat_str, "cat ~/.local/state/agy-at-home/passphrase"))
        self.assertIsNotNone(re.search(pat_str, "cat /home/agy/agy-at-home/passphrase"))

    def test_status_json_output(self) -> None:
        import json
        self._ctl(["init", str(self.repo)])
        self._ctl(["task-add", "demo-repo", "--id", "T1", "--owner", "A", "--title", "First task", "--status", "done"])
        self._ctl(["task-add", "demo-repo", "--id", "T2", "--owner", "B", "--title", "Second task", "--status", "doing"])
        self._ctl(["spawn", "demo-repo", "acc2"])
        res = self._ctl(["status", "--json"])
        data = json.loads(res.stdout)
        self.assertIn(data["state"], ("ONLINE", "PAUSED", "OFFLINE"))
        self.assertEqual(len(data["projects"]), 1)
        proj = data["projects"][0]
        self.assertEqual(proj["name"], "demo-repo")
        self.assertEqual(proj["tasks_total"], 2)
        self.assertEqual(proj["tasks_done"], 1)
        self.assertEqual(len(proj["workers"]), 1)
        self.assertEqual(proj["workers"][0]["name"], "acc2")


if __name__ == "__main__":
    unittest.main(verbosity=2)
