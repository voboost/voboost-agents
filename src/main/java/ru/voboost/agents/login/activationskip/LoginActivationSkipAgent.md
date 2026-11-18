# Skip activation screen

Agent: login-activation-skip
Status: stable
Target process: com.qinggan.app.login

## Compatibility

chip = 8155
vehicle = free | dreamer
android = 9 | 11
powertrain = ev | hybrid
market = china

## Purpose

On Chinese firmware, the stock Login application shows the activation screen when the vehicle is not activated. The agent skips this screen and opens the launcher without changing the vehicle activation state.

## Functionality

If the vehicle is activated, the agent leaves stock startup unchanged. If the vehicle is not activated, the agent opens the launcher and prevents the stock check from showing the activation screen.

A repeated check in the same screen instance does not open the launcher again. The next check starts a new decision after the screen closes.

If the agent cannot read the activation state or open the launcher, the stock check continues and the agent stops intervening.

## Implementation details

The agent hooks `RootActivity.checkActive()`, reads `DeviceUtils.isActive()`, and calls `AppUtils.goLauncher(MyApp.getInstance())` when the value is `false`. Hooks on `RootActivity.onStop()` and `RootActivity.onDestroy()` clear the already-redirected marker for the closed screen.

The adapter requires the complete startup contract: `RootActivity.checkActive()`, `onStop()`, `onDestroy()`, `DeviceUtils.isActive()`, `MyApp.getInstance()`, `AppUtils.goLauncher(Context)`, and `layout/activity_root_blank`. If any element is missing, the agent does not change startup.

The early NXP Free version and both global Free families do not expose the complete startup contract, so the agent exits before installing hooks. The NXP activation-display methods are also used during later broadcast handling and therefore cannot safely replace the startup decision in `checkActive()`.
