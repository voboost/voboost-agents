# Remember drive mode

Agent: `vehicle-restore-drive`
Status: unstable
Target processes: com.qinggan.canbus.service | com.qinggan.app.vehiclesetting

## Compatibility

chip = 8155 | nxp
vehicle = free
android = 9 | 11
powertrain = ev | hybrid
market = china | global

Development candidate. Disabled by default.

## User choice

In a confirmed guest session, the agent observes Eco, Comfort and Sport selections in Drive Preferences. After the OEM action, it waits briefly for `DRIVING_MODE_SET_FB` to change from its pre-action value and match the selection. A newer selection supersedes the pending one. An unchanged value, expired observation or unknown account leaves the saved choice intact. An explicit switch to Eco is recorded when the vehicle feedback changes to Eco.

The Android daemon owns one guest record, `vehicle-restore-drive/guest-mode`. Saving requires exact readback from the daemon. The agent loads the record when the CAN target starts and refreshes its in-process snapshot when ACC switches off.

## OEM startup

The Android 9 target probes the Dongfeng component, and the Android 11 target probes H97C. The probe requires the OEM power-frame handler `onBCM_PEPSChangeData(int[], boolean)`, ACC getter, vehicle bundle sender and relevant state constants. H97C also requires the mode publication and ambient-light setter. The account probe requires an actual account record flagged as guest.

Within the OEM power-frame handler, the first matching guest startup bundle supplies the drive mode and its settings for steering and propulsion. The agent copies that bundle and projects the saved preset before the original send. It updates regeneration when the stock bundle contains that field. H97C publishes the same restored mode and updates the linked ambient color within that handler. The OEM sender still transmits the command. `IVI_SOC_MODESET`, including Forced EV, is a separate path.

With no usable snapshot, a non-guest or unknown account, or an incompatible method or payload, OEM behavior continues. The agent never sends a later correction after the startup packet. Disabling the agent removes its hooks and keeps the saved guest record.

## Verification

Colocated host tests replay the startup bundle shapes of A9/NXP, A9/8155 and domestic and export A11/H97C. They cover Comfort as the first ordinary drive command, matching H97C publication and lighting, an intentional Eco record, an incompatible startup bundle and feedback expiry or supersession. These tests exercise the Java policy on fixtures. A cold boot with a live OEM handler and independently observed outgoing commands is still required to verify the startup sequence on a device. The current A9 Voyemu CAN replacement lacks the OEM guest startup handler.
