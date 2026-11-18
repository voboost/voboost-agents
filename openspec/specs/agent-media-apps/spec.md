# Agent Media Apps specification

## Purpose

Define the current release boundary and directly evidenced behavior of `media-apps`, whose metadata describes this purpose: Integrates supported third-party media applications with the stock media interface.

## Requirements

### Requirement: media-apps is included in the stable release profile

The default agent manifest SHALL include `media-apps` according to `release-profile.json` and its stable metadata. Manifest membership SHALL NOT imply device or vehicle acceptance.

#### Scenario: The stable manifest includes media-apps

- **WHEN** the default agent manifest is generated from current repository metadata
- **THEN** `media-apps` is present with its declared targets

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentGeneratedStableReleaseInventoryTest.manifestCatalogMatchesReleaseProfileAndExecutorsAreDeclared'

Gate contract: Maps: Requirement `media-apps is included in the stable release profile`; Scenario `The stable manifest includes media-apps`. Preconditions: The generated default manifest exists. Observable result: The named test compares its agent membership and executor declarations with the release profile. Evidence boundary: Host-generated inventory only; packaging, installation, physical calls, and vehicle behavior remain separate evidence.

### Requirement: Build a deterministic third-party media catalog

Within target processes `com.qinggan.app.launcher`, `com.qinggan.media`, the `media-apps` policy SHALL produce the bounded result stated below and SHALL preserve stock behavior outside that branch.

#### Scenario: A scan returns three distinct compatible media applications

- **WHEN** a scan returns three distinct compatible media applications
- **THEN** the catalog sorts them deterministically and cycles from the current package to the next entry

# Gate: ./gradlew :test --tests 'ru.voboost.agents.media.apps.MediaAppsAppCatalogTest.catalogOrdersAndCyclesDeterministically'

Gate contract: Maps: Requirement `Build a deterministic third-party media catalog`; Scenario `A scan returns three distinct compatible media applications`. Preconditions: The named host fixture supplies the exact policy inputs used by the production implementation. Observable result: The test asserts that the catalog sorts them deterministically and cycles from the current package to the next entry. Evidence boundary: Host policy behavior only; injection into the OEM process and behavior on a device or vehicle remain unverified.

### Requirement: Vanished selection cleanup preserves newer user intent

The state owner SHALL clear a vanished selected package only if its stored value still equals that package. A newer package SHALL survive the stale clear. The successful clear SHALL remain durable across owner restart.

#### Scenario: A newer selection races with old catalog cleanup

- **WHEN** the owner stores a newer package before processing an old-package conditional clear
- **THEN** the clear reports false and retains the newer package; clearing that exact newer package commits an empty value that survives restart

Supporting host command: `cd ../voboost-inject/daemon && cargo test --release --offline --bin voboost-daemon conditional_media_clear_preserves_newer_selection_and_survives_restart`

Supporting evidence: Maps: Requirement `Vanished selection cleanup preserves newer user intent`; Scenario `A newer selection races with old catalog cleanup`. Preconditions: The real owner command handler and root state store run in a project-local host directory. Observable result: Missing state remains absent, stale clear preserves the newer value, exact clear commits empty and restart reads empty. Evidence boundary: Host owner/state implementation; JNI delivery and live catalog rescans require target runtime acceptance.

# Unverified: Selection JNI and catalog integration

## Unverified

### Unverified: Selection JNI and catalog integration

Maps: Requirement `Vanished selection cleanup preserves newer user intent`; Scenario `A newer selection races with old catalog cleanup`. Unavailable observation: The real native owner test verifies durable conditional clear and restart. JNI request delivery and the concurrent live catalog/bridge pipeline require supported target runtime evidence; the agents canonical gate runner does not execute external Cargo selectors.
