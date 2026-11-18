## MODIFIED Requirements

### Requirement: The Voboost tab is declared through the ui[] ABI

The `settings` agent SHALL publish the Voboost tab as
`ctx.ui().show("settings","voboost").position(10).panel(panel).publish()`.
The panel SHALL be built from the confirmed settings projection: a startup radio (none/hidden/interface), and one checkbox row
per cataloged agent grouped into localization/vehicle/interface/unstable sections with a
dynamic, unlimited row count. The agent SHALL NOT hook OEM classes, clone
widgets, or own fragments; all host-UI work belongs to the `ui-qinggan`
executor.

#### Scenario: The panel matches the confirmed model

- **WHEN** a confirmed projection with interface, vehicle, and unstable entries is available
- **THEN** the published panel carries one section per non-empty feature group, checkbox keys equal to agent ids, checked states mirroring the confirmed projection, and ru+en text on every label and radio option

### Requirement: Failed mutation feedback preserves section content and uses the OEM notification

A failed submission or current request's unsuccessful terminal SHALL preserve confirmed canonical state and request one localized transient notification through the Settings executor. A failed checkbox SHALL keep the latest visible user choice until newer input or a confirmed catalog-defined conflicting save supersedes it; a newer explicit edit SHALL remain fenced against older receipts and reads. An unsuccessful startup radio SHALL restore the confirmed selection. It SHALL NOT insert an error into a section description or replace section content. The executor SHALL use the stock top-screen `QGToast.makeText(Context, CharSequence, long)` notification with a 3000 ms duration on the owning Settings display. An unavailable OEM notification contract SHALL be diagnosed without a substitute Android Toast or custom fallback UI.

#### Scenario: A rejected startup write keeps the confirmed selection and section

- **WHEN** a startup-mode submission cannot be emitted
- **THEN** the pending radio returns the confirmed mode, one notification request is published, and rebuilding the panel leaves the first section description unchanged

#### Scenario: The executor displays the stock notification

- **WHEN** the executor receives a mutation-failure notification request in the active Settings process
- **THEN** the stock top-screen notification displays the localized message transiently on the owning display without changing panel content

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsMutationsEmitFailureTest.rejectedStartupWriteUsesToastAndLeavesConfirmedValue'

Gate contract: Maps: Requirement `Failed mutation feedback preserves section content and uses the OEM notification`; Scenario `A rejected startup write keeps the confirmed selection and section`. Preconditions: The native emit channel is absent and a process-local notification listener captures delivery. Observable result: Submission fails, no pending startup value replaces the confirmed mode, and exactly one localized notification request is delivered. Evidence boundary: Host submission and notification-bus behavior only; section preservation is covered by the next named gate.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsPanelSpecTest.failedMutationNeverReplacesSectionContent'

Gate contract: Maps: Requirement `Failed mutation feedback preserves section content and uses the OEM notification`; Scenario `A rejected startup write keeps the confirmed selection and section`. Preconditions: A confirmed interface-mode panel is built before and after a failed startup mutation fence. Observable result: The first section description remains unchanged and absent, and the startup radio remains on the confirmed interface value. Evidence boundary: Host panel construction only.

# Unverified: Stock notification presentation in the live Settings process

The live OEM notification, its main-thread dispatch and target-display presentation have not yet been observed for this candidate in the coordinator's emulator acceptance session. Supporting host reflection check `./gradlew :test --tests 'ru.voboost.ui.qinggan.SettingsToastTest.usesOemFactoryAndTargetScreen'` verifies the exact factory signature, message, 3000 ms duration and display argument against test-only OEM API mirrors; it does not prove real window rendering. OEM reference: A9 6.0.3 `QGToast`, `DelayDialog`, `QGBaseWindow`, and the stock `BaseDialogUtils` call sites in the retained firmware corpus. The emitter, timeout and rejected-snapshot branches share the same notification path; live timeout and unsupported-OEM notification behavior remain unverified.

### Requirement: Unconfirmed Settings changes retain checkbox input and show retry feedback

A current mutation timeout, invalid Saved receipt, failed emission or full pending queue SHALL request localized EN/RU/ZH retry feedback through the existing OEM notification. Feedback SHALL NOT replace section content. A failed checkbox SHALL retain the latest user choice until newer input or a confirmed catalog-defined conflicting save supersedes it; unsuccessful startup radio changes SHALL return to the confirmed selection. The accepted conflict save SHALL release only older conflicting choices, and its userRevision SHALL fence older reads and completions. Missing acknowledgement SHALL NOT claim that the change was not saved or that a saved state was restored. Saved owner values SHALL remain separate from runtime application. A fresh submitted retry SHALL clear its row's feedback; a successful current completion SHALL keep it clear. A superseded completion SHALL neither clear the latest failed attempt's feedback nor restore an older failure. An identical input already awaiting its result SHALL remain a no-op without an error. Normal panels SHALL reserve no empty error space, and feedback changes SHALL retain compatible radio controls in place.

#### Scenario: A current mutation expires or its receipt cannot be accepted

- **WHEN** a current Settings mutation has no acknowledgement before its monotonic deadline, or its received Saved receipt cannot be accepted
- **THEN** the OEM notification shows retry feedback in EN/RU/ZH, checkboxes retain their latest user choices, startup returns to the confirmed selection, and section content remains unchanged

#### Scenario: Submission fails or repeats an input already awaiting its result

- **WHEN** emission fails or the pending queue is full
- **THEN** the latest failed attempt shows feedback that an older completion cannot clear
- **WHEN** the identical input is already pending
- **THEN** no additional event or error is produced

#### Scenario: A fresh retry receives a current acknowledgement

- **WHEN** a fresh retry follows a failed attempt and receives a current valid acknowledgement
- **THEN** row failure state clears, the Saved value updates without waiting for runtime application, and compatible controls remain in place

# Unverified: Live Settings mutation feedback

Supporting host checks: `./gradlew :test --tests 'ru.voboost.agents.settings.SettingsPanelSpecTest.failedEnableAndDisableKeepTheUserChoiceAfterTheBusyFenceEnds'` verifies retained failed checkbox input. `./gradlew :test --tests 'ru.voboost.agents.settings.SettingsMutationsEmitFailureTest.rejectedStartupWriteUsesToastAndLeavesConfirmedValue'` verifies a notification request and restored startup selection. `./gradlew :test --tests 'ru.voboost.agents.settings.SettingsPanelSpecTest.failedMutationNeverReplacesSectionContent'` verifies unchanged section content. The saved-alternative and stale/newer fencing scenarios use the named gates under `Saved alternatives supersede older conflicting checkbox input`. These host checks do not prove live OEM notification rendering or daemon delivery.

## ADDED Requirements

### Requirement: Saved alternatives supersede older conflicting checkbox input

A saved enabled checkbox SHALL release older unsaved presentation choices for the agents named by its confirmed catalog entry's disables relation. Subsequent owner reads SHALL present those canonical values. A newer local edit SHALL remain fenced independently. Language agents without a disables relation SHALL remain independent.

#### Scenario: A keyboard alternative is saved after an older failed input

- **WHEN** either keyboard alternative is durably enabled after an older failed enable of its catalog-defined conflicting keyboard
- **THEN** the older choice yields to canonical owner readback, only the saved keyboard is checked, and reopening preserves that selection

#### Scenario: An older keyboard receipt or read arrives

- **WHEN** a saved alternative has superseded an older keyboard input and that input's receipt or owner read later arrives
- **THEN** the stale result cannot restore the superseded checked choice

#### Scenario: A conflicting keyboard receives a newer edit

- **WHEN** the conflicting keyboard receives a newer edit before the older alternative's saved receipt arrives
- **THEN** that newer choice and its pending fence remain intact

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsKeyboardChoiceTestUnit.failedNeighborYieldsToSavedAlternativeInBothDirections'

Gate contract: Maps: Requirement `Saved alternatives supersede older conflicting checkbox input`; Scenario `A keyboard alternative is saved after an older failed input`. Preconditions: The host transport provides saved and owner-read receipts for both catalog-defined keyboard directions. Observable result: The old failed choice clears, owner readback and reopened panel show only the saved alternative. Evidence boundary: Host Settings receipt handling and panel construction; real daemon persistence is tested separately.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsKeyboardChoiceTestUnit.newerConflictingEditKeepsItsFenceInBothDirections'

Gate contract: Maps: Requirement `Saved alternatives supersede older conflicting checkbox input`; Scenario `A conflicting keyboard receives a newer edit`. Preconditions: A newer conflicting input is pending when the older saved receipt arrives. Observable result: The newer checked choice and pending identity survive. Evidence boundary: Host Settings submission fencing only.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsKeyboardChoiceTestUnit.staleConflictReceiptAndOwnerReadCannotResurrectEarlierChoice'

Gate contract: Maps: Requirement `Saved alternatives supersede older conflicting checkbox input`; Scenario `An older keyboard receipt or read arrives`. Preconditions: Both keyboard directions have a saved alternative at owner revision 2. Observable result: An older completion and revision-1 owner read are rejected; revision-2 readback remains off. Evidence boundary: Host presentation and receipt fences, not transport delivery.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsKeyboardChoiceTestUnit.newerFailedConflictingEditSurvivesOlderSavedReceiptInBothDirections'

Gate contract: Maps: Requirement `Saved alternatives supersede older conflicting checkbox input`; Scenario `A conflicting keyboard receives a newer edit`. Preconditions: The newer conflicting input fails emission before the older save completes. Observable result: Its checked choice and retry failure remain intact in both directions. Evidence boundary: Host submission and receipt handling only.

### Requirement: Localization is the first feature section

The Settings panel SHALL display cataloged i18n-ru and i18n-en checkbox entries in a Localization section immediately after startup and before Vehicle. It SHALL retain their existing catalog activation contracts and SHALL NOT add a language radio or select a system language. Localization entries without a catalog conflict SHALL support simultaneous enablement and independent disablement.

#### Scenario: Both localization agents are available

- **WHEN** the confirmed catalog contains i18n-ru and i18n-en alongside vehicle and interface entries
- **THEN** both localization checkboxes appear exactly once in the first feature section, with bilingual section text and their independent confirmed values

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsPanelSpecTest.localizationIsFirstFeatureSectionAndKeepsIndependentSelections'

Gate contract: Maps: Requirement `Localization is the first feature section`; Scenario `Both localization agents are available`. Preconditions: The confirmed projection contains both localization entries and vehicle/interface entries. Observable result: The exact section order and unique checkbox keys remain correct for both-on and each independently disabled state. Evidence boundary: Host panel construction, not target rendering or localization runtime admission.
