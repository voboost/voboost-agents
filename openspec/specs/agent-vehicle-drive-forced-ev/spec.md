# Agent Vehicle Drive Forced EV specification

## Purpose

Define how `vehicle-drive-forced-ev` selects a supported OEM contract and restores Forced EV intent.

## Requirements

### Requirement: Forced EV application evidence confirms the complete selected backend semantics

The backend target SHALL publish optional application evidence only for current saved armed intent with current generation, selected binding, resumed lifecycle, ACC authority and available transport. A restore SHALL publish writeVerified only after its accepted action and complete selected-contract readback; actual already-matched state with no pending restore MAY publish matchedNoop. Free confirmation SHALL include forced-ev-active; atomic Dreamer confirmation SHALL include both forced-ev-active and drive-mode-electric. A partial atomic match, pending action, baseline-only value or readiness alone SHALL NOT confirm application. A successful application callback SHALL be one-shot per activation; later polls SHALL NOT repeat diagnostic verification reads after publication. Missing Android clock and nonfatal diagnostic failures SHALL preserve functional ready and restore. The VehicleSetting intent-only target SHALL NOT publish a backend receipt.

#### Scenario: Atomic readback is only partially matched

- **WHEN** forced state matches but the selected atomic contract's Electric mode does not
- **THEN** no application receipt is published; a later complete current match may publish the complete semantic set

#### Scenario: Saved Forced EV is already matched

- **WHEN** startup observes the actual saved armed state without a pending restore
- **THEN** one qualified matchedNoop receipt is published without a vehicle write

#### Scenario: Optional diagnostics fail or the target only delivers intent

- **WHEN** the Android clock is unavailable, the application callback throws a nonfatal exception, or VehicleSetting delivers an intent
- **THEN** functional readiness continues and no unqualified backend receipt is fabricated

Historical host evidence used retired Java controller tests and does not establish the current native controller behavior. Current runtime acceptance remains unverified.

# Unverified: Target Forced EV startup application timing

Maps: Requirement `Forced EV application evidence confirms the complete selected backend semantics`; Scenarios `Atomic readback is only partially matched`, `Saved Forced EV is already matched` and `Optional diagnostics fail or the target only delivers intent`. Unavailable observation: A source-bound daemon accepts the current backend receipt after an actual target reboot and reports its separate monotonic receipt time. Why unavailable: Host controller and Robolectric fixtures do not prove injected OEM process, target transport or physical vehicle timing. Closure evidence: Coordinated native and product status consumers plus fresh source-bound emulator case27; physical vehicle timing remains separate.


### Requirement: Forced EV declarations compile into immutable signed definitions

`vehicle-drive-forced-ev` SHALL keep its sole authored OEM package/process, runtime vehicle-family predicate, class/member/descriptor, VehicleState ID, semantic, action, accepted ACK, eventual readback and named runtime-handle declarations in `VehicleDriveForcedEvContracts.json`. A strict deterministic build-time compiler SHALL reject duplicate keys before normalization, unknown keys at every node, empty combinators, bounds/depth/count violations, malformed descriptors, invalid typed values, duplicate IDs and unresolved semantic/read/action/verification references. It SHALL generate only immutable typed Java definitions under the build directory for javac/D8 compilation. Runtime code and the module DEX SHALL NOT load or parse the source JSON or an unsigned device-local override, and the release SHALL NOT ship a JSON companion. The existing signed catalog's exact module DEX SHA-256 SHALL be the complete runtime authentication binding; a generated source SHA-256 MAY be logged for reproducibility but SHALL NOT be a trust authority or selector input.

#### Scenario: A Forced EV declaration is malformed

- **WHEN** the authored JSON contains a duplicate or unknown key, invalid bound, malformed descriptor, invalid typed value, duplicate ID, or unresolved reference
- **THEN** compilation fails before javac, D8, signing, or runtime selection

# Unverified: Host evidence for Forced EV declarations compile into immutable signed definitions
### Requirement: Forced EV selection admits exactly one structural contract

The generic `AgentContractSelector` SHALL evaluate the typed declaration only through root-owned lifecycle-bound runtime facts and non-mutating allowlisted probes. The exact `runtimeFacts.vehicle` value selects Free versus Dreamer; unknown remains `PENDING`. Package, process, exact class and member descriptors, and static VehicleState IDs are hard structural predicates. A structural mismatch SHALL produce `UNSUPPORTED`; more than one complete match SHALL produce `AMBIGUOUS`; exactly one complete match with no pending competitor SHALL be bindable. Evaluation SHALL preserve safe short-circuiting and diagnostics SHALL mark unvisited siblings `SKIPPED`. Agent config, APK SHA, build fingerprint, firmware or version string, model identity, and mutation SHALL NOT be selector gates.

#### Scenario: Vehicle-family evidence is not available

- **WHEN** every structural predicate may match but the authenticated root-owned vehicle runtime fact is unknown
- **THEN** selection remains `PENDING`, no contract is selected, and no binding is exposed

#### Scenario: An unrecognized host requests activation

- **WHEN** the package or exact process differs from every authored contract host
- **THEN** activation fails before reading or writing shared vehicle authority, installing hooks, or requesting a vehicle mutation, and cancellation does not write the vehicle lifecycle

#### Scenario: A second contract is still pending

- **WHEN** one contract matches completely while another structurally viable contract is still pending
- **THEN** selection remains `PENDING` rather than partially binding the first contract

#### Scenario: Multiple contracts match completely

- **WHEN** more than one contract matches every structural predicate
- **THEN** selection is `AMBIGUOUS`, no contract is selected, and no binding is exposed

# Unverified: Retired FEV host integration evidence for Forced EV selection admits exactly one structural contract

### Requirement: Explicit OFF delegates vehicle mutation after durable disarm

The recognized Free drawer OFF callback SHALL suppress its original CAN mutation and transfer the intent through native ownership without waiting for a daemon acknowledgement on the UI thread. The VehicleSetting OFF callback SHALL preserve original UI, tracking and feedback scheduling while suppressing only its matching synchronous CAN OFF within the callback scope. Backend OFF mutation SHALL require revoked and drained ON authority and completed durable disarm. Native enqueue rejection SHALL report an error without replaying the original OFF or claiming that the vehicle changed. Logical input stop SHALL preserve already transferred pending input; an active VehicleSetting callback SHALL retain its CAN interception until its paired completion, including original exceptions and nested callbacks.

Every recognized input SHALL obtain a fresh native handoff even when the local pending or confirmed choice has the same value; another input process can supersede that local observation before desired delivery arrives.

#### Scenario: Another input process supersedes local observations

- **WHEN** a new recognized OFF arrives while the local target still has pending or confirmed OFF from an older interaction
- **THEN** the new click transfers fresh ownership rather than being discarded by local deduplication

#### Scenario: Drawer OFF waits for committed intent

- **WHEN** a recognized OFF is transferred but backend delivery is delayed and the input target stops
- **THEN** no original OEM OFF or backend ON is admitted during pending input, and delivered OFF produces one release after durable disarm

#### Scenario: Persistence is unavailable before release

- **WHEN** backend OFF is delivered while durable state confirmation fails
- **THEN** the vehicle remains unchanged until durable disarm completes, after which one OFF release is permitted

#### Scenario: Native ownership is rejected

- **WHEN** a recognized drawer OFF cannot transfer ownership
- **THEN** the original mutation remains suppressed, no vehicle success is invented, and a later click can retry ownership

#### Scenario: VehicleSetting preserves OEM behavior around scoped CAN interception

- **WHEN** recognized OFF enters nested OEM callbacks or input stop and an original exception occur before the CAN write
- **THEN** original callback behavior runs, matching scoped CAN OFF remains intercepted, unrelated writes remain unaffected, and final completion clears the scope and retires hooks

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentContractSelectorTest.unknownVehicleFactIsPendingWithoutExposedBinding'

Gate contract: Maps: Requirement `Forced EV selection admits exactly one structural contract`; Scenario `Vehicle-family evidence is not available`. Preconditions: The host fixture supplies unknown authenticated vehicle-family evidence while the authored structural catalog remains otherwise available. Observable result: Selection is `PENDING`, returns no selected contract, and exposes no binding. Evidence boundary: Host selector behavior only; activation retries, resource cleanup, observers, vehicle writes, target Android integration, and vehicle behavior are not exercised.



# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentContractSelectorTest.completeMatchWaitsForStructurallyViablePendingCompetitor'

Gate contract: Maps: Requirement `Forced EV selection admits exactly one structural contract`; Scenario `A second contract is still pending`. Preconditions: The typed host catalog contains one completely matching contract and one structurally viable contract whose chip fact is unavailable. Observable result: Selection remains `PENDING`, returns no selected contract, and exposes no binding for the complete partial winner. Evidence boundary: Host selector behavior only; activation retries, target Android integration, and vehicle behavior are not exercised.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentContractSelectorTest.twoExactMatchesAreAmbiguousAndNeverBindable'

Gate contract: Maps: Requirement `Forced EV selection admits exactly one structural contract`; Scenario `Multiple contracts match completely`. Preconditions: The typed host catalog contains two copies of the same completely matching structural contract. Observable result: Selection is `AMBIGUOUS`, returns no selected contract, and exposes no binding. Evidence boundary: Host selector behavior only; target Android integration and vehicle behavior are not exercised.
# Unverified: Retired FEV host integration evidence for Explicit OFF delegates vehicle mutation after durable disarm

# Unverified: Native owned input and physical OFF acceptance

### Requirement: Forced EV actions use bound handles, one mutation, and verified readback

The binding SHALL resolve every OEM type, method, and field used by the agent exactly once into immutable named handles. The Free contract SHALL require the exact `static final int IVI_SOC_FORCEEVMODE == 5`, and its action SHALL consume that verified bound field rather than a separate integer literal. Feature runtime SHALL consume only binding semantics, actions, and handles and SHALL NOT duplicate the OEM reflection contract in imperative code. The binding SHALL re-run exact-one selection immediately before each action and SHALL preserve `PENDING` as retryable without mutation. A changed, unsupported, or ambiguous selection SHALL be terminal without mutation, and an attempted action SHALL never fall back to another contract. A rejected or exceptional ACK SHALL be terminal after exactly one invocation; an accepted ACK SHALL start verification-only retries and SHALL NOT repeat the mutation. Semantic snapshots SHALL read each referenced read slot exactly once. Action completion SHALL require the declared accepted ACK and authoritative read-after-write verification; the final retry budget SHALL retain a readback. Structured bounded debug diagnostics SHALL cover source hash, every visited or skipped predicate path, aggregate and final selection, VehicleState IDs and value domains, pre-write revalidation, every read and write, ACK class and value, and verification state without secrets, configuration paths, or throwable stack spam.

#### Scenario: Runtime identity changes before mutation

- **WHEN** pre-write revalidation returns pending, unsupported, ambiguous or a different selected ID
- **THEN** no action is invoked; only pending is retryable, and no alternate action is attempted

#### Scenario: The OEM action rejects or awaits readback

- **WHEN** the single declared action invocation returns a rejected/exceptional ACK, or returns an accepted ACK before direct readback converges
- **THEN** rejection stops terminally after that one mutation, while acceptance retries only authoritative readback and never invokes the action again

# Unverified: Host evidence for Forced EV actions use bound handles, one mutation, and verified readback
### Requirement: Forced EV runtime support follows the implemented structural catalog

The implemented runtime catalog SHALL contain two vehicle mutation contracts and two VehicleSetting input contracts for the same logical agent ID. The vehicle Free contract SHALL require the exact direct `setVehicleState(VehicleState,int)` method, `IVI_SOC_MODESET` VehicleState value `957`, and `static final int IVI_SOC_FORCEEVMODE == 5`; the Dreamer contract SHALL additionally require the exact `setVehicleAndAirConditionBundleState(Bundle,Bundle)` method and `FORCE_EV_MODE_SET` VehicleState value `1198`. Both contracts SHALL use only their declared package, process, runtime vehicle-family fact, classes, methods, descriptors, fields, and field values as selector predicates. APK SHA-256, firmware name or version, build fingerprint, and model identity SHALL NOT select a contract. A pre-contract shape SHALL fail closed because required Forced-EV members are absent, not because a firmware is named. Dreamer SHALL use no unproven ACC marker. MegaCar SHALL remain outside this catalog.

#### Scenario: A runtime lacks the required Forced EV structure

- **WHEN** a committed negative fixture or live runtime lacks a required method, descriptor, field, or field value
- **THEN** no Forced EV contract is selected and no vehicle mutation is attempted

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentContractSelectorTest.actualMissingFamilyCapabilityIsUnsupported'

Gate contract: Maps: Requirement `Forced EV runtime support follows the implemented structural catalog`; Scenario `A runtime lacks the required Forced EV structure`. Preconditions: Repository fixtures encode complete Free and Dreamer contracts and missing or changed method, descriptor, field, and value boundaries. Observable result: Only complete contracts select and expose constants `5` and `1198`; every incomplete variant rejects before binding. Evidence boundary: Host contract behavior only; it does not prove CAN mutation, readback, safety, or behavior in a vehicle.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentContractSelectorTest.free412CorpusCapabilityAbsenceIsUnsupportedBeforeBinding'

Gate contract: Maps: Requirement `Forced EV runtime support follows the implemented structural catalog`; Scenario `A runtime lacks the required Forced EV structure`. Preconditions: The probe omits one required capability while all other runtime facts and common API declarations remain compatible. Observable result: `AgentContractSelector` returns `UNSUPPORTED` with `contract-no-match`, returns no selected contract, and performs no binding resolution. Evidence boundary: Host selector behavior only; it does not exercise listener registration, mutation, Android integration, CAN behavior, or vehicle behavior.
### Requirement: Forced EV intent survives restart without overriding user disarm

`vehicle-drive-forced-ev` SHALL retain a confirmed armed choice until an explicit OEM Forced EV OFF input is delivered through its own signed `intent` enum option. Ordinary Hybrid, Save and Electric transitions, stock resets, false readback and clean agent disable/re-enable SHALL NOT clear that choice. Each return to Electric SHALL restore Forced EV with one accepted action and authoritative readback. A non-electric ordinary mode SHALL retain intent without a vehicle mutation. The default `observe` option SHALL preserve existing durable intent; `on` and `off` SHALL represent explicit user choices. The same logical agent SHALL observe the OEM Forced EV switch in its additional `com.qinggan.app.vehiclesetting` target, using the exact bound `onHintSwitchClick` state/value for OFF and the OEM `notify_force_ev_open` publish event for ON. Input hooks SHALL be owned by the target lifecycle and SHALL cancel pending retries on stop. The existing owner-authenticated enum event and monotonic desired snapshot delivery SHALL carry choices to the vehicle target without a new wire protocol. Delivery is asynchronous; revocation begins when the vehicle target consumes the explicit OFF snapshot. An explicit OFF SHALL block re-arm from stale Forced EV readback until a newer explicit ON. Restoration SHALL retain intent during OEM ACC OFF (`0`) and require ACC ON (`2`) plus transport readiness before applying it. An observed OFF callback SHALL remain a restoration boundary even when OFF and ON arrive between polls. A durable armed prior-active lifecycle SHALL restore after fresh authoritative ACC ON and transport readiness on cold activation. Duplicate ON callbacks, elapsed time, or transport read failures SHALL NOT manufacture a power boundary or user-disarm proof. A non-electric state SHALL permit restoration only when the selected structural contract declares the atomic restore action; contracts without that capability SHALL wait without mutation. A durable pending-disarm fence SHALL block startup restoration. Current-activation user disarm SHALL revoke the restore authority epoch and drain any already-admitted vehicle mutation before durable latch clearing begins; a canceled or stale restore task SHALL NOT invoke an action after that authority is revoked. A disarm or stop reentered synchronously from an admitted OEM mutation SHALL revoke authority immediately, return cleanup-pending without waiting on its own admission, and complete draining and persistence or cleanup only after that OEM call unwinds. User disarm SHALL confirm its durable fence before clearing the in-memory latch, confirm the cleared latch before clearing the fence, and retry safely if any durable step fails. A newer observed re-arm SHALL serialize older fence debt before confirming armed state so a stale retry cannot overwrite it. Stop SHALL cancel owned work and unregister owned observers without writing vehicle state or manufacturing a user choice. A clean re-enable SHALL retain durable armed intent and wait for Electric unless an authoritative cold or ACC boundary permits the declared atomic restore.

#### Scenario: A process stops between durable disarm steps

- **WHEN** the pending-disarm fence is durable but the cleared user latch or final fence clear is not yet durable
- **THEN** a restarted agent performs no vehicle restoration and retries the ordered disarm transaction

#### Scenario: The agent is stopped during observation or retry

- **WHEN** removal from desired state stops an active Forced EV agent
- **THEN** its owned observers and scheduled work are canceled or remain explicitly cleanup-pending, and the stop path performs no vehicle write

# Unverified: Target vehicle agent behavior

### Requirement: Sticky intent distinguishes explicit input from ordinary mode state

The same logical Forced EV agent SHALL retain armed intent through Hybrid, Save, stock resets and clean disable/re-enable. Every return to Electric SHALL permit one restore with authoritative vehicle feedback. Unknown vehicle feedback and unavailable transport SHALL retain intent without mutation. A delivered explicit OFF SHALL revoke restore admission before persistence and SHALL fence stale feedback and pending restore retries. A newer explicit ON SHALL serialize older disarm debt before re-arming. Stop SHALL retire owned input hooks without retracting an intent already transferred to native ownership or changing shared vehicle lifecycle state in the input target.

#### Scenario: Ordinary mode cycles return to Electric

- **WHEN** an armed user cycles Hybrid, Save and Electric repeatedly
- **THEN** each Electric return requests Forced EV once, waits for vehicle feedback, and preserves armed intent until an explicit OFF snapshot arrives

#### Scenario: A stock reset or clean re-enable returns ordinary Electric

- **WHEN** a stock reset returns ordinary Electric or the cleanly stopped armed agent is enabled again
- **THEN** the saved choice remains armed and restores after accepted request and vehicle feedback

#### Scenario: Explicit OFF interrupts a pending restore and persistence is unavailable

- **WHEN** explicit OFF arrives during deferred restore feedback and durable confirmation is unavailable, then a newer explicit ON arrives after recovery
- **THEN** OFF admits no further vehicle request, ON serializes the old persistence debt, and cancellation prevents later requests

#### Scenario: Feedback or transport is unavailable

- **WHEN** armed intent encounters unknown feedback or disconnected transport before Electric returns
- **THEN** no mutation occurs during unavailable input and restoration resumes only after authoritative input recovers

#### Scenario: A newer OFF arrives during ON persistence

- **WHEN** explicit OFF reenters the confirmation of a newer ON after an incomplete older disarm
- **THEN** the final durable armed value is false and no restore request is admitted

#### Scenario: The VehicleSetting input target receives OEM choices

- **WHEN** the bound OFF click or confirmed-ON publish method runs, followed by logical input stop
- **THEN** only the owning signed intent option is transferred, unrelated events are ignored, owned hooks are retired, native-owned pending intent is not canceled, and shared vehicle lifecycle state is not written







# Unverified: Retired FEV host integration evidence for Sticky intent distinguishes explicit input from ordinary mode state

### Requirement: Forced EV startup state reads recover across bounded cycles

Startup SHALL distinguish an absent durable key from an unavailable state store. An unavailable read SHALL preserve persisted intent and readiness pending. After a bounded retry cycle exhausts, the same wanted lifecycle SHALL schedule another bounded cycle with a positive delay before its first read. Recovery SHALL read the durable intent again and publish readiness exactly once. Stop or lifecycle replacement SHALL fence later reads, writes, cycle restarts, and readiness publication. No unavailable read SHALL invent an absent or false intent.

#### Scenario: State service recovers after a full retry budget

- **WHEN** durable state is unavailable throughout one complete cycle and later becomes readable with persisted armed true
- **THEN** another delayed cycle recovers, preserves true, and publishes ready once without publishing an outage failure

#### Scenario: Stop occurs between recovery cycles

- **WHEN** stop fences the lifecycle after the next state-read cycle has been scheduled
- **THEN** retained retry steps perform no later state read, write, or readiness publication

# Unverified: Retired Java controller evidence for Forced EV startup state reads recover across bounded cycles


### Requirement: Forced EV observes ACC power separately from transport

An armed user choice SHALL survive OEM ACC OFF while the binder link remains up and CAN values reset. ACC ON plus authoritative readable state SHALL permit restoring the choice with accepted ACK and readback. A delivered explicit OEM Forced EV OFF input SHALL disarm the choice. When the selected contract declares release-forced-ev and fresh ACC ON, transport readiness and actual Forced EV are observed, the agent SHALL compensate an earlier restore using the declared ordinary Electric action after draining the restore writer. An ordinary Electric readback without explicit OFF SHALL preserve armed intent. Cold abrupt activation with durable armed intent and the applicable active-lifecycle fence SHALL restore after fresh ACC ON without requiring a former disconnect.

#### Scenario: OFF resets state while the binder remains up

- **WHEN** an armed agent observes ACC OFF, a default CAN value and subsequent ACC ON while the binder connection remains up
- **THEN** intent remains true through OFF, restoration reaches forced mode `5` after ON, and a delivered explicit Forced EV OFF disarms without another vehicle write

#### Scenario: Cold armed activation finds ACC already ON

- **WHEN** durable armed intent survives abrupt loss and fresh ACC ON with readable default CAN state is available
- **THEN** bounded startup reconciliation restores forced mode `5` and preserves the armed record without a transport disconnect

# Unverified: Retired Java controller evidence for Forced EV observes ACC power separately from transport


### Requirement: Startup restoration readiness follows vehicle readback

When saved active Forced EV intent requires a startup restore, the agent SHALL remain starting until the vehicle-applied readback confirms the selected contract's Forced EV state. An accepted command SHALL NOT publish ready. Already-matching state and a startup with no requested restore MAY publish ready without a mutation. Cancellation SHALL fence later readiness publication.

#### Scenario: Startup command is accepted before vehicle feedback

- **WHEN** the saved active intent requests Forced EV but the vehicle still reports ordinary Electric after accepting the command
- **THEN** readiness stays pending until vehicle feedback reports Forced EV


# Unverified: Retired FEV host integration evidence for Startup restoration readiness follows vehicle readback

### Requirement: Vehicle semantic observations retain backend read time

Vehicle semantic diagnostics SHALL retain the first backend observation as a baseline and later read-status or semantic transitions, deduplicating identical polling. Each distinct backend read SHALL be sampled immediately after return using `android.elapsedRealtime` and `observedAtBootMs`; failed clock sampling SHALL use unavailable `-1`. Snapshot evaluation SHALL preserve individual backend read timestamps. A baseline match and a later owner-verified match SHALL NOT establish mutation causality.

#### Scenario: A vehicle backend changes from unavailable to matching

- **WHEN** the actual binding reads an unavailable backend, a nonmatch and a match with repeated polling
- **THEN** baseline and transitions retain their individual boot timestamps while duplicate polls add no transition

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentContractBindingTest.vehicleTimingKeepsBaselineUnknownAndMatchingTransition'

Gate contract: Maps: Requirement `Vehicle semantic observations retain backend read time`; Scenario `A vehicle backend changes from unavailable to matching`. Preconditions: The production binding uses the host executor and controlled monotonic clock. Observable result: Unavailable baseline, nonmatch and match remain distinct with deduplicated transitions. Evidence boundary: Host binding only; actual Android clock and vehicle timing require fresh runtime evidence.

# Unverified: Current timing runtime acceptance

### Requirement: Forced EV explicit OFF limits physical changes to the declared release action

An enabled agent with explicit OFF intent SHALL sample the selected binding's existing physical semantic snapshot at the existing monitor cadence without rearming or changing persisted intent. Without a declared release-forced-ev capability it SHALL return without vehicle actions. With that capability, fresh complete ACC ON, transport-ready and actual Forced EV SHALL permit one accepted release to ordinary Electric while awaiting readback, after the restore writer drains. A separate OFF writer authority SHALL be revoked by newer ON and drained before ON rearming or lifecycle stop completes. OFF SHALL revalidate lifecycle, binding and intent epoch after its fresh snapshot and acquire a new dispatch admission in the same OFF authority epoch; revocation during the snapshot SHALL prevent dispatch. Once that final admission is granted, later revocation SHALL drain the admitted call without holding the agent monitor across OEM execution. Authoritative `reconcile.snapshot` publication SHALL require the same enabled lifecycle generation, selected binding, intent epoch and explicit OFF intent at completion as at admission. Incomplete reads and nonfatal diagnostic failures SHALL remain diagnostic only without restoration retries or agent faults. Raw binding `vehicle.state` diagnostics describe physical reads and SHALL NOT attest OFF intent; they retain the backend timestamp and transition deduplication contract above. Reconcile snapshots are fresh evaluations, distinct from deduplicated raw backend transitions.

#### Scenario: An enabled OFF agent observes physical Forced EV

- **WHEN** an enabled matching agent has explicit OFF intent while the OEM physically reports Forced EV without an admitted release writer (or without a declared release-forced-ev capability)
- **THEN** the existing reconcile samples physical state and publishes it without a vehicle action, persistence or rearming

#### Scenario: An OFF physical read is unavailable

- **WHEN** an enabled agent has explicit OFF intent and unavailable physical fields
- **THEN** the diagnostic sample does not retry restoration, fault the agent or rearm intent

#### Scenario: An OFF physical read throws a nonfatal failure

- **WHEN** an enabled OFF agent encounters a nonfatal diagnostic read failure
- **THEN** the reconcile returns without a vehicle action, persistence or restore failure

#### Scenario: An obsolete OFF worker requests observation

- **WHEN** an OFF worker belongs to an obsolete lifecycle generation
- **THEN** it performs no physical read, vehicle action or persistence

#### Scenario: OFF observation loses ownership while reading

- **WHEN** intent changes to ON, the OFF intent epoch changes, the selected binding changes, or the agent is cancelled during either successful or failing reads
- **THEN** each of the eight combinations suppresses authoritative reconcile publication, vehicle actions and persistence

#### Scenario: An armed restore overtakes an explicit OFF click

- **WHEN** the OEM click writes ordinary Electric, the still-armed backend restores Forced EV before asynchronous OFF delivery, and the selected contract declares release-forced-ev
- **THEN** delivered OFF revokes and drains the ON writer, clears durable armed intent and issues at most one accepted ordinary Electric release while awaiting feedback
- **AND** Hybrid, Save, already ordinary Electric, unknown state or unavailable transport do not grant release authority
- **AND** a newer explicit ON or lifecycle stop revokes and drains the separate OFF writer before granting replacement restore authority

#### Scenario: OFF loses authority during its final physical read

- **WHEN** a newer ON, lifecycle stop, changed intent epoch or replaced binding revokes OFF during the second snapshot, including a nonfatal read failure
- **THEN** the old OFF worker sends no release action and grants no replacement restore authority until its read admission drains

# Unverified: Retired Java controller evidence for Forced EV explicit OFF limits physical changes to the declared release action

# Unverified: Explicit OFF diagnostic runtime integration

### Requirement: Free launcher drawer preserves explicit switch intent

The same vehicle-drive-forced-ev agent SHALL own an additional input-only com.qinggan.app.launcher target. The Free launcher drawer contract SHALL bind ComponentMiddleView.handlePowerHold(boolean), its BaseComponentView.mState field and AppConfig.isH97 predicate. Only showDialog=true with the Free predicate and displayed Forced EV state SHALL submit explicit OFF through the existing authenticated intent option route. showDialog=false belongs to ordinary Hybrid/Save/Electric mode cycling and SHALL NOT disarm sticky intent. A click while already ordinary Electric SHALL NOT infer ON: only the existing VehicleSetting disclaimer confirmation event grants ON intent. This launcher input role SHALL NOT read or write the vehicle lifecycle state store, claim vehicle startup application, or create a separate logical agent.

#### Scenario: Drawer OFF after returning to Electric

- **WHEN** a user enabled Forced EV, completed Hybrid then Save then Electric, and explicitly turns the drawer Forced EV switch off
- **THEN** the owned launcher hook delivers intent=off, the vehicle target persists armed=false, and ordinary Electric remains after further polls and next activation
- **AND** ordinary mode-cycle handlePowerHold(false), other OEM families, stopped hooks and unconfirmed ON clicks do not deliver OFF or manufacture ON intent


# Unverified: Retired FEV host integration evidence for Free launcher drawer preserves explicit switch intent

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

### Requirement: Electric gestures release newer driver actions only after drain

The Electric action protocol SHALL distinguish a pending user command, draining earlier source work from any intent revision, and a terminal drained uncertain result. A terminal drained result SHALL never replay Electric or project Forced EV. A newer driver mode selection SHALL cancel older authority and run after its command is drained. Explicit OFF SHALL invalidate queued Electric projections even after command completion. Pending drain observation SHALL continue until terminal completion rather than permanently stopping after a UI polling deadline. A completed gesture SHALL fence automatic restoration until a new mode cycle, explicit intent or power activation without erasing saved intent. Observer shutdown SHALL preserve the newest deferred driver mode selection while older work drains; a later OFF SHALL supersede older queued selections.

#### Scenario: The command completes with an uncertain result

- **WHEN** the owner drains an Electric command with an uncertain terminal result
- **THEN** the UI releases its gesture without replaying Electric and permits the newest driver selection

#### Scenario: Automatic restoration already owns the source

- **WHEN** Electric is selected while an earlier source command from the same or an older intent revision owns the transport
- **THEN** the owner withdraws and drains that command without attributing its result to the gesture or issuing a competing command

#### Scenario: OFF precedes a queued accepted projection

- **WHEN** OFF arrives after acceptance but before the queued Electric projection runs
- **THEN** the queued projection cannot set Forced EV on

# Unverified: Installed Electric drain and OFF acceptance

### Requirement: Forced EV applicability includes the implemented roles

The authored logical and native applicability SHALL admit the implemented 8155 Free Android 9 and 11 hybrid roles. Exact structural methods, fields, resources, properties and behavior probes SHALL remain necessary. Firmware identifiers and APK hashes SHALL NOT become compatibility gates. Unsupported roles SHALL preserve the saved driver choice.

#### Scenario: A role has no implemented backend

- **WHEN** the current runtime identifies Dreamer or NXP
- **THEN** the agent is unavailable before interception without changing the saved desired choice

# Unverified: Installed Forced EV role acceptance

## Unverified

### Unverified: Native owned input and physical OFF acceptance

Maps: Requirement `Explicit OFF delegates vehicle mutation after durable disarm`; Scenarios `Another input process supersedes local observations`, `Drawer OFF waits for committed intent`, `Persistence is unavailable before release`, `Native ownership is rejected`, and `VehicleSetting preserves OEM behavior around scoped CAN interception`. Unavailable observation: Correlated native ownership and durable handoff, cross-process ordering, drained prior ON work, release and independent physical feedback, including process death before handoff. Why unavailable: Separate UI, owner and controller fixtures do not execute the full installed path or observe the vehicle. Closure evidence: Run named integrated tests for each complete branch and retain correlated installed emulator and physical vehicle observations; pending input alone is not a durable receipt.

### Unverified: Retired FEV host integration evidence for Forced EV selection admits exactly one structural contract

Maps: Requirement `Forced EV selection admits exactly one structural contract`; Scenarios `Vehicle-family evidence is not available`, `An unrecognized host requests activation`, `A second contract is still pending`, `Multiple contracts match completely`. Unavailable observation: Complete current native, owner, UI and transport outcomes for these scenarios. Why unavailable: The former Android fixture methods were removed with the Java controller, and narrower native or UI tests do not by themselves establish the complete end-to-end contract. Closure evidence: Trace each scenario to the current implementation and execute named tests covering all required branches and observations; independently retain installed Android, transport and vehicle evidence where applicable.

### Unverified: Retired FEV host integration evidence for Explicit OFF delegates vehicle mutation after durable disarm

Maps: Requirement `Explicit OFF delegates vehicle mutation after durable disarm`; Scenarios `Another input process supersedes local observations`, `Drawer OFF waits for committed intent`, `Persistence is unavailable before release`, `Native ownership is rejected`, `VehicleSetting preserves OEM behavior around scoped CAN interception`. Unavailable observation: Complete current native, owner, UI and transport outcomes for these scenarios. Why unavailable: The former Android fixture methods were removed with the Java controller, and narrower native or UI tests do not by themselves establish the complete end-to-end contract. Closure evidence: Trace each scenario to the current implementation and execute named tests covering all required branches and observations; independently retain installed Android, transport and vehicle evidence where applicable.

### Unverified: Retired FEV host integration evidence for Sticky intent distinguishes explicit input from ordinary mode state

Maps: Requirement `Sticky intent distinguishes explicit input from ordinary mode state`; Scenarios `Ordinary mode cycles return to Electric`, `A stock reset or clean re-enable returns ordinary Electric`, `Explicit OFF interrupts a pending restore and persistence is unavailable`, `Feedback or transport is unavailable`, `A newer OFF arrives during ON persistence`, `The VehicleSetting input target receives OEM choices`. Unavailable observation: Complete current native, owner, UI and transport outcomes for these scenarios. Why unavailable: The former Android fixture methods were removed with the Java controller, and narrower native or UI tests do not by themselves establish the complete end-to-end contract. Closure evidence: Trace each scenario to the current implementation and execute named tests covering all required branches and observations; independently retain installed Android, transport and vehicle evidence where applicable.

### Unverified: Retired FEV host integration evidence for Startup restoration readiness follows vehicle readback

Maps: Requirement `Startup restoration readiness follows vehicle readback`; Scenarios `Startup command is accepted before vehicle feedback`. Unavailable observation: Complete current native, owner, UI and transport outcomes for these scenarios. Why unavailable: The former Android fixture methods were removed with the Java controller, and narrower native or UI tests do not by themselves establish the complete end-to-end contract. Closure evidence: Trace each scenario to the current implementation and execute named tests covering all required branches and observations; independently retain installed Android, transport and vehicle evidence where applicable.

### Unverified: Retired FEV host integration evidence for Free launcher drawer preserves explicit switch intent

Maps: Requirement `Free launcher drawer preserves explicit switch intent`; Scenarios `Drawer OFF after returning to Electric`. Unavailable observation: Complete current native, owner, UI and transport outcomes for these scenarios. Why unavailable: The former Android fixture methods were removed with the Java controller, and narrower native or UI tests do not by themselves establish the complete end-to-end contract. Closure evidence: Trace each scenario to the current implementation and execute named tests covering all required branches and observations; independently retain installed Android, transport and vehicle evidence where applicable.

### Unverified: Retired Java controller evidence for Forced EV startup state reads recover across bounded cycles

Maps: Requirement `Forced EV startup state reads recover across bounded cycles`; Scenarios `State service recovers after a full retry budget`, `Stop occurs between recovery cycles`. Unavailable observation: The complete stated branches and outcomes after retirement of the Java controller. Why unavailable: The former Java test selectors no longer exist; the native policy, owner, UI and transport tests cover related boundaries but have not been established as equivalent proof of every clause. Closure evidence: Trace each scenario against the current native and Java implementation and run exact named tests asserting its complete observable outcome; retain packaged and vehicle acceptance separately.

### Unverified: Retired Java controller evidence for Forced EV observes ACC power separately from transport

Maps: Requirement `Forced EV observes ACC power separately from transport`; Scenarios `OFF resets state while the binder remains up`, `Cold armed activation finds ACC already ON`. Unavailable observation: The complete stated branches and outcomes after retirement of the Java controller. Why unavailable: The former Java test selectors no longer exist; the native policy, owner, UI and transport tests cover related boundaries but have not been established as equivalent proof of every clause. Closure evidence: Trace each scenario against the current native and Java implementation and run exact named tests asserting its complete observable outcome; retain packaged and vehicle acceptance separately.

### Unverified: Retired Java controller evidence for Forced EV explicit OFF limits physical changes to the declared release action

Maps: Requirement `Forced EV explicit OFF limits physical changes to the declared release action`; Scenarios `An enabled OFF agent observes physical Forced EV`, `An OFF physical read is unavailable`, `An OFF physical read throws a nonfatal failure`, `An obsolete OFF worker requests observation`, `OFF observation loses ownership while reading`, `An armed restore overtakes an explicit OFF click`, `OFF loses authority during its final physical read`. Unavailable observation: The complete stated branches and outcomes after retirement of the Java controller. Why unavailable: The former Java test selectors no longer exist; the native policy, owner, UI and transport tests cover related boundaries but have not been established as equivalent proof of every clause. Closure evidence: Trace each scenario against the current native and Java implementation and run exact named tests asserting its complete observable outcome; retain packaged and vehicle acceptance separately.

### Unverified: Target vehicle agent behavior

Maps: Requirement `Forced EV intent survives restart without overriding user disarm` and every Scenario under that requirement.

Unavailable observation: Host tests cannot prove CAN availability, OEM service behavior, transport-reset timing, or safety on a physical target vehicle. A named vehicle and firmware run is required.

Why unavailable: The host test environment cannot observe the named physical or cross-repository boundary.

Closure evidence: Run the mapped behavior on the stated target device, vehicle, packaged artifact, or cross-repository workflow and retain correlated logs and observations.

### Unverified: Host evidence for Forced EV actions use bound handles, one mutation, and verified readback

Maps: Requirement `Forced EV actions use bound handles, one mutation, and verified readback` and Scenario `Runtime identity changes before mutation`; Scenario `The OEM action rejects or awaits readback`.

Unavailable observation: No single exact named executable test currently exercises every mapped branch and asserts the complete observable result without inference from a suite, source shape, or a related helper.

Why unavailable: Existing host tests cover narrower or adjacent behavior, so mapping them to the complete requirement would overstate direct evidence.

Closure evidence: Add or identify exact named executable tests that exercise each mapped branch and assert its complete observable result; retain target device or vehicle evidence separately where physical integration is involved.

### Unverified: Host evidence for Forced EV declarations compile into immutable signed definitions

Maps: Requirement `Forced EV declarations compile into immutable signed definitions` and Scenario `A Forced EV declaration is malformed`.

Unavailable observation: No exact named executable test currently exercises every mapped branch and asserts the complete observable result without inference from a suite, source scan, generated text, or a narrower adjacent helper.

Why unavailable: The existing host tests cover only part of the requirement or an implementation constraint, so retaining the former Gate would overstate direct behavioral evidence.

Closure evidence: Add an exact named executable test for each complete mapped branch and its observable result; use target device or vehicle evidence separately when physical integration is part of the contract.

### Unverified: Current timing runtime acceptance

Maps: Requirement `Vehicle semantic observations retain backend read time` and every Scenario under that requirement. Unavailable observation: Fresh final129 packaged runtime acceptance and all independent timing or freshness branches beyond the named host fixture. Why unavailable: This documentation stage does not run Android, OEM, device or vehicle workflows; a named fixture proves only its stated boundary. Closure evidence: Execute the owning complete host branches and selected immutable final129 runtime workflow, retaining boot and lifetime identity, actual read/completion records and explicit remaining Settings and guest clock limitations.

### Unverified: Explicit OFF diagnostic runtime integration

Maps: Requirement `Forced EV explicit OFF limits physical changes to the declared release action` and every Scenario under that requirement. Unavailable observation: Fresh packaged Android observations at the existing monitor cadence, explicit OFF and reboot OFF with correlated current endpoint and intent state. Why unavailable: The host fixtures exercise reconcile behavior and ownership races but do not run the installed agent or emulator. Closure evidence: Run the new packaged agent through the ordinary installer CLI and retain current-generation physical readbacks, independently observed OFF intent and reboot identity; raw `vehicle.state` alone is insufficient.

### Unverified: Installed Electric drain and OFF acceptance

Maps: Requirement `Electric gestures release newer driver actions only after drain`; Scenarios `The command completes with an uncertain result`, `Automatic restoration already owns the source` and `OFF precedes a queued accepted projection`. Unavailable observation: installed OEM UI and native owner command drain, correlated CAN feedback and explicit OFF in the queued projection race. Host fixtures validate their own UI or owner boundaries only. Closure requires the installed Electric+Forced EV to Hybrid to Save to Electric scenario and OFF during an accepted queued projection.

### Unverified: Installed Forced EV role acceptance

Maps: Requirement `Forced EV applicability includes the implemented roles`; Scenario `A role has no implemented backend`. Unavailable observation: complete installed A9/A11 Free capability probes and negative Dreamer/NXP admission with unchanged saved desired state. Host metadata and selector checks do not prove runtime transport or vehicle behavior. Closure requires installed role-specific acceptance.

### Unverified: OEM input during owner or lifecycle transitions

Maps: Requirement `Captured user input preserves immediate OEM execution`; Scenarios `The owner cannot save a user choice` and `Teardown leaves a closed callback installed`. Unavailable observation: installed OEM callbacks, owner persistence failure and lifecycle teardown with immediate driver action. Host input-session fixtures do not prove the installed end-to-end path. Closure requires source-bound Android acceptance with actual OEM execution and correlated saved intent.
