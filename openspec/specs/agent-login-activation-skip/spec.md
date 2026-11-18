# Login activation-screen suppression

## Purpose

Define the parameter-free Login adapter and separate host policy evidence from actual OEM startup acceptance.

## Requirements

### Requirement: Login process admission is exact

The process policy SHALL accept only `com.qinggan.app.login` and reject a missing name, remote-process suffix or case-changed name.

#### Scenario: The observed process is not the Login process

- **WHEN** the policy receives exact, missing, suffixed and case-changed process names
- **THEN** only the exact Login name is accepted

# Gate: ./gradlew :test --tests 'ru.voboost.agents.login.activationskip.LoginActivationSkipProfilePolicyTest.processMustEqualTheDurableLoginProcess'

Gate contract: Maps: Requirement `Login process admission is exact`; Scenario `The observed process is not the Login process`. Preconditions: the production policy receives the four host string cases. Observable result: only the exact Login process passes. Evidence boundary: host policy; authoritative Android process discovery is not exercised.

### Requirement: Login configuration has no parameters

The configuration policy SHALL accept an empty object and reject null, an array and an object containing any key, including null-valued and object-valued keys.

#### Scenario: A configuration slice contains a parameter

- **WHEN** empty, null, array and populated-object slices enter the policy
- **THEN** only `{}` and `{ }` are accepted

# Gate: ./gradlew :test --tests 'ru.voboost.agents.login.activationskip.LoginActivationSkipProfilePolicyTest.onlyAnEmptyObjectConfigSliceIsAccepted'

Gate contract: Maps: Requirement `Login configuration has no parameters`; Scenario `A configuration slice contains a parameter`. Preconditions: the production policy receives every named slice fixture. Observable result: only empty objects pass. Evidence boundary: host parser policy, not daemon delivery.

### Requirement: Activation decisions preserve active startup and deduplicate redirects

A running main-thread decision SHALL pass through when activation is true. When activation is false and launcher dispatch succeeds, it SHALL suppress the original call and own the receiver; another inactive decision for that receiver in the same epoch SHALL suppress without dispatching again.

#### Scenario: Activation is true

- **WHEN** a running main-thread decision reads true
- **THEN** it returns `PASS_THROUGH` without launcher dispatch

#### Scenario: An inactive receiver is checked twice

- **WHEN** the same inactive receiver is checked twice and the first dispatch succeeds
- **THEN** both results suppress, with one dispatch and one ownership entry

# Gate: ./gradlew :test --tests 'ru.voboost.agents.login.activationskip.LoginActivationSkipDecisionControllerTest.activeTruthPassesThroughWithoutLauncherDispatch'

Gate contract: Maps: Requirement `Activation decisions preserve active startup and deduplicate redirects`; Scenario `Activation is true`. Preconditions: a running main-thread host decision reads true. Observable result: pass-through and zero dispatches. Evidence boundary: production decision policy with synthetic collaborators, not OEM rendering.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.login.activationskip.LoginActivationSkipDecisionControllerTest.inactiveTruthDispatchesOnceAndCreatesNoActivationOverlay'

Gate contract: Maps: Requirement `Activation decisions preserve active startup and deduplicate redirects`; Scenario `An inactive receiver is checked twice`. Preconditions: the same synthetic receiver enters two inactive decisions. Observable result: two suppressions, one dispatch and one owned receiver. Evidence boundary: host decision policy, not real launcher navigation or screen visibility.

### Requirement: Resume ownership is released per receiver

Clearing a receiver resume epoch SHALL release only that receiver and permit its next inactive decision to dispatch again.

#### Scenario: One of two receivers leaves its epoch

- **WHEN** two receivers are owned and the first epoch is cleared
- **THEN** the other remains owned and the first can dispatch again

# Gate: ./gradlew :test --tests 'ru.voboost.agents.login.activationskip.LoginActivationSkipDecisionControllerTest.stopAndDestroyStartNewEpochAndReleaseOnlyTheirReceiver'

Gate contract: Maps: Requirement `Resume ownership is released per receiver`; Scenario `One of two receivers leaves its epoch`. Preconditions: two synthetic receivers completed inactive decisions. Observable result: clearing one retains the other and permits a new dispatch; clearing both empties ownership. Evidence boundary: host identity ownership, not actual onStop/onDestroy hooks.

### Requirement: Unavailable decisions preserve stock execution

A stopped policy SHALL pass through without activation reads or dispatch. Off-main-thread execution, non-fatal activation-read/context/dispatch failures, or unavailable context SHALL pass through without receiver ownership and report the corresponding reason. Fatal VM errors and ThreadDeath are outside this fallback.

#### Scenario: The policy is stopped

- **WHEN** a decision runs with `running=false`
- **THEN** it passes through without reading or dispatching

#### Scenario: A runtime prerequisite fails

- **WHEN** each listed non-fatal prerequisite fails independently
- **THEN** the decision passes through, owns no receiver and reports the exact reason

# Gate: ./gradlew :test --tests 'ru.voboost.agents.login.activationskip.LoginActivationSkipDecisionControllerTest.stoppedLifecyclePassesThroughWithoutReadingOrDispatching'

Gate contract: Maps: Requirement `Unavailable decisions preserve stock execution`; Scenario `The policy is stopped`. Preconditions: the production policy receives running=false. Observable result: pass-through, zero reads and zero dispatches. Evidence boundary: host policy.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.login.activationskip.LoginActivationSkipDecisionControllerTest.everyRuntimeFailurePreservesTheOriginalAndReturnsExactReason'

Gate contract: Maps: Requirement `Unavailable decisions preserve stock execution`; Scenario `A runtime prerequisite fails`. Preconditions: off-thread, read, context and dispatch failures enter the production policy independently. Observable result: pass-through with unexpected-thread, activation-read-failed, launcher-context-unavailable or launcher-dispatch-failed and no ownership. Evidence boundary: host policy, not Android asynchronous terminal reporting.

### Requirement: Hook ownership supports rollback and retry

The hook transaction SHALL install lifecycle cleanup before the decision hook, roll back in reverse order on installation failure, remove the decision hook first on close and retain failed cleanup for retry. Completed close SHALL be idempotent.

#### Scenario: Decision-hook installation fails

- **WHEN** two cleanup hooks install but checkActive installation fails
- **THEN** onDestroy is removed before onStop and no cleanup remains

#### Scenario: A complete transaction is closed twice

- **WHEN** all hooks install and close is called twice
- **THEN** removal runs once in checkActive, onDestroy, onStop order

#### Scenario: Cleanup initially fails

- **WHEN** one handle rejects its first removal
- **THEN** ownership remains open and a later close retries that handle

# Gate: ./gradlew :test --tests 'ru.voboost.agents.login.activationskip.LoginActivationSkipHookTransactionTest.partialInstallRollsBackCleanupHooksInReverse'

Gate contract: Maps: Requirement `Hook ownership supports rollback and retry`; Scenario `Decision-hook installation fails`. Preconditions: a synthetic installer rejects the third hook. Observable result: reverse rollback without pending cleanup. Evidence boundary: host transaction with synthetic HookHandles.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.login.activationskip.LoginActivationSkipHookTransactionTest.successfulCloseUnhooksDecisionFirstAndIsIdempotent'

Gate contract: Maps: Requirement `Hook ownership supports rollback and retry`; Scenario `A complete transaction is closed twice`. Preconditions: three synthetic installed handles are closed twice. Observable result: one reverse removal sequence and closed transaction. Evidence boundary: host ownership helper.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.login.activationskip.LoginActivationSkipHookTransactionTest.failedCleanupRemainsOwnedAndCanBeRetried'

Gate contract: Maps: Requirement `Hook ownership supports rollback and retry`; Scenario `Cleanup initially fails`. Preconditions: one synthetic handle rejects first removal. Observable result: first close fails; next close retries only the remaining handle and completes. Evidence boundary: host ownership helper, not native cleanup reliability.

### Requirement: Stop waits for lifecycle publication

Stop SHALL wait for an in-progress readiness or failure callback to return before completing.

#### Scenario: Readiness is being published

- **WHEN** readiness blocks inside its callback while another thread calls stop
- **THEN** stop completes only after callback release

#### Scenario: Failure is being published

- **WHEN** failure blocks inside its callback while another thread calls stop
- **THEN** stop completes only after callback release

# Gate: ./gradlew :test --tests 'ru.voboost.agents.login.activationskip.LoginActivationSkipLifecycleTest.stopCannotCompleteWhileReadinessIsBeingPublished'

Gate contract: Maps: Requirement `Stop waits for lifecycle publication`; Scenario `Readiness is being published`. Preconditions: the production readiness method enters a blocking callback and a second thread calls stop. Observable result: stop remains incomplete until release and then completes. Evidence boundary: host lifecycle synchronization with reflectively prepared state.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.login.activationskip.LoginActivationSkipLifecycleTest.stopCannotCompleteWhileFailureIsBeingPublished'

Gate contract: Maps: Requirement `Stop waits for lifecycle publication`; Scenario `Failure is being published`. Preconditions: the production failure method enters a blocking callback and a second thread calls stop. Observable result: stop remains incomplete until release and then completes. Evidence boundary: host lifecycle synchronization with reflectively prepared state.

### Requirement: OEM startup intervention requires the complete selected contract

The Android adapter SHALL resolve `qinggan-resume-check-v1` through the declarative selector before installing hooks. Admission SHALL require the Login package/process, `RootActivity.checkActive()`, `onStop()`, `onDestroy()`, `DeviceUtils.isActive()`, `MyApp.getInstance()`, `AppUtils.goLauncher(Context)` and `layout/activity_root_blank` with declared descriptors/static roles. It SHALL install on the main thread only for the current non-stopped lifecycle, report readiness after three hooks install and become effective at the next checkActive call. Suppression SHALL occur only after a successful policy decision; stock stop/destroy SHALL clear receiver ownership. Terminal failure or stop SHALL fence intervention. Vehicle activation state SHALL remain unchanged.

#### Scenario: The startup contract is unavailable

- **WHEN** a required process, package, member or layout fails the contract
- **THEN** no three-hook transaction is installed and startup reports failure

#### Scenario: An inactive startup is admitted

- **WHEN** the complete contract is selected and the next main-thread checkActive reads false with usable context
- **THEN** the adapter opens the stock launcher, suppresses the check and preserves activation state

#### Scenario: The Android lifecycle stops or a decision fails

- **WHEN** stop or a terminal decision reason occurs
- **THEN** subsequent callbacks preserve stock execution and stop releases owned hooks and epochs

# Unverified: A9 and A11 Login startup integration

## Unverified

### Unverified: A9 and A11 Login startup integration

Maps: Requirement `OEM startup intervention requires the complete selected contract`; Scenarios `The startup contract is unavailable`, `An inactive startup is admitted`, and `The Android lifecycle stops or a decision fails`. Unavailable observation: current artifact selection of the full declarative contract, real native hook install/removal, launcher navigation, unchanged activation and readiness/failure across actual A9/A11 lifecycles. Host gates exercise bounded policies, ownership and synchronization. The separate CapabilityPolicyTest checks the old member-shape helper, not the current selector. Closure requires source-bound supported A9/A11 Login runtimes, built artifacts, active/inactive startup, disable/failure and lifecycle cleanup evidence. Host results do not establish emulator, device or vehicle acceptance.
