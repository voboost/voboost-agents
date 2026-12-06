# Agent Vehicle Drive Pedestrian Warning specification

## Purpose

Define how `vehicle-drive-pedestrian-warning` preserves an explicit disabled choice across vehicle power cycles and ships its cluster module.

## Requirements

### Requirement: The release catalog carries the cluster module

The stable `vehicle-drive-pedestrian-warning` agent ships its QNX `light` module with the release. When the build receives the compiled module directory through `pwNativeModuleDirectory`, `generateManifest` SHALL list the agent with exactly one QNX `light` target for `libagent-vehicle-drive-pedestrian-warning.so` (`qnx`/`cluster`/`voboost-agent3-v1`) beside its Android targets, and `verifyPwNativeModuleLayout` SHALL accept that module before the catalog is generated. The product release closure owns building the module with `runQnxPwModuleBuild` and passing the directory in every build; the product specification gates that step.

#### Scenario: The release build receives the compiled cluster module

- **WHEN** `buildRelease` runs with `pwNativeModuleDirectory` naming the compiled `libagent-vehicle-drive-pedestrian-warning.so`
- **THEN** the generated `agents.json` lists exactly one Cluster target for the agent and its process is `light`

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentManifestSchemaTest.manifestUsesVersionlessCoreAndTargetLevelModuleIdentity'

Gate contract: Maps: Requirement `The release catalog carries the cluster module`; Scenario `The release build receives the compiled cluster module`. Preconditions: `runQnxPwModuleBuild` produced `build/cluster/pw-inert/libagent-vehicle-drive-pedestrian-warning.so` and the Gradle build runs with `-PpwNativeModuleDirectory=build/cluster/pw-inert`, as the product release closure does. Observable result: The named test compares the generated catalog's Cluster process set of every agent and requires exactly `light` for `vehicle-drive-pedestrian-warning`; without the property the same test requires no Cluster target for that agent. Evidence boundary: Host catalog generation after the module layout check only; QNX loading, indicator masking and the product closure's own build steps remain separate.

### Requirement: Cluster PW visual authority is a transient disabled observation

The cluster visual consumer SHALL require a current authenticated lease confirming both the selected disabled intent and actual disabled PW state. Unknown, expired, disabled, or nonmatching authority SHALL restore only its owned visual source. Duplicate observations SHALL NOT renew their deadline. The consumer SHALL run OEM work only on the admitted UI frame, require a positive actual process identity, and use a private successful-prepare generation independent of clock milliseconds across restoration and stop/start; generation overflow SHALL reject preparation. Engine lifecycle fields SHALL NOT be invented as visual authority. This consumer SHALL NOT mutate CAN or physical sound state.

#### Scenario: Visual authority changes within one clock millisecond

- **WHEN** the native host fixture changes a confirmed disabled observation to unknown, enabled, disabled-agent or nonmatching intent and later restores fresh authority without advancing the clock
- **THEN** the consumer restores its source, assigns distinct preparation generations, rejects invalid process identities and overflowing generations, and performs no backend work outside an admitted UI frame

Supporting named host executable: `clang++ -std=c++14 -I src/main/cpp/agents/vehicle/drive/pedestrianwarning/src -I ../voboost-inject/cluster/sdk/include src/main/cpp/agents/vehicle/drive/pedestrianwarning/tests/agent.cpp src/main/cpp/agents/vehicle/drive/pedestrianwarning/src/lease.cpp -o ../.work162/pw-agent-contract && ../.work162/pw-agent-contract`

Host evidence contract: Maps: Requirement `Cluster PW visual authority is a transient disabled observation`; Scenario `Visual authority changes within one clock millisecond`. Preconditions: Run from voboost-agents with an available C++14 host toolchain and project-owned .work162 directory. Observable result: The named agent.cpp main executes production agent and lease code, checks authority loss, duplicate expiry, same-millisecond restoration and stop/start generations, positive process identity, UI-frame rejection, and overflow before preparation. Evidence boundary: Native host consumer with a stubbed backend, not QNX transport, physical PW behavior, or guest restoration.

# Unverified: Cluster PW visual runtime acceptance

### Requirement: Cluster PW masking preserves unrelated visual sources

The visual backend SHALL admit only the current pinned SoundEnable graph with its exact supported node classes, bounded child membership, no components, expected effective OFF image and brush identities, and a parent with canonical empty effective BackgroundBrush and Texture. It SHALL repeat this proof before adding or retaining its owned Visible source on each admitted frame. Missing, malformed, changed or unknown proof SHALL remove only that source; unrelated indicators and the latest OEM source values SHALL remain untouched. Failed restoration SHALL require owner reload. Resource identity SHALL NOT be presented as proof of immutable texture pixels or material content.

#### Scenario: A current parent or child no longer proves an OFF-only graph

- **WHEN** the native host probe receives a foreign parent render resource, malformed strong reference, changed image, class, component, or child membership
- **THEN** it rejects admission, including after a previously valid probe, without treating unknown resources as absent

#### Scenario: Visual restoration preserves the current OEM baseline

- **WHEN** authority expires, becomes nonmatching, the UI identity changes, or the owned source cannot be safely removed
- **THEN** the native mask fixture removes only its own source, exposes the current OEM baseline, and retains reload-required state for uncertain cleanup

Supporting named host executable: `clang++ -std=c++14 -I src/main/cpp/agents/vehicle/drive/pedestrianwarning/src src/main/cpp/agents/vehicle/drive/pedestrianwarning/tests/ui_probe.cpp src/main/cpp/agents/vehicle/drive/pedestrianwarning/src/ui_probe.cpp -o ../.work162/pw-graph-contract && ../.work162/pw-graph-contract`

Host evidence contract: Maps: Requirement `Cluster PW masking preserves unrelated visual sources`; Scenario `A current parent or child no longer proves an OFF-only graph`. Preconditions: Run the named ui_probe.cpp main from voboost-agents with the C++14 host toolchain. Observable result: Parent render resources, malformed references, changed image or graph, unsupported classes and components reject the real bounded probe with balanced retained references. Evidence boundary: Host graph/getter fixture, not an actual QNX object, immutable resource-content proof, or guest rendering.

Supporting named host executable: `clang++ -std=c++14 -I src/main/cpp/agents/vehicle/drive/pedestrianwarning/src src/main/cpp/agents/vehicle/drive/pedestrianwarning/tests/mask.cpp src/main/cpp/agents/vehicle/drive/pedestrianwarning/src/mask.cpp -o ../.work162/pw-mask-contract && ../.work162/pw-mask-contract`

Host evidence contract: Maps: Requirement `Cluster PW masking preserves unrelated visual sources`; Scenario `Visual restoration preserves the current OEM baseline`. Preconditions: Run the named mask.cpp main from voboost-agents with the C++14 host toolchain. Observable result: The production primitive preserves the current baseline after authority loss, refuses an overriding local source, restores on expiry or changed identity, and marks failed removal reload-required. Evidence boundary: Host value-source operations; actual GNU ABI, pinned OEM object lifetime and guest visual restoration remain unverified.

# Unverified: Cluster PW visual runtime acceptance

### Requirement: Pedestrian warning application evidence requires current disabled readback

The backend SHALL publish optional application evidence only for current saved armed disable intent and a selected current contract. An actual already-disabled read SHALL qualify as matchedNoop without a write. An accepted restore action SHALL qualify as writeVerified only after its current readback confirms the selected disabled semantic. The receipt SHALL name the selected contract, armed intent and disabled semantic with desired=true and actual=true. An accepted request without readback, baseline-only value, unreadable state or readiness alone SHALL NOT qualify. Missing Android clock or nonfatal diagnostic callback failure SHALL omit optional evidence while preserving functional readiness and restore; fatal failures SHALL retain standard propagation.

#### Scenario: An accepted disable request has not reached vehicle readback

- **WHEN** the disable request is accepted but the actual vehicle state remains enabled
- **THEN** no application receipt is published until the current readback confirms disabled

#### Scenario: Saved disabled intent is already matched

- **WHEN** current startup reads the actual disabled value for saved armed intent
- **THEN** it publishes matchedNoop without issuing a vehicle write

Historical host evidence used retired Java controller tests and does not establish the current native controller behavior. Current runtime acceptance remains unverified.

# Unverified: Target pedestrian warning startup application timing

Maps: Requirement `Pedestrian warning application evidence requires current disabled readback`; Scenarios `An accepted disable request has not reached vehicle readback` and `Saved disabled intent is already matched`. Unavailable observation: Source-bound target receipt adoption and separate daemon receipt time after reboot. Why unavailable: Host producer fixtures do not attest target injection, actual CAN transport or physical vehicle timing. Closure evidence: Coordinated native and host consumers plus fresh source-bound emulator case27, with physical vehicle timing separately retained.


### Requirement: Pedestrian-warning fatal failures are never retried

Every pedestrian-warning boundary that catches `Throwable`, including restore mutation, immediate readback, readiness details, selection, and cleanup, SHALL rethrow fatal VM failures before wrapping, logging, retrying, or suppressing them. A fatal restore failure SHALL NOT trigger readback or another CAN mutation attempt.

#### Scenario: Restore mutation throws a fatal failure

- **WHEN** the CAN disable action throws a fatal VM error
- **THEN** the exact fatal error propagates after one action attempt, with no readback and no retry


# Unverified: Retired Java controller evidence for Pedestrian-warning fatal failures are never retried

### Requirement: Pedestrian-warning intent survives restart without overriding user disarm

The `vehicle-drive-pedestrian-warning` agent SHALL persist only a user choice observed through the authoritative OEM state. It SHALL distinguish a completed lifecycle stop, including clean desired-state removal, from abrupt Android or process death with a durable source-owned lifecycle fence. The next lifecycle after a clean stop SHALL adopt the first authoritative OEM value before clearing the fence and SHALL NOT grant stale persisted intent restoration authority.

Runtime restoration authority SHALL come from OEM ACC OFF (`0`) followed by ACC ON (`2`) with readable CAN state. The agent SHALL retain observed OFF callbacks across intervening polls and preserve intent while OFF resets the sound value. An ordinary authoritative `1 -> 2` transition outside that power boundary SHALL be treated as the user's enable choice, SHALL durably disarm restoration, and SHALL NOT write CAN. Transport read failures, duplicate ON callbacks and elapsed time SHALL NOT manufacture a power boundary. The selected public OEM contract SHALL require `getAccStatus()I`, `onAccStateChanged(I)V` and owned listener registration; MCU value `1` SHALL remain unknown for this ACC API.

A durable pending-disarm fence SHALL block startup restoration. The agent SHALL confirm that fence before clearing its in-memory latch, confirm the cleared latch before clearing the fence, and retry safely if a durable step fails. Stop and uninstall SHALL perform no feature write. Cleanup SHALL cancel owned observation and retry work, unregister the observer, clean the contract binding, and durably record the clean-stop fence before acknowledging completion. Failed fencing or binding cleanup SHALL remain cleanup-pending and retain only the authority needed for retry.

#### Scenario: Android restarts after the CAN service is already available

- **WHEN** the persisted user choice is armed, no pending-disarm fence or clean-stop fence exists and the first authoritative OEM state after abrupt Android or process loss is the restorable baseline `2`
- **THEN** the agent starts bounded restoration after fresh ACC ON and available CAN state without waiting for an old transport disconnect

#### Scenario: A process stops between durable pedestrian-warning disarm steps

- **WHEN** the pending-disarm fence is durable but the cleared user latch or final fence clear is not yet durable
- **THEN** a restarted pedestrian-warning agent performs no vehicle restoration and retries the ordered disarm transaction

#### Scenario: The pedestrian-warning agent is stopped during observation or retry

- **WHEN** removal from desired state stops an active pedestrian-warning agent
- **THEN** its owned observer and scheduled work are canceled or remain explicitly cleanup-pending, and the stop path performs no vehicle write

#### Scenario: CAN values reset while the transport remains connected

- **WHEN** an armed pedestrian-warning agent observes ACC OFF, the sound resets to `2` while transport remains up, and ACC ON follows
- **THEN** intent remains armed through OFF and bounded restoration applies after ON, while a later manual enable outside the power boundary disarms without a CAN write

#### Scenario: Pedestrian warning is changed while its agent is cleanly stopped

- **WHEN** the pedestrian-warning agent durably records a clean desired-state removal, the stock setting becomes `2` while no observer is active, and the agent is enabled again in the same Android boot
- **THEN** the fresh lifecycle adopts `2`, durably clears the old armed choice through the ordered disarm fence, clears the clean-stop fence last, and performs no `CanBusManager.setVehicleState` call

# Unverified: Target vehicle agent behavior

### Requirement: Pedestrian warning selects one declarative structural CAN contract

The `vehicle-drive-pedestrian-warning` agent SHALL compile its declarative contract into immutable typed definitions and SHALL select exactly one complete runtime contract before reading or mutating CAN state. Selection SHALL verify the current package and process, required classes, method descriptors, static field descriptor, and the authoritative state identifier value `665`. It SHALL NOT use an APK SHA-256 allowlist or depend on a decompiler-generated one-letter member name. Missing, changed, pending, or ambiguous capabilities SHALL fail closed without a CAN mutation.

#### Scenario: The state identifier differs

- **WHEN** the runtime field exists but its authoritative value is not `665`
- **THEN** the contract does not match and the agent performs no CAN action


# Unverified: Retired Java controller evidence for Pedestrian warning selects one declarative structural CAN contract

### Requirement: Pedestrian warning restoration requires accepted ACK and disabled readback

The agent SHALL treat values `1` and `2` as disabled and enabled, require action acknowledgement `0`, and confirm disabled readback before accepting a restoration. A rejected action or failed bounded readback SHALL remain observable and SHALL NOT be accepted as restored.

#### Scenario: Disable acknowledgement or readback fails

- **WHEN** the action result is not `0` or bounded readback does not reach disabled value `1`
- **THEN** the restoration is not confirmed and the failure remains observable


# Unverified: Retired Java controller evidence for Pedestrian warning restoration requires accepted ACK and disabled readback

### Requirement: Pedestrian warning startup state reads recover across bounded cycles

Startup SHALL distinguish an absent durable key from an unavailable state store. An unavailable read SHALL preserve persisted intent and readiness pending. After a bounded retry cycle exhausts, the same wanted lifecycle SHALL schedule another bounded cycle with a positive delay before its first read. Recovery SHALL read the durable intent again and publish readiness exactly once. Stop or lifecycle replacement SHALL fence later reads, writes, cycle restarts, and readiness publication. No unavailable read SHALL invent an absent or false intent.

#### Scenario: State service recovers after a full retry budget

- **WHEN** durable state is unavailable throughout one complete cycle and later becomes readable with persisted armed true
- **THEN** another delayed cycle recovers, preserves true, and publishes ready once without publishing an outage failure

#### Scenario: Stop occurs between recovery cycles

- **WHEN** stop fences the lifecycle after the next state-read cycle has been scheduled
- **THEN** retained retry steps perform no later state read, write, or readiness publication

# Unverified: Retired Java controller evidence for Pedestrian warning startup state reads recover across bounded cycles


### Requirement: Absent pedestrian-warning intent adopts the initial OEM value

When the durable armed key is ABSENT and OEM sound state is authoritative, startup SHALL confirm an initial armed false for enabled sound `2` or armed true for disabled sound `1` before publishing ready. An unconfirmed state writer SHALL keep startup pending for retry. This initial seed SHALL NOT overwrite an existing durable intent and SHALL NOT write CAN.

#### Scenario: Enabled sound has no saved intent

- **WHEN** the armed key is absent, sound is enabled, and the state writer first rejects confirmation then succeeds
- **THEN** readiness remains pending until false is confirmed, then publishes ready exactly once without CAN mutation

#### Scenario: Disabled sound has no saved intent

- **WHEN** the armed key is absent and sound is disabled
- **THEN** startup confirms true and publishes ready exactly once without CAN mutation

# Unverified: Retired Java controller evidence for Absent pedestrian-warning intent adopts the initial OEM value


### Requirement: Pedestrian warning observes ACC power separately from transport

An armed user choice SHALL survive OEM ACC OFF while the binder link remains up and CAN values reset. ACC ON plus authoritative readable state SHALL permit restoring the choice with accepted ACK and readback. A later manual ON outside the power boundary SHALL disarm the choice without another CAN mutation. Cold abrupt activation with durable armed intent and the applicable active-lifecycle fence SHALL restore after fresh ACC ON without requiring a former disconnect.

#### Scenario: OFF resets state while the binder remains up

- **WHEN** an armed agent observes ACC OFF, a default CAN value and subsequent ACC ON while the binder connection remains up
- **THEN** intent remains true through OFF, restoration reaches disabled sound `1` after ON, and a later manual ON disarms without another vehicle write

#### Scenario: Cold armed activation finds ACC already ON

- **WHEN** durable armed intent survives abrupt loss and fresh ACC ON with readable default CAN state is available
- **THEN** bounded startup reconciliation restores disabled sound `1` and preserves the armed record without a transport disconnect

# Unverified: Retired Java controller evidence for Pedestrian warning observes ACC power separately from transport


### Requirement: Pedestrian warning timestamps actual OEM getter observations

The production CAN session SHALL record initial disabled-state observations as baseline `vehicle.state` and later read-status or semantic transitions. It SHALL sample the boot clock immediately after each getter returns or throws, preserve unavailable, nonmatching and matching values distinctly, and deduplicate identical observations. Baseline observations SHALL remain separate from accepted restore completion.

#### Scenario: The production getter changes availability and state

- **WHEN** the reflected OEM getter returns unavailable, enabled and disabled values and throws
- **THEN** diagnostics preserve baseline, actual read transitions and the original exception without treating baseline as restoration

# Unverified: Retired Java controller evidence for Pedestrian warning timestamps actual OEM getter observations

# Unverified: Current timing runtime acceptance

### Requirement: Pedestrian warning applicability includes the implemented roles

The authored logical and native applicability SHALL admit the implemented 8155 Free Android 9 and 11 EV and hybrid roles. Exact structural methods, fields, resources, properties and behavior probes SHALL remain necessary. Firmware identifiers and APK hashes SHALL NOT become compatibility gates. Unsupported roles SHALL preserve the saved driver choice.

#### Scenario: A role has no implemented backend

- **WHEN** the current runtime identifies Dreamer or NXP
- **THEN** the agent is unavailable before interception without changing the saved desired choice

# Unverified: Installed pedestrian warning role acceptance

### Requirement: Captured user input preserves immediate OEM execution

The input observer SHALL preserve the original OEM callback, event publication and setter while capturing an exact user choice through the owned lane. A failed save, closed callback or pending unhook SHALL NOT suppress that original action. Persistence failure SHALL be reported as a failure to save the choice for the next start, without claiming that the immediate OEM action failed.

#### Scenario: The owner cannot save a user choice

- **WHEN** an exact supported user action reaches the observer and its owned lane rejects the choice
- **THEN** the original OEM action still executes once and the description remains unchanged

#### Scenario: Teardown leaves a closed callback installed

- **WHEN** unhook needs a retry after the observer is closed
- **THEN** subsequent original OEM actions are not consumed and no new choice is captured by that closed observer

Host evidence: colocated input-session unit tests exercise these paths. Fresh emulator acceptance of this change remains required.

# Unverified: OEM input during owner or lifecycle transitions

## Unverified

### Unverified: Retired Java controller evidence for Pedestrian-warning fatal failures are never retried

Maps: Requirement `Pedestrian-warning fatal failures are never retried`; Scenarios `Restore mutation throws a fatal failure`. Unavailable observation: The complete stated branches and outcomes after retirement of the Java controller. Why unavailable: The former Java test selectors no longer exist; the native policy, owner, UI and transport tests cover related boundaries but have not been established as equivalent proof of every clause. Closure evidence: Trace each scenario against the current native and Java implementation and run exact named tests asserting its complete observable outcome; retain packaged and vehicle acceptance separately.

### Unverified: Retired Java controller evidence for Pedestrian warning selects one declarative structural CAN contract

Maps: Requirement `Pedestrian warning selects one declarative structural CAN contract`; Scenarios `The state identifier differs`. Unavailable observation: The complete stated branches and outcomes after retirement of the Java controller. Why unavailable: The former Java test selectors no longer exist; the native policy, owner, UI and transport tests cover related boundaries but have not been established as equivalent proof of every clause. Closure evidence: Trace each scenario against the current native and Java implementation and run exact named tests asserting its complete observable outcome; retain packaged and vehicle acceptance separately.

### Unverified: Retired Java controller evidence for Pedestrian warning restoration requires accepted ACK and disabled readback

Maps: Requirement `Pedestrian warning restoration requires accepted ACK and disabled readback`; Scenarios `Disable acknowledgement or readback fails`. Unavailable observation: The complete stated branches and outcomes after retirement of the Java controller. Why unavailable: The former Java test selectors no longer exist; the native policy, owner, UI and transport tests cover related boundaries but have not been established as equivalent proof of every clause. Closure evidence: Trace each scenario against the current native and Java implementation and run exact named tests asserting its complete observable outcome; retain packaged and vehicle acceptance separately.

### Unverified: Retired Java controller evidence for Pedestrian warning startup state reads recover across bounded cycles

Maps: Requirement `Pedestrian warning startup state reads recover across bounded cycles`; Scenarios `State service recovers after a full retry budget`, `Stop occurs between recovery cycles`. Unavailable observation: The complete stated branches and outcomes after retirement of the Java controller. Why unavailable: The former Java test selectors no longer exist; the native policy, owner, UI and transport tests cover related boundaries but have not been established as equivalent proof of every clause. Closure evidence: Trace each scenario against the current native and Java implementation and run exact named tests asserting its complete observable outcome; retain packaged and vehicle acceptance separately.

### Unverified: Retired Java controller evidence for Absent pedestrian-warning intent adopts the initial OEM value

Maps: Requirement `Absent pedestrian-warning intent adopts the initial OEM value`; Scenarios `Enabled sound has no saved intent`, `Disabled sound has no saved intent`. Unavailable observation: The complete stated branches and outcomes after retirement of the Java controller. Why unavailable: The former Java test selectors no longer exist; the native policy, owner, UI and transport tests cover related boundaries but have not been established as equivalent proof of every clause. Closure evidence: Trace each scenario against the current native and Java implementation and run exact named tests asserting its complete observable outcome; retain packaged and vehicle acceptance separately.

### Unverified: Retired Java controller evidence for Pedestrian warning observes ACC power separately from transport

Maps: Requirement `Pedestrian warning observes ACC power separately from transport`; Scenarios `OFF resets state while the binder remains up`, `Cold armed activation finds ACC already ON`. Unavailable observation: The complete stated branches and outcomes after retirement of the Java controller. Why unavailable: The former Java test selectors no longer exist; the native policy, owner, UI and transport tests cover related boundaries but have not been established as equivalent proof of every clause. Closure evidence: Trace each scenario against the current native and Java implementation and run exact named tests asserting its complete observable outcome; retain packaged and vehicle acceptance separately.

### Unverified: Retired Java controller evidence for Pedestrian warning timestamps actual OEM getter observations

Maps: Requirement `Pedestrian warning timestamps actual OEM getter observations`; Scenarios `The production getter changes availability and state`. Unavailable observation: The complete stated branches and outcomes after retirement of the Java controller. Why unavailable: The former Java test selectors no longer exist; the native policy, owner, UI and transport tests cover related boundaries but have not been established as equivalent proof of every clause. Closure evidence: Trace each scenario against the current native and Java implementation and run exact named tests asserting its complete observable outcome; retain packaged and vehicle acceptance separately.

### Unverified: Cluster PW visual runtime acceptance

Maps: Requirements `Cluster PW visual authority is a transient disabled observation` and `Cluster PW masking preserves unrelated visual sources`, and all their Scenarios. Unavailable observation: Complete authenticated live-lease delivery, genuine current A9/A11 object admission, canonical empty effective parent resources, preservation of unrelated fault indicators, enable/disable and process-restart restoration in the guest. Why unavailable: Native host fixtures, offline linking and original-symbol import audits do not execute the OEM QNX scene or its transport. Current named-resource identity checks do not establish immutable pixels or material contents. Closure evidence: A packaged signed module on coordinated A9 and A11 QNX targets, with correlated lease/process/generation logs and before/after indicator observations, including unknown authority and owner restart. This scope remains UNVERIFIED; no offline result is guest acceptance.

### Unverified: Target vehicle agent behavior

Maps: Requirement `Pedestrian-warning intent survives restart without overriding user disarm` and every Scenario under that requirement.

Unavailable observation: Host tests cannot prove CAN availability, OEM service behavior, transport-reset timing, or safety on a physical target vehicle. A named vehicle and firmware run is required.

Why unavailable: The host test environment cannot observe the named physical or cross-repository boundary.

Closure evidence: Run the mapped behavior on the stated target device, vehicle, packaged artifact, or cross-repository workflow and retain correlated logs and observations.

### Unverified: Current timing runtime acceptance

Maps: Requirement `Pedestrian warning timestamps actual OEM getter observations` and every Scenario under that requirement. Unavailable observation: Fresh final129 packaged runtime acceptance and all independent timing or freshness branches beyond the named host fixture. Why unavailable: This documentation stage does not run Android, OEM, device or vehicle workflows; a named fixture proves only its stated boundary. Closure evidence: Execute the owning complete host branches and selected immutable final129 runtime workflow, retaining boot and lifetime identity, actual read/completion records and explicit remaining Settings and guest clock limitations.

### Unverified: Installed pedestrian warning role acceptance

Maps: Requirement `Pedestrian warning applicability includes the implemented roles`; Scenario `A role has no implemented backend`. Unavailable observation: complete installed A9/A11 Free capability probes and negative Dreamer/NXP admission with unchanged saved desired state. Host metadata and selector checks do not prove runtime transport or vehicle behavior. Closure requires installed role-specific acceptance.

### Unverified: OEM input during owner or lifecycle transitions

Maps: Requirement `Captured user input preserves immediate OEM execution`; Scenarios `The owner cannot save a user choice` and `Teardown leaves a closed callback installed`. Unavailable observation: installed OEM callbacks, owner persistence failure and lifecycle teardown with immediate driver action. Host input-session fixtures do not prove the installed end-to-end path. Closure requires source-bound Android acceptance with actual OEM execution and correlated saved intent.
