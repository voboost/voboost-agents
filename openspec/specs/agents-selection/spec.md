# Agents Selection specification

## Purpose

Define generic exact-one runtime contract selection and atomic conflict resolution for agents.

## Requirements

### Requirement: Declared agent conflicts are closed and atomic

The metadata `disables` field SHALL be an array of unique shipped agent IDs. Self references, unknown IDs, scalar values and duplicate IDs SHALL fail generation. Enabling an agent SHALL disable every declared conflicting agent in the same whole-state mutation, so no canonical snapshot can contain both sides of a declared conflict.

#### Scenario: Both keyboard agents are requested

- **WHEN** `keyboard-en` is enabled while `keyboard-ru` is active, or the reverse
- **THEN** the resulting canonical state enables the requested keyboard and disables the conflicting keyboard atomically

#### Scenario: A declared conflicting agent replaces a live owner

- **WHEN** a new desired-state generation replaces a live agent with an agent related by catalog `disables`
- **THEN** core confirms a safe in-place cleanup before starting the replacement, or requests process replacement for an unsafe teardown; unrelated live agents continue in place only on the safe-cleanup path

#### Scenario: Conflicting owner cleanup is pending

- **WHEN** the old owner declares safe in-place cleanup but cannot yet confirm it
- **THEN** core keeps the desired generation accepted but does not start the replacement until a bounded retry confirms cleanup; a terminal cleanup failure remains observable and blocks the replacement

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.russianToEnglishTransitionStopsDeclaredOwnerBeforeReplacementStarts'

Gate contract: Maps: Requirement `Declared agent conflicts are closed and atomic`; Scenario `Both keyboard agents are requested`. Preconditions: The named host fixture constructs the exact lifecycle, contract, or policy state for this branch. Observable result: The named test directly asserts the complete result stated by the mapped Scenario. Evidence boundary: Host JVM behavior only; target Android hooks, device integration, vehicle behavior, reboot persistence, and SELinux Enforcing require separate evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.englishToRussianTransitionStopsDeclaredOwnerBeforeReplacementStarts'

Gate contract: Maps: Requirement `Declared agent conflicts are closed and atomic`; Scenario `Both keyboard agents are requested`. Preconditions: The named host fixture constructs the exact lifecycle, contract, or policy state for this branch. Observable result: The named test directly asserts the complete result stated by the mapped Scenario. Evidence boundary: Host JVM behavior only; target Android hooks, device integration, vehicle behavior, reboot persistence, and SELinux Enforcing require separate evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.declaredConflictReplacementWaitsForCleanupRetryWithoutStoppingUnrelatedAgent'

Gate contract: Maps: Requirement `Declared agent conflicts are closed and atomic`; Scenario `A declared conflicting agent replaces a live owner`; Scenario `Conflicting owner cleanup is pending`. Preconditions: A desired generation replaces a live conflicting owner while an unrelated agent remains active, and the old owner initially retains cleanup debt. Observable result: The named test asserts that the replacement waits for successful cleanup retry, starts afterward, and the unrelated agent is not stopped. Evidence boundary: Host JVM controller behavior only; target Android hooks and process cleanup require separate evidence.
### Requirement: Stable runtime contracts select causally and fail closed

Stable agents SHALL consume only immutable typed contract definitions compiled into their signed module DEX. The shared `ru.voboost.agents.AgentContractSelector` SHALL evaluate allowlisted read-only package/process/class/member/descriptor/static-ID/service/provider predicates in causal order and SHALL produce bounded exhaustive diagnostics for every visited predicate and every safely short-circuited `SKIPPED` predicate. Runtime selection SHALL admit exactly one complete contract; zero complete matches SHALL be `UNSUPPORTED`, more than one SHALL be `AMBIGUOUS`, and neither state SHALL install hooks or perform a feature action.

#### Scenario: Candidate metadata admits an incompatible runtime

- **WHEN** the vehicle lies inside the wide applicability matrix but read-only probes produce no complete contract
- **THEN** the agent reports `UNSUPPORTED`, records exhaustive bounded diagnostics and installs no hook

#### Scenario: Two contracts match

- **WHEN** causal probing produces two complete contracts
- **THEN** the result is `AMBIGUOUS`, no ordering preference or fallback selects either contract, and no hook or action is attempted

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentContractSelectorTest.actualMissingFamilyCapabilityIsUnsupported'

Gate contract: Maps: Requirement `Stable runtime contracts select causally and fail closed`; Scenario `Candidate metadata admits an incompatible runtime`. Preconditions: The named host fixture constructs the exact lifecycle, contract, or policy state for this branch. Observable result: The named test directly asserts the complete result stated by the mapped Scenario. Evidence boundary: Host JVM behavior only; target Android hooks, device integration, vehicle behavior, reboot persistence, and SELinux Enforcing require separate evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentContractSelectorTest.twoExactMatchesAreAmbiguousAndNeverBindable'

Gate contract: Maps: Requirement `Stable runtime contracts select causally and fail closed`; Scenario `Two contracts match`. Preconditions: The named host fixture constructs the exact lifecycle, contract, or policy state for this branch. Observable result: The named test directly asserts the complete result stated by the mapped Scenario. Evidence boundary: Host JVM behavior only; target Android hooks, device integration, vehicle behavior, reboot persistence, and SELinux Enforcing require separate evidence.
### Requirement: Contract readiness and revalidation cannot widen support

Static contract selection SHALL be distinct from readiness. A structurally viable unique contract whose required service or provider is temporarily unavailable SHALL remain `PENDING` and retry without mutation; readiness SHALL NOT turn a zero or ambiguous static match into support. Selection SHALL be revalidated before transactional hook installation and before every action. Any changed identity, failed precondition, or partial hook failure SHALL roll back owned work and fail closed.

#### Scenario: A selected service is not ready

- **WHEN** exactly one structural contract remains viable but a required service or provider is temporarily unavailable
- **THEN** the agent reports `PENDING`, releases temporary resources and may retry without changing OEM state

#### Scenario: Contract identity changes before owned mutation

- **WHEN** revalidation no longer selects the same complete contract before hook installation or action
- **THEN** owned partial work rolls back and no feature mutation is accepted

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentContractBindingTest.revalidateReportsPendingAndChangedContractWithoutMutation'

Gate contract: Maps: Requirement `Contract readiness and revalidation cannot widen support`; Scenario `A selected service is not ready`. Preconditions: The named host fixture constructs the exact lifecycle, contract, or policy state for this branch. Observable result: The named test directly asserts the complete result stated by the mapped Scenario. Evidence boundary: Host JVM behavior only; target Android hooks, device integration, vehicle behavior, reboot persistence, and SELinux Enforcing require separate evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentContractBindingTest.revalidationReportsHandleDriftButExecuteKeepsResolvedHandles'

Gate contract: Maps: Requirement `Contract readiness and revalidation cannot widen support`; Scenario `Contract identity changes before owned mutation`. Preconditions: The named host fixture constructs the exact lifecycle, contract, or policy state for this branch. Observable result: The named test directly asserts the complete result stated by the mapped Scenario. Evidence boundary: Host JVM behavior only; target Android hooks, device integration, vehicle behavior, reboot persistence, and SELinux Enforcing require separate evidence.

## Unverified
