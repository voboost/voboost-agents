# Add an unregistered SystemUI locale guard prototype

## Why

The retained A11 clock source replaces every non-Chinese process default with English, including Russian. The original A9 clock bytecode lacks that override.

## What Changes

- Add one standalone structurally probed reversible owner-local guard and focused tests.
- Preserve the exact method-absent branch and keep delivery unregistered.

## Impact

No agent dispatch, metadata, Gradle, resource admission, root owner or policy change.
