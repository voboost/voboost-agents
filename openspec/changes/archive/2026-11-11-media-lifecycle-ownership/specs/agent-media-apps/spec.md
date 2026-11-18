## ADDED Requirements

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
