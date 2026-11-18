# Drain Forced EV actions and align vehicle support

## Why

An uncertain Electric result can leave newer driver actions blocked, and a queued accepted projection can outlive an explicit OFF. The authored Forced EV and pedestrian-warning applicability also advertises roles without an implemented native backend. The Outing startup contract describes older behavior than the current previous-mode and keep policy.

## What Changes

- Distinguish pending, draining and terminal drained Electric outcomes; never replay uncertain Electric, and release the newest driver action only after drain.
- Invalidate all queued Electric UI effects on explicit OFF.
- Align Forced EV and pedestrian-warning applicability with the current 8155 Free A9/A11 roles while preserving exact runtime capability probes and saved choices.
- Document the existing Outing startup policy and confirmed notification behavior without reverting it.
