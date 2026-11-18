# Settings engineering menu

## Purpose

Define the opt-in stable engineering-menu agent while retaining the separate OEM runtime acceptance boundary.

## Requirements

### Requirement: Bounded destination dispatch

The agent policy SHALL suppress the password overlay only after its type 1 hardware or type 2 client destination returns successfully. Other types, unavailable destinations, stopped callbacks, off-main-thread callbacks and invocation failures SHALL preserve stock dispatch.

#### Scenario: Supported destination succeeds

- **WHEN** a running main-thread callback has type 1 or 2 and an available destination
- **THEN** only the matching destination is invoked and the policy suppresses the overlay

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.engineeringmenu.SettingsEngineeringMenuPolicyTest.typeOneAndTwoOpenOnlyTheirDestinationAndSuppressOverlay'

Gate contract: Maps: Bounded destination dispatch / Supported destination succeeds. Preconditions: synthetic destination fixtures enter the production policy. Observable result: one selected destination and suppression. Evidence boundary: host policy only, not OEM hooks or Activities.

# Unverified: OEM engineering menu integration

### Requirement: Cleanup ownership

Stopping the agent SHALL arm pass-through before releasing its hook and SHALL retain a failed release handle for retry.

#### Scenario: First unhook fails

- **WHEN** the owned hook throws during its first release
- **THEN** callbacks remain disabled and a second release can clean up the same handle

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.engineeringmenu.SettingsEngineeringMenuOwnershipTest.failedUnhookRetainsCleanupOwnershipForRetry'

Gate contract: Maps: Cleanup ownership / First unhook fails. Preconditions: a synthetic HookHandle fails once. Observable result: pass-through, retained ownership and successful retry. Evidence boundary: host ownership helper only; native hook cleanup remains unverified.

## Unverified

### Unverified: OEM engineering menu integration

Affected: Bounded destination dispatch beyond host policy. Metadata is stable with checkbox default false and included in the default release profile. A9 and A11 OEM five-tap selection, reflective member descriptors, native hook installation, visible destination, all pass-through branches and disable/reboot need an installed agent and supported OEM runtime. No runtime acceptance or default activation is claimed.
