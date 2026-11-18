## MODIFIED Requirements

### Requirement: The adapter recognizes exact media press phases

The adapter SHALL accept only phases `4096`, `8192`, and `65536`, raw codes `3`, `4`, or `6`, and exactly one translated `KeyEvent` whose code and phase equal the raw event. Every other phase, code, arity, type, or translation SHALL remain stock-owned.

#### Scenario: Unknown translator input fails closed

- **WHEN** the translator input is null, malformed, translated, multi-valued, non-media, or outside the supported press phases
- **THEN** the adapter declines ownership and leaves the stock result unchanged

# Gate: ./gradlew :test --tests 'ru.voboost.agents.steering.mediasession.SteeringMediaSessionTranslatorAdapterTest.ownsOnlyExactShortMediaTranslations'

Gate contract: Maps: Requirement `The adapter recognizes exact media press phases`; Scenario `Unknown translator input fails closed`. Preconditions: Host Android key-event stubs are available. Observable result: The named test proves accepted and rejected event, phase, arity, and value domains. Evidence boundary: Host policy evidence only; it does not prove an OEM callback.

### Requirement: Ownership and rollback remain local to the agent

The agent SHALL own only its structural contract binding, its media-session decision state, and its registration in the shared steering hook. Stop and failed start SHALL close owned resources. It SHALL suppress a media press sequence only after a synchronous transport call on SHORT returns successfully; buffered DOWN/UP and remaining matching UP retain that executor.

#### Scenario: Lifecycle retains shared steering ownership

- **WHEN** source ownership and lifecycle wiring are inspected
- **THEN** contract selection precedes shared registration and agent stop releases its binding and registration without changing shared steering sources

# Gate: ./gradlew :test --tests 'ru.voboost.agents.steering.mediasession.SteeringMediaSessionContractTest.productionSelectsAndReleasesTheContract'

Gate contract: Maps: Requirement `Ownership and rollback remain local to the agent`; Scenario `Lifecycle retains shared steering ownership`. Preconditions: Repository source is present. Observable result: The named test proves package-local selection, adapter use, AudioAttributes usage lookup, and binding release wiring. Evidence boundary: Source-wiring evidence only; it does not prove cleanup in a live OEM process.

## ADDED Requirements

### Requirement: One executor owns a complete media press

The agent SHALL buffer an exact eligible media DOWN and decide transport ownership only on SHORT. A successful SHORT dispatch SHALL consume buffered edges and remaining matching UP. Failed dispatch, changed translation or a long phase SHALL replay the exact buffered OEM edges before the current stock translation. A standalone SHORT SHALL remain stock-owned. Stop SHALL discard a pending undispatched press without issuing a transport command.

#### Scenario: One executor handles a successful or rejected press

- **WHEN** a media DOWN, SHORT, UP sequence reaches the translator
- **THEN** one successful SHORT transport decision suppresses the stock sequence and a rejected SHORT replays both OEM media-key edges

Supporting host command: `./gradlew :stubs:extra-oem:testReleaseUnitTest -PoemFamily=keys -PoemProfile=free11-ru-rc1 -PoemProfileSdk=30 --tests 'ru.voboost.agents.steering.mediasession.SteeringMediaSessionPressOemChainTest.successfulShortExecutesOnceWhileFailureReplaysBothOemEdges'`

Supporting evidence: Maps: Requirement `One executor owns a complete media press`; Scenario `One executor handles a successful or rejected press`. Preconditions: The production press state and translator adapter run with retained OEM media-key translation. Observable result: One successful SHORT action suppresses both OEM edges; a rejected SHORT replays mapped Android DOWN and UP. Evidence boundary: Host fixture records InputManager injection and supplies the transport decision; Android session IPC and physical button timing remain unverified.

Supporting host command: `./gradlew :stubs:extra-oem:testReleaseUnitTest -PoemFamily=keys -PoemProfile=free11-ru-rc1 -PoemProfileSdk=30 --tests 'ru.voboost.agents.steering.mediasession.SteeringMediaSessionPressOemChainTest.oemLongMappingReplaysBufferedDownWithoutAnExtraTransportCommand'`

Supporting evidence: Maps: Requirement `One executor owns a complete media press`; Scenario `One executor handles a successful or rejected press`. Preconditions: Real retained TranslatorSink maps media LONG to seek. Observable result: The buffered DOWN precedes the unchanged seek translation and no transport action executes. Evidence boundary: Host OEM translation plus production sequence policy; physical input timing remains unverified.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.steering.mediasession.SteeringMediaSessionPressTestUnit.upBeforeShortIsBufferedAndLongTranslationReplaysWithoutDispatch'

Gate contract: Maps: Requirement `One executor owns a complete media press`; Scenario `One executor handles a successful or rejected press`. Preconditions: Synthetic edge identities enter production sequence policy. Observable result: UP before SHORT replays in order on failure and clearing an undispatched press issues no transport action. Evidence boundary: Host sequence policy; native hooks and physical controls remain unverified.

# Unverified: Media press target integration


## Unverified

### Unverified: Media press target integration

Maps: Requirement `One executor owns a complete media press`; Scenario `One executor handles a successful or rejected press`. Unavailable observation: Native hook composition, actual session IPC, held-button disable and physical edge timing require a supported target. The canonical OpenSpec runner accepts root JUnit gates; OEM fixture commands below are supporting host checks until a dedicated fixture gate is registered.
