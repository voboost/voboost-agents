# Add SettingNetwork resource source inputs

## Why

The Russian multimedia localization goal needs complete source inputs for the actual network settings owner. Existing English-qualified arrays contain another language and cannot be trusted by qualifier name.

## What Changes

- Add two explicit resource-only source datasets with source accounting and per-entry translation decisions.
- Preserve resource shape, ordered arrays, format arguments and source data identities.
- Validate compiled resource payloads with existing Java tooling without runtime registration.

## Impact

Source data and host validation only. Metadata, Gradle registration, native admission and runtime localization are unchanged.
