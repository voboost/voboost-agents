## MODIFIED Requirements

### Requirement: Declared resource owners have complete source payloads

The source bundle SHALL contain exactly the two resource APK and ledger pairs for each declared Settings, Launcher or VehicleSetting Android resource target of the Russian language agent. All declared owners SHALL retain one logical agent and one shared Android DEX identity. Missing pairs, pairs for an undeclared owner and unknown extra resource files SHALL fail bundle verification.

#### Scenario: All three resource owners are declared

- **WHEN** the source catalog declares Settings, Launcher and VehicleSetting
- **THEN** the bundle includes all six APK and ledger pairs and all three Android targets share the logical agent DEX

#### Scenario: A declared owner payload is incomplete

- **WHEN** any required profile pair is absent or belongs to an undeclared owner
- **THEN** source bundle verification fails instead of reducing the declared owner set

# Gate: ./gradlew verifyAgentBundleManifestContract

Gate contract: Maps: Requirement `Declared resource owners have complete source payloads`; Scenarios `All three resource owners are declared` and `A declared owner payload is incomplete`. Preconditions: Explicit Settings, Launcher and VehicleSetting catalog targets sharing one DEX identity and six named APK/ledger pair fixtures. Observable result: The complete six-profile inventory is accepted; every individually missing profile, undeclared VehicleSetting payload, unknown staged file and conflicting shared identity is rejected. Evidence boundary: Host source catalog and bundle inventory policy; actual overlay installation and guest localization remain independent.
