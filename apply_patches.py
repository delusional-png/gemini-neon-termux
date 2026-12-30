#!/usr/bin/env python3
"""Apply Termux privacy, native-mode, and token-saving patches to Wizhill05/agy-at-home server.py.

Idempotent: safe to re-run after `git pull` on agy-at-home or across upgrades from v1/v2 guards.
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
    pathlib.Path.home() / ".local/share/gemini-neon-termux/agy-at-home/server/server.py",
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

    # 2. Android proot & native Termux compatibility: fallback when bwrap is unavailable
    old_bwrap = 'BWRAP = system_binary("bwrap")'
    new_bwrap = 'BWRAP = None  # Android proot/Termux cannot run bubblewrap user namespaces'
    if old_bwrap in src:
        src = src.replace(old_bwrap, new_bwrap, 1)
        applied.append("Android bwrap fallback (BWRAP=None)")

    old_run = (
        "    if FULL:\n"
        "        argv, workdir = full_sandbox_argv(command, resolve(cwd)), None\n"
        "    else:\n"
        "        argv, workdir = sandbox_argv(command), None"
    )
    old_proot_run = (
        "    if BWRAP is None:\n"
        '        argv, workdir = ["/bin/bash", "-lc", command], resolve(cwd)'
    )
    new_bash_branch = (
        "    if BWRAP is None:\n"
        '        _prefix = os.environ.get("PREFIX", "")\n'
        '        _bash = os.path.join(_prefix, "bin", "bash") if _prefix else ""\n'
        '        if not (_bash and os.path.exists(_bash)):\n'
        '            _bash = "/bin/bash"\n'
        '        argv, workdir = [_bash, "-lc", command], resolve(cwd)'
    )
    new_run = (
        new_bash_branch + "\n"
        "    elif FULL:\n"
        "        argv, workdir = full_sandbox_argv(command, resolve(cwd)), None\n"
        "    else:\n"
        "        argv, workdir = sandbox_argv(command), None"
    )
    if old_proot_run in src:
        src = src.replace(old_proot_run, new_bash_branch, 1)
        applied.append("upgrade bash fallback for native Termux ($PREFIX/bin/bash)")
    elif "if BWRAP is None:" not in src and old_run in src:
        src = src.replace(old_run, new_run, 1)
        applied.append("Android bash fallback in run_command ($PREFIX/bin/bash)")

    # 3. Best-effort safety guard v4 (proot + native Termux $PREFIX/pkg protection + scoped passphrase path + AGY_AT_HOME_HIDDEN sync)
    guard_v1_marker = "# --- PROOT_SAFETY_GUARD ---"
    guard_v2_marker = "# --- PROOT_SAFETY_GUARD_V2 ---"
    guard_v3_marker = "# --- PROOT_SAFETY_GUARD_V3 ---"
    guard_v4_marker = "# --- PROOT_SAFETY_GUARD_V4 ---"
    guard_anchor = "    timeout_seconds = max(1, min(timeout_seconds, 600))\n"
    guard_v4_block = (
        "    timeout_seconds = max(1, min(timeout_seconds, 600))\n"
        "    # --- PROOT_SAFETY_GUARD_V4 ---\n"
        "    _blocked_patterns = [\n"
        r'        r"\brm\s+-[a-zA-Z]*r[a-zA-Z]*f[a-zA-Z]*\s+(/\s*$|/\*|~|\$HOME|/data/data/com\.termux|/sdcard)",' + "\n"
        r'        r"\brm\s+-[a-zA-Z]*f[a-zA-Z]*r[a-zA-Z]*\s+(/\s*$|/\*|~|\$HOME|/data/data/com\.termux|/sdcard)",' + "\n"
        r'        r"\brm\s+[^\n]*(\$PREFIX|\$\{PREFIX\}|/data/data/com\.termux/files/usr)",' + "\n"
        r'        r">\s*[^\s]*(\$PREFIX|\$\{PREFIX\}|/data/data/com\.termux/files/usr)",' + "\n"
        r'        r"\b(pkg|apt|apt-get|dpkg)\s+(uninstall|remove|purge|autoremove|--remove|--purge|-r\b|-P\b)",' + "\n"
        r'        r"\btermux-reset\b",' + "\n"
        r'        r"(\.ssh|\.gnupg|\.aws|\.android|\.config/gh|gemini-neon-termux/config\.env|\.local/share/gemini-neon-termux|\.local/state/agy-at-home|ngrok\.yml|agy-at-home/passphrase)",' + "\n"
        r'        r"(\bmkfs\b|\bdd\s+if=)",' + "\n"
        "    ]\n"
        '    if os.environ.get("NATIVE_ALLOW_PKG_INSTALL", "1") == "0":\n'
        r'        _blocked_patterns.append(r"\b(pkg|apt|apt-get)\s+(install|upgrade|full-upgrade|reinstall)\b")' + "\n"
        "    for _pat in _blocked_patterns:\n"
        "        if re.search(_pat, command):\n"
        '            raise ValueError("Blocked by Termux safety guard: command matches a protected path or destructive pattern.")\n'
        '    for _hp in os.environ.get("AGY_AT_HOME_HIDDEN", "").split(":"):\n'
        "        _hp = _hp.strip()\n"
        "        if not _hp:\n"
        "            continue\n"
        "        _rel = os.path.relpath(_hp, ROOT) if _hp.startswith(ROOT + os.sep) else None\n"
        "        if _hp in command or (_rel and _rel != '.' and re.search(r'(^|[\\s/\"\\'])' + re.escape(_rel) + r'($|[\\s/\"\\'])', command)):\n"
        '            raise ValueError("Blocked by Termux safety guard: command references a protected hidden folder.")\n'
    )
    if guard_v4_marker not in src:
        if guard_v3_marker in src and guard_anchor in src:
            start_idx = src.index(guard_anchor)
            end_marker = 'raise ValueError("Blocked by Termux safety guard: command references a protected hidden folder.")\n'
            if end_marker in src[start_idx:]:
                end_idx = src.index(end_marker, start_idx) + len(end_marker)
                src = src[:start_idx] + guard_v4_block + src[end_idx:]
                applied.append("Termux safety guard v4 (upgraded from v3; scoped passphrase path)")
        elif guard_v2_marker in src and guard_anchor in src:
            start_idx = src.index(guard_anchor)
            end_marker = 'raise ValueError("Blocked by proot safety guard: command references a protected hidden folder.")\n'
            if end_marker in src[start_idx:]:
                end_idx = src.index(end_marker, start_idx) + len(end_marker)
                src = src[:start_idx] + guard_v4_block + src[end_idx:]
                applied.append("Termux safety guard v4 (upgraded from v2; blocks pkg uninstall & $PREFIX writes)")
        elif guard_v1_marker in src and guard_anchor in src:
            start_idx = src.index(guard_anchor)
            end_marker = 'raise ValueError("Blocked by proot safety guard: command matches a protected path or destructive pattern.")\n'
            if end_marker in src[start_idx:]:
                end_idx = src.index(end_marker, start_idx) + len(end_marker)
                src = src[:start_idx] + guard_v4_block + src[end_idx:]
                applied.append("Termux safety guard v4 (upgraded from v1; blocks pkg uninstall & $PREFIX writes)")
        elif guard_anchor in src:
            src = src.replace(guard_anchor, guard_v4_block, 1)
            applied.append("Termux safety guard v4 (synced with AGY_AT_HOME_HIDDEN, blocks pkg uninstall & $PREFIX writes)")

    # 4. Token-saving caps & compact-output + opt-in HANDOFF_MODE / MESH_MODE instructions
    compact_instr = (
        '+ " Prefer edit_file for small changes and read a file before editing it. Keep tool outputs compact: use search or targeted offset/limit reads, pipe verbose shell output through head/tail/grep, and avoid dumping full logs or large files."'
    )
    handoff_suffix = (
        ' + (" After major milestones or before ending a long session, keep a concise HANDOFF.md in the workspace root (repo, branch, changes, next step) so another chat or account can resume seamlessly." if os.environ.get("HANDOFF_MODE") == "1" else "")'
    )
    mesh_suffix = (
        ' + (" For multi-account shared memory and RAM-safe builds, run `agy-ctl brief` to sync context, wrap heavy compiles in `agy-ctl build`, and log checkpoints with `agy-ctl handoff`." if os.environ.get("MESH_MODE") == "1" else "")'
    )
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
            compact_instr + handoff_suffix + mesh_suffix,
            "compact-output + opt-in HANDOFF_MODE / MESH_MODE instructions",
        ),
    ]

    for old, new, label in replacements:
        if old in src:
            src = src.replace(old, new, 1)
            applied.append(label)

    if 'HANDOFF_MODE' not in src and compact_instr in src:
        src = src.replace(compact_instr, compact_instr + handoff_suffix, 1)
        applied.append("opt-in HANDOFF_MODE instruction")
    if 'MESH_MODE' not in src and handoff_suffix in src:
        src = src.replace(handoff_suffix, handoff_suffix + mesh_suffix, 1)
        applied.append("opt-in MESH_MODE instruction")

    # 5. Keep-alive tuning behind ngrok (uvicorn default is 5s, causing frequent mid-chat resets)
    old_uv = 'uvicorn.run(logged, host="127.0.0.1", port=PORT, log_level="info", proxy_headers=True)'
    new_uv = 'uvicorn.run(logged, host="127.0.0.1", port=PORT, log_level="info", proxy_headers=True, timeout_keep_alive=75)'
    if old_uv in src:
        src = src.replace(old_uv, new_uv, 1)
        applied.append("uvicorn timeout_keep_alive=75")

    # 6. Never expire idle sessions (prevents 404 -> 401 reconnect spiral in Gemini)
    old_to = "session_idle_timeout=3 * 24 * 3600,"
    new_to = "session_idle_timeout=None,"
    if old_to in src:
        src = src.replace(old_to, new_to, 1)
        applied.append("session_idle_timeout=None")

    # 7. Resurrect missing authenticated sessions instead of returning 404 (fixes Gemini 404 -> 401 drop)
    res_marker = "# --- STALE_SESSION_RESURRECTION ---"
    res_code = (
        "    # --- STALE_SESSION_RESURRECTION ---\n"
        "    def _install_stale_session_resurrection() -> None:\n"
        "        import inspect\n"
        "        from mcp.server.streamable_http_manager import StreamableHTTPSessionManager\n"
        "        from starlette.requests import Request\n"
        "        from starlette.responses import Response\n"
        "        if getattr(StreamableHTTPSessionManager._handle_stateful_request, '_agy_resurrect_patched', False):\n"
        "            return\n"
        "        _orig = StreamableHTTPSessionManager._handle_stateful_request\n"
        "        _stateless_params = len(inspect.signature(StreamableHTTPSessionManager._handle_stateless_request).parameters)\n"
        "        _sid_hdr = 'mcp-session-id'\n"
        "        _sid_hdr_b = b'mcp-session-id'\n"
        "        async def _resurrect_stateful(self, scope, receive, send):\n"
        "            req = Request(scope, receive)\n"
        "            sid = req.headers.get(_sid_hdr)\n"
        "            if sid is not None and sid not in self._server_instances and scope.get('user') is not None:\n"
        "                method = scope.get('method', '')\n"
        "                if method == 'POST':\n"
        "                    print(f'[session] resurrecting missing session {sid[:8]} via stateless fallback', flush=True)\n"
        "                    inner_scope = dict(scope)\n"
        "                    inner_scope['headers'] = [(k, v) for k, v in scope.get('headers', []) if k.lower() != _sid_hdr_b]\n"
        "                    sid_bytes = sid.encode()\n"
        "                    async def _send_with_sid(message):\n"
        "                        if message.get('type') == 'http.response.start':\n"
        "                            hdrs = list(message.get('headers', []))\n"
        "                            if not any(k.lower() == _sid_hdr_b for k, _ in hdrs):\n"
        "                                hdrs.append((_sid_hdr_b, sid_bytes))\n"
        "                            message = {**message, 'headers': hdrs}\n"
        "                        await send(message)\n"
        "                    if _stateless_params >= 5:\n"
        "                        proto = req.headers.get('mcp-protocol-version')\n"
        "                        await self._handle_stateless_request(proto, inner_scope, receive, _send_with_sid)\n"
        "                    else:\n"
        "                        await self._handle_stateless_request(inner_scope, receive, _send_with_sid)\n"
        "                    return\n"
        "                if method == 'DELETE':\n"
        "                    await Response(status_code=200)(scope, receive, send)\n"
        "                    return\n"
        "            await _orig(self, scope, receive, send)\n"
        "        _resurrect_stateful._agy_resurrect_patched = True\n"
        "        StreamableHTTPSessionManager._handle_stateful_request = _resurrect_stateful\n"
        "    _install_stale_session_resurrection()\n"
    )
    if res_marker not in src and "    uvicorn.run(" in src:
        src = src.replace("    uvicorn.run(", res_code + "\n    uvicorn.run(", 1)
        applied.append("stale-session resurrection (no 404 -> 401 drops)")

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
