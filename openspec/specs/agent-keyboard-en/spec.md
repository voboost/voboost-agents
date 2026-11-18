# Agent Keyboard EN specification

## Purpose

Define how `keyboard-en` keeps QGIME in English mode and restores stock behavior on stop.

## Requirements

### Requirement: English keyboard uses one exact structural QGIME contract

The `keyboard-en` agent SHALL select exactly one complete runtime QGIME contract by package, process, stable API classes and methods, descriptors, modifiers, hidden-field types, constructors, and static mode values before installing a hook. An implementation-private member SHALL bind only when descriptor, modifiers, owner structure, and surrounding value domain identify one unique member without using its name. Ambiguous structural members SHALL be unsupported. Method name or arity alone, an implementation-private name, APK SHA-256, firmware identity, and firmware allowlists SHALL NOT select a target. Resources SHALL resolve in the active target package by package, type, and name rather than numeric ID. A missing or ambiguous member, changed constant, or missing required resource SHALL fail closed and roll back owned work.

A structurally selected lifecycle contract whose application, IME service, or retained switcher is not created yet SHALL remain pending under bounded asynchronous retry. Stop or replacement SHALL cancel and fence that retry. Exhaustion SHALL publish a bounded readiness timeout without installing hooks.

Committed host fixtures SHALL cover both QGIME process names, the complete structural contract, a same-arity wrong-descriptor overload, missing owners, changed constants, and ambiguous private members. Fixture identity SHALL NOT admit a runtime target; only the live structural probe can do so.

#### Scenario: Both English-keyboard process variants expose the complete contract

- **WHEN** the committed primary and secondary-process stubs expose the same complete descriptors and values
- **THEN** each process selects exactly one runtime structural shape without using fixture identity as a selector

#### Scenario: A same-arity English loader overload is present

- **WHEN** `XmlKeyboardLoader` exposes a three-argument `loadKeyboard` whose parameter types or `SoftKeyboard` return type differ from the canonical descriptor
- **THEN** `keyboard-en` does not hook that overload or report successful activation

#### Scenario: Lifecycle owner appears after injection

- **WHEN** the unique lifecycle ABI is complete but its application, IME service, or switcher is temporarily absent
- **THEN** the unchanged desired generation remains pending and becomes ready after the owner appears, while stop or replacement prevents late activation

# Unverified: Host evidence for English keyboard uses one exact structural QGIME contract
### Requirement: English keyboard coercion and presentation are exact

The agent SHALL coerce exact Chinese text, symbol, and handwriting modes to the initial English mode while preserving English, numeric, phone, and unrelated special modes. It SHALL replace the QWERTY language-switch icon with the theme-appropriate EN asset, consume the exact OEM voice key `-10`, and clear the OEM keyboard cache after icon changes.

#### Scenario: Chinese and language-neutral modes are saved

- **WHEN** QGIME saves an exact Chinese language mode and later an exact numeric or phone mode
- **THEN** the Chinese mode is replaced with initial English while the language-neutral mode is preserved unchanged

#### Scenario: Voice input is requested while English ownership is active

- **WHEN** QGIME dispatches the exact OEM voice key `-10`
- **THEN** `keyboard-en` consumes it without invoking stock voice input

# Unverified: Host evidence for English keyboard coercion and presentation are exact
### Requirement: English keyboard callback faults are lifecycle-fenced

An unexpected callback failure SHALL disable EN mutations, leave later callbacks as stock pass-through, and publish terminal reason `keyboard-en-callback-failed` through the lifecycle-fenced fault channel. Late callbacks from this lifecycle SHALL NOT fault a replacement.

Stop SHALL reject new callbacks and drain already-entered callbacks with a bounded wait before unhooking, restoring stock state, releasing runtime references, or allowing a conflicting keyboard owner to start. Reentrant stop from an active callback SHALL remain cleanup-pending rather than deadlock.

#### Scenario: An English callback fails

- **WHEN** an owned hook callback throws unexpectedly
- **THEN** this lifecycle becomes stock pass-through, publishes `keyboard-en-callback-failed`, and cannot fault a later owner

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentKeyboardEnLifecycleTest.terminalCallbackIsFencedFromReplacementLifecycle'

Gate contract: Maps: Requirement `English keyboard callback faults are lifecycle-fenced`; Scenario `An English callback fails`. Preconditions: An active `keyboard-en` lifecycle has a bound fault reporter, then a synthetic owned callback fails before a replacement lifecycle is created. Observable result: The old lifecycle disables mutation, publishes exactly one `keyboard-en-callback-failed`, and a later callback from that closed owner changes neither the old count nor the replacement reporter. Evidence boundary: Host JVM fault-channel fencing only; this does not prove LSPlant callback delivery or QGIME presentation.
### Requirement: English keyboard stop restores stock presentation

Stop SHALL revoke the callback-fault channel, remove hooks, call `requestHideSelf(0)` and then `SkbPool.resetCachedSkb()` on the main thread, and acknowledge cleanup only after stock recreation is safe. A failed cleanup SHALL remain pending and block the conflicting replacement.

#### Scenario: English keyboard stops with a visible modified keyboard

- **WHEN** the active stable keyboard agent is removed from desired state
- **THEN** it removes its hooks and publishes the exact main-thread hide-then-cache-reset transition; a failure remains cleanup-pending and blocks its conflicting replacement

# Unverified: Host evidence for English keyboard stop restores stock presentation
### Requirement: Physical English keyboard integration requires target evidence

Target integration SHALL remain unverified until LSPlant hooks and QGIME lifecycle callbacks execute in the target process.

#### Scenario: Host English keyboard gates pass

- **WHEN** no rooted target QGIME run has been recorded
- **THEN** hook execution, icon replacement, voice-key consumption, mode coercion, and visible stop restoration remain unverified

# Unverified: Target QGIME integration

## Unverified

### Unverified: Target QGIME integration

Maps: Requirement `Physical English keyboard integration requires target evidence` and Scenario `Host English keyboard gates pass`.

Unavailable observation: The host gates verify structural compatibility, callback fault fencing, the hide/reset operation, and controller cleanup blocking separately, but the host Android stubs cannot execute `KeyboardEnAgent.stop()` through the real main-looper dispatcher. LSPlant hook behavior, icon replacement, voice-key consumption, hot mode coercion, the integrated stop retry, and hide-then-cache-reset recreation remain unverified on a target vehicle or equivalent rooted Android runtime.

Why unavailable: The host test environment cannot observe the named physical or cross-repository boundary.

Closure evidence: Run the mapped behavior on the stated target device, vehicle, packaged artifact, or cross-repository workflow and retain correlated logs and observations.

### Unverified: Host evidence for English keyboard uses one exact structural QGIME contract

Maps: Requirement `English keyboard uses one exact structural QGIME contract` and Scenario `A same-arity English loader overload is present`; Scenario `Lifecycle owner appears after injection`.

Unavailable observation: No single exact named executable test currently exercises every mapped branch and asserts the complete observable result without inference from a suite, source shape, or a related helper.

Why unavailable: Existing host tests cover narrower or adjacent behavior, so mapping them to the complete requirement would overstate direct evidence.

Closure evidence: Add or identify exact named executable tests that exercise each mapped branch and assert its complete observable result; retain target device or vehicle evidence separately where physical integration is involved.

### Unverified: Host evidence for English keyboard coercion and presentation are exact

Maps: Requirement `English keyboard coercion and presentation are exact` and Scenario `Chinese and language-neutral modes are saved`; Scenario `Voice input is requested while English ownership is active`.

Unavailable observation: No single exact named executable test currently exercises every mapped branch and asserts the complete observable result without inference from a suite, source shape, or a related helper.

Why unavailable: Existing host tests cover narrower or adjacent behavior, so mapping them to the complete requirement would overstate direct evidence.

Closure evidence: Add or identify exact named executable tests that exercise each mapped branch and assert its complete observable result; retain target device or vehicle evidence separately where physical integration is involved.

### Unverified: Host evidence for English keyboard stop restores stock presentation

Maps: Requirement `English keyboard stop restores stock presentation` and Scenario `English keyboard stops with a visible modified keyboard`.

Unavailable observation: No single exact named executable test currently exercises every mapped branch and asserts the complete observable result without inference from a suite, source shape, or a related helper.

Why unavailable: Existing host tests cover narrower or adjacent behavior, so mapping them to the complete requirement would overstate direct evidence.

Closure evidence: Add or identify exact named executable tests that exercise each mapped branch and assert its complete observable result; retain target device or vehicle evidence separately where physical integration is involved.
