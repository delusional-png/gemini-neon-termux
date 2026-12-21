#!/usr/bin/env python3
"""Apply Termux privacy & token-saving patches to Wizhill05/agy-at-home server.py.

Idempotent: safe to re-run after `git pull` on agy-at-home.
"""

import pathlib
import py_compile
import sys

DEFAULT_SERVERS = [
    pathlib.Path(
        "/data/data/com.termux/files/usr/var/lib/proot-distro/containers/ubuntu/home/agy/agy-at-home/server/server.py"
    ),
    pathlib.Path(
        "/data/data/com.termux/files/usr/var/lib/proot-distro/installed-rootfs/ubuntu/home/agy/agy-at-home/server/server.py"
    ),
]
PROOT_SERVER = pathlib.Path("/home/agy/agy-at-home/server/server.py")


def find_server_py() -> pathlib.Path:
    if len(sys.argv) > 1:
        return pathlib.Path(sys.argv[1])
    if PROOT_SERVER.exists():
        return PROOT_SERVER
    for candidate in DEFAULT_SERVERS:
        if candidate.exists():
            return candidate
    sys.exit("Error: Could not find agy-at-home/server/server.py. Pass its path as an argument.")


def patch_server(srv: pathlib.Path) -> None:
    src = srv.read_text(encoding="utf-8")
    applied = []

    # 1. Enforce HIDDEN paths in workspace mode (not only FULL mode)
    old_check = (
        "    elif full != ROOT and not full.startswith(ROOT + os.sep):\n"
        "        raise ValueError(f\"'{path}' is outside the workspace\")"
    )
    new_check = (
        "    else:\n"
        "        if full != ROOT and not full.startswith(ROOT + os.sep):\n"
        "            raise ValueError(f\"'{path}' is outside the workspace\")\n"
        "        if _under(full, HIDDEN):\n"
        "            raise ValueError(f\"'{path}' is protected and not accessible\")"
    )
    if old_check in src:
        src = src.replace(old_check, new_check, 1)
        applied.append("enforce HIDDEN in workspace mode")

    # 2. Android proot compatibility: fallback when bwrap is unavailable
    old_bwrap = 'BWRAP = system_binary("bwrap")'
    new_bwrap = 'BWRAP = None  # Android proot cannot run bubblewrap user namespaces'
    if old_bwrap in src:
        src = src.replace(old_bwrap, new_bwrap, 1)
        applied.append("proot bwrap fallback (BWRAP=None)")

    old_run = (
        "    if FULL:\n"
        "        argv, workdir = full_sandbox_argv(command, resolve(cwd)), None\n"
        "    else:\n"
        "        argv, workdir = sandbox_argv(command), None"
    )
    new_run = (
        "    if BWRAP is None:\n"
        '        argv, workdir = ["/bin/bash", "-lc", command], resolve(cwd)\n'
        "    elif FULL:\n"
        "        argv, workdir = full_sandbox_argv(command, resolve(cwd)), None\n"
        "    else:\n"
        "        argv, workdir = sandbox_argv(command), None"
    )
    if "if BWRAP is None:" not in src and old_run in src:
        src = src.replace(old_run, new_run, 1)
        applied.append("proot bash fallback in run_command")

    # 3. Best-effort proot safety guard for run_command
    guard_marker = "# --- PROOT_SAFETY_GUARD ---"
    guard_anchor = "    timeout_seconds = max(1, min(timeout_seconds, 600))\n"
    if guard_marker not in src and guard_anchor in src:
        guard_block = (
            "    timeout_seconds = max(1, min(timeout_seconds, 600))\n"
            "    # --- PROOT_SAFETY_GUARD ---\n"
            "    _blocked_patterns = [\n"
            r'        r"\brm\s+-[a-zA-Z]*r[a-zA-Z]*f[a-zA-Z]*\s+(/\s*$|/\*|~|\$HOME|/data/data/com\.termux|/sdcard)",' + "\n"
            r'        r"\brm\s+-[a-zA-Z]*f[a-zA-Z]*r[a-zA-Z]*\s+(/\s*$|/\*|~|\$HOME|/data/data/com\.termux|/sdcard)",' + "\n"
            r'        r"(\.ssh|\.gnupg|\.aws|\.android|\.config/gh|gemini-neon-termux/config\.env|ngrok\.yml|passphrase)",' + "\n"
            r'        r"(\bmkfs\b|\bdd\s+if=)",' + "\n"
            "    ]\n"
            "    for _pat in _blocked_patterns:\n"
            "        if re.search(_pat, command):\n"
            '            raise ValueError("Blocked by proot safety guard: command matches a protected path or destructive pattern.")\n'
        )
        src = src.replace(guard_anchor, guard_block, 1)
        applied.append("proot safety guard in run_command")

    # 4. Token-saving caps & compact-output instructions
    replacements = [
        ("MAX_OUTPUT = 30_000", "MAX_OUTPUT = 12_000", "MAX_OUTPUT=12_000"),
        (
            'def list_files(path: str = ".", depth: int = 3) -> str:',
            'def list_files(path: str = ".", depth: int = 2) -> str:',
            "list_files depth=2",
        ),
        ("if len(out) > 1000:", "if len(out) > 200:", "list_files cap=200"),
        (
            "def read_file(path: str, offset: int = 1, limit: int = 2000) -> str:",
            "def read_file(path: str, offset: int = 1, limit: int = 300) -> str:",
            "read_file limit=300",
        ),
        (
            'def search(pattern: str, path: str = ".", file_glob: str = "*", max_results: int = 200) -> str:',
            'def search(pattern: str, path: str = ".", file_glob: str = "*", max_results: int = 50) -> str:',
            "search max_results=50",
        ),
        (
            '+ " Prefer edit_file for small changes and read a file before editing it."',
            '+ " Prefer edit_file for small changes and read a file before editing it. Keep tool outputs compact: use search or targeted offset/limit reads, pipe verbose shell output through head/tail/grep, and avoid dumping full logs or large files."',
            "compact-output instructions",
        ),
    ]

    for old, new, label in replacements:
        if old in src:
            src = src.replace(old, new, 1)
            applied.append(label)

    srv.write_text(src, encoding="utf-8")
    py_compile.compile(str(srv), doraise=True)

    if applied:
        print(f"Patched {srv}:")
        for item in applied:
            print(f"  + {item}")
    else:
        print(f"Already up to date: {srv}")
    print("Syntax check passed.")


if __name__ == "__main__":
    patch_server(find_server_py())
