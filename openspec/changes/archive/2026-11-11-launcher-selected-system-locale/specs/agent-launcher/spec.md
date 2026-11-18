## MODIFIED Requirements

### Requirement: Application-local window overrides are reversible

For a validated Android 9 or Android 11 ActivityRecord contract, the window executor SHALL apply landscape, the configured application density and current native display-mode bounds to eligible user-installed launchable applications. Configured original applications SHALL retain their existing opt-in admission and native orientation. Non-admitted system applications and keyboards SHALL remain untouched. Geometry SHALL use actual native window frames rather than fixed dock dimensions. Stop SHALL unhook and restore only owned configuration through native recomputation. The executor SHALL never kill or restart system_server.

#### Scenario: The window executor stops

- **WHEN** the executor is disabled after applying an override
- **THEN** native configuration is restored and the same system_server remains alive

# Unverified: Window executor Android bridge

## ADDED Requirements

### Requirement: Admitted application locale follows the selected system configuration

The existing Launcher window executor SHALL read the current complete system LocaleList under the owning Android configuration lock and apply that exact ordered list, including regional variants, to every already-admitted activity override. Cold process attachment, configuration delivery and relaunch SHALL refresh from the current selection. Language-agent enabled state SHALL NOT select application locale or appear as a Launcher locale option. The executor SHALL NOT change global locale, the launcher's own language or application admission. Missing or empty selected configuration SHALL report a fault before publishing a new override, without substituting a language. A rejected locale readback SHALL roll back the attempted configuration transaction.

#### Scenario: The system selection changes between launches

- **WHEN** an admitted application launches cold or reuses an activity after selected English, Russian or Chinese changes
- **THEN** the resulting activity configuration contains the current complete selected list in the same order, independently of enabled language agents
- **AND** configured original applications keep native orientation and excluded applications remain unchanged

#### Scenario: Selected configuration cannot be applied

- **WHEN** the current system configuration is unavailable or empty, or locale readback rejects the attempted override
- **THEN** a fault is reported without publishing a substitute language
- **AND** a rejected write restores the previous configuration

# Unverified: Selected system locale target delivery

## Unverified

### Unverified: Window executor Android bridge

Maps: Requirement `Application-local window overrides are reversible`; Scenario `The window executor stops`. Unavailable observation: Actual launch and disable/readback in one system_server lifetime. Why unavailable: Host production-bytecode fixtures do not establish target Android delivery. Closure evidence: Coordinator-owned immutable kit launch and disable with unchanged system_server identity.

### Unverified: Selected system locale target delivery

Maps: Requirement `Admitted application locale follows the selected system configuration`; both scenarios. Supporting host observations: LauncherWindowActualReplayTest exercises both API adapters with real production apply, attachment, delivery and rollback callbacks over isolated functional Android fixtures. Daemon desired-state tests separately check RU/EN activation combinations. Unavailable observation: Actual application Configuration and rendered language after selected EN/RU/ZH transitions, cold launch, reuse and relaunch. Why unavailable: The coordinated immutable guest cut has not yet included this change; host fixtures do not execute Android Binder or OEM client delivery. Closure evidence: The coordinator's next immutable kit run observes selected global and target application LocaleLists, language-agent combinations, error diagnostics and unchanged launcher/system_server identities.

