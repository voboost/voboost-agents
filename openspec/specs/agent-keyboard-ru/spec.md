# Agent Keyboard Ru specification

## Purpose

Define how `keyboard-ru` builds, activates, processes, and removes the Russian QGIME layout.

## Requirements

### Requirement: Russian keyboard uses one exact structural QGIME contract

The `keyboard-ru` agent SHALL select exactly one complete runtime QGIME contract by package, process, stable API classes and methods, descriptors, modifiers, hidden-field types, constructors, and static mode values before installing a hook. An implementation-private member SHALL bind only when descriptor, modifiers, owner structure, and surrounding value domain identify one unique member without using its name. Ambiguous structural members SHALL be unsupported. Method name or arity alone, an implementation-private name, APK SHA-256, firmware identity, and firmware allowlists SHALL NOT select a target. Resources SHALL resolve in the active target package by package, type, and name rather than numeric ID. A missing or ambiguous member, changed constant, or missing required resource SHALL fail closed and roll back owned work.

A structurally selected lifecycle contract whose application, IME service, or retained switcher is not created yet SHALL remain pending under bounded asynchronous retry. Stop or replacement SHALL cancel and fence that retry; exhaustion SHALL publish a bounded readiness timeout without installing hooks.

Committed host fixtures SHALL cover both QGIME process names, the complete structural contract, a same-arity wrong-descriptor overload, missing owners, changed constants, and ambiguous private members. Fixture identity SHALL NOT admit a runtime target; only the live structural probe can do so.

#### Scenario: Both Russian-keyboard process variants expose the complete contract

- **WHEN** the committed primary and secondary-process stubs expose the same complete descriptors and values
- **THEN** each process selects exactly one runtime structural shape without using fixture identity as a selector

#### Scenario: A same-arity Russian loader overload is present

- **WHEN** `XmlKeyboardLoader` exposes a three-argument `loadKeyboard` whose parameter types or `SoftKeyboard` return type differ from the canonical descriptor
- **THEN** `keyboard-ru` does not hook that overload or report successful activation

# Unverified: Host evidence for Russian keyboard uses one exact structural QGIME contract
### Requirement: Russian layout assets and key behavior are one owned state

The agent SHALL build the serialized Russian layout from its generated finite asset on stock `skb_template1` geometry, publish no partial layout when a required OEM mutator fails, and cache only a complete layout. Language switching, Russian construction, and mapped-key processing SHALL share one owned layout-state lock. Russian letter mapping SHALL preserve key-down/key-up, soft Shift, preceding hardware Shift, null-connection pass-through, last-key update, and stock handling for unmapped keys. The language key SHALL switch RU and EN layouts, theme-specific RU/EN icons SHALL follow the current layout, and symbol or language-neutral numeric and phone modes SHALL retain their defined English or stock behavior. Voice input SHALL be disabled. A null or failed Russian builder result SHALL restore English layout, clear the pending update, restore the exact OEM EN input icon, disable Russian mutations, and return stock QWERTY without processing it as Russian.

#### Scenario: Generated Russian layout construction succeeds

- **WHEN** every generated row, key, toggle state, geometry boundary, and required OEM mutator is valid
- **THEN** one complete Russian layout is cached and exposed with the current theme's RU icon

#### Scenario: A mapped Russian key is released

- **WHEN** an owned Russian letter key receives key-up with a usable input connection
- **THEN** the exact shifted or unshifted Cyrillic glyph is committed and last-key state is updated once

#### Scenario: Russian voice input is requested

- **WHEN** QGIME dispatches its voice-input action while Russian ownership is active
- **THEN** the agent prevents stock voice input and reports that the function is unavailable

#### Scenario: Russian construction falls back to stock QWERTY

- **WHEN** the user selects RU and the exact Russian builder returns null before a keyboard is published
- **THEN** the callback leaves the OEM result unset, atomically restores EN layout/icon/update state, disables agent mutation, publishes `keyboard-ru-callback-failed`, and subsequent key processing remains owned by the stock English processor

# Unverified: Host evidence for Russian layout assets and key behavior are one owned state
### Requirement: Russian keyboard callback faults are lifecycle-fenced

Unexpected callback failures SHALL disable this lifecycle's mutations, leave later callbacks as stock pass-through, and publish terminal reason `keyboard-ru-callback-failed`. Late callbacks SHALL NOT affect a replacement lifecycle.

#### Scenario: A Russian callback fails

- **WHEN** an owned hook callback throws unexpectedly
- **THEN** this lifecycle becomes stock pass-through, publishes `keyboard-ru-callback-failed`, and cannot fault a later owner

# Unverified: Host evidence for Russian keyboard callback faults are lifecycle-fenced
### Requirement: Russian keyboard stop restores stock presentation

Stop SHALL revoke the callback-fault channel, remove hooks, call `requestHideSelf(0)` and then `SkbPool.resetCachedSkb()` on the main thread, and acknowledge cleanup only after stock recreation is safe. A failed cleanup SHALL remain pending and block the conflicting replacement.

#### Scenario: Russian keyboard stops with a visible modified keyboard

- **WHEN** the active stable keyboard agent is removed from desired state
- **THEN** it removes its hooks and publishes the exact main-thread hide-then-cache-reset transition; a failure remains cleanup-pending and blocks its conflicting replacement

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentKeyboardActivationOrderingSourceTest.keyboardRuDrainsCallbacksBeforeRemovingHooksOnStop'

Gate contract: Maps: Requirement `Russian keyboard stop restores stock presentation`; Scenario `Russian keyboard stops with a visible modified keyboard`. Preconditions: The source-order fixture reads the stable Russian keyboard lifecycle implementation. Observable result: Callback admission closes and every already-entered callback drains before hook removal begins. Evidence boundary: Source ordering only; this does not prove LSPlant unhook behavior or target QGIME callback delivery.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.keyboard.KeyboardViewRefreshTest.visibleRussianStopHidesThenResetsBeforeEnglishRecreation'

Gate contract: Maps: Requirement `Russian keyboard stop restores stock presentation`; Scenario `Russian keyboard stops with a visible modified keyboard`. Preconditions: The named host fixture constructs the exact lifecycle, contract, or policy state for this branch. Observable result: The named test directly asserts the complete result stated by the mapped Scenario. Evidence boundary: Host JVM behavior only; target Android hooks, device integration, vehicle behavior, reboot persistence, and SELinux Enforcing require separate evidence.
### Requirement: Physical Russian keyboard integration requires target evidence

Target integration SHALL remain unverified until LSPlant hooks and QGIME lifecycle callbacks execute in the target process.

#### Scenario: Host Russian keyboard gates pass

- **WHEN** no rooted target QGIME run has been recorded
- **THEN** hook execution, layout input, language switching, icon replacement, and visible stop restoration remain unverified

# Unverified: Target QGIME integration

### Requirement: Russian delete keys use an existing OEM type

Every Russian delete key SHALL use a key type declared by the selected OEM template. The layout SHALL inherit its declared default type rather than reference a missing delete override, while preserving key dimensions, icons and repeat behavior.

#### Scenario: The selected template declares only its default type

- **WHEN** the Russian keyboard is built against a template with only its declared default key type
- **THEN** every delete style resolves to an existing type and the connected language-key path builds a Russian keyboard whose Q key produces the Russian glyph

# Gate: ./gradlew verifyRussianDeleteStyle

Gate contract: Maps: Requirement `Russian delete keys use an existing OEM type`; Scenario `The selected template declares only its default type`. Preconditions: The fixture checks the actual production JSON against the OEM template, then drives the production language-key and builder chain. Observable result: Both named tests assert available delete types and a visible Russian keyboard with matching InputConnection output. Evidence boundary: Host Android simulation; the physical Voyemu keyboard rendering and input require the rebuilt DMG test.

## Unverified

### Unverified: Target QGIME integration

Maps: Requirement `Physical Russian keyboard integration requires target evidence` and Scenario `Host Russian keyboard gates pass`.

Unavailable observation: The host gates verify structural compatibility and lifecycle wiring, but they do not execute LSPlant hooks inside either target QGIME process. Russian layout construction, mapped-key input, language switching, icon replacement, and hide-then-cache-reset recreation remain unverified on a target vehicle or equivalent rooted Android runtime.

Why unavailable: The host test environment cannot observe the named physical or cross-repository boundary.

Closure evidence: Run the mapped behavior on the stated target device, vehicle, packaged artifact, or cross-repository workflow and retain correlated logs and observations.

### Unverified: Host evidence for Russian keyboard uses one exact structural QGIME contract

Maps: Requirement `Russian keyboard uses one exact structural QGIME contract` and Scenario `A same-arity Russian loader overload is present`.

Unavailable observation: No single exact named executable test currently exercises every mapped branch and asserts the complete observable result without inference from a suite, source shape, or a related helper.

Why unavailable: Existing host tests cover narrower or adjacent behavior, so mapping them to the complete requirement would overstate direct evidence.

Closure evidence: Add or identify exact named executable tests that exercise each mapped branch and assert its complete observable result; retain target device or vehicle evidence separately where physical integration is involved.

### Unverified: Host evidence for Russian layout assets and key behavior are one owned state

Maps: Requirement `Russian layout assets and key behavior are one owned state` and Scenario `Generated Russian layout construction succeeds`; Scenario `A mapped Russian key is released`; Scenario `Russian voice input is requested`; Scenario `Russian construction falls back to stock QWERTY`.

Unavailable observation: No single exact named executable test currently exercises every mapped branch and asserts the complete observable result without inference from a suite, source shape, or a related helper.

Why unavailable: Existing host tests cover narrower or adjacent behavior, so mapping them to the complete requirement would overstate direct evidence.

Closure evidence: Add or identify exact named executable tests that exercise each mapped branch and assert its complete observable result; retain target device or vehicle evidence separately where physical integration is involved.

### Unverified: Host evidence for Russian keyboard callback faults are lifecycle-fenced

Maps: Requirement `Russian keyboard callback faults are lifecycle-fenced` and Scenario `A Russian callback fails`.

Unavailable observation: No single exact named executable test currently exercises every mapped branch and asserts the complete observable result without inference from a suite, source shape, or a related helper.

Why unavailable: Existing host tests cover narrower or adjacent behavior, so mapping them to the complete requirement would overstate direct evidence.

Closure evidence: Add or identify exact named executable tests that exercise each mapped branch and assert its complete observable result; retain target device or vehicle evidence separately where physical integration is involved.
