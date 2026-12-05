# Remember seat and mirrors

Agent: `vehicle-restore-seats`
Status: unstable
Target process: com.qinggan.app.vehicle

## Compatibility

chip = 8155 | nxp
vehicle = free
android = 9 | 11
powertrain = ev | hybrid
market = china | global

Development candidate. Disabled by default.

## User choice

On a supported Free, the agent makes the OEM `1 Driving` memory row available in a confirmed guest session. The user adjusts the seat and mirrors and uses the existing Save control. Signed-in users retain the complete OEM panel.

## OEM input and storage

The probe selects the `VehicleCenter` classes on NXP and `VehicleAir` classes on 8155. It requires the OEM memory capability check, `MirrorMainView.initFirstStatusView()`, the native Save action and the four visible panel roles. The agent restores the OEM visibility rules when turned off.

OEM owns the guest position. `SeatMemoryManager` uses its normal Save and result paths to write `seatPosition01` with the current guest account suffix. The agent suppresses the cloud upload within that guest Save result. The agent does not create a second position record or send movement commands.

## Restoration and verification

The OEM seat controller retains control of any recall performed at vehicle start. The known Android restore callback is separate and skips the guest branch. Whether the controller itself recalls slot 1 after a complete power-down needs vehicle verification. The host tests cover opening the first row, preserving the stock Save action, signed-in and incomplete panels, and teardown using Android view fixtures.
