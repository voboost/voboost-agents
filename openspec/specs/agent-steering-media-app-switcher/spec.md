# Agent Steering Media App Switcher specification

## Purpose

Define the current release boundary and directly evidenced behavior of `steering-media-app-switcher`, whose metadata describes this purpose: Uses steering-wheel controls to switch between media applications.

## Requirements

### Requirement: steering-media-app-switcher is included in the stable release profile

The default agent manifest SHALL include `steering-media-app-switcher` according to `release-profile.json` and its stable metadata. Manifest membership SHALL NOT imply device or vehicle acceptance.

#### Scenario: The stable manifest includes steering-media-app-switcher

- **WHEN** the default agent manifest is generated from current repository metadata
- **THEN** `steering-media-app-switcher` is present with its declared targets

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentGeneratedStableReleaseInventoryTest.manifestCatalogMatchesReleaseProfileAndExecutorsAreDeclared'

Gate contract: Maps: Requirement `steering-media-app-switcher is included in the stable release profile`; Scenario `The stable manifest includes steering-media-app-switcher`. Preconditions: The generated default manifest exists. Observable result: The named test compares its agent membership and executor declarations with the release profile. Evidence boundary: Host-generated inventory only; packaging, installation, physical calls, and vehicle behavior remain separate evidence.

### Requirement: Admit only the exact KeyManager translator capability

The agent SHALL select a source-authored contract using the host package and process, stable named classes, and exact method descriptors. Firmware version, APK hash, and decompiler-local names SHALL NOT participate in admission. Missing or ambiguous capability SHALL fail closed before shared steering-hook registration.

#### Scenario: The stable translator family is loaded

- **WHEN** runtime probes resolve exactly one `TranslatorSink.translate(KeyEvent): List` contract
- **THEN** the agent may register its shared steering slot using the selected capability

# Gate: ./gradlew :test --tests 'ru.voboost.agents.steering.mediaappswitcher.SteeringMediaAppSwitcherContractTest.productionSelectsTheContractBeforeSharedHookRegistration'

Gate contract: Maps: Requirement `Admit only the exact KeyManager translator capability`; Scenario `The stable translator family is loaded`. Preconditions: The authored contract and production source are present. Observable result: The named test proves stable class names and exact descriptors, excludes artifact identity, and verifies selection precedes shared-hook registration. Evidence boundary: Host source evidence only; it does not prove injection, physical steering input, SELinux behavior, or vehicle operation.

### Requirement: Own only the exact short source translation

The agent SHALL handle only raw code `3090` with OEM short phase `8192` when the stock translator returns exactly one `KeyEvent` with source code `65` and the same phase. All other values, phases, cardinalities, and translated targets SHALL retain the stock result.

#### Scenario: The star button produces the stock source-short event

- **WHEN** the exact raw and translated event tuple is observed
- **THEN** the agent may select and synchronously launch the next eligible package; every mismatching tuple passes through

# Gate: ./gradlew :test --tests 'ru.voboost.agents.steering.mediaappswitcher.SteeringMediaAppSwitcherPolicyTest.ownsOnlyTheExactSourceShortTranslation'

Gate contract: Maps: Requirement `Own only the exact short source translation`; Scenario `The star button produces the stock source-short event`. Preconditions: The named host test supplies the production policy's scalar event domain. Observable result: The test accepts only `3090/8192 -> [65/8192]` and rejects long/down/up phases, B50X target `3123`, mismatched translated phase, multiple results, and unrelated raw keys. Evidence boundary: Host policy behavior only; application launch and physical input remain unverified.

### Requirement: Cover every canonical translator adapter without artifact identity

Committed contract fixtures SHALL verify the common named translator ABI, all eight phase values, the fixed source-target family, and the B50X-conditional target family. Runtime ownership SHALL depend only on the observed tuple.

#### Scenario: Committed adapter families are enumerated

- **WHEN** the committed fixed and product-conditional fixtures are checked
- **THEN** each complete variant matches the named ABI and its exact `65` or `65`/`3123` mapping

# Gate: ./gradlew :test --tests 'ru.voboost.agents.steering.mediaappswitcher.SteeringMediaAppSwitcherContractTest.contractPinsStableNamedKeyManagerAbiWithoutArtifactIdentity'

Gate contract: Maps: Requirement `Cover every canonical translator adapter without artifact identity`; Scenario `Committed adapter families are enumerated`. Preconditions: Repository stubs encode both complete families and their partial boundaries. Observable result: The test verifies descriptors, phase domains, mappings, and absence of media-session-control permission without artifact identity. Evidence boundary: Host contract behavior only; package visibility, injection, launch permission, and vehicle behavior remain unverified.

### Requirement: Each star press uses the current shared selection

The switcher SHALL read shared selection before each owned star press. A durable changed package or clear SHALL replace the cursor; temporary state unavailability SHALL retain the local cursor.

#### Scenario: Media selection changes after switcher startup

- **WHEN** media-apps selects a different package or clears the durable selection after switcher startup
- **THEN** the next star press advances from that current selection or the first entry after clear

Supporting host command: `./gradlew :stubs:extra-oem:testReleaseUnitTest -PoemFamily=keys -PoemProfile=free11-ru-rc1 -PoemProfileSdk=30 --tests 'com.qinggan.keymanager.service.sinks.SteeringMediaSessionOemChainTest.starUsesCurrentSharedSelectionAndDurableClearAfterStartup'`

Supporting evidence: Maps: Requirement `Each star press uses the current shared selection`; Scenario `Media selection changes after switcher startup`. Preconditions: The production switcher uses retained OEM translate hooks, real host package discovery and a synthetic shared-state backend. Observable result: Post-start selection and clear each change the next launched package. Evidence boundary: Host production callback and launch activity selection; daemon JNI and physical steering buttons remain unverified.

# Unverified: Switcher shared-state target integration

## Unverified

### Unverified: Switcher shared-state target integration

Maps: Requirement `Each star press uses the current shared selection`; Scenario `Media selection changes after switcher startup`. Unavailable observation: The supporting host fixture drives the production translator callback with a synthetic shared-state backend. Actual daemon JNI state delivery and physical steering buttons require a supported target; the fixture command lacks a canonical root gate entry point.
