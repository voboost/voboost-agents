# Outing drive-mode behavior

## Purpose

Define the two-process candidate that configures the stock delayed Outing speed exit and publishes its OEM editor.

## Requirements

### Requirement: Outing policy handles admitted automatic fallbacks

`vehicle-drive-outing` SHALL admit the vehicle process only after the complete exact capability probe. Its policy SHALL suppress the delayed fallback for `above-speed=keep`, restore a confirmed previous mode from the current ACC generation for `exit-target=previous`, and otherwise preserve the OEM fallback. The same policy SHALL apply to the immediate automatic Comfort request scoped to the admitted OEM service startup while live mode is Outing. Unknown, invalid or stale mode state SHALL preserve OEM behavior. Explicit driver mode selections outside that automatic scope SHALL remain authoritative. A previous-mode notification SHALL name only a confirmed actual result; a suppressed fallback SHALL NOT announce Comfort. Stopping SHALL close callback admission before removing hooks.

#### Scenario: The previous mode is unavailable

- **WHEN** an automatic fallback runs and previous-mode state is unknown or belongs to an earlier ACC generation
- **THEN** the stock Comfort fallback remains authoritative

#### Scenario: Keep policy is confirmed

- **WHEN** a confirmed keep policy meets an admitted automatic fallback while the live mode remains Outing
- **THEN** that fallback is suppressed without an additional mode command or a Comfort announcement

#### Scenario: Startup restores the confirmed previous mode

- **WHEN** an admitted startup Comfort request observes Outing and the current ACC generation has a confirmed previous mode
- **THEN** previous-mode policy substitutes that mode and a later explicit driver selection remains available

# Unverified: Outing physical policy acceptance

### Requirement: Outing editor submits canonical options and releases ownership

The settings process SHALL publish its editor through the shared Qinggan executor at `vehiclesetting/drv/drive_mode_tip_container` only in Outing. The stock Individual route SHALL remain available. Editing SHALL retain a local draft. Save SHALL submit only the changed keys, either `exit-target` or `above-speed`, under `vehicle-drive-outing` authority. Cancel and window dismissal SHALL discard drafts without writing policy. The editor SHALL reuse the host `activity_individal_edit` layout and its radio and Save/Cancel controls instead of approximating their geometry. The information icon beside the Outing Settings action SHALL be hidden only while that action owns the live surface and restored on detachment. Drafts SHALL NOT change vehicle policy before confirmation. Failed transport submission SHALL restore the confirmed row value. A same-key publication update SHALL replace the mount without a temporary removal. Closing the publication SHALL remove subscriptions and prevent captured callbacks from republishing, including synchronous owner stop during submission. English, Russian and Chinese language snapshots SHALL preserve the configured policy.

#### Scenario: A canonical option is rejected

- **WHEN** the canonical transport rejects an editor mutation
- **THEN** the row returns to its confirmed value and the other axis is not submitted

#### Scenario: The owner stops during submission

- **WHEN** option submission synchronously stops the publication
- **THEN** the editor callback cannot publish another mount

#### Scenario: Confirmation updates an open editor

- **WHEN** the daemon confirms a new policy or language while the editor is open
- **THEN** the shared executor presents the current mount without retaining the earlier editor listeners

# Unverified: Outing editor runtime acceptance

## Unverified

### Unverified: Outing physical policy acceptance

Maps: Requirement `Outing policy handles admitted automatic fallbacks`; Scenarios `The previous mode is unavailable`, `Keep policy is confirmed` and `Startup restores the confirmed previous mode`. Unavailable observation: injected target hooks, actual CAN commands and feedback through ACC and real speed crossings for this candidate, including automatic service startup and confirmed previous-mode notifications. Host policy/runtime fixtures support implementation checks but cannot prove vehicle behavior. Closure requires a source-bound OEM target and physical vehicle acceptance. The original Free A9 6.0.3 APK path referenced by the retained source origin is unavailable, so fresh critical-bytecode verification also remains open.

### Unverified: Outing editor runtime acceptance

Maps: Requirement `Outing editor submits canonical options and releases ownership`; Scenarios `A canonical option is rejected`, `The owner stops during submission` and `Confirmation updates an open editor`. Unavailable observation: the fully integrated executor opening, updating and closing the OEM editor with current daemon confirmations and reboot persistence. Focused host fixtures support submission and publication lifecycle checks; they cannot prove the real injected window or transport. Closure requires the integrated shared executor tests and a source-bound injected OEM process run.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.vehicle.drive.outing.VehicleDriveOutingConfirmedEditorChainTest.cancelDiscardsBothDraftsWithoutSubmitting'

Gate contract: Maps: Requirement `Outing editor submits canonical options and releases ownership`. Observable result: editing both axes does not submit policy and Cancel restores both confirmed values without submission. Evidence boundary: host publication model, not OEM layout rendering.

# Unverified: Native Individual template rendering

Host Java compilation and retained Free A9/A11 layout identities support the symbolic resource binding. Pixel geometry, real radio animation, Save/Cancel and close-button behavior still require an injected OEM process run of the changed artifact.
