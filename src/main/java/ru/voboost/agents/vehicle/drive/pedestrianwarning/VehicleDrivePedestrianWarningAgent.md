# Pedestrian warning

Agent: `vehicle-drive-pedestrian-warning`
Status: stable
Target processes: com.qinggan.app.vehiclesetting | com.qinggan.app.launcher | com.qinggan.canbus.service
chip = 8155
vehicle = free
android = 9 | 11
powertrain = ev | hybrid
market = china | global

Remembers the driver's disabled pedestrian-warning sound and restores it when the vehicle starts. Turning the sound back on cancels restoration. Enabling the agent initially observes the vehicle; it does not mute sound merely because its checkbox was enabled.

## Execution

The daemon discovers `VehicleDrivePedestrianWarningNative.rs` through `native.source` and the generated registry. The agent owns its native state machine; the daemon owns state, configuration, logs, transport and revocable execution authority. Java supplies structural OEM probes and explicit UI choices, not another CAN writer. The native transport requires the supported Qinggan/Dongfeng capabilities; logical Java applicability alone does not prove that transport support.

The release also ships the agent's QNX module `libagent-vehicle-drive-pedestrian-warning.so` as the `light` target of the same catalog entry. It hides the OFF indicator on the cluster; see the [Cluster PW indicator guide](../../../../../../../../../../voboost/docs-dev/cluster-pw-visual-observer.md) and the [module README](../../../../../../../cpp/agents/vehicle/drive/pedestrianwarning/README.md).

Logical and native applicability are restricted to the implemented Dongfeng/8155 Free backend on Android 9 and 11. Native execution on NXP or Dreamer remains unavailable. Exact runtime capability probes remain necessary; firmware identifiers and APK hashes do not select support. This restriction does not change Java targets, options or the saved driver choice.

OEM `HUM_VSP_FUNCTION_SW` values are `1` for disabled sound and `2` for enabled sound. The current code probes UI endpoints symbolically and captures their explicit choice. CAN feedback alone is not user intent: OEM startup may also change vehicle state.

A fresh current activation and confirmed saved permission allow bounded restoration. Each command preserves the authoritative `HUM_TBOX_DAILY_REPEAT` field. Missing input, invalid source ownership and stale observations do not become zero values or permission to transmit. An unexplained change after confirmed application pauses restoration until a new choice or activation, without erasing the saved permission.

An explicit choice to enable sound first persists disarm debt and clears restore permission, then sends semantic `2`. Debt is cleared only after independent feedback confirms `2`. A new explicit opposite choice supersedes old debt; disabling the agent itself does not issue this command. A queued transmission returns `Pending`; `Accepted` means a real successful driver operation, not ECU application. Pending polls do not consume retries, and the operation has a total ten-second bound from its first submission and a separate two-second readback bound beginning at Accepted; the earlier deadline applies and neither polling nor retries extend it. An uncertain operation is not automatically replayed.

The owner drains an older transmission before admitting feedback to a new choice. Receiver reconnect alone is not a new power activation. Observation age uses the boot clock on Android/Linux so suspend does not preserve old freshness.

A successful state-only stop records clean reconciliation before the controller becomes stopped. A failed stop is reported and retried while disabled; it does not poison a retained controller. Re-enabling before successful cleanup continues that controller and saved state rather than claiming a completed clean stop.

## Tests and acceptance

Colocated native tests run through `./gradlew testNativeAgents`. They cover explicit release and retained debt, pending/accepted transmission, bounded retries, durable-write failures, lease cancellation and state-only stop. OEM methods, the shared transport and owner protocol have separate component and integration tests. Host results do not establish ECU timing, SELinux readiness or physical-vehicle acceptance. The coordinated native/observer package requires an emulator run and real vehicle timing before early restoration is accepted.

## OEM command transport

The CanBusService branch is transport only. Exact structural probes select the existing service and Dongfeng component through ActivityThread; Java never creates a replacement component or intercepts OEM calls. The daemon supplies correlated semantic commands; only its execute grant permits the exact void OEM setter. A normal return means accepted transmission, not vehicle application. Missing or ambiguous service instances remain unavailable. The lifecycle role is `command-transport`; it never reports vehicle application. UI processes keep their input-capture role.

Before installing any input hook, canonical Java admission requires known 8155 Free facts on Android 9 or 11. Logical and native metadata use the same supported roles. Dreamer/NXP and unknown facts remain unavailable without intercepting or suppressing the original UI action or changing the saved desired choice. Exact structural probes remain mandatory for supported roles.

Capturing a choice never suppresses the original callback or setter. Saved agent OFF immediately revokes automatic restoration; UI teardown is acknowledged separately. If persistence is unavailable, the original action still runs and the toast reports only that the choice could not be saved for the next start.

## Recovery after transport unavailability

The CanBusService target probes getAccStatus together with the existing state getter and publishes bounded observations without issuing a command. The daemon validates the live endpoint, source, boot and time before using them to recover current power/feedback after a real receive gap. Unsupported kernel service datagrams do not reset that state. API observations do not invent a new ignition event or user choice, and a pre-command observation cannot acknowledge a later command.

At startup, observe intent is resolved through the saved arming state owned by the Android daemon before QNX desired state is signed. Explicit ON or OFF overrides that saved value. Missing state remains observe until adoption; unavailable state postpones projection. The same rule is used for current-authority proof checks.
