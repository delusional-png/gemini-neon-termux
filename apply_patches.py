#!/usr/bin/env python3
"""Apply Termux privacy & token-saving patches to Wizhill05/agy-at-home server.py.

Idempotent: safe to re-run after `git pull` on agy-at-home.
"""

import pathlib
import py_compile
import sys

DEFAULT_SERVER = pathlib.Path(
    "/data/data/com.termux/files/usr/var/lib/proot-distro/installed-rootfs/ubuntu/home/agy/agy-at-home/server/server.py"
)
PROOT_SERVER = pathlib.Path("/home/agy/agy-at-home/server/server.py")


def find_server_py() -> pathlib.Path:
    if len(sys.argv) > 1:
        return pathlib.Path(sys.argv[1])
    if PROOT_SERVER.exists():
        return PROOT_SERVER
    if DEFAULT_SERVER.exists():
        return DEFAULT_SERVER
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

    # 2. Token-saving caps & compact-output instructions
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
