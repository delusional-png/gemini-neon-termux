# Quota Relay Prompt (Instant Account Switch)

When Account A hits a rate limit or gets too long:
1. In Account A, run one final handoff:
   ```text
   @Agy At Home commit a WIP snapshot and run `agy-ctl handoff <project> --account A --task <ID> --status wip --summary "..." --files "..." --next "..." --sync-home`.
   ```
2. Open Account B and paste:
   ```text
   @Agy At Home Run `agy-ctl brief <project>` and continue from the latest HANDOFF entry without re-explaining everything. Verify `git status` before editing and keep the same guardrails.
   ```
