# Optional Add-on: `agy-mesh` (Multi-Account Shared Memory & Worktrees)

> **100% Optional:** `gemini-neon-termux` does **not** install or enable this add-on automatically. Your normal single-account Termux workflow works identically without it. Install this only if and when you want to use multiple Gemini accounts on the same project.

---

## 1. What It Does (In Plain English)

When you connect two or more Gemini accounts to your single `agy-start` MCP server, they can all see the same Termux files—but they **don't share chat memory**, and two accounts editing the same folder at once can overwrite each other's files or trigger two heavy builds that crash Termux (OOM).

`agy-mesh` adds a single lightweight command (`agy-ctl`) with **zero external dependencies** (pure Python 3 stdlib + `git`, **0 MB background RAM**) that solves all four problems:

| Problem | How `agy-ctl` Solves It |
| :--- | :--- |
| **No shared memory across accounts** | Stores tiny Markdown files (`MEMORY.md`, `BOARD.md`, `HANDOFF.md`, `DECISIONS.md`) in `~/.agy-mesh/projects/<repo>/`. Any account runs `agy-ctl brief <repo>` to catch up in **1 tool call**. |
| **File & Git conflicts between accounts** | `agy-ctl spawn` gives Account 2 its own isolated `git worktree` folder and branch (sharing `.git` history so it uses minimal disk space) and creates a daily `backup/pre-session-YYYYMMDD` tag first. |
| **Simultaneous builds spiking RAM** | `agy-ctl build` wraps compiles in a global `flock` (`build.lock`) so only one heavy build runs at a time. |
| **Accidental secret leaks or messy merges** | `agy-ctl guard` scans for `.env`, keystores, private keys, and tokens before `agy-ctl merge` merges cleanly with `--no-ff` and removes the temporary worktree. |

---

## 2. How It Works Under the Hood

1. **One MCP bridge (`agy-start`):** Every Gemini account connects to your same static `https://<your-domain>/mcp` URL. No extra `ngrok` tunnels, no headless browsers, no background daemons.
2. **Works identically in both `proot` and `--native` modes:** `agy-ctl` automatically resolves the same shared `~/.agy-mesh` folder from both native Termux and Ubuntu `proot`.
3. **Race-free writes:** Every update to shared Markdown files uses `fcntl.flock` + atomic file replacement (`os.replace`) so parallel accounts never corrupt notes.

---

## 3. Optional Installation (1 Command)

Run this in Termux **only when you want to enable `agy-ctl`**:

```bash
cd ~/gemini-neon-termux/addons/agy-mesh
chmod +x install.sh
./install.sh
```

**What this does:**
* Copies `agy-ctl` to `$PREFIX/bin/agy-ctl` (native Termux) and `/usr/local/bin/agy-ctl` (Ubuntu `proot`).
* Creates `~/.agy-mesh/` with private `700` permissions.
* Runs `agy-ctl doctor` to verify everything is healthy.
* **Does NOT** touch your `config.env`, OAuth tokens, NativeForge, or live MCP session.

*(Optional)* If you want Gemini to automatically see a 1-line hint about `agy-ctl` in every chat, you can add `MESH_MODE=1` to `~/.config/gemini-neon-termux/config.env` and restart MCP. Leaving it unset (`0`) keeps your exact default prompt.

---

## 4. Simple Step-by-Step Usage

You don't even have to type these in Termux—you can ask Gemini (`@Agy At Home`) to run them for you.

### A. Register a Project (Once per Repo)
```bash
agy-ctl init ~/your-repo
```
*Creates the shared memory folder for `your-repo` and a `backup/pre-session-YYYYMMDD` git tag.*

### B. Quota Relay (Switch Accounts Mid-Task in 5 Seconds)
1. **In Account 1 (before switching):**
   ```bash
   agy-ctl handoff your-repo --account A --task T1 --status wip \
     --summary "Finished parser fix" --files "src/parser.py" --next "Run unit tests"
   ```
   *(Add `--sync-home` if you also want it mirrored to `~/HANDOFF.md`.)*
2. **In Account 2 (new browser tab):**
   > `@Agy At Home Run agy-ctl brief your-repo and continue from the latest handoff.`

### C. Parallel Workers (2 Accounts Working Simultaneously)
1. **Spawn an isolated worktree for Account 2:**
   ```bash
   agy-ctl spawn your-repo acc2 --task "Add unit tests"
   ```
   This prints a ready-to-paste starter prompt with Account 2's exact isolated folder and branch.
2. **Run RAM-safe builds from either account:**
   ```bash
   agy-ctl build your-repo -- ./gradlew assembleDebug
   agy-ctl build your-repo --worker acc2 -- pytest
   ```
3. **Check for secrets, merge cleanly, and delete the temporary worktree:**
   ```bash
   agy-ctl guard ~/.agy-mesh/worktrees/your-repo/acc2
   agy-ctl merge your-repo acc2
   ```

### D. Copy-Paste Prompt Templates
Ready-to-use prompts are included in `prompts/`:
* `prompts/commander.md` — Main account (Account A)
* `prompts/worker.md` — Secondary parallel account (Account B/C)
* `prompts/relay.md` — Instant quota handoff

---

## 5. Command Quick Reference

| Command | Purpose |
| :--- | :--- |
| `agy-ctl init <repo>` | Register a repo and create a daily backup tag |
| `agy-ctl brief [proj]` | 1-call context digest (`MEMORY` + `BOARD` + `HANDOFF` + `DECISIONS` + git status) |
| `agy-ctl spawn <proj> <worker>` | Create isolated `git worktree` + print Worker starter prompt |
| `agy-ctl handoff <proj> ...` | Atomically append a checkpoint to `HANDOFF.md` |
| `agy-ctl decide <proj> ...` | Record an architecture decision in `DECISIONS.md` |
| `agy-ctl remember <proj> ...` | Pin a permanent project fact to `MEMORY.md` |
| `agy-ctl task-add / task-set` | Track tasks on `BOARD.md` |
| `agy-ctl build <proj> -- <cmd>` | Run a build behind the global RAM-safe `flock` (`--nowait` fails fast) |
| `agy-ctl guard <path>` | Scan staged/unstaged/untracked files for secrets & keystores |
| `agy-ctl merge <proj> <worker>` | Guard, merge `--no-ff`, log handoff, and remove worktree |
| `agy-ctl clean <proj> <worker>` | Discard a worktree without merging |
| `agy-ctl dispatch <proj> <worker>` | Optional: run `opencode` in the background inside a worktree |
| `agy-ctl status` / `doctor` | Check health, active worktrees, and RAM build lock |

---

## 6. Clean Uninstall (Anytime)

To remove `agy-ctl` from Termux and Ubuntu `proot` without touching your git repos or MCP server:

```bash
cd ~/gemini-neon-termux/addons/agy-mesh
chmod +x uninstall.sh
./uninstall.sh
```
*(Pass `./uninstall.sh --purge` if you also want to delete `~/.agy-mesh` notes.)*
