# Launcher selected system locale

## Why

The window executor currently replaces the selected locale with Russian whenever the Russian language agent is enabled. Launcher application locale must instead follow the current system selection, including English and Chinese, independently of translation availability.

## What Changes

- Read the complete current system locale list in the existing ActivityRecord window owner under Android's configuration lock.
- Refresh admitted activity overrides for cold launches, configuration delivery and relaunches; verify the resulting locale list.
- Remove derived language-agent state from Launcher configuration without changing application admission, global locale selection or the launcher's own language.
- Preserve the existing window policy and rollback. Report unavailable selected configuration without substituting a language.

