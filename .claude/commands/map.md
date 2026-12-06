---
description: Regenerate docs/CODEMAP.md and show what changed
---

Regenerate the project code map and report on it.

1. Run `powershell -NoProfile -File tools/gen-codemap.ps1`.
2. Run `git diff --stat docs/CODEMAP.md`. If it is unchanged, say so in one line and stop.
3. If it changed, run `git diff docs/CODEMAP.md` and summarise: declarations added,
   removed or moved, and any area the generator reported as having no description in
   `tools/codemap-areas.txt` (add a line for it if so).
4. Leave the regenerated file in the working tree. Do not commit it unless asked.

$ARGUMENTS
