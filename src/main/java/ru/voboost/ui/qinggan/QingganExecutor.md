# Qinggan settings UI executor

**English** | [Русский](QingganExecutor.ru.md)

The Android runtime starts the `ui-qinggan` executor in Setting (`com.qinggan.app.setting`) and VehicleSetting (`com.qinggan.app.vehiclesetting`) before it first applies the agent plan. The executor observes UI mounts published within each process and renders them using stock controls.

- In Setting, it mounts the Voboost tab published by the settings agent and hosts notifications and the uninstall confirmation.
- In VehicleSetting, it mounts the Outing settings button and dialog. The Outing agent supplies the options and applies the drive-mode policy.

The Setting binding requires the host activity's navigation fields and fragment methods. The VehicleSetting binding requires the drive-preferences fragment's initialization, drive-mode update and view cleanup methods. The Outing button also requires the stock drive-mode container. If a required hook cannot be installed, the executor closes that binding and leaves the surface untouched. Runtime stop closes the bindings and subscriptions.

Host tests cover mount selection and cleanup. Showing the tab and opening the Outing dialog require separate verification in the target applications.

See the [executor metadata](QingganExecutor.json) and the [settings agent](../../agents/settings/SettingsAgent.md) and [Outing agent](../../agents/vehicle/drive/outing/VehicleDriveOutingAgent.md) documentation.
