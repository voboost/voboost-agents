## ADDED Requirements

### Requirement: Every user-facing agent starts disabled

The generated agent catalog SHALL set `activation.default` to `false` for every checkbox agent.

#### Scenario: The release catalog is generated

- **WHEN** the release catalog is generated from current agent metadata
- **THEN** every checkbox agent has the boolean activation default `false`, including `vehicle-drive-pedestrian-warning` and `vehicle-drive-forced-ev`

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentManifestSchemaTest.allCheckboxAgentsAreDisabledByDefault'

Gate contract: Maps: Requirement `Every user-facing agent starts disabled`; Scenario `The release catalog is generated`. Preconditions: The production catalog generator runs against the selected release agents. Observable result: The test verifies the boolean default of every generated checkbox agent and requires both vehicle agents in the tested inventory. Evidence boundary: Host-generated catalog defaults only. First installation and the native Settings widget require target evidence.
