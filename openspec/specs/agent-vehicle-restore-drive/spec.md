# Guest drive-mode memory

## Purpose

Define the opt-in `vehicle-restore-drive` development candidate for Android 9 and Android 11 Free targets. Admission depends on the OEM account, Drive Preferences and CAN capabilities applicable to each process.

## Requirements

### Requirement: A fresh matching feedback value confirms the latest selection

The selection policy SHALL confirm a pending Eco, Comfort or Sport request once, before expiry, only when its feedback matches the request and differs from the pre-action value. A newer selection SHALL supersede the pending request.

#### Scenario: Feedback is stale, mismatched, expired or unchanged

- **WHEN** feedback arrives for a superseded request, differs from the latest request, arrives after expiry or matches the pre-action value
- **THEN** that feedback does not confirm a selection

#### Scenario: Feedback confirms the latest selection

- **WHEN** a current request observes a fresh change to its requested mode
- **THEN** the policy confirms it once

# Gate: ./gradlew :test --tests 'ru.voboost.agents.vehicle.restore.drive.VehicleRestoreDriveAgentTestUnit.capturesFreshDriverFeedbackAndRejectsSupersededOrExpiredSelections'

Gate contract: Maps: `A fresh matching feedback value confirms the latest selection`, `Feedback is stale, mismatched, expired or unchanged` and `Feedback confirms the latest selection`. Preconditions: A pending request has a pre-action value and a controlled clock. Observable result: The policy rejects superseded, mismatched, expired, unchanged and duplicate feedback and confirms the current matching change once. Evidence boundary: Host Java selection policy.

### Requirement: A confirmed guest choice is kept by the Android daemon

The VehicleSetting target SHALL observe the existing OEM selection and persist only a confirmed guest choice under `vehicle-restore-drive/guest-mode`. Successful persistence SHALL require exact daemon readback. Unknown account identity SHALL leave the saved choice untouched.

#### Scenario: A guest changes the selected preset

- **WHEN** the OEM action succeeds in a confirmed guest session and fresh feedback confirms the selection, including an explicit change to Eco
- **THEN** the Android daemon receives the selected mode and the agent requires readback of that value before reporting success

#### Scenario: Guest identity is unavailable

- **WHEN** the account is signed in or its guest status cannot be confirmed
- **THEN** the OEM action remains available and this agent leaves its saved record untouched

# Unverified: Guest selection and daemon persistence in the target

### Requirement: The first eligible guest startup bundle carries the saved preset

The CAN target SHALL load the daemon record on startup and refresh it when ACC switches off. Within the structurally admitted OEM power-frame handler, the target SHALL substitute the saved preset in the first eligible guest drive bundle before the original send. The projection SHALL cover drive mode, steering and propulsion, and regeneration when included in the stock bundle. Matching H97C mode publication and ambient color SHALL use the restored preset within that same scope. Independent energy-mode commands, including Forced EV, SHALL remain under their existing path.

#### Scenario: The first bundle is eligible

- **WHEN** the compatible OEM startup handler runs for a confirmed guest with a usable saved preset and a matching drive bundle
- **THEN** that first outgoing drive bundle already carries the preset and matching H97C mode and ambient output agree with it

#### Scenario: The first bundle cannot be restored

- **WHEN** the record, confirmed guest identity or required capability is missing, or the first drive bundle is incompatible
- **THEN** stock behavior continues without a later correction from the agent

#### Scenario: The user disables the agent

- **WHEN** the agent stops
- **THEN** it removes its hooks and retains the daemon record

# Unverified: OEM guest cold-start drive sequence

## Unverified

### Unverified: Guest selection and daemon persistence in the target

Maps: `A confirmed guest choice is kept by the Android daemon`, `A guest changes the selected preset` and `Guest identity is unavailable`. Unavailable observation: an injected VehicleSetting selection with independently confirmed account state, fresh `DRIVING_MODE_SET_FB`, and exact daemon write and readback. The host selection fixture cannot observe those boundaries. Closure requires a source-bound OEM target with legitimate guest and signed-in states, controllable feedback, and a disposable or recoverable guest-mode record.

### Unverified: OEM guest cold-start drive sequence

Maps: `The first eligible guest startup bundle carries the saved preset`, `The first bundle is eligible`, `The first bundle cannot be restored` and `The user disables the agent`. Unavailable observation: first live OEM drive and energy commands, matching H97C output, and behavior after disable. The host fixtures exercise bundle policy for A9/NXP, A9/8155, and domestic and export A11/H97C, but cannot observe injection, live snapshot timing or outbound CAN. The packaged test currently reports the OEM guest and power-frame prerequisites as blockers even when drive-mode history is available. Closure requires a compatible OEM target with `onBCM_PEPSChangeData(int[], boolean)`, confirmed guest identity, independent command and feedback observation across cold start, and a recoverable daemon record.

