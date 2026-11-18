# Add SystemUI resource source inputs

## Why

The actual `com.qinggan.systemui` owner has 96/97 eligible resources on A9/A11. Source-qualified English contains Chinese on A9, and donor Russian omits specific over-temperature restrictions and changes an application brand. Data must be reviewed before runtime registration.

## What Changes

Add explicit, complete resource-only datasets with reviewed Russian, source-meaning English completion, per-entry provenance, typed compatibility contracts and honest unverified readback probes. Preserve font-family names, the status-bar component class, native language self-name, reference/format contracts and source data.

## Impact

Build-time data only. No catalog metadata, Gradle registration, SystemUI Java locale guard, native delivery, device policy or runtime change. Host/source/artifact acceptance cannot establish UI refresh or physical behavior.
