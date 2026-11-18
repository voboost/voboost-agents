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

Each localization section SHALL use the common header checkbox. It SHALL be checked while any member is enabled, including the latest local user choice, and disabled while a member operation is pending. All-OFF defaults SHALL be unchecked. Saved ON choices SHALL remain checked. A header toggle SHALL submit existing checkbox mutations only for its differing members. An unsuccessful OFF SHALL retain the requested unchecked value after busy state ends. A catalog-defined keyboard conflict SHALL disable only the conflicting keyboard, preserving the neighboring localization and font agents. The common section executor SHALL own collapse and expansion without customer-specific geometry or animation.

#### Scenario: A saved member remains enabled

- **WHEN** one member has a saved ON choice
- **THEN** its group header remains checked, the other header remains unchecked, and all member choices are preserved

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsLocalizationSectionsTestUnit.savedChoicesExpandOnlyTheirOwnGroup'

Gate contract: Maps: Requirement `Localization headers control their own members`; Scenario `A saved member remains enabled`. Preconditions: Each of the five members independently provides the only saved ON choice. Observable result: Only its own header is checked and all individual choices match the model. Evidence boundary: Host state supplied to the common collapse executor; live animation remains separate.

#### Scenario: A user toggles either header

- **WHEN** either group is enabled or disabled
- **THEN** only its members receive differing checkbox mutations, its header immediately follows the local choice and becomes disabled while those mutations are pending

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsLocalizationSectionsTestUnit.groupToggleDispatchesOnlyChangedMembersThroughExistingMutations'

Gate contract: Maps: Requirement `Localization headers control their own members`; Scenario `A user toggles either header`. Preconditions: Both groups are tested with ON and OFF through the existing mutation bridge. Observable result: Exact payload membership, optimistic header value, busy disablement and unchanged neighboring group are asserted. Evidence boundary: Host submission and panel state, not durable daemon writes.

#### Scenario: Group OFF delivery fails

- **WHEN** the pending OFF requests finish unsuccessfully
- **THEN** the group stays unchecked and becomes enabled again without affecting the neighboring group

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsLocalizationSectionsTestUnit.failedGroupOffKeepsTheUserChoiceAfterBusyEnds'

Gate contract: Maps: Requirement `Localization headers control their own members`; Scenario `Group OFF delivery fails`. Preconditions: A previously enabled group has pending OFF fences. Observable result: Unsuccessful completion ends busy state without restoring ON or changing its neighbor. Evidence boundary: Host presentation fences only.

#### Scenario: A confirmed keyboard choice disables its alternative

- **WHEN** a saved keyboard input disables its catalog-defined neighbor
- **THEN** the old keyboard is unchecked even with a stale projection while neighboring localization and font agents remain enabled

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsLocalizationSectionsTestUnit.keyboardConflictDoesNotDisableOtherMembersOfTheNeighboringGroup'

Gate contract: Maps: Requirement `Localization headers control their own members`; Scenario `A confirmed keyboard choice disables its alternative`. Preconditions: Both groups contain enabled members and a keyboard choice is saved at a newer owner revision. Observable result: Only its conflicting keyboard is unchecked on the stale model; localization/font rows and the neighboring header remain checked. Evidence boundary: Host conflict presentation, not device keyboard execution.
