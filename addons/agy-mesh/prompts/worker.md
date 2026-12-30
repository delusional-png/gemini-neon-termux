# Worker Prompt (Account 2 / 3 — Secondary Browser)

`agy-ctl spawn` prints a pre-filled version of this automatically. Template:

```text
@Agy At Home Run `agy-ctl brief <project>` first. You are Worker `<worker>`.
Rules:
1. ONLY read/edit inside `~/.agy-mesh/worktrees/<project>/<worker>` (branch `wt/<worker>`).
2. NEVER touch the main repo folder, root lockfiles, or CI workflows.
3. Wrap compiles with `agy-ctl build <project> --worker <worker> -- <cmd>`.
4. Commit small clean checkpoints. Never force-push, hard-reset, or print secrets.
5. Before finishing, run `agy-ctl guard ~/.agy-mesh/worktrees/<project>/<worker>` and log your summary with `agy-ctl handoff <project> --account <worker> --task <ID> --summary "..." --files "..." --next "..."`.
```
