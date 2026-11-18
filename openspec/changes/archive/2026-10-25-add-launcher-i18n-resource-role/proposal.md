# Add the Launcher resource role to Russian localization

## Why

The current Russian language executor serves Settings only. Launcher localization needs its own authenticated resource context without reusing Settings language controls in another process.

## What Changes

- Admit exactly the Settings and Launcher resource owners, each with two explicit artifact variants.
- Keep preflight batches bounded to two candidates of one owner and bind execution to the actual target process.
- Keep language selection and global locale publication exclusive to Settings.
- Preserve fail-closed resource integrity, capability probes and readback. Do not register missing Launcher artifacts or claim full multimedia coverage.

## Impact

Changes affect the i18n Java executor, admission model and tests. Launcher translation inputs, native delivery aggregation and actual device acceptance remain separately required.
