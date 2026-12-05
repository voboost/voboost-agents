# Automatic display movement

Agent: vehicle-display-auto-lift
Status: stable
Target process: com.qinggan.app.vehiclesetting

## Compatibility

chip = 8155
vehicle = free
android = 9
powertrain = ev | hybrid
market = china | global

Free, 8155, Android 9, EV or hybrid, China or global. The runtime requires the OEM Drive Preferences row, an eligible A9 Free configuration, access to the OEM CAN service and a valid auto-lift value.

## Behavior

Enabling the agent makes the existing Screen Control → automatic rising-lowering row available in VehicleSetting → Drv pref. The row uses the A9 SCREEN_AUTO_LIFT_CTRL command and feedback (1 on, 2 off). It is hidden if the required UI or CAN service is unavailable. While waiting for confirmation, the switch keeps the selected state and blocks another input. If confirmation fails, a notification appears and the selection stays until the view is reopened. Disabling the agent or leaving the view restores the OEM row without changing the setting.

The Android 11 reference uses the same OEM row and its own SCREEN_AUTO_LIFT_SWITCH backend. It is outside this agent's scope.

## Verification

Host checks cover named OEM contract resolution, exact command and readback routing, and rejected values. Check the actual OEM row and CAN acknowledgement in the A9 app separately. A Voyemu fixture must supply a valid initial CTRL value; default zero represents an unavailable state. Actual motion and setting persistence require a vehicle.
