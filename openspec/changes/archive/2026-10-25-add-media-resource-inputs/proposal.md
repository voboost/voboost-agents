# Add Media resource source inputs

## Why

The full Russian multimedia localization goal needs source data for the actual media owner rather than only settings surfaces.

## What Changes

- Add complete A9/A11 resource-only source datasets with explicit Russian or source-faithful fallback decisions.
- Preserve framework resources, aliases, data identities and quantity-specific plural format arguments.
- Validate host source and compiled APKs without runtime registration.

## Impact

Source inputs and host validation only. Metadata, Gradle registration, native admission, service processes and runtime localization are unchanged.
