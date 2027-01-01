# CLAUDE.md

Before a pull request, or before you say work is done: follow `.claude/skills/verify/SKILL.md`.

When you change the consolidation code (`no.law.amendment.Consolidator`, `Consolidate`, `ConsolidateAll`,
`LawEditor`, `InstructionReader`, `AnnouncementReader`), run `tools/consolidate-all.sh` and commit the updated
`konsolidert/` in the same PR, or a follow-up. The output is deterministic, so the git diff shows exactly what
changed. See README.md "Consolidated laws" for details.
