# Disable agents by default

## Why

A clean installation should require explicit opt-in for every user-facing agent, including pedestrian warning and Forced EV.

## What Changes

- Publish all checkbox agents with activation default `false`.
- Continue to initialize the Settings host through the startup mode and preserve saved choices during updates.

## Impact

- Affected spec: `agents-release`
- Affected code: agent metadata and release catalog verification
