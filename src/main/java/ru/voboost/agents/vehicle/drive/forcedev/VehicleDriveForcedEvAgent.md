# Forced EV mode

Agent: `vehicle-drive-forced-ev`
Status: stable
Target processes: com.qinggan.app.vehiclesetting | com.qinggan.app.launcher | com.qinggan.canbus.service
chip = 8155
vehicle = free
android = 9 | 11
powertrain = hybrid
market = china | global

The daemon owns the saved choice, automatic restoration policy and logs. Java captures stock control input and can substitute Forced EV for Electric in specific OEM requests.

## User choice

After the driver enables Forced EV, restoration retains that preference through restarts and ordinary mode changes. Hybrid and Save retain the preference without forcing a different drive mode. Returning to Electric permits restoration. An explicit OFF cancels restoration; CAN feedback or an OEM startup write alone cannot invent a new user choice. Disabling the agent cancels its own work without sending a release command.

## OEM input

The Java targets are `com.qinggan.app.vehiclesetting`, `com.qinggan.app.launcher` and `com.qinggan.canbus.service`. Compiled contracts probe exact package/process, methods, state fields and constants. Free and Dreamer UI contracts are separate; a matching Java UI contract is not proof of native transport support.

VehicleSetting observes the exact OFF click and confirmed `notify_force_ev_open` event; the Free drawer observes the actual driver choice. Original callbacks, event publication and setters are never suppressed. The daemon owns saved intent and automatic restoration; the OEM interface executes the immediate user action, including during agent teardown or unavailable persistence.

Both choices transfer to a source-bound process-owned lane. Pending memory ownership is not daemon durability or vehicle application; Java cleanup cannot cancel an already accepted input. The UI thread never waits for root confirmation. A rejected lane reports a feature-specific fault and toast. An explicit OFF immediately blocks local request substitution, even when the lane rejects the choice. A repeated saved ON cannot lift that block. A confirmed change back to ON, a saved ON following a new locally accepted ON input, or a new hook session can permit substitution again.

`AgentInputObserver` owns bounded hook activation and cleanup. Its readiness describes input observation only; it never reports vehicle application. Generation-bound cancellation cannot stop a replacement observer. An entered OFF callback retains its setter guard and cleanup authority until it exits; failed unhook remains available for a repeated stop. Partial installation preserves cleanup ownership, including fatal-error propagation.

## Native codec

Logical and native applicability are limited to Dongfeng/8155 Free on Android 9 and 11. Native NXP and Dreamer execution is unavailable: Dreamer uses a different OEM Forced EV contract that this codec does not establish. These support dimensions do not replace exact runtime capability probes or independent effect/readback, and do not select named firmware builds. Unsupported roles preserve the saved driver choice.

The passive feedback callback preserves two separate scalar inputs: RX `0x9a` reports `IVI_SOC_MODESET`, while RX `0x73` reports `DRIVING_MODE_SET_FB`. Both decode the checked OEM raw value plus one; reserved value 8 and malformed frames are rejected. The daemon retains each field independently per source with its receive time. These observations do not authorize restoration or prove freshness in the current power epoch.

The native source declares its captured-intent journal through `PENDING_JOURNALS`. The owner excludes this source from native admission while that journal is pending, unreadable or invalid. Revocation precedes publication, including an uncertain directory fsync. Canonical configuration alone cannot override a pending captured OFF. The injector and owner use the same bounded journal decoder; unrelated agents retain admission. The daemon replays pending choices under the operation lock before startup admission. The injector delegates recovery through the fixed owner endpoint; a busy operation retains the journal and keeps this source fenced.

The colocated `VehicleDriveForcedEvNative.rs` declares the codec and controller through `native.source` metadata. The generated registry binds both to the daemon. The controller uses the owner's native context for durable state, current user intent, vehicle power epoch and fresh feedback. It restores only in Electric mode, respects explicit OFF, and bounds transmission retries. Accepted transmission is not proof of application: independent VCU feedback is required. The coordinated owner and transport package still requires runtime acceptance. Run the colocated units through `./gradlew testNativeAgents`.

Explicit native OFF first persists the pending disarm, clears the lifecycle and armed flag, and then sends OEM semantic state `2` in command `0x68`. EPS, retention and propulsion fields retain their independently admitted values. Every explicit OFF or recovered pending disarm requires at least one accepted release `2`, even when the initial indication is already `2`. The pending disarm remains until a fresh post-admission RX `0x9a` confirms exactly state `2`; a pending submission, initial `2`, or another non-forced value is not confirmation. The owner invalidates cached feedback at transmission admission. A completed controller does not repeat the release within that intent revision. Missing inputs wait without transmission. At most three accepted transmissions are made, 200 ms apart. The operation has a total 10 s bound from its first submission; a separate 2 s readback deadline starts at the first Accepted completion. The earlier bound applies, and neither polling nor retries extend it. Pending work does not count as an accepted transmission. A newer explicit ON supersedes the old pending disarm under its current lease; stop and agent disable never send a release. Before admitting that newer context, the transport owner must drain any already admitted work from the previous lease. These controller units do not prove that production transport handover.

An explicit ON requires at least one accepted enable `5` at each new intent revision, controller boot activation or observed power activation before RX `5` can report application. This also orders a new ON after an older accepted OFF that may still be queued in the ECU. Observation and first-state seeding do not create an enable command for an already forced mode. Once applied, repeated feedback does not cause another write; a later `2` without new input waits for a new user choice rather than rearming.

The native policy submits only the semantic commands declared in `COMMANDS`: `IVI_SOC_MODESET=5` to enable and `IVI_SOC_MODESET=2` to release. It does not read neighboring fields or construct CAN frames. The early transport backend calls `encode_command` with admitted neighboring inputs; the late backend calls the probed OEM setter, which preserves those fields through its own implementation. Unsupported states or values cannot be encoded. `Transmission::Waiting` reports a missing prerequisite without starting the transmission deadline or consuming an attempt; `Pending` starts the total operation bound; only `Accepted` starts the separate readback bound and consumes an attempt.

## Verification boundary

Host Java tests exercise input boundaries, OEM passthrough, OFF precedence, stale cancellation, pending ownership and cleanup. Android fixture tests also exercise substitution in the profile restore bundle and its suppression after a rejected OFF. The fixture executes on SDK28; simulated A9/A11 facts do not establish A11 runtime behavior. Native tests cover the state machine independently.

The integrated daemon/inject package, OEM transport transition, SELinux and actual ECU timing require emulator and vehicle verification. Host tests do not prove the early-start target or a ready release artifact.

## OEM command transport

The CanBusService branch is transport only. Exact structural probes select the existing service and Dongfeng component through ActivityThread; Java never creates a replacement component or intercepts OEM calls. The daemon supplies correlated semantic commands; only its execute grant permits the exact void OEM setter. A normal return means accepted transmission, not vehicle application. Missing or ambiguous service instances remain unavailable. The lifecycle role is `command-transport`; it never reports vehicle application. UI processes capture input and run the scoped OEM hooks described below.

Before installing any input hook, canonical Java admission requires known 8155 Free facts on Android 9 or 11. Logical and native metadata use the same supported roles. Dreamer/NXP and unknown facts remain unavailable without intercepting or suppressing the original UI action or changing the saved desired choice. Exact structural probes remain mandatory for supported roles.

Electric eligibility and return transitions use `IVI_SOC_MODESET` (Electric or Forced EV). `DRIVING_MODE_SET_FB` describes the independent Comfort/Sport/Outing selection and does not gate energy-mode restoration. An explicit user OFF still revokes restoration.

The Electric gesture protocol distinguishes its pending command from draining earlier automatic work. `drained` is a terminal uncertain result: it requests readback, never replays Electric or projects Forced EV, and permits the newest driver mode selection. Pending and draining work remains observed until completion. The automatic controller waits for a new mode cycle, explicit intent or power activation after a drained gesture; it does not replay the uncertain action. An explicit OFF invalidates queued UI projections even after acceptance.

## Recovery after transport unavailability

The CanBusService target probes getAccStatus together with the existing state getter and publishes bounded observations without issuing a command. The daemon validates the live endpoint, source, boot and time before using them to recover current power/feedback after a real receive gap. Unsupported kernel service datagrams do not reset that state. API observations do not invent a new ignition event or user choice, and a pre-command observation cannot acknowledge a later command.

The launcher probe includes its local power-mode setter. With confirmed ON, the hook can replace its Electric request (`2`) with Forced EV (`5`). VehicleSetting can make the same substitution for `IVI_SOC_MODESET` inside an OEM profile restore bundle, leaving other entries untouched. During profile save, VehicleSetting can keep `5` when live feedback is already Forced EV and the OEM would encode `2`.
