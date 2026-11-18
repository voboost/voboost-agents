## ADDED Requirements

### Requirement: Uninstall descriptions remain functional

The uninstall action SHALL retain its functional description during confirmation, submission, failure and accepted removal. Busy presentation and failure notification SHALL remain separate.

#### Scenario: Uninstall changes state

- **WHEN** confirmation or a terminal result changes the uninstall state
- **THEN** EN, RU and ZH descriptions remain functional and unchanged

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsPanelSpecTest.uninstallDescriptionStaysFunctionalAcrossEveryOperationState'

Gate contract: Maps: Requirement `Uninstall descriptions remain functional`; Scenario `Uninstall changes state`. Preconditions: A confirmed model and uninstall transitions. Observable result: Every resulting button preserves the exact functional description in EN/RU/ZH. Evidence boundary: Host panel model; target pixels remain separate.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsUninstallTest.deliveryFailureUsesTransientNotificationAndLeavesDescriptionStable'

Gate contract: Maps: Requirement `Uninstall descriptions remain functional`; Scenario `Uninstall changes state`. Preconditions: Confirmed submission followed by duplicate failed delivery. Observable result: Busy ends, one transient notification is emitted, and functional copy stays unchanged. Evidence boundary: Host event bus; the existing OEM toast executor owns actual display.

### Requirement: Section metadata owners remain independent

Theme bindings SHALL survive independent section metadata without changing the section's geometry, controls or animation ownership.

#### Scenario: Theme changes while section metadata exists

- **WHEN** a checkbox section has motion metadata and the skin changes
- **THEN** the same section rebinds its background without changing its tag or geometry

# Unverified: Live independent section metadata

Supporting host check: `SettingsSkinColorTest.checkboxSectionRetainsThemeBindingAlongsideNativeMotionAndContent` verifies real Android View background rebinding and independent tag/LayoutParams identities under Robolectric. It does not observe OEM animation frames or target pixels.

### Requirement: Tab cleanup restores only owned OEM margins

Closing the tab host SHALL remove its own buttons asynchronously and restore the exact OEM margin it changed only while that margin is still owned. Later publications and external layout edits SHALL remain untouched.

#### Scenario: Queued cleanup follows synchronous ownership release

- **WHEN** close clears ordinary state before main-thread removal runs
- **THEN** captured layout ownership restores the original margin without modifying a replacement publication or external edit

# Unverified: Live queued tab margin cleanup

Supporting host checks: `HookSettingCleanupTest.closeRestoresExactStockMarginAfterQueuedRemoval` and `queuedCleanupPreservesSuccessorMarginAndExternalLayoutEdits` execute production queued cleanup over real Android Views and layout parameters under Robolectric. They do not observe the target OEM menu lifecycle.
