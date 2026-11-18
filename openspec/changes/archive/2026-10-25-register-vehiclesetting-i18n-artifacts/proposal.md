# Register VehicleSetting resource artifacts

## Why

The reviewed resource-only Java role and actual resource inputs need declared source delivery rather than remaining unused source.

## What Changes

- Add the exact VehicleSetting Android target to the existing logical agent.
- Compile and stage all six resource profiles through existing Java tasks.
- Reject every missing declared pair and retain process-local admission.

## Impact

Metadata, Gradle inventory and source contracts only. Native third-owner admission is coordinated independently. No runtime localization, policy mutation or complete multimedia claim.
