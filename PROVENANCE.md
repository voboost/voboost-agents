# Baseline provenance

This repository baseline was created from the current dirty working tree of `/Users/vitaly/voboost/voboost` without Git history migration.

Snapshot time: `2026-09-05T18:38:06Z`
Source origin: `git@github.com:voboost/voboost.git`
Source branch: `main`
Source HEAD: `a79b951f18dbcf2bf61fd8fd3f9abe121d7da603`
Source status SHA-256: `a7cd5c81c15ea05e3ee0de33f0270a5b3c608c94338beb93e5631b39e631adf8`
Source tracked diff SHA-256: `f31ac0f2b1f6770a7a632a62ca7a463a895af65f42d20ea4a7925be7747b4844`
Source staged diff SHA-256: `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855`
Target source inventory: `849` files
Target source inventory SHA-256: `4a6330c407474f2dcb9e23a699923a9922a1cdea775ea921f3e5ea5b02da544e`

The target inventory digest is produced by `tools/provenance-inventory.sh`. The script hashes each relative path returned by zero-delimited `rg --files`, sorts paths with `LC_ALL=C`, hashes the resulting `SHA-256  relative-path` records, and excludes generated `build/`, `.gradle/`, and this self-referential `PROVENANCE.md`.

The independent recovery snapshot is `/Users/vitaly/voboost/bak7`. The baseline imported the current agent and reflection sources and tests, compile-only OEM APIs, launcher/Settings/systemservice fixtures, direct agent OpenSpec capabilities, Gradle wrapper and dependency-verification metadata, release profile, licenses, and AgentEntry ABI source. It then applied the approved target-layout, target-DEX/catalog, signing, and fail-closed Settings surface changes in this new directory only.

Build outputs and reproducible caches were not imported. The original `voboost/agents`, `voboost/reflect`, `voboost/ui`, `voboost/ui-res`, and `voboost/stubs` trees remain authoritative recovery inputs and were not modified or removed by this lane.
