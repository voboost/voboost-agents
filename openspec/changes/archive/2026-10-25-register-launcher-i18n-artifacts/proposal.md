# Register real Launcher localization resources

## Why

Reviewed Launcher inputs and compiled resource components now exist. Declaring a Launcher target without its complete resource payload must not pass source bundle verification.

## What Changes

- Register the explicit Launcher process beside Settings under the existing agent.
- Build and stage the four explicit resource APK and ledger pairs.
- Require the exact pair inventory for each declared Android resource owner and reject missing or foreign pairs.

## Impact

The change affects metadata, Java resource task inputs and existing bundle inventory validation. Native delivery, policy installation and runtime acceptance remain independent prerequisites.
