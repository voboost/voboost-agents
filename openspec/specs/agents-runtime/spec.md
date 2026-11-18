# Agents Runtime specification

## Purpose

Define how resident agents receive desired state, own hooks, report faults, and acknowledge cleanup.

## Requirements

### Requirement: Successful callback admission and release do not emit per-callback traces

An accepted callback fence admission and its matching ticket release SHALL emit zero normal-path diagnostic records. Fence lifecycle, rejected admission, busy open, reentrant drain, interrupted drain, and drain timeout diagnostics SHALL remain available.

#### Scenario: One thousand callbacks complete successfully

- **WHEN** an open fence admits and releases one thousand callbacks
- **THEN** those operations emit zero diagnostic records

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentBoundedLoggingTest.normalCallbacksAreBounded'

Gate contract: Maps successful callback admission and release, One thousand callbacks complete successfully. Preconditions: actual fence source compiled on the host with a recording log boundary. Observable result: zero records across one thousand admitted and released callbacks. Evidence boundary: host JVM producer behavior, not Android transport or retention.

#### Scenario: Lifecycle and drain failures retain diagnostics

- **WHEN** busy open, rejected admission, reentrant drain, interruption, timeout, and completed close/drain occur
- **THEN** each retains its diagnostic and existing outcome

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentBoundedLoggingTest.fenceLifecycleAndFailuresRemain'

Gate contract: Maps successful callback admission and release, Lifecycle and drain failures retain diagnostics. Preconditions: actual fence source and recording log boundary on the host. Observable result: each named lifecycle or failure diagnostic remains present and exceptions retain their reason. Evidence boundary: host JVM only.

### Requirement: Startup application receipts are independent and lifecycle fenced

AgentReadinessCallback SHALL expose optional application(AgentStartupApplication) separately from one-shot ready/failed completion. A receipt SHALL NOT imply readiness or change functional state. The controller SHALL retain the first receipt for the current slot, admission document and lifecycle through later readiness publication. It SHALL reject replaced, stopped, failed, cleanup-blocked or old-document callbacks. A newer document SHALL NOT relabel a held callback or an earlier receipt; diagnostics MAY remain unavailable until a fresh lifecycle. Serialized documentGeneration and lifecycleGeneration inside startupApplication SHALL be exact decimal strings. Authority SHALL be backend, clockDomain SHALL be android.elapsedRealtime, and observedAtBootMs SHALL remain the producer's non-negative Android clock value, distinct from daemon receipt time. Contract, intent, outcome and the complete producer-owned semantic set SHALL be explicit; readiness or armed intent alone SHALL NOT fabricate backend confirmation.

#### Scenario: Application is confirmed before or after readiness

- **WHEN** a current callback confirms an application before ready or after ready
- **THEN** the first receipt is retained without changing readiness, and a subsequent receipt cannot overwrite it

#### Scenario: A held callback follows document replacement or stop

- **WHEN** the admission document changes or the slot stops before a held callback reports
- **THEN** the old callback cannot publish current-document application evidence

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.startupApplicationBeforeReadySurvivesReadyAndFirstReceiptIsImmutable'

Gate contract: Maps: Requirement `Startup application receipts are independent and lifecycle fenced`; Scenario `Application is confirmed before or after readiness`. Preconditions: A genuine controller owns an asynchronous slot and captured callback. Observable result: Before-ready application does not activate the slot; ready preserves the first receipt and a later receipt cannot overwrite its time or exact document string. Evidence boundary: Host controller and serialization only; actual target backend and cross-clock timing require runtime evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.startupApplicationAfterReadyRejectedAcrossDocumentChangeAndStop'

Gate contract: Maps: Requirement `Startup application receipts are independent and lifecycle fenced`; Scenarios `Application is confirmed before or after readiness` and `A held callback follows document replacement or stop`. Preconditions: An active asynchronous slot publishes a receipt, receives a newer document and later stops. Observable result: After-ready evidence is accepted initially, old evidence disappears at document change and held callbacks cannot restore it or repopulate a stopped slot. Evidence boundary: Host lifecycle fencing only.

### Requirement: Optional startup diagnostics preserve functional status budgets

Typed receipts SHALL bound contract to96 characters, intent to64 characters, semantic names to96 characters and the unique matched semantic set to1 through16 entries. Every desired value SHALL equal its actual value. The controller SHALL apply the existing actual serialized8KiB details and64KiB whole-document limits without widening them. If a merged receipt exceeds the details limit, it SHALL publish the unchanged base details; if optional receipts exceed the document limit, it SHALL publish base entries without receipts. Existing base-status oversize rejection SHALL remain unchanged. Missing Android clock or nonfatal receipt construction, verification or callback failures SHALL omit optional evidence without blocking functional restore or ready; fatal failures SHALL retain standard propagation.

#### Scenario: Escaped semantic names exceed the details budget

- **WHEN** actual JSON escaping makes a receipt exceed8KiB
- **THEN** base details and later functional readiness remain publishable without that receipt

#### Scenario: Co-resident receipts exceed the document budget

- **WHEN** individually bounded receipts collectively exceed64KiB
- **THEN** all base entries retain their functional state and details within the existing document limit

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.optionalReceiptCannotOverflowDetailsOrBreakLaterReady'

Gate contract: Maps: Requirement `Optional startup diagnostics preserve functional status budgets`; Scenario `Escaped semantic names exceed the details budget`. Preconditions: A genuine controller receives16 semantic names containing JSON-escaped control characters. Observable result: Actual serialized receipt overflow omits optional evidence while base details and later ready remain intact. Evidence boundary: Host actual JSON serialization and controller only.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.optionalReceiptsCannotOverflowWholeStatusDocument'

Gate contract: Maps: Requirement `Optional startup diagnostics preserve functional status budgets`; Scenario `Co-resident receipts exceed the document budget`. Preconditions: Nine active slots have retained base details and individually bounded receipts. Observable result: Actual whole-document overflow falls back to all base entries, preserves active states and details and remains within64KiB. Evidence boundary: Host serializer/controller only; daemon transport has its separate bound.


### Requirement: Stable-agent uninstall preflight waits for owned cleanup

Before privileged uninstall advances, the resident runtime SHALL request stop from every active stable agent and SHALL wait for each owned cleanup acknowledgement. Each agent SHALL cancel owned work and observers, remove hooks in reverse ownership order, restore only reversible state it owns, and retain cleanup-pending authority when completion cannot be confirmed. The repository currently has no one-shot host test that activates and stops the exact seven-agent stable set as uninstall preflight.

#### Scenario: One stable agent cannot confirm cleanup

- **WHEN** uninstall preflight requests stop from the active stable set and one agent remains cleanup-pending
- **THEN** preflight does not report the stable set clean or authorize privileged teardown

# Unverified: Exact seven-agent uninstall preflight

### Requirement: Privileged uninstall completion is a cross-repository device contract

After one accepted uninstall request, privileged components SHALL complete primary teardown in the current boot, hand terminal cleanup to authenticated init-owned watchdog and successor services, prove exact-zero Voboost residue, and request exactly one terminal reboot without further Settings interaction. Completion SHALL mean that no Voboost agent, hook, task, injected view, package, daemon, installer state, recovery state, or other Voboost artifact remains and that every reversible owned change has returned to its recorded original state. This repository SHALL NOT treat host agent tests as proof of privileged target-device completion.

#### Scenario: User leaves the multimedia system untouched

- **WHEN** uninstall was confirmed once and stable-agent preflight has acknowledged cleanup
- **THEN** privileged uninstall completes autonomous cleanup and requests exactly one terminal reboot without another user action

# Unverified: Privileged uninstall completion

### Requirement: Desired state is a typed whole-state snapshot

Core SHALL accept desired state only after the implant registers the resident generation, required artifacts and process-matching modules. A snapshot SHALL be generation-fenced, strictly typed, ordered by catalog order and applied as a whole; duplicate modules, late registration, target mismatch and unknown enabled IDs SHALL fail closed. A process snapshot enabling `settings` SHALL contain one valid confirmed `profile`; a snapshot not enabling `settings` SHALL contain none. The projection carried by both live desired delivery and a mutation acknowledgement SHALL retain the authoritative non-negative `documentGeneration` and exact complete-snapshot identity. Within one Settings lifecycle, a lower revision or an equal revision with a different identity SHALL be rejected; an equal revision with the same identity SHALL be an idempotent no-op. A new lifecycle SHALL start a new ordering fence. Invalid, removed, closed, or accepted non-Settings desired state SHALL revoke the process-local projection so a later lifecycle cannot reuse an older generation's UI state.

#### Scenario: A module is registered after initialization

- **WHEN** registration occurs after the first `AgentEntry.init`
- **THEN** core rejects the registration and does not create an ambiguous runtime

#### Scenario: Desired state names an unavailable module

- **WHEN** a snapshot enables an ID not registered for the process and resident generation
- **THEN** that agent is not started and the error remains observable

#### Scenario: A newer generation omits the Settings projection

- **WHEN** generation N published a Settings projection and generation N+1 enables `settings` without one or removes `settings`
- **THEN** generation N+1 cannot start Settings with generation N's projection, and the process-local projection is revoked

#### Scenario: A queued mutation acknowledgement follows a newer live snapshot

- **WHEN** the UI worker captures acknowledgement S1, live delivery applies S2 with a higher `documentGeneration`, and the queued S1 runnable then executes in the same lifecycle
- **THEN** S1 is rejected and the Settings surface remains at S2 without consulting a wall clock

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeDesiredStateContractTest.lateRegistrationUnavailableModuleAndStaleProjectionAllFailClosed'

Gate contract: Maps: Requirement `Desired state is a typed whole-state snapshot`; Scenario `A module is registered after initialization`; Scenario `Desired state names an unavailable module`; Scenario `A newer generation omits the Settings projection`. Preconditions: The named host test closes AgentEntry registration, queries an unavailable process module, and applies generation N then an omitted generation N+1 Settings projection through the real runtime controller fixture. Observable result: Late registration throws, unavailable resolution returns no agent, and generation N+1 cannot reactivate Settings or retain generation N projection. Evidence boundary: Host JVM resident-runtime behavior only; native implant registration and target process injection require separate evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.omittedProjectionCannotReactivateSettingsOrReuseGenerationN'

Gate contract: Maps: Requirement `Desired state is a typed whole-state snapshot`; Scenario `A queued mutation acknowledgement follows a newer live snapshot`. Preconditions: The host Settings controller fixture creates one lifecycle, captures S1, applies higher-revision S2 through the projection bus, and then delivers queued S1 through the acknowledgement callback seam. Observable result: The controller retains S2; companion cases cover exact-identity equal replay, equal-revision identity conflict, restart, `Long.MAX_VALUE`, overflow, and malformed numeric revisions. Evidence boundary: Host JVM ordering and parsing only; native pipe delivery, target Settings rendering, device behavior, reboot persistence, and SELinux Enforcing require separate evidence.
### Requirement: Current startup confirmation preserves only an active Settings lifecycle

A valid hidden or none desired document retaining Settings SHALL carry its current confirmed profile and SHALL continue only an already ACTIVE, unstopped Settings lifecycle with unchanged immutable runtime facts. It SHALL publish the new startup profile without starting or restarting Settings. Fresh, waiting, failed, changed-facts or uninstall-cleanup candidates SHALL NOT use retained startup to create a lifecycle. Settings omission SHALL stop the old host and revoke its profile; ordinary uninstall cleanup SHALL stop it. The existing Settings/profile parser ownership and monotonic revision/identity fences SHALL remain unchanged. A profile MAY carry configuredStartup as an exact none/hidden/interface next-boot selection, separately from effective startup used by host lifecycle and visibility. Legacy profiles without configuredStartup SHALL inherit startup for both purposes; an explicitly invalid configuredStartup or another unknown field SHALL fail closed. Settings models SHALL render the configured selection and preserve effective startup through authority rebinding.

#### Scenario: A live Settings host receives current startup confirmation

- **WHEN** an active host receives hidden, interface or none confirmations and exact replays
- **THEN** its current selected mode and description are published while its lifecycle remains the same

#### Scenario: Retained startup has no eligible active lifecycle

- **WHEN** the host is absent, waiting or failed, or runtime facts or cleanup authority require teardown
- **THEN** retained startup cannot start or restart Settings and cannot preserve an obsolete profile

#### Scenario: The complete desired document omits Settings

- **WHEN** the accepted whole-state document omits Settings or commits uninstall cleanup
- **THEN** the old host stops and its projection is cleared

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.liveSettingsPublishesCurrentStartupWithoutStartingAnotherLifecycle'

Gate contract: Maps: Requirement `Current startup confirmation preserves only an active Settings lifecycle`; Scenarios `A live Settings host receives current startup confirmation` and `The complete desired document omits Settings`. Preconditions: An active controller owns Settings and receives successive startup profiles followed by uninstall cleanup. Observable result: The current profile changes without a new lifecycle or stop, and cleanup stops the host and clears its profile. Evidence boundary: Host production controller lifecycle; root mutation, native transport and target UI remain separate gates.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentChineseAckIntegrationTest.productionAckRetainsStartupWhileSystemLocaleOwnsText'

Gate contract: Maps: Requirement `Current startup confirmation preserves only an active Settings lifecycle`; Scenario `A live Settings host receives current startup confirmation`. Preconditions: Real AgentEntry, SettingsAgent and profile publication receive all three startup modes, independent system locales and exact replays. Observable result: The same Settings instance publishes the current radio selection and exact producer description for every startup mode while language follows the system resolver without withdrawing the mount. Evidence boundary: Host actual desired/ACK consumer and publication; Android control pixels and native daemon persistence are separate runtime evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.hiddenAndNoneProfilesCannotStartAFreshSettingsHost'

Gate contract: Maps: Requirement `Current startup confirmation preserves only an active Settings lifecycle`; Scenario `Retained startup has no eligible active lifecycle`. Preconditions: Fresh controllers receive hidden and none profiles with Settings. Observable result: Both candidates are rejected without creating an agent or publishing a profile. Evidence boundary: Host lifecycle guard; fresh target boot absence is a separate runtime gate.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.waitingAndFailedSettingsCannotBeRestartedByARetainedProfile'

Gate contract: Maps: Requirement `Current startup confirmation preserves only an active Settings lifecycle`; Scenario `Retained startup has no eligible active lifecycle`. Preconditions: Asynchronous Settings remains waiting or fails during initial startup before hidden confirmation. Observable result: No second agent is created and no stale projection survives rejection. Evidence boundary: Host lifecycle/controller callbacks only.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.retainedSettingsCannotRestartForChangedFactsOrCleanup'

Gate contract: Maps: Requirement `Current startup confirmation preserves only an active Settings lifecycle`; Scenario `Retained startup has no eligible active lifecycle`. Preconditions: An active host receives a retained none candidate with changed immutable facts or cleanup authority. Observable result: Both candidates stop the old host without replacement and clear the projection. Evidence boundary: Host controller guards; privileged uninstall completion requires separate target evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.omittedSettingsDocumentRevokesThePreviousHostAndProfile'

Gate contract: Maps: Requirement `Current startup confirmation preserves only an active Settings lifecycle`; Scenario `The complete desired document omits Settings`. Preconditions: An active Settings lifecycle is followed by an accepted document without Settings. Observable result: The slot stops, status has no Settings entry and both profile/context registry are cleared. Evidence boundary: Host whole-state lifecycle; injected target teardown is separate evidence.

### Requirement: Every lifecycle owns one immutable runtime-facts snapshot

The per-process desired-state schema SHALL be version 1 and SHALL contain a separate root-owned `runtimeFacts` object with exactly `chip`, `vehicle`, `android`, `powertrain`, and `market`. Each fact SHALL be exactly one typed known value or one bounded unknown reason. Facts SHALL NOT be agent config. Every context in one lifecycle SHALL receive the same immutable facts; a fact change SHALL restart that lifecycle instead of invoking `onConfigChanged`. Declarative contract `runtimeFact` predicates SHALL treat unknown as pending and fail closed without mutation.

#### Scenario: A root-owned fact changes

- **WHEN** a newer valid desired-state generation changes any runtime fact for a live agent
- **THEN** core stops that lifecycle and creates a new context with the new immutable fact snapshot

#### Scenario: A required runtime fact is unknown

- **WHEN** a contract predicate reads an explicit unknown fact
- **THEN** selection remains pending and performs no hook or feature mutation

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.runtimeFactChangeRestartsContextInsteadOfUpdatingItInPlace'

Gate contract: Maps: Requirement `Every lifecycle owns one immutable runtime-facts snapshot`; Scenario `A root-owned fact changes`. Preconditions: The named host fixture constructs the exact lifecycle, contract, or policy state for this branch. Observable result: The named test directly asserts the complete result stated by the mapped Scenario. Evidence boundary: Host JVM behavior only; target Android hooks, device integration, vehicle behavior, reboot persistence, and SELinux Enforcing require separate evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentContractSelectorTest.unknownVehicleFactIsPendingWithoutExposedBinding'

Gate contract: Maps: Requirement `Every lifecycle owns one immutable runtime-facts snapshot`; Scenario `A required runtime fact is unknown`. Preconditions: The named host fixture constructs the exact lifecycle, contract, or policy state for this branch. Observable result: The named test directly asserts the complete result stated by the mapped Scenario. Evidence boundary: Host JVM behavior only; target Android hooks, device integration, vehicle behavior, reboot persistence, and SELinux Enforcing require separate evidence.
### Requirement: The AgentEntry ABI is pinned across repositories

The catalog SHALL identify the SHA-256 of the declared canonical input `src/main/resources/agent-entry-abi.json`. `GenerateManifestTask` SHALL read that input directly and `buildRelease` SHALL therefore regenerate the catalog whenever its bytes change. That ABI SHALL define the entry class plus `registerModule`, `registerArtifact`, `registerGeneration` and `init` method descriptors used by the implant. Dynamic `registerModule` registration SHALL bind the complete unique non-empty exact process set declared by the catalog agent; resolving the module for any other process SHALL return no agent, and duplicate or conflicting registration SHALL fail closed. The producer SHALL publish no vehicle, selection, user-intent or process-bootstrap fixture as an app-owned contract.

#### Scenario: The ABI contract changes

- **WHEN** an ABI method name or descriptor changes
- **THEN** the pinned digest changes and an older daemon rejects the catalog

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentEntryAbiDigestTest.generatedManifestPinsTheExactPublishedAgentEntryAbiBytes'

Gate contract: Maps: Requirement `The AgentEntry ABI is pinned across repositories`; Scenario `The ABI contract changes`. Preconditions: The published ABI JSON and freshly generated agent manifest are available. Observable result: The named test computes SHA-256 over the exact ABI bytes and asserts equality with the generated manifest pin, so any byte-level ABI change changes the required digest. Evidence boundary: Host producer artifact correlation only; native consumer compatibility remains cross-repository evidence.

# Gate: ./gradlew verifyAgentEntryAbiDigest

Gate contract: Maps: Requirement `The AgentEntry ABI is pinned across repositories`; Scenario `The ABI contract changes`. Preconditions: The canonical ABI input and generated catalog are available. Observable result: The named task independently recomputes the digest and fails `check` and `buildRelease` when it differs. Evidence boundary: Host build graph only; native consumer compatibility remains cross-repository evidence.
### Requirement: Agent hook transactions are isolated and reversible

Each agent SHALL own its semantic detection, hook transaction, typed option handling, persistent-state namespace and status. A detector or hook failure SHALL not prevent unrelated agents or the OEM process from continuing. Partial hook installation SHALL roll back installed members where the agent contract is reversible, and callbacks SHALL isolate exceptions at the agent boundary.

#### Scenario: A multi-hook transaction fails halfway

- **WHEN** one required hook cannot be installed after earlier hooks succeeded
- **THEN** the agent rolls back its partial transaction before reporting failure

# Unverified: Host evidence for Agent hook transactions are isolated and reversible
### Requirement: Callback-fault capabilities are lifecycle-fenced

Every managed `AgentContext` SHALL expose a callback-fault capability bound to exactly one runtime slot and lifecycle generation. Fault delivery SHALL leave the OEM callback thread, use monotonic sequence fencing, and publish only schema-valid bounded reason and details. A recoverable callback fault SHALL preserve `active` with a distinct retryable reason and SHALL be clearable only by its matching owned fault key. A terminal callback fault SHALL publish `failed` after the agent has disabled its semantic mutation. Stop SHALL revoke the capability before cleanup; queued or late reports from a stopped, replaced, or older-lifecycle owner SHALL NOT modify the current status. Restart SHALL create a fresh capability and an unfaulted `ready` status.

#### Scenario: One agent callback fails

- **WHEN** a hook callback throws or reports failure
- **THEN** the owning agent becomes degraded or failed while unrelated agents remain dispatchable

#### Scenario: An old callback reports after stop and restart

- **WHEN** a callback captured by an older lifecycle completes after that lifecycle was stopped or replaced
- **THEN** its fault, clear, cache write, and result replacement are rejected and the fresh lifecycle remains `active` and `ready`

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.callbackFaultChannelPublishesRetryableClearAndTerminalStates'

Gate contract: Maps: Requirement `Callback-fault capabilities are lifecycle-fenced`; Scenario `One agent callback fails`. Preconditions: The named host fixture constructs the exact lifecycle, contract, or policy state for this branch. Observable result: The named test directly asserts the complete result stated by the mapped Scenario. Evidence boundary: Host JVM behavior only; target Android hooks, device integration, vehicle behavior, reboot persistence, and SELinux Enforcing require separate evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.stoppedLifecycleRejectsLateFaultAndFreshLifecycleStartsReady'

Gate contract: Maps: Requirement `Callback-fault capabilities are lifecycle-fenced`; Scenario `An old callback reports after stop and restart`. Preconditions: The named host fixture constructs the exact lifecycle, contract, or policy state for this branch. Observable result: The named test directly asserts the complete result stated by the mapped Scenario. Evidence boundary: Host JVM behavior only; target Android hooks, device integration, vehicle behavior, reboot persistence, and SELinux Enforcing require separate evidence.
### Requirement: Stop and uninstall use one owned cleanup protocol

Stop and uninstall preflight SHALL cancel owned work and observers, remove hooks in reverse transaction order, restore only agent-owned reversible state, and confirm cleanup before replacement or teardown proceeds. They SHALL NOT perform a feature action, manufacture a user choice, or silently discard partial cleanup. A cleanup failure SHALL remain `cleanup-pending` and observable.

#### Scenario: Owned cleanup cannot be confirmed

- **WHEN** stop or uninstall preflight cannot confirm cancellation, reverse unhook, or owned state restoration
- **THEN** cleanup remains pending and replacement or teardown does not advance

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.failedStopPublishesPendingCleanupAndRetriesUntilConfirmed'

Gate contract: Maps: Requirement `Stop and uninstall use one owned cleanup protocol`; Scenario `Owned cleanup cannot be confirmed`. Preconditions: A managed agent succeeds only on its third stop attempt while the runtime publishes captured statuses. Observable result: The first failed stop publishes `agent-cleanup-pending`, bounded retries continue until the third attempt confirms cleanup, and the final status contains no active agent. Evidence boundary: Host JVM runtime-controller cleanup behavior only; this does not prove cross-repository privileged uninstall or physical artifact removal.

### Requirement: Runtime replacement waits for prior cleanup acknowledgement

`AgentEntry` SHALL retain the prior controller, its runtime generation, status publication authority, and cleanup ownership until every pending cleanup either succeeds or reaches an observable terminal failure. Repeated initialization requests during cleanup SHALL coalesce to the latest complete desired snapshot without starting an agent. Successful cleanup SHALL start only that latest snapshot and only then advance the runtime generation. Terminal cleanup failure SHALL keep replacement blocked. An explicit runtime stop or uninstall preflight SHALL cancel a pending replacement while retaining the retiring controller's cleanup authority. The handoff SHALL use asynchronous acknowledgement rather than busy waiting or blocking the Android main scheduler.

#### Scenario: Repeated initialization overlaps a retryable cleanup

- **WHEN** one stop attempt fails, later asynchronous cleanup succeeds, and multiple replacement snapshots arrive before that acknowledgement
- **THEN** no replacement is created during cleanup, the old generation remains current, and only the latest pending snapshot starts after acknowledgement

#### Scenario: Cleanup fails terminally

- **WHEN** every bounded cleanup retry fails
- **THEN** the old generation and cleanup owner remain observable and replacement stays blocked

#### Scenario: Explicit stop arrives while replacement is pending

- **WHEN** runtime stop or uninstall preflight is requested while old cleanup is pending and a replacement snapshot is queued
- **THEN** the queued replacement is cancelled, cleanup authority remains until acknowledgement, and no replacement starts

#### Scenario: Retry cleanup statuses wait in an ordered bounded publisher

- **WHEN** publication of `agent-cleanup-pending` is blocked while successful cleanup queues the empty terminal snapshot
- **THEN** one bounded FIFO publisher emits pending before empty and replacement starts only after both sends complete

#### Scenario: Immediate cleanup still waits for status drain

- **WHEN** the prior agent stops synchronously but its terminal empty status remains blocked in the publisher
- **THEN** replacement and generation advance wait until that send completes

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentEntryLifecycleHandoffTest.latestInitStartsOnlyAfterPriorCleanupAcknowledgement'

Gate contract: Maps: Requirement `Runtime replacement waits for prior cleanup acknowledgement`; Scenario `Repeated initialization overlaps a retryable cleanup`. Preconditions: A host agent fails its first stop, holds the retry worker behind a deterministic latch, and records resolver creation and configuration. Observable result: The test proves there is one owner and one generation before acknowledgement, then exactly one replacement containing the latest configuration. Evidence boundary: Host JVM entry/runtime handoff only; native loader, target Android process lifetime, uninstall orchestration, device, vehicle, and SELinux Enforcing remain separate evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentEntryLifecycleHandoffTest.terminalCleanupFailureKeepsStatusOwnerAndBlocksReplacement'

Gate contract: Maps: Requirement `Runtime replacement waits for prior cleanup acknowledgement`; Scenario `Cleanup fails terminally`. Preconditions: A host agent rejects the initial stop and every bounded retry while the test awaits the explicit handoff outcome. Observable result: No replacement is created, the generation does not advance, and the retiring controller plus latest pending snapshot remain retained. Evidence boundary: Host JVM lifecycle and status-publication ordering only; daemon receipt and privileged teardown are not observed.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentEntryLifecycleHandoffTest.stopRuntimeCancelsPendingReplacementButRetainsCleanupAuthority'

Gate contract: Maps: Requirement `Runtime replacement waits for prior cleanup acknowledgement`; Scenario `Explicit stop arrives while replacement is pending`. Preconditions: A host agent holds asynchronous cleanup behind a deterministic latch after a replacement request, then the test calls `stopRuntime`. Observable result: Cleanup reaches acknowledgement while resolver creation and generation remain unchanged and pending state is empty. Evidence boundary: Host JVM entry/runtime behavior only; cross-repository uninstall and physical artifact removal remain unverified.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentEntryLifecycleHandoffTest.retryableCleanupStatusDrainsInFifoOrderBeforeHandoff'

Gate contract: Maps: Requirement `Runtime replacement waits for prior cleanup acknowledgement`; Scenario `Retry cleanup statuses wait in an ordered bounded publisher`. Preconditions: The host status sink blocks the active single-flight send while a queue observer confirms the terminal snapshot was enqueued. Observable result: Resolver count and runtime generation remain unchanged until release, publication order is pending then empty, and only then does replacement start. Evidence boundary: Host JVM queue and handoff ordering only; native pipe delivery and daemon persistence are not observed.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentEntryLifecycleHandoffTest.immediateCloseWaitsForOrderedStatusDrainBeforeReplacement'

Gate contract: Maps: Requirement `Runtime replacement waits for prior cleanup acknowledgement`; Scenario `Immediate cleanup still waits for status drain`. Preconditions: A clean-stop host agent and blocking status sink hold the immediate terminal publication. Observable result: The old generation and sole resolver creation remain until sink release, after which exactly one replacement starts. Evidence boundary: Host JVM publisher drain only; target IPC delivery remains separate evidence.

### Requirement: Fatal VM failures escape lifecycle containment

Every lifecycle boundary that catches `Throwable` SHALL immediately rethrow `VirtualMachineError` and `ThreadDeath` before logging, state conversion, retry scheduling, replacement, or serialization fallback. A fatal stop or retry SHALL retain existing cleanup ownership and SHALL NOT advance replacement.

#### Scenario: Fatal start, config, cancel, stop, or retry failure occurs

- **WHEN** a synchronous or asynchronous lifecycle callback throws `ThreadDeath` or a `VirtualMachineError`
- **THEN** the fatal value escapes ordinary containment and no cleanup retry or replacement is manufactured from it

#### Scenario: Fatal status publication occurs during retirement

- **WHEN** the status sink throws a fatal VM value while the old generation is retiring
- **THEN** the publisher releases worker ownership, retains cleanup ownership, and does not advance replacement

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.fatalStartAndConfigErrorsEscapeContainmentWithoutRestart'

Gate contract: Maps: Requirement `Fatal VM failures escape lifecycle containment`; Scenario `Fatal start, config, cancel, stop, or retry failure occurs`. Preconditions: Host agents throw exact fatal values from start and config callbacks. Observable result: Direct reconcile calls observe fatal propagation without stop or replacement. Evidence boundary: Host JVM fatal classification and lifecycle state only; Android process termination semantics are not observed.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.fatalCancelAndStopErrorsEscapeWithoutCleanupRetry'

Gate contract: Maps: Requirement `Fatal VM failures escape lifecycle containment`; Scenario `Fatal start, config, cancel, stop, or retry failure occurs`. Preconditions: Host asynchronous cancellation and stop callbacks throw exact fatal values. Observable result: Fatal propagation occurs without cleanup retry publication. Evidence boundary: Host JVM fatal classification and lifecycle state only; Android process termination semantics are not observed.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.fatalCleanupRetryDoesNotAdvanceReplacementOrPublishTerminalContainment'

Gate contract: Maps: Requirement `Fatal VM failures escape lifecycle containment`; Scenario `Fatal start, config, cancel, stop, or retry failure occurs`. Preconditions: Host agents throw exact `ThreadDeath` and custom `VirtualMachineError` values at each named lifecycle boundary. Observable result: Direct calls observe fatal propagation; retry-worker evidence retains pending ownership without terminal containment or resolver advancement. Evidence boundary: Host JVM fatal classification and lifecycle state only; Android process termination semantics are not observed.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentEntryLifecycleHandoffTest.fatalRetirementPublicationReleasesWorkerButRetainsCleanupOwnership'

Gate contract: Maps: Requirement `Fatal VM failures escape lifecycle containment`; Scenario `Fatal status publication occurs during retirement`. Preconditions: A host status sink throws a custom `VirtualMachineError` for the retiring controller's terminal snapshot. Observable result: The publisher records fatal termination, clears active worker ownership, retains the retiring controller and generation, and starts no replacement. Evidence boundary: Host JVM worker and handoff state only; Android process termination and native pipe delivery are not observed.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentStatusDocumentTest.fatalJsonSerializationEscapesWithoutIllegalArgumentWrapping'

Gate contract: Maps: Requirement `Fatal VM failures escape lifecycle containment`; Scenario `Fatal status publication occurs during retirement`. Preconditions: Status details throw an exact `ThreadDeath` during defensive JSON copying. Observable result: The exact fatal value escapes instead of being wrapped as an ordinary serialization error. Evidence boundary: Host JVM JSON boundary only; native IPC is not exercised.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentStatusDocumentTest.fatalTransportEmissionEscapesWithoutIpcContainment'

Gate contract: Maps: Requirement `Fatal VM failures escape lifecycle containment`; Scenario `Fatal status publication occurs during retirement`. Preconditions: A deterministic transport emitter throws a custom `VirtualMachineError`. Observable result: The exact fatal value escapes instead of being swallowed by ordinary IPC containment. Evidence boundary: Host JVM transport boundary only; JNI and daemon receipt are not exercised.

### Requirement: Process resolution preserves pending initialization authority

`AgentEntry` SHALL resolve the process before consuming a pending desired snapshot or advancing runtime generation. A null, empty, or ordinary throwing resolver SHALL publish an explicit runtime failure without constructing a controller and SHALL leave the latest snapshot retryable. A fatal resolver failure SHALL escape containment with the same pending authority retained.

#### Scenario: Process name is unavailable or resolver throws

- **WHEN** process resolution returns no name, throws an ordinary failure, or throws a fatal VM value
- **THEN** generation does not advance, no controller starts, ordinary failure is observable, and a later initialization retries only the latest snapshot

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentEntryLifecycleHandoffTest.unavailableProcessKeepsLatestInitRetryableWithoutAdvancingGeneration'

Gate contract: Maps: Requirement `Process resolution preserves pending initialization authority`; Scenario `Process name is unavailable or resolver throws`. Preconditions: A deterministic host resolver returns null and a status sink captures the failure. Observable result: Generation remains zero and controller absent until a later valid resolver accepts the latest snapshot. Evidence boundary: Host JVM entry behavior only; Android process-name availability and native loader retries are not observed.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentEntryLifecycleHandoffTest.throwingProcessResolverKeepsLatestInitRetryableAndFatalEscapes'

Gate contract: Maps: Requirement `Process resolution preserves pending initialization authority`; Scenario `Process name is unavailable or resolver throws`. Preconditions: Deterministic host resolvers return null, throw an ordinary exception, and throw a custom `VirtualMachineError`; the status sink captures runtime failure. Observable result: Generation remains zero and controller absent until a valid resolver accepts the latest snapshot; fatal resolution escapes without consuming it. Evidence boundary: Host JVM entry behavior only; Android process-name availability and native loader retries are not observed.

### Requirement: Standalone runtime failure publication is bounded and serialized

Failures emitted before controller construction SHALL use one process-wide serialized publisher with a queue bounded to 64 snapshots. Repeated invalid initialization attempts SHALL not create one thread per failure.

#### Scenario: Standalone publication is blocked during an initialization flood

- **WHEN** one standalone failure send is blocked and more than 64 process-resolution failures arrive
- **THEN** at most one send runs concurrently and the pending queue remains bounded to 64 snapshots

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentEntryLifecycleHandoffTest.blockedStandaloneFailureFloodUsesOneBoundedWorkerQueue'

Gate contract: Maps: Requirement `Standalone runtime failure publication is bounded and serialized`; Scenario `Standalone publication is blocked during an initialization flood`. Preconditions: A deterministic unavailable process resolver and blocking host sink hold the first send while 256 later initialization attempts execute. Observable result: The test observes one active send and a pending queue no larger than 64. Evidence boundary: Host JVM publisher resource bounds only; native pipe latency and target-process memory measurements are not observed.

### Requirement: Vehicle agents initialize the OEM CAN dependency before reading

Stable vehicle agents SHALL declare the exact OEM context/listener initialization overload in their selected contract and prepare the process-local CAN singleton before initial state reads. Already-connected singletons SHALL remain untouched. Initialization SHALL use the target Application context and a stateless callback without sending vehicle-state writes. Disconnected retries SHALL coalesce initialization, preserve pending readiness and retain exact contract revalidation. Agent shutdown SHALL NOT destroy the shared OEM singleton.

#### Scenario: CAN has not been initialized by the host process

- **WHEN** the no-argument OEM factory reports an uninitialized or disconnected singleton
- **THEN** the declared initialization overload receives the Application context once and readiness stays pending until the original factory confirms connection

#### Scenario: Application context is unavailable

- **WHEN** CAN is disconnected and no target Application context is available
- **THEN** initialization fails closed without calling the OEM initializer

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentCanBusTest.connectedSingletonIsUntouchedAndDisconnectedRetriesInitializeOnlyOnce'
# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentCanBusTest.unavailableApplicationCannotInitializeCan'

Gate contract: Maps Requirement `Vehicle agents initialize the OEM CAN dependency before reading`; Scenarios `CAN has not been initialized by the host process`, `Application context is unavailable`. Preconditions: A host OEM-shaped singleton starts connected, then remains disconnected across retries before reconnecting. Observable result: Connected access does not initialize; disconnected retries initialize once and stay pending; null context never initializes. Evidence boundary: Host reflection/lifecycle regression; actual OEM CAN connection and vehicle-state persistence require target testing.

### Requirement: Hook installation reports bounded Java-to-native frontiers

Hook installation SHALL report callback construction, callback method lookup and native bridge call boundaries through ordinary info diagnostics. Every frontier SHALL contain only bounded target identity and, after bridge return, backup-presence status; invocation parameter values SHALL NOT be included. Instrumentation SHALL preserve prepared callback delivery, stock bridge failure handling, backup ownership and installed-handle behavior.

#### Scenario: The bridge receives the prepared callback

- **WHEN** the native bridge is invoked
- **THEN** the callback object and invoke method are already prepared and the returned backup retains existing hook ownership semantics

# Gate: ./gradlew :test --tests 'ru.voboost.agents.HookEngineBehaviorTest.nativeBridgeReceivesAnAlreadyPreparedCallableCallbackAndOwnsTheReturnedBackup'

Gate contract: Maps: Requirement `Hook installation reports bounded Java-to-native frontiers`; Scenario `The bridge receives the prepared callback`. Preconditions: The production engine uses a deterministic native bridge. Observable result: The bridge invokes the actual prepared callback before returning its backup; successful installation and unhook ownership remain intact. Evidence boundary: Host behavior points only; actual ordinary-log frontier delivery and native wait localization require cycle44 target records.

# Unverified: Target hook frontier delivery

### Requirement: Main-thread stack diagnostics stay independent and bounded

The optional post-init diagnostic SHALL queue at most one read-only main-thread snapshot per successful runtime generation on the existing independent worker scheduler. It SHALL NOT post to main, hold AgentEntry.class during capture, block canonical desired/ACK processing, enumerate all threads or collect invocation values, paths or arbitrary thread names. It SHALL attribute the observed Launcher or Settings process exactly and SHALL reject other process names. It SHALL emit DEBUG begin/identified/frame/complete or unavailable stages, cap frame output at24 and bound strings with existing diagnostics. Task ownership SHALL be registered before execution. Stop/replacement SHALL atomically fence late output without joining or interrupting a VM stack call; a new successful generation SHALL allow one later authorized trigger. Sampling before ptrace lease release SHALL be labelled honestly and SHALL NOT be treated as proof of the original OEM Binder caller.

#### Scenario: The worker captures more than the output budget

- **WHEN** the main-thread source returns more than24 frames
- **THEN** only24 bounded argument-free frame records are emitted and the terminal marks truncation

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentMainThreadSnapshotTest.oneShotUsesIndependentWorkerAndBoundsPrivateArgumentFreeFrames'

Gate contract: Maps: Requirement `Main-thread stack diagnostics stay independent and bounded`; Scenario `The worker captures more than the output budget`. Preconditions: The real scheduler has a failing MainPoster and a scripted40-frame source. Observable result: Capture runs off the caller without Entry monitor, Task registration precedes execution, output is truncated and private file paths are absent, and duplicate triggers do not recapture. Evidence boundary: Host worker/output behavior; actual target VM stack contents require live evidence.

#### Scenario: Observation blocks while canonical updates continue

- **WHEN** the diagnostic provider blocks and the runtime is cancelled
- **THEN** the production ACK path remains responsive and no frame/terminal is emitted after the blocked provider returns

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentMainThreadSnapshotTest.blockedObservationDoesNotOwnEntryMonitorAndCancellationFencesLateOutput'

Gate contract: Maps: Requirement `Main-thread stack diagnostics stay independent and bounded`; Scenario `Observation blocks while canonical updates continue`. Preconditions: A diagnostic worker waits inside its provider while a real controller/Settings publication fixture applies canonical ACKs. Observable result: ACK application completes, atomic cancellation does not wait and returned stale frames do not emit. Evidence boundary: Host concurrency/lifecycle only; cancellation is cooperative and does not promise a VM-call duration.

#### Scenario: The runtime starts a new generation

- **WHEN** a cancelled diagnostic is followed by successful new runtime generations
- **THEN** each fresh generation permits one authorized observation rather than remaining permanently suppressed

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentMainThreadSnapshotTest.newSuccessfulGenerationAllowsAnotherSingleObservationAfterCancellation'

Gate contract: Maps: Requirement `Main-thread stack diagnostics stay independent and bounded`; Scenario `The runtime starts a new generation`. Preconditions: The old token is cancelled before capture and two fresh generation tokens activate. Observable result: Old work remains silent and each fresh generation reaches one terminal. Evidence boundary: Host one-shot generation ownership only.

#### Scenario: Main-thread observation is unavailable

- **WHEN** no main Looper is available or the provider throws
- **THEN** diagnostic unavailability is logged without leaking exception messages or propagating a startup failure

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentMainThreadSnapshotTest.unavailableMainAndObservationFailureAreDiagnosticOnly'

Gate contract: Maps: Requirement `Main-thread stack diagnostics stay independent and bounded`; Scenario `Main-thread observation is unavailable`. Preconditions: Scripted null and throwing providers run on the real worker. Observable result: One unavailable terminal is emitted without private exception text or propagation. Evidence boundary: Host observation failure isolation only.

#### Scenario: A Settings probe retains its own attribution

- **WHEN** the native entry schedules a Settings observation
- **THEN** the independent probe reports Settings rather than Launcher and ignores unsupported process names

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentMainThreadSnapshotTest.settingsUsesIndependentProbeWithExactProcessAttribution'

Gate contract: Maps: Requirement `Main-thread stack diagnostics stay independent and bounded`; Scenario `A Settings probe retains its own attribution`. Preconditions: The real independent scheduler receives Settings and an unsupported process name. Observable result: Settings produces one bounded observation with exact process attribution and the foreign name produces none. Evidence boundary: Host scheduling only; real target blocking location requires runtime logs.

### Requirement: Pre-init observations remain independent and bounded

Launcher and Settings valid desired startup SHALL schedule at most one independent delayed main-thread observation per generation before executors and reconciliation. A completed initialization before the delay SHALL emit dropped without acquiring a stack. Cancellation and replacement SHALL fence obsolete output. Observation failure SHALL NOT affect desired/ACK processing. Existing post-init observations SHALL remain separate.

#### Scenario: Fast init completes before the observation delay
- **WHEN** valid initialization completes before the independent worker delay
- **THEN** the worker emits dropped and does not acquire a main stack

#### Scenario: A blocked observer coexists with reconciliation
- **WHEN** an observation provider blocks
- **THEN** desired/ACK work proceeds without the observer owning the Entry monitor, and cancellation fences late output

Supporting named gates: `AgentMainThreadSnapshotTest.completedInitBeforeDelayDropsWithoutStackAndCancelledGenerationStaysSilent` and `AgentMainThreadSnapshotTest.blockedObservationDoesNotOwnEntryMonitorAndCancellationFencesLateOutput`. Host behavior does not prove target lock ownership; missing terminal records remain incomplete evidence.

### Requirement: Hook backup publication precedes callable target visibility

The native bridge SHALL publish a genuine reflected backup before target trampoline visibility. Java re-publication after return SHALL remain idempotent. Unhook SHALL retain the callback backup for already dispatched entries. Publisher rejection SHALL NOT activate a target. No busy wait or fake original method SHALL substitute for publication.

#### Scenario: A peer enters before the native hook returns
- **WHEN** a peer dispatches the production HookCallback before native hook return
- **THEN** preactivation publication preserves the stock result or original throwable exactly once

#### Scenario: An old callback finishes after unhook
- **WHEN** an already dispatched callback continues after unhook
- **THEN** its original backup remains available

Supporting named gates: `HookBackupPublicationTest.latePublicationReproducesMissingBackupBeforeNativeReturn`, `HookBackupPublicationTest.preactivationPublicationPreservesStockResultThrowableAndInFlightBackupAfterUnhook`, `HookBackupPublicationTest.rejectedPublisherNeverActivatesOrInvokesStock`. The scripted native bridge models publication and activation; actual native transaction ordering requires the native repository gate and target evidence.

### Requirement: Shared CAN ACC observation retains power generations

The shared observer SHALL interpret only OEM OFF `0` and ON `2`, keep MCU value `1` unknown, retain an observed OFF across OFF/ON callbacks between polls, and keep duplicate ON from creating a generation. A callback delivered during a getter SHALL override that older getter result. Agent-owned listener tokens SHALL share one native callback hook; closing one token SHALL preserve another, and closing the last SHALL unregister it, remove the hook and fence late delivery.

#### Scenario: OFF and ON arrive between getter polls

- **WHEN** two owned listener tokens receive OFF followed by duplicate ON before the next poll
- **THEN** both retain one OFF generation, share one native hook, and closing one preserves the other until last-owner cleanup

#### Scenario: Callback overlaps a getter and close

- **WHEN** OFF arrives during a getter, MCU value `1` is later read, and a callback is delivered after close
- **THEN** the OFF callback wins over the old getter, MCU value `1` remains unknown, and the late callback cannot advance the closed generation

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentCanBusAccTest.offOnBetweenPollsRetainsBoundaryAndDuplicateOnDoesNotCreateOne'

Gate contract: Maps: Requirement `Shared CAN ACC observation retains power generations`; Scenario `OFF and ON arrive between getter polls`. Preconditions: Two actual observer sessions use a test-owned NativeBridge delivering their real HookCallback against token-specific listener registration. Observable result: Exactly one hook and OFF generation, independent token closure, zero early unhook and one final unhook. Evidence boundary: Host session and hook dispatch only; native LSPlant and OEM binder delivery remain target evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentCanBusAccTest.callbackDuringReadWinsAndClosedSessionIgnoresLateEvents'

Gate contract: Maps: Requirement `Shared CAN ACC observation retains power generations`; Scenario `Callback overlaps a getter and close`. Preconditions: The getter delivers a real observer HookCallback before returning its old sample; unknown and late-after-close inputs follow. Observable result: OFF wins, value `1` is unknown, and close freezes the remembered generation. Evidence boundary: Host concurrency ordering and cancellation only; physical timing remains target evidence.

### Requirement: Confirmed removal chooses teardown before executing it

Core SHALL inspect each removed live agent's `stopMode()` before invoking teardown. The default `RESTART_PROCESS` policy SHALL request an application restart without calling that agent's `stop()`. `IN_PLACE` SHALL use the agent's existing cleanup; a nonfatal cleanup failure SHALL request the same restart fallback. Later confirmed snapshots while a restart is pending SHALL update desired authority without scheduling another restart. A rejected restart SHALL report failure without marking the still-live agent as stopped or forcing its unsafe teardown on re-enable.

#### Scenario: Removal has no proven in-place teardown

- **WHEN** a confirmed snapshot removes a live `RESTART_PROCESS` agent
- **THEN** core requests one restart before any physical teardown and coalesces newer snapshots until process replacement

#### Scenario: Safe cleanup fails

- **WHEN** an `IN_PLACE` agent fails its removal cleanup
- **THEN** core requests one process restart rather than repeatedly treating the failed cleanup as complete

#### Scenario: Restart is rejected and the agent is re-enabled

- **WHEN** restart preparation fails and a newer confirmed snapshot retains the still-live agent
- **THEN** core updates that agent in place without calling its unsafe stop

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeRestartTest.unsafeRemovalNeverCallsPhysicalTeardown'

Gate contract: Confirmed agent removal and restart authority.

Maps: Requirement `Confirmed removal chooses teardown before executing it`; Scenario `Removal has no proven in-place teardown`.

Preconditions: The actual controller receives a removed unsafe agent and newer pending snapshots.

Observable result: It requests one restart, never calls stop, and coalesces the later snapshots.

Evidence boundary: Host controller behavior; the capturing restart child does not prove Android recreation.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeRestartTest.failedSafeCleanupFallsBackToOneProcessRestart'

Gate contract: Confirmed agent removal and restart authority.

Maps: Requirement `Confirmed removal chooses teardown before executing it`; Scenario `Safe cleanup fails`.

Preconditions: The actual controller removes an explicitly safe agent whose cleanup fails.

Observable result: One failed cleanup requests one restart and subsequent snapshots cannot repeat teardown.

Evidence boundary: Host controller behavior; the capturing restart child does not prove Android recreation.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeRestartTest.reenableAfterRejectedRestartKeepsTheStillLiveAgent'

Gate contract: Confirmed agent removal and restart authority.

Maps: Requirement `Confirmed removal chooses teardown before executing it`; Scenario `Restart is rejected and the agent is re-enabled`.

Preconditions: Restart preparation rejects a confirmed removal before a newer re-enable.

Observable result: The still-live slot updates in place without unsafe stop or replacement.

Evidence boundary: Host controller behavior; the capturing restart child does not prove Android recreation.

### Requirement: Missing application entry does not retain disabled hooks

For a foreground or visible owned process with one own root task, restart preparation SHALL prefer that task Activity over a bound service, preserving its base Intent. The task top and base components SHALL match, and package, UID and process ownership SHALL be verified. When several valid own root tasks exist, preparation SHALL decline choosing an Activity and use an independently validated own service or launch entry, or only its root-authorized own exit when neither exists. It SHALL NOT choose an arbitrary task; malformed UID, package and process identity SHALL still be rejected. After validating its own PID, UID and process name, restart preparation SHALL use an observed own service or explicit own launch Activity when one exists. If neither exists, it SHALL wait for the same root-correlated restart permission and exit only its own process without scheduling an invented component. Android and the application caller retain responsibility for the next activation; process exit SHALL NOT be reported as proof of immediate recreation. A foreign explicit launch component or rejected root acknowledgement SHALL schedule nothing and kill nothing.

#### Scenario: An explicit launch entry belongs to another package

- **WHEN** package lookup returns a foreign explicit Activity
- **THEN** restart preparation rejects it before scheduling an alarm or killing the process

#### Scenario: An owned launch Activity exists

- **WHEN** an owned application has an explicit own launch Activity
- **THEN** root permission allows its launch alarm before only its own process exits

#### Scenario: Background application has no launch entry

- **WHEN** an owned nonpersistent application has no running own service and no launch Activity
- **THEN** a valid root acknowledgement permits only its own process exit, with no launch alarm

#### Scenario: Foreground Activity and a bound service coexist

- **WHEN** the owned foreground process has one matching root task and a running own service
- **THEN** restart schedules that task Activity with its existing Intent state before its own exit, rather than only starting the service

# Gate: ./gradlew verifyProcessRestart

Gate contract: Maps: Requirement `Missing application entry does not retain disabled hooks`; Scenarios `Background application has no launch entry`, `An explicit launch entry belongs to another package`, `An owned launch Activity exists`, `Foreground Activity and a bound service coexist`. Named tests: `applicationWithoutLaunchEntryExitsOnlyAfterRootPermission`, `foreignLaunchComponentCannotScheduleOrKillAnything`, `ownLaunchActivityIsScheduledBeforeOwnExit`, `foregroundOwnTaskTakesPriorityOverRunningService`, `backgroundTaskKeepsServiceRestartWithoutOpeningActivity`, `ambiguousForegroundTasksKeepServiceRestartWithoutChoosingActivity`, `ambiguousForegroundTasksWithoutEntryOnlyExitOwnProcess`, `foreignForegroundActivityIdentityCannotScheduleOrKillAnything`. Preconditions: Native Robolectric API28/30 exposes an owned process without any service or launch component and a correlated root acknowledgement. Observable result: Only that PID exits and no alarm is scheduled; stale acknowledgement kills nothing. Evidence boundary: Host Android process/alarm boundary only; actual framework recreation remains target evidence.

### Requirement: Normal Settings restarts restore only an owned UI selection

A live UI executor MAY add an advisory selection hint to its own Activity restart Intent. It SHALL contain only a registered tab tag, code generation, boot count, source PID and monotonic creation time. It SHALL expire after thirty seconds, be consumed once per received Intent, and be ignored for the same PID, another boot, another generation, malformed data or unknown tabs. Capture and restoration SHALL require the confirmed `interface` startup mode; hints SHALL NOT reveal hidden UI, activate `none`, change core configuration or write application-data files. The common restart code SHALL reach this through an optional executor callback without knowing OEM tab identifiers and without acquiring the rendering host monitor under the core runtime monitor; nonfatal callback failure SHALL NOT block an otherwise authorized own-process restart.

#### Scenario: The selected own tab survives an interface process restart

- **WHEN** one process captures its selected owned tab and a different process receives the hint in the same boot and generation
- **THEN** the newly published radio and native tab-state fields select that same tab once

#### Scenario: OEM lifecycle clears the received Activity Intent

- **WHEN** the OEM replaces the Activity Intent during creation or delivery, or the host attaches after that replacement
- **THEN** the UI host transfers only its own hint before lifecycle processing or from the matching framework Activity record, consumes it once, and leaves other Intent data unchanged

#### Scenario: An accepted restart selection belongs to one existing own task

- **WHEN** a fresh accepted hint selects the owned tab and exactly one matching own task has the current Activity task ID and component
- **THEN** that existing task is moved to front once without starting another component; absent or ambiguous tasks are not selected

#### Scenario: OEM resume changes content after the early restart selection

- **WHEN** one accepted restart selection still owns the current Activity and radio, including a late attachment without another resume or focus event
- **THEN** restoration schedules one main-queue continuation without depending on a future lifecycle event; it reconciles content and radio without a timed delay when the owned native RadioButton remains checked, even if OEM lifecycle reset its last-click or current-menu fields, while an unchecked owned radio after a later stock selection, closed host or non-interface mode cancels it

#### Scenario: A hint cannot override startup or freshness boundaries

- **WHEN** a hint is stale, malformed, from another boot or generation, names an unpublished tab, or arrives in hidden/none mode
- **THEN** it is discarded without selecting a tab or changing core state

#### Scenario: A stock selection or closed UI host is not captured

- **WHEN** the user selected a stock tab or the owning UI executor closed
- **THEN** restart preparation carries no owned selection hint

# Gate: ./gradlew verifySettingsRestartSelection

Gate contract: Maps: Requirement `Normal Settings restarts restore only an owned UI selection`; Scenarios `OEM resume changes content after the early restart selection`, `The selected own tab survives an interface process restart`, `OEM lifecycle clears the received Activity Intent`, `An accepted restart selection belongs to one existing own task`, `A hint cannot override startup or freshness boundaries`, `A stock selection or closed UI host is not captured`. Named tests: `resumeReconcilesAcceptedSelectionOnceAndHonorsUserAndLifecycleCancellation`, `clearedActivityIntentRestoresFromMatchingFrameworkRecord`, `incomingIntentTransfersOnlyOwnHintAndCloseClearsIt`, `foregroundRestoreRejectsMissingAmbiguousAndForeignTasks`, `freshProcessRestoresRadioNativeFieldsAndConsumesHintOnce`, `bootGenerationPidAgeAndStartupBoundariesDiscardHints`, `unknownMalformedAndStockHintsCannotSelectUi`, `captureDoesNotAcquireRenderingHostMonitor`. Preconditions: Real Robolectric API28/30 Intent, Settings.Global, RadioGroup and two fresh host Activity objects exercise production hint and HookSetting restoration. Observable result: Owned selection and native fields are restored once, including after OEM field reset while the owned radio remains checked; a checked stock radio cancels continuation even while both OEM fields still name the owned radio; rejected boundaries and absent capture leave stock UI untouched. Evidence boundary: Host UI lifecycle boundary only; automatic packaged process replacement remains target evidence.

# Unverified: Process restart restores the remaining live product

### Requirement: Agent construction failures are isolated to their lifecycle

For a valid desired snapshot, a nonfatal failure while creating one agent or its runtime context SHALL publish `failed` only for that agent lifecycle, preserve unrelated active agents, and continue starting later unrelated agents. The runtime SHALL create the context before constructing the agent, so context creation failure cannot abandon a constructed agent. A failed construction SHALL remain stable on an identical desired-snapshot replay and MAY retry on a newer desired snapshot. Virtual-machine errors and thread death SHALL escape construction containment, including when the registered reflective constructor wraps them. Invalid desired-document authority or structure SHALL retain whole-document fail-closed behavior.

#### Scenario: A registered agent constructor fails

- **WHEN** one registered agent constructor throws a nonfatal exception while a valid snapshot retains an active agent and requests another unrelated agent later
- **THEN** the active agent remains active without stopping, the later agent starts, and only the constructor's lifecycle reports `failed`

#### Scenario: Runtime context creation fails

- **WHEN** one requested agent's runtime context cannot be created
- **THEN** that agent is not constructed or started, its lifecycle reports `failed`, and unrelated agents continue

#### Scenario: A failed construction is replayed and then replaced

- **WHEN** the runtime receives an identical replay after a constructor failure and then a newer desired snapshot after the constructor recovers
- **THEN** the replay does not retry construction and the newer snapshot starts a fresh lifecycle without stopping unrelated active agents

#### Scenario: Construction encounters a fatal error

- **WHEN** a context factory or a direct or registered reflective agent constructor encounters virtual-machine error or thread death
- **THEN** the fatal error escapes without being published as an isolated nonfatal construction failure

#### Scenario: An invalid desired document follows a construction failure

- **WHEN** an invalid desired-document result is reconciled after a valid snapshot contains an isolated construction failure and active agents
- **THEN** all managed active agents stop and the invalid-document reason remains observable

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerConstructionTest.constructorFailureKeepsExistingAgentAndStartsLaterAgent'

Gate contract: Maps: Requirement `Agent construction failures are isolated to their lifecycle`; Scenario `A registered agent constructor fails`. Preconditions: A managed active host agent and a registered reflective constructor that throws a nonfatal exception precede another requested host agent in one valid snapshot. Observable result: Reconciliation accepts the snapshot, keeps the first agent active without stop, starts the later agent, and publishes one failed construction lifecycle. Evidence boundary: Host JVM controller behavior only; Android process, hook, device, and vehicle behavior require separate evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerConstructionTest.contextFailureDoesNotConstructAgentOrStopHealthyNeighbors'

Gate contract: Maps: Requirement `Agent construction failures are isolated to their lifecycle`; Scenario `Runtime context creation fails`. Preconditions: An injected context factory throws for one desired identity between unrelated healthy agents. Observable result: The affected resolver is never called, the failed lifecycle is visible, the existing healthy agent never stops, and the later healthy agent starts. Evidence boundary: Host JVM controller behavior only; a factory that throws before returning retains ownership of its internal resources.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerConstructionTest.constructorFailureIsStableOnReplayAndRetriesOnNewerDesired'

Gate contract: Maps: Requirement `Agent construction failures are isolated to their lifecycle`; Scenario `A failed construction is replayed and then replaced`. Preconditions: A constructor fails once, the same snapshot is replayed, and a newer snapshot is accepted after recovery. Observable result: The replay does not reconstruct, the newer generation creates a fresh active lifecycle, and the unrelated active agent remains unstopped. Evidence boundary: Host JVM controller behavior only.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerConstructionTest.fatalConstructionErrorsEscapeWithoutSlotFailure'

Gate contract: Maps: Requirement `Agent construction failures are isolated to their lifecycle`; Scenario `Construction encounters a fatal error`. Preconditions: Host factories inject virtual-machine error and thread death at context, direct-constructor, and registered reflective-constructor boundaries. Observable result: Each original fatal error escapes, no nonfatal construction failure is published, and later agents do not start. Evidence boundary: Host JVM exception propagation only.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerConstructionTest.invalidDesiredStillStopsAllAgents'

Gate contract: Maps: Requirement `Agent construction failures are isolated to their lifecycle`; Scenario `An invalid desired document follows a construction failure`. Preconditions: A valid snapshot contains healthy agents and one failed construction before an invalid desired result arrives. Observable result: Every healthy managed agent stops, the invalid reason is published, and the accepted hash is cleared. Evidence boundary: Host JVM controller behavior only; parser and signed-document validation remain their separately gated boundaries.

### Requirement: Launcher page observation accepts one closed request

The optional public static `AgentEntry.observeLauncherPage(String):String` query SHALL accept exactly `schemaVersion`, `operation`, `requestId`, `generationId`, `catalogSha256` and `documentGeneration`. The request SHALL be at most2048 characters; schema version SHALL be exact integer1, operation SHALL be `launcher-page-observe`, request ID and catalog SHA SHALL be64 lowercase hexadecimal characters, generation ID SHALL be a nonempty string of at most128 characters, and document generation SHALL be an exact positive integer. Unknown or duplicate keys and malformed requests SHALL return no receipt. Generation, catalog and document SHALL match the current controller without dependence on enabled `launcher-apps` or font agents.

#### Scenario: Request binding is current or replaced

- **WHEN** a parsed request is compared with current or replaced code and document identity
- **THEN** only the exact generation, catalog and document tuple matches

#### Scenario: Request contains unknown fields or an invalid operation

- **WHEN** the request adds reflection parameters, duplicates a key or changes the fixed operation
- **THEN** parsing rejects it

#### Scenario: Request uses inexact numbers or invalid identity strings

- **WHEN** document generation is nonpositive, fractional, textual or null, or identity strings violate their bounds
- **THEN** parsing rejects it

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentLauncherPageRequestTest.acceptsOnlyExactCurrentBinding'

Gate contract: Maps: Requirement `Launcher page observation accepts one closed request`; Scenario `Request binding is current or replaced`. Preconditions: A valid request and current or changed identity tuples. Observable result: Only the exact tuple matches. Evidence boundary: Host request value comparison; live controller ownership and disabled-feature availability remain unverified below.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentLauncherPageRequestTest.rejectsForeignFieldsAndOperations'

Gate contract: Maps: Requirement `Launcher page observation accepts one closed request`; Scenario `Request contains unknown fields or an invalid operation`. Preconditions: Requests with a foreign key, duplicate key or foreign operation. Observable result: Actual parser rejects every request. Evidence boundary: Host strict JSON parsing only.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentLauncherPageRequestTest.rejectsInexactNumbersAndIdentities'

Gate contract: Maps: Requirement `Launcher page observation accepts one closed request`; Scenario `Request uses inexact numbers or invalid identity strings`. Preconditions: Invalid numeric types, document bounds and identity strings. Observable result: Actual parser rejects every request. Evidence boundary: Host strict typing only.

### Requirement: Launcher observation preserves direct inner-page data

The producer SHALL read outer current item, inner current page first position, total page count and horizontal offset from the actual pager and layout manager getters, and item count, scroll state and computing-layout state from the grid and adapter. It SHALL preserve later-page and partial-offset values without replacing them with first-page assumptions or persisted backend order. Missing getters SHALL not produce a witness. Emitted items SHALL be sorted by actual adapter position without changing their labels, geometry or source child order; duplicate positions SHALL fail closed as `unstable`.

#### Scenario: Outer apps page contains a later or partially offset inner page

- **WHEN** outer current item remains1 while actual inner first position and offset change
- **THEN** the producer preserves the direct later-page, first-page and partial-offset values

#### Scenario: Required OEM getter is unavailable

- **WHEN** the actual object lacks the required manager getter
- **THEN** no first-page metrics are fabricated

#### Scenario: Attached child order differs from adapter order

- **WHEN** attached items arrive out of adapter order or repeat a position
- **THEN** emitted items preserve their exact content in ascending adapter order, the source remains unchanged, and duplicate positions are rejected

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentLauncherPageObservationTest.observesActualInnerPageWithoutReplacingItWithFirstPageOrBackendOrder'

Gate contract: Maps: Requirement `Launcher observation preserves direct inner-page data`; Scenario `Outer apps page contains a later or partially offset inner page`. Preconditions: Actual production metrics function receives fake OEM getter objects with outer item1 and mutable inner values. Observable result: Later first position12/offset1920, first position0/offset0 and partial offset40 survive unchanged; mutation methods are not invoked. Evidence boundary: Host direct getter dispatch only; no real Android View hierarchy or OEM process is exercised.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentLauncherPageObservationTest.absentOemGetterCannotBecomeAFirstPageWitness'

Gate contract: Maps: Requirement `Launcher observation preserves direct inner-page data`; Scenario `Required OEM getter is unavailable`. Preconditions: Production metrics function receives an object without OEM manager getters. Observable result: Missing-method failure escapes metrics collection instead of returning first-page data. Evidence boundary: Host reflection dispatch only; Android unavailable response mapping remains unverified below.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentLauncherPageObservationTest.sortsAttachedChildrenByActualPositionWithoutChangingLabelsOrGeometry'

Gate contract: Maps: Requirement `Launcher observation preserves direct inner-page data`; Scenario `Attached child order differs from adapter order`. Preconditions: Actual production ordering function receives reversed item objects and duplicate adapter positions. Observable result: Returned objects are position-sorted, source objects and order remain unchanged, and duplicates produce `unstable`. Evidence boundary: Host response ordering only; actual RecyclerView attachment remains unverified.

### Requirement: Launcher response serialization bounds native wire expansion

The response serializer SHALL escape non-ASCII UTF-16 code units before enforcing the16KiB wire bound, preserve decoded Unicode including surrogate pairs, and replace escaped-size overflow with a bound `capture-failed` unavailable receipt without observation.

#### Scenario: Unicode labels fit raw UTF-8 but exceed escaped wire size

- **WHEN** Chinese or supplementary labels are serialized and repeated Chinese text exceeds the escaped wire bound
- **THEN** in-bound labels round-trip exactly and overflow returns an explicit unavailable receipt preserving request and capture binding

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentLauncherPageObservationTest.asciiSerializationPreservesUnicodeAndRejectsEscapedOverflowExplicitly'

Gate contract: Maps: Requirement `Launcher response serialization bounds native wire expansion`; Scenario `Unicode labels fit raw UTF-8 but exceed escaped wire size`. Preconditions: Production serializer receives Chinese and supplementary text, then text below16KiB raw UTF-8 but above16KiB after escaping. Observable result: Returned JSON is ASCII, Unicode labels round-trip exactly, overflow omits observation and retains request and capture binding with explicit `capture-failed`. Evidence boundary: Host actual JSON serializer only; native target transport remains unverified below.

### Requirement: Launcher UI receipt is a bounded main-thread capability

The optional query SHALL remain independent of enabled feature agents and SHALL discover the current activity directly after resume without installing hooks. One main-thread transaction SHALL select exactly one attached, shown, focused display0 `com.qinggan.app.launcher.activity.MainActivity` window of type1. It SHALL require symbolic resources `com.qinggan.app.launcher:id/home_view_pager` with exact class `androidx.viewpager2.widget.ViewPager2` and `com.qinggan.app.launcher:id/all_app_view` with exact class `com.qinggan.launcher.base.allapp.AllAppBarView`, sharing the root and window token. The inner manager SHALL be exactly `com.qinggan.launcher.base.custom.PagerGridLayoutManager`. Outer current item SHALL equal1, both pagers SHALL be idle, layout SHALL not be computing or requested, and positive item count SHALL agree with page count `ceil(itemCount/12)`. Two complete reads SHALL be equal. Current controller, process, generation, catalog and document ownership SHALL be checked before and after capture. Missing, ambiguous, busy, stale, unsupported, over-budget or timed-out capture SHALL fail closed without scrolling, layout mutation, preference reads or feature activation.

The response SHALL echo the complete command and add `outcome`, `reason`, `captureStartedBootMs` and `captureFinishedBootMs` in Android elapsed realtime. Reasons SHALL be limited to `observed`, `no-activity`, `wrong-process`, `no-grid`, `capture-failed`, `timeout`, `unstable` and `binding-mismatch`. An unavailable response SHALL omit `observation`. An observed response SHALL add exactly `outerCurrentItem`, `firstPosition`, `pageCount`, `offsetX`, `itemCount`, `scrollState`, `computingLayout`, `window`, `grid` and `items` under `observation`. Window SHALL contain `activityClass`, `windowType`, `displayId`, `focused`, `attached`, `shown`, opaque process-local `token` and four-integer screen `bounds`; grid SHALL contain symbolic `resource`, `className`, `layoutManagerClass` and `bounds`; each item SHALL contain actual adapter `position`, visible `label` and `bounds`. Activity discovery SHALL inspect at most32 records, tree discovery at most512 views, each label subtree at most64 views, and items at most48 with labels at most256 characters. Response SHALL escape every non-ASCII UTF-16 code unit as a JSON Unicode escape before enforcing the16KiB UTF-8 wire bound; decoded labels, including supplementary characters, SHALL remain unchanged. Escaped-size overflow SHALL return an explicit bounded `capture-failed` unavailable receipt without observation. Queued capture SHALL reject an elapsed1500ms deadline before traversal. Native ownership of boot, PID, process starttime and endpoint authentication SHALL remain outside Java; a window token string SHALL not be equated with a UiAutomation numeric window ID.

The optional method SHALL leave the canonical required registration/init ABI input and digest unchanged; a native consumer lacking this optional method SHALL fail the observation capability closed rather than infer page state. Current `agent-entry-abi.json` lists required registration and init descriptors and already excludes optional `quiesceLauncherIconCache`; optional page observation follows that boundary.

#### Scenario: Focused launcher remains stable with both features disabled

- **WHEN** a bound native request observes a stable apps page after activity resume while launcher and font features are disabled
- **THEN** the common runtime returns a matching direct main-thread receipt without activating features or changing UI

#### Scenario: Window, lifecycle or layout changes during capture

- **WHEN** focus, root, process ownership, document identity, pager state, layout or direct fields change or discovery is unsupported
- **THEN** capture returns only a bounded unavailable receipt and no page witness

#### Scenario: Optional observer is absent from an older resident runtime

- **WHEN** a native consumer queries a resident runtime lacking the optional observation method
- **THEN** observation fails closed while the required registration and initialization ABI remains unchanged

# Unverified: Launcher main-thread UI and optional native compatibility

### Requirement: Native Runtime2 admission and stop preserve observation truth

The native Runtime2 SHALL admit only complete Agent3 modules from its authorization, copy borrowed desired and configuration values, reject conflicting identities and stale desired revisions, and ignore reports from retired lifecycle tokens. It SHALL withhold applied before native UI readiness and SHALL NOT report disabled when module restoration fails.

#### Scenario: Native module lifecycle is reconciled on host

- **WHEN** authorization, desired updates, OEM events and stop outcomes exercise the production native runtime
- **THEN** invalid admission and stale desired fail, original OEM callbacks retain their arguments, premature and stale reports are ignored, and failed restoration remains failed or reload-required

# Gate: ./gradlew testNativeRuntimeLifecycle

Gate contract: Maps: Requirement `Native Runtime2 admission and stop preserve observation truth`; Scenario `Native module lifecycle is reconciled on host`. Preconditions: Production runtime executes with two typed Agent3 fixtures and a host observation sink. Observable result: Duplicate identity and missing callbacks fail admission, configuration collision and stale desired fail, copied input and original OEM arguments survive, applied waits for UI readiness, retired report tokens are ignored and failed stop never becomes disabled. Evidence boundary: Host typed lifecycle only; actual QNX ELF loading, UI identity and restart recovery remain unverified.

## Unverified

### Unverified: Launcher main-thread UI and optional native compatibility

Maps: Requirement `Launcher UI receipt is a bounded main-thread capability`; Scenarios `Focused launcher remains stable with both features disabled`, `Window, lifecycle or layout changes during capture` and `Optional observer is absent from an older resident runtime`; live controller ownership and disabled-feature availability in Requirement `Launcher page observation accepts one closed request`.

Unavailable observation: Actual Android activity/window/view discovery, main-thread dispatch and timeout, focus/layout changes, lifecycle drift during two reads, disabled-feature receipt delivery, native boot/PID/endpoint correlation, and older-runtime missing-method behavior.

Reason: Host tests execute production parser, getter dispatch and response ordering with fake OEM objects; the JVM Android type provider does not execute a real View hierarchy or installed native transport. Source inspection confirms the unchanged canonical required ABI bytes and optional cache-method precedent, but does not prove mixed-version native execution.

Required evidence: Exact integrated agents/native tuple on the fixed OEM profile, paired bound UI receipts and before/after hierarchy correlation, busy/wrong-window/stale-lifecycle negative cases, disabled launcher/font configuration, timeout exercise and an older-runtime capability rejection. No runtime acceptance is asserted by the host tests.


### Unverified: Exact seven-agent uninstall preflight

Maps: Requirement `Stable-agent uninstall preflight waits for owned cleanup` and every Scenario under that requirement.

Unavailable observation: No host test in this repository starts and stops the exact seven stable agents through one uninstall-preflight transaction. Such a gate must exercise all seven real agent implementations rather than only the generic runtime controller.

Why unavailable: The host test environment cannot observe the named physical or cross-repository boundary.

Closure evidence: Run the mapped behavior on the stated target device, vehicle, packaged artifact, or cross-repository workflow and retain correlated logs and observations.

### Unverified: Privileged uninstall completion

Maps: Requirement `Privileged uninstall completion is a cross-repository device contract` and every Scenario under that requirement.

Unavailable observation: The privileged transaction spans `voboost-inject`, `voboost-install`, Android package state, exactly one terminal reboot, and a physical device. This repository cannot prove that cross-repository device outcome.

Why unavailable: The host test environment cannot observe the named physical or cross-repository boundary.

Closure evidence: Run the mapped behavior on the stated target device, vehicle, packaged artifact, or cross-repository workflow and retain correlated logs and observations.

### Unverified: Host evidence for Agent hook transactions are isolated and reversible

Maps: Requirement `Agent hook transactions are isolated and reversible` and Scenario `A multi-hook transaction fails halfway`.

Unavailable observation: No exact named executable test currently exercises every mapped branch and asserts the complete observable result without inference from a suite, source scan, generated text, or a narrower adjacent helper.

Why unavailable: The existing host tests cover only part of the requirement or an implementation constraint, so retaining the former Gate would overstate direct behavioral evidence.

Closure evidence: Add an exact named executable test for each complete mapped branch and its observable result; use target device or vehicle evidence separately when physical integration is part of the contract.

### Unverified: Target hook frontier delivery

Maps: Requirement `Hook installation reports bounded Java-to-native frontiers`; Scenario `The bridge receives the prepared callback`.

Unavailable observation: The host has no implant JNI log transport and cannot observe delivery of the six ordinary-log boundaries or the native wait stage.

Why unavailable: AgentLog's registered native sender exists only in the target process; the host hook fixture proves callback/backup behavior rather than JNI transport.

Closure evidence: Cycle44 retains ordered callback-construction, callback-method-lookup and native-bridge frontiers for the exact target, correlated with native hook entry and LSPlant stage markers. No invocation parameter values are collected.

##### Requirement: Missing application entry does not retain disabled hooks

For a foreground or visible owned process with one own root task, restart preparation SHALL prefer that task Activity over a bound service, preserving its base Intent. The task top and base components SHALL match, and package, UID and process ownership SHALL be verified. When several valid own root tasks exist, preparation SHALL decline choosing an Activity and use an independently validated own service or launch entry, or only its root-authorized own exit when neither exists. It SHALL NOT choose an arbitrary task; malformed UID, package and process identity SHALL still be rejected. After validating its own PID, UID and process name, restart preparation SHALL use an observed own service or explicit own launch Activity when one exists. If neither exists, it SHALL wait for the same root-correlated restart permission and exit only its own process without scheduling an invented component. Android and the application caller retain responsibility for the next activation; process exit SHALL NOT be reported as proof of immediate recreation. A foreign explicit launch component or rejected root acknowledgement SHALL schedule nothing and kill nothing.

#### Scenario: An explicit launch entry belongs to another package

- **WHEN** package lookup returns a foreign explicit Activity
- **THEN** restart preparation rejects it before scheduling an alarm or killing the process

#### Scenario: An owned launch Activity exists

- **WHEN** an owned application has an explicit own launch Activity
- **THEN** root permission allows its launch alarm before only its own process exits

#### Scenario: Background application has no launch entry

- **WHEN** an owned nonpersistent application has no running own service and no launch Activity
- **THEN** a valid root acknowledgement permits only its own process exit, with no launch alarm

# Gate: ./gradlew verifyProcessRestart

Gate contract: Maps: Requirement `Missing application entry does not retain disabled hooks`; Scenarios `Background application has no launch entry`, `An explicit launch entry belongs to another package`, `An owned launch Activity exists`, `Foreground Activity and a bound service coexist`. Named tests: `applicationWithoutLaunchEntryExitsOnlyAfterRootPermission`, `foreignLaunchComponentCannotScheduleOrKillAnything`, `ownLaunchActivityIsScheduledBeforeOwnExit`, `foregroundOwnTaskTakesPriorityOverRunningService`, `backgroundTaskKeepsServiceRestartWithoutOpeningActivity`, `ambiguousForegroundTasksKeepServiceRestartWithoutChoosingActivity`, `ambiguousForegroundTasksWithoutEntryOnlyExitOwnProcess`, `foreignForegroundActivityIdentityCannotScheduleOrKillAnything`. Preconditions: Native Robolectric API28/30 exposes an owned process without any service or launch component and a correlated root acknowledgement. Observable result: Only that PID exits and no alarm is scheduled; stale acknowledgement kills nothing. Evidence boundary: Host Android process/alarm boundary only; actual framework recreation remains target evidence.

# Unverified: Process restart restores the remaining live product

Maps: Requirement `Confirmed removal chooses teardown before executing it`; all three Scenarios.

Unavailable observation: The packaged installer, resident daemon, target application and fresh process converge on the latest desired state, exclude removed agents, preserve user data and restore remaining agents.

Reason: Controller and API28/30 framework tests are host evidence; the modified package has not yet completed the emulator cycle.

Required environment or artifact: The fresh immutable beta1 DMG on the dedicated Voyemu profile, followed by the full original17 and extended27 cycle.

## Requirement: Launcher cache quiescence is a closed maintenance command

The injected launcher SHALL expose `AgentEntry.quiesceLauncherIconCache(String)` as a boolean cache-only upcall. The command SHALL be bounded to 1024 characters and contain exactly `schemaVersion`, `operation`, `requestId`, `generationId`, `catalogSha256`, and `documentGeneration`; schema version is integer `1`, operation is `launcher-cache-quiesce`, the nonce and hashes are canonical 64-character lowercase hexadecimal, and document generation is an exact nonnegative integer. Unknown, duplicate, malformed, stale, foreign-process and retired-runtime commands SHALL not be acknowledged. A valid command SHALL close the process-local file-cache admission fence, drain every admitted constructor or writer outside the entry and controller monitors, and close only launcher cache owners, including retained cleanup owners. No active launcher instance is required to fence future instances. The fence remains closed until process restart; ordinary agent lifecycle, hooks and unrelated agents remain operational. Only the native owner correlates PID, starttime, endpoint epoch and the resulting acknowledgement before any file purge.

#### Scenario: Malformed or stale maintenance request

- **WHEN** command fields, grammar, bounds, nonce, code identity or document generation are invalid
- **THEN** the method returns false without closing cache admission

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentCacheQuiescenceTest.malformedUnknownDuplicateAndStaleCommandsCannotFenceTheCache'

Gate contract: Maps: Requirement `Launcher cache quiescence is a closed maintenance command`, Scenario `Malformed or stale maintenance request`. Preconditions: matching current controller and direct production entry upcall. Observable result: malformed, duplicate, unknown, oversized, fractional, negative, wrong nonce or stale code/document values return false and leave admission open. Evidence boundary: host parser and controller state; native transport authorization is separate evidence.

#### Scenario: Inactive launcher maintenance

- **WHEN** a matching controller has no active launcher instance
- **THEN** the command fences future cache instances while unrelated agents keep running

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentCacheQuiescenceTest.inactiveLauncherStillFencesFutureInstancesAndNeverStopsOtherAgents'

Gate contract: Maps: Requirement `Launcher cache quiescence is a closed maintenance command`, Scenario `Inactive launcher maintenance`. Preconditions: current controller contains only an unrelated agent. Observable result: maintenance succeeds, the unrelated agent is not stopped or quiesced, and a later launcher observes closed admission. Evidence boundary: host runtime lifecycle; target file ownership remains unverified.

#### Scenario: Writer or cache owner is still draining

- **WHEN** a cache writer or owner remains active during a matching maintenance command
- **THEN** acknowledgement waits for completion without holding the entry or controller monitors

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentCacheQuiescenceTest.activeLauncherCacheDrainsWithoutHoldingEntryOrControllerMonitors'

Gate contract: Maps: Requirement `Launcher cache quiescence is a closed maintenance command`, Scenario `Writer or cache owner is still draining`. Preconditions: live owner callback is deliberately blocked. Observable result: unrelated monitor acquisition progresses, the command remains unacknowledged until drain completes, and no agent stop occurs. Evidence boundary: host concurrency; Android JNI and pipe concurrency remain unverified.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentCacheQuiescenceTest.admissionBeforeAnUnpublishedRuntimeMustDrainBeforeAcknowledgement'

Gate contract: Maps: Requirement `Launcher cache quiescence is a closed maintenance command`, Scenario `Writer or cache owner is still draining`. Preconditions: an admitted constructor exists before any active launcher slot. Observable result: no acknowledgement precedes lease release and future admission is rejected. Evidence boundary: host admission fence; native uninstall ordering remains unverified.

#### Scenario: Runtime identity changes during drain

- **WHEN** the document generation or entry controller changes while the cache drains
- **THEN** the retired command cannot be acknowledged even though admission remains safely closed

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentCacheQuiescenceTest.documentCutoverDuringDrainCannotAcknowledgeTheOldCommand'

Gate contract: Maps: Requirement `Launcher cache quiescence is a closed maintenance command`, Scenario `Runtime identity changes during drain`. Preconditions: a current owner is blocked while a newer document is accepted. Observable result: the old command returns false and the monotonic fence stays closed. Evidence boundary: host document epoch; native operation nonce ownership remains separate.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentCacheQuiescenceTest.controllerHandoffDuringDrainCannotAcknowledgeTheRetiredRuntime'

Gate contract: Maps: Requirement `Launcher cache quiescence is a closed maintenance command`, Scenario `Runtime identity changes during drain`. Preconditions: entry controller is replaced during drain. Observable result: the retired runtime returns no successful acknowledgement. Evidence boundary: host entry lifecycle; native transport epoch is not exercised.

#### Scenario: Cache owner is unknown or cannot close

- **WHEN** an active launcher lacks the cache capability, its close fails, or the command targets another process
- **THEN** maintenance is not acknowledged

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentCacheQuiescenceTest.anActiveUnknownCacheOwnerDoesNotAcknowledgeOrFence'

Gate contract: Maps: Requirement `Launcher cache quiescence is a closed maintenance command`, Scenario `Cache owner is unknown or cannot close`. Preconditions: active launcher does not implement cache-only maintenance. Observable result: no acknowledgement and no admission mutation. Evidence boundary: host capability dispatch only.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentCacheQuiescenceTest.cacheCloseFailureAndWrongProcessCannotAcknowledge'

Gate contract: Maps: Requirement `Launcher cache quiescence is a closed maintenance command`, Scenario `Cache owner is unknown or cannot close`. Preconditions: foreign process or a failing current cache owner. Observable result: neither branch returns a successful acknowledgement or invokes full agent stop. Evidence boundary: host failure isolation only.

#### Scenario: Cleanup retains an old cache owner

- **WHEN** ordinary agent cleanup is pending with an old launcher instance retained
- **THEN** cache-only maintenance still drains that retained cache owner

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentCacheQuiescenceTest.failedCleanupOwnerIsStillIncludedInCacheOnlyDrain'

Gate contract: Maps: Requirement `Launcher cache quiescence is a closed maintenance command`, Scenario `Cleanup retains an old cache owner`. Preconditions: real controller removal retains an agent whose ordinary stop failed. Observable result: maintenance reaches its cache-only capability without relying on an active desired slot. Evidence boundary: host retained lifecycle; target uninstall remains unverified.

# Unverified: Native cache-only uninstall acknowledgement

Maps: Requirement `Launcher cache quiescence is a closed maintenance command` at the native transport and file-purge boundary.

Unavailable observation: authenticated downlink command and matching uplink acknowledgement through the installed target, quiescence before all ordinary and emergency uninstall routes, SELinux Enforcing deletion of only generated cache files, and final absence after reboot.

Reason: Java host gates do not exercise installed native IPC, target UID/label ownership or actual uninstall routes. The coupled patch has not been integrated into an accepted package.

Required evidence: fresh native owner and launcher build, exact process/boot/generation/endpoint receipt, successful full CLI and Settings uninstall scenarios with generated icons present, and preservation of unrelated OEM cache files.
