## ADDED Requirements

### Requirement: Localization sections follow startup

The Settings panel SHALL display English localization immediately after startup and Russian localization immediately after English localization, before Vehicle. English localization SHALL contain registered i18n-en and keyboard-en entries. Russian localization SHALL contain registered i18n-ru, keyboard-ru and font-cyrillic entries. Every entry SHALL appear once with its existing activation contract and EN/RU/ZH copy. Missing agents SHALL NOT create placeholders. These controls SHALL NOT select a system language.

#### Scenario: Registered agents are partitioned

- **WHEN** localization, vehicle and unrelated interface agents are registered
- **THEN** both localization sections follow startup in order, each member appears once, and unrelated agents retain their sections

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsLocalizationSectionsTestUnit.sectionsFollowStartupAndContainEveryLocalizationAgentOnce'

Gate contract: Maps: Requirement `Localization sections follow startup`; Scenario `Registered agents are partitioned`. Preconditions: A confirmed model contains the five localization members and unrelated vehicle/interface rows. Observable result: Exact section order, unique keys, group membership, all-OFF header values and localized group labels are asserted. Evidence boundary: Host panel construction, not target pixels or agent execution.

#### Scenario: Localization members are absent

- **WHEN** no localization agent is registered
- **THEN** the panel omits both localization sections rather than creating placeholder controls

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsLocalizationSectionsTestUnit.absentAgentsDoNotProducePlaceholderSections'

Gate contract: Maps: Requirement `Localization sections follow startup`; Scenario `Localization members are absent`. Preconditions: A model contains only an unrelated interface entry. Observable result: Both localization row partitions are empty and neither section is published. Evidence boundary: Host panel construction only.

### Requirement: Localization headers control their own members

Each localization section SHALL use the common header checkbox and its own persisted group flag. Groups SHALL default to disabled. The header SHALL follow the latest user choice and be disabled while that group change is pending. A header toggle SHALL change only its group flag, preserving its members' individual choices. An unsuccessful OFF SHALL retain the requested unchecked value after busy state ends. A catalog-defined keyboard conflict SHALL disable only the conflicting keyboard, preserving the neighboring localization and font agents. The common section executor SHALL own collapse and expansion.

#### Scenario: A saved member remains selected in a disabled group

- **WHEN** a member has a saved ON choice while its group is disabled
- **THEN** both headers remain unchecked and the individual choice is preserved

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsLocalizationSectionsTestUnit.individualSelectionsDoNotOpenLocalizationSections'

Gate contract: Maps: Requirement `Localization headers control their own members`; Scenario `A saved member remains selected in a disabled group`. Preconditions: Each localization member independently provides the only saved ON choice while both groups are disabled. Observable result: Both headers stay unchecked and all individual choices match the model. Evidence boundary: Host panel state.

#### Scenario: A user toggles either header

- **WHEN** either group is enabled or disabled
- **THEN** only its group flag is submitted, its header immediately follows the choice and becomes disabled while the change is pending

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsSectionsTestUnit.togglingEverySectionSubmitsOnlyItsOwnFlagWithoutChangingAnyMember'

Gate contract: Maps: Requirement `Localization headers control their own members`; Scenario `A user toggles either header`. Preconditions: Both localization groups are tested with ON and OFF through the mutation bridge. Observable result: A single group flag is submitted, the header reflects the user choice while busy, and other headers and member choices are preserved. Evidence boundary: Host submission and panel state.

#### Scenario: Group OFF delivery fails

- **WHEN** the pending OFF request finishes unsuccessfully
- **THEN** the group stays unchecked and becomes enabled again without affecting the neighboring group

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsSectionsTestUnit.aStaleSnapshotAndFailedSaveKeepTheUserSelectionOnTheExistingHeader'

Gate contract: Maps: Requirement `Localization headers control their own members`; Scenario `Group OFF delivery fails`. Preconditions: Each localization group is independently tested with a stale enabled snapshot and a pending OFF. Observable result: Unsuccessful completion ends busy state without restoring ON or opening the neighboring group. Evidence boundary: Host panel state.

#### Scenario: A confirmed keyboard choice disables its alternative

- **WHEN** a saved keyboard input disables its catalog-defined neighbor
- **THEN** the old keyboard is unchecked even with a stale projection while neighboring localization and font agents remain enabled

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsLocalizationSectionsTestUnit.keyboardConflictDoesNotDisableOtherMembersOfTheNeighboringGroup'

Gate contract: Maps: Requirement `Localization headers control their own members`; Scenario `A confirmed keyboard choice disables its alternative`. Preconditions: Both groups contain enabled members and a keyboard choice is saved at a newer owner revision. Observable result: Only its conflicting keyboard is unchecked on the stale model; localization/font rows and the neighboring header remain checked. Evidence boundary: Host conflict presentation, not device keyboard execution.
