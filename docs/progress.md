# Progress

Step IDs from `development-steps.md`. ✓ done · ~ partly · ⏸ waiting for user · – skipped

## Phase 0 — Setup
| ID | Status | Note |
|---|---|---|
| 0.1 | ✓ | Isolated env at `C:\Users\giorg\lelaps-env` (JDK 21, SDK, AVDs api29 + api36). See `docs/dev-env.md`. |
| 0.2 | ✓ | git repo, GPL-3.0, README. |
| 0.3 | ✓ | Gradle 9.9, AGP 9.5.1, Kotlin 2.4.21, all modules. `assembleDebug` passes. |
| 0.4 | ~ | ktlint + Android Lint on. detekt not added: detekt 1.23 does not support Kotlin 2.4; detekt 2 is still alpha. Add when stable. |
| 0.5 | ~ | `.github/workflows/ci.yml` written. Runs after first push to GitHub. |
| 0.6 | ✓ | `CLAUDE.md`. |
| 0.7 | – | quiet-output hook not installed (changes Claude settings; ask user). |
