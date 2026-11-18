## ADDED Requirements

### Requirement: Drive Preferences owns the automatic lift switch

The enabled A9 Free agent SHALL expose the existing OEM Screen Control row once in VehicleSetting Drive Preferences only after matching the row, switch and vehicle configuration and obtaining a valid A9 auto-lift value through the OEM CAN service. On disable or view retirement it SHALL restore the stock row without writing a vehicle setting.

#### Scenario: The compatible page is available

- **WHEN** an eligible Drive Preferences page has bound its OEM row and CAN returns an admitted auto-lift value
- **THEN** the existing row is shown with the returned checked state

#### Scenario: A required capability is unavailable

- **WHEN** the OEM row, vehicle configuration, service access or valid CAN state is unavailable
- **THEN** the agent leaves the OEM UI unchanged

#### Scenario: The page or agent retires

- **WHEN** the owned view is retired or the agent is disabled
- **THEN** the original row visibility and listener are restored without a CAN write

# Unverified: Android Drive Preferences integration

### Requirement: Automatic lift uses the A9 command and feedback

Only a current owned switch callback SHALL write the A9 SCREEN_AUTO_LIFT_CTRL state, using 1 for on and 2 for off. The switch SHALL read OEM feedback on entry, preserve the selected state while waiting for one command, and disable repeated input until the readback. A failed readback SHALL keep the selected state for the active view, allow a new input, and show one notification.

#### Scenario: The user toggles the owned switch

- **WHEN** a user toggles the active switch with a known backend state
- **THEN** one command goes to SCREEN_AUTO_LIFT_CTRL and input resumes after readback without reversing the selected state

#### Scenario: The vehicle does not confirm the selection

- **WHEN** the active view cannot confirm the write
- **THEN** the selection stays visible, input resumes, and one notification explains the failure

# Unverified: Android Drive Preferences integration

## REMOVED Requirements

### Requirement: A missing named contract fails resolution

**Reason**: Replaced with the Drive Preferences ownership contract.

### Requirement: The owned switch uses OEM state and encoding

**Reason**: Replaced with the A9 command and feedback contract.

### Requirement: Unowned and inactive listener calls do not write

**Reason**: Replaced with the A9 command and feedback contract.

### Requirement: A recreated root retires the previous takeover

**Reason**: Replaced with the Drive Preferences ownership contract.

### Requirement: The OEM row is exposed only after runtime objects resolve

**Reason**: Replaced with the Drive Preferences ownership contract.

## Unverified

### Unverified: Android Drive Preferences integration

Maps: Requirements `Drive Preferences owns the automatic lift switch` and `Automatic lift uses the A9 command and feedback`; all scenarios. Unavailable observation: native hooks, visible OEM row and state acknowledgement in the target app. Host fixtures cannot observe the actual app or CAN service. Closure requires an A9 Free runtime with working or simulated CAN service, positive and negative surface checks, and feedback after user interaction; movement and persistence additionally require a vehicle.
