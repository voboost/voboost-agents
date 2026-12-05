# Guest Driving memory slot

## Purpose

Define the opt-in `vehicle-restore-seats` development candidate for a compatible Free vehicle with OEM seat and mirror memory. The OEM retains ownership of position data and controller actions.

## Requirements

### Requirement: The confirmed guest can use the OEM Driving row

The agent SHALL open the existing Driving row in a complete OEM memory panel only for a confirmed guest with supported OEM memory. The stock save action SHALL remain available for that row. The agent SHALL leave signed-in, unsupported and incomplete panels to the OEM. On disable, it SHALL restore visibility changes it still owns.

#### Scenario: The compatible guest panel opens

- **WHEN** the complete stock guest panel opens with OEM seat and mirror memory supported
- **THEN** the existing slot `1 Driving` becomes available with its original save action and the other slots stay hidden

#### Scenario: The panel is ineligible

- **WHEN** the agent cannot confirm guest identity, OEM memory support or the required panel elements
- **THEN** it does not replace the OEM panel state

#### Scenario: The guest control is disabled

- **WHEN** the agent stops while it owns guest-panel visibility changes
- **THEN** the stock login panel returns and visibility already changed by the OEM is preserved

# Unverified: Injected OEM seat-memory panel

### Requirement: The OEM owns the guest slot save

The agent SHALL retain the OEM local write to slot 1. It SHALL suppress the cloud upload only inside the confirmed guest slot-1 save result. The agent SHALL leave other saves to the OEM and issue neither position writes of its own nor movement commands.

#### Scenario: The OEM completes a guest Driving save

- **WHEN** the OEM invokes its slot-1 save result for a confirmed guest
- **THEN** the OEM owns the local `seatPosition01` record with its guest account suffix and the agent suppresses the upload from that result

#### Scenario: The user or slot falls outside the guest save scope

- **WHEN** an OEM save result concerns another slot or an account whose guest status is unconfirmed
- **THEN** the agent leaves that result and any upload to the OEM

# Unverified: OEM guest position storage and cold recall

## Unverified

### Unverified: Injected OEM seat-memory panel

Maps: `The confirmed guest can use the OEM Driving row`, `The compatible guest panel opens`, `The panel is ineligible` and `The guest control is disabled`. Unavailable observation: account and memory admission, stock save action, and panel cleanup in the injected OEM process. The host Android view fixtures cover the three panel shapes, the stock row listener, incomplete and signed-in panels, and teardown. The packaged UI test is partial and requires current owner input and window evidence. Closure requires a source-bound OEM Vehicle target with observable guest and signed-in panels, usable stock controls, and verified lifecycle cleanup.

### Unverified: OEM guest position storage and cold recall

Maps: `The OEM owns the guest slot save`, `The OEM completes a guest Driving save` and `The user or slot falls outside the guest save scope`. Unavailable observation: the local guest write, upload boundary and OEM controller recall after full power-down. The known Android position-restore callback skips guests, leaving controller recall unproven. The packaged persistence test currently blocks before the save and recall. Closure requires a confirmed OEM guest, OEM memory enabled, a disposable slot with closed controller input, `DMS_SET_MEMORY_FB`, independent samples of all eight seat and mirror axes, and observation of OEM recall after a cold start.

