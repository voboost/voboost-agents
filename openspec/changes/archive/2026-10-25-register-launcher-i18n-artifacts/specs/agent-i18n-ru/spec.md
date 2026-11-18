## ADDED Requirements

### Requirement: Declared resource owners have complete source payloads

The source bundle SHALL contain exactly the two resource APK and ledger pairs for each declared Settings or Launcher Android resource target of the Russian language agent. Both owners SHALL retain one logical agent and one shared Android DEX identity. Missing pairs, pairs for an undeclared owner and unknown extra resource files SHALL fail bundle verification.

#### Scenario: Both resource owners are declared

- **WHEN** the source catalog declares Settings and Launcher
- **THEN** the bundle includes all four APK and ledger pairs and both Android targets share the logical agent DEX

#### Scenario: A declared owner payload is incomplete

- **WHEN** any required profile pair is absent or belongs to an undeclared owner
- **THEN** source bundle verification fails instead of reducing the declared owner set

# Gate: ./gradlew verifyAgentBundleManifestContract

Gate contract: Maps: Requirement `Declared resource owners have complete source payloads`; Scenarios `Both resource owners are declared` and `A declared owner payload is incomplete`. Preconditions: Explicit Settings and Launcher catalog targets sharing one DEX identity and the four named APK/ledger pair fixtures. Observable result: The complete four-profile inventory is accepted; every individually missing profile, undeclared Launcher payload, unknown staged file and conflicting shared identity is rejected. Evidence boundary: Host source catalog and bundle inventory policy; actual overlay installation and guest localization remain independent.

