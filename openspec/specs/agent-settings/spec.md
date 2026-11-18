# Settings host agent

## Purpose

Define the Voboost tab customer: the `settings` agent declares tab content
through the ui[] ABI and routes user input into the daemon mutation
contracts; it performs no host-UI work.
## Requirements
### Requirement: The Voboost tab is declared through the ui[] ABI

The `settings` agent SHALL publish the Voboost tab as
`ctx.ui().show("settings","voboost").position(10).panel(panel).publish()`.
The panel SHALL be built from the confirmed settings projection: a startup radio (none/hidden/interface), and one checkbox row
per cataloged agent grouped into English-localization/Russian-localization/vehicle/interface/unstable sections with a
dynamic, unlimited row count. The agent SHALL NOT hook OEM classes, clone
widgets, or own fragments; all host-UI work belongs to the `ui-qinggan`
executor.

#### Scenario: The panel matches the confirmed model

- **WHEN** a confirmed projection with interface, vehicle, and unstable entries is available
- **THEN** the published panel carries one section per non-empty feature group, checkbox keys equal to agent ids, checked states mirroring the confirmed projection, and ru+en text on every label and radio option

### Requirement: Settings colors follow the active OEM skin

The Settings executor SHALL bind radio checked and unchecked text, action text color and background state selector, radio background and slider, and section hints through the active OEM skin by symbolic resource name. A theme pass SHALL rebind these colors without replacing controls or changing geometry, selection or animation. Multiple color bindings on one view SHALL remain independent.

#### Scenario: A composed surface changes from dark to light

- **WHEN** a composed radio, action and section hint receive a theme pass after the active skin changes
- **THEN** checked, unchecked, enabled and pressed state colors come from the new skin while the same controls and layout parameters remain in use

# Gate: ./gradlew verifySettingsSkinColors

Command: `./gradlew verifySettingsSkinColors`

Evidence boundary: Robolectric with a test-only symbolic OEM skin manager proves active resource selection and state propagation. Sentinel fixture colors are not OEM palette claims. No screenshot or pixel tests are required for this color contract.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsPanelSpecTest.panelMatchesConfirmedModel'

Gate contract: Maps: Requirement `The Voboost tab is declared through the ui[] ABI`; Scenario `The panel matches the confirmed model`. Preconditions: A confirmed projection snapshot with three cataloged agents. Observable result: The named test observes the exact section structure, unique checkbox keys, bilingual Lang values, and radio selections. Evidence boundary: Panel construction from the model only; OEM rendering is the executor's concern.

#### Scenario: The declaration publishes as a validated tab mount

- **WHEN** the built panel is published through the show builder
- **THEN** the mount is owned by `settings` on surface `settings`, tab `voboost`, position 10, and closing the registration removes it

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsPanelSpecTest.panelPublishesAsValidatedTabMount'

Gate contract: Maps: Requirement `The Voboost tab is declared through the ui[] ABI`; Scenario `The declaration publishes as a validated tab mount`. Preconditions: A confirmed projection and the UI ABI State. Observable result: The named test observes mount ownership, position, and complete cleanup. Evidence boundary: ABI validation and state only; process-to-process delivery is future work.

### Requirement: User input routes into the daemon mutation contracts

Tab listeners SHALL reuse the existing mutation contracts: the startup radio emits
`radio` with payload `voboost-startup:<none|hidden|interface>`, and each
checkbox emits `checkbox` with payload `<agent-id>:<bool>`. The agent SHALL
republish the tab as an upsert when the confirmed projection changes; it
SHALL NOT apply unconfirmed profile state. A radio's visible selection SHALL retain the newest pending input through unrelated or earlier-request repaints; this input SHALL NOT change the confirmed profile, effective text language or agent configuration. The current request's unsuccessful terminal SHALL restore the confirmed selection and show retry feedback.

#### Scenario: Confirmed changes republish the same mount

- **WHEN** the projection bus delivers a newer confirmed snapshot
- **THEN** the tab is republished under the same owner/surface/tab identity with the confirmed values

# Unverified: Daemon-confirmed republish on a live process

### Requirement: Mutation acknowledgement confirms persistence without rolling back newer state

A valid correlated mutation acknowledgement SHALL confirm the persisted submission when its desired-document generation has already been superseded by a newer accepted downlink. Such confirmation SHALL NOT roll back the current document, stop its agents or report a rejected write. Invalid acknowledgements and same-generation document conflicts SHALL remain rejected; ordinary stale desired-document replay SHALL retain its existing rejection semantics.

#### Scenario: An older acknowledgement arrives after a newer downlink

- **WHEN** generation 10 was committed, generation 11 is active, and the correlated acknowledgement for generation 10 arrives
- **THEN** mutation confirmation succeeds while generation 11 and its active agents remain unchanged; a same-generation conflicting document remains rejected

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentRuntimeControllerTest.staleAcknowledgementReplayAfterNewerDocumentKeepsCurrentRuntimeActive'

Gate contract: Maps: Requirement `Mutation acknowledgement confirms persistence without rolling back newer state`; Scenario `An older acknowledgement arrives after a newer downlink`. Preconditions: The host runtime controller has accepted generations 10 and 11 with the same agent configuration. Observable result: Ordinary stale reconcile remains false, correlated confirmation is true, the current generation/hash and active status remain intact with zero agent stops, and same-generation equivocation fails closed. Evidence boundary: Runtime-controller behavior with host agent fixtures; the daemon transport and the user's particular intermittent occurrence are not reproduced by this gate.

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

### Requirement: The Uninstall section hands removal to the daemon through the Settings-host dialog

The Voboost tab SHALL carry a final `uninstall` section with one anchored action button. A press SHALL reserve the panel's one-shot gate and publish exactly one bus request to the `ui-qinggan` executor; the settings module SHALL NOT touch the OEM dialog, the daemon socket, or any uninstall file. The executor — resident exactly in the Setting process — SHALL show the stock machine confirm dialog (the OEM `QGVoyahDialog` exactly as the stock factory-reset confirmation builds it) and, only on the user's explicit confirm, SHALL deliver one `uninstall-request` RPC over the fixed daemon socket `/data/voboost/run/daemon.sock`. The daemon SHALL attest the peer per operation (SO_PEERCRED system uid plus the exact `com.qinggan.app.setting` process) and answer `accepted`, `busy` (an earlier request still owns the removal), or `wrong-peer`; a transport failure means no daemon and no product. The button description SHALL retain the shared functional copy during idle, awaiting, started and retryable states. Busy state SHALL use the action indicator and failed delivery SHALL use the transient OEM notification. Cancel and delivery failure SHALL reopen the gate, and an accepted or busy result SHALL latch the started state for the rest of the panel lifetime.

#### Scenario: Confirm delivers the request and latches started

- **WHEN** the user presses the button, confirms the stock dialog, and the daemon answers accepted (or busy for a retry)
- **THEN** exactly one RPC reached the daemon socket, the action remains busy with unchanged functional description, and further presses publish nothing

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsUninstallTest.acceptedOrBusyLatchesStartedForThePanelLifetime'

Gate contract: Maps: Requirement `The Uninstall section hands removal to the daemon through the Settings-host dialog`; Scenario `Confirm delivers the request and latches started`. Preconditions: the JVM bus tap on the request event. Observable result: the latched started state ignores later results and presses (the executor dialog/RPC side is pinned by SettingsUninstallFlowTest). Evidence boundary: JVM state machine and bus shape only.

#### Scenario: Cancel or a failed delivery reopens the one-shot gate

- **WHEN** the user cancels the stock dialog or the RPC cannot be delivered (no daemon, wrong peer)
- **THEN** the action releases busy state, preserves its functional description and a fresh press publishes a new request

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsUninstallTest.cancelReopensTheGateAndReturnsTheIdleDescription'

Gate contract: Maps: Requirement `The Uninstall section hands removal to the daemon through the Settings-host dialog`; Scenario `Cancel or a failed delivery reopens the one-shot gate`. Preconditions: the JVM bus tap. Observable result: cancel returns the idle description and a retry publishes again (the delivery-failure lane is pinned by deliveryFailureKeepsTheRetryableStatusAndReopensTheGate). Evidence boundary: JVM state machine only.

#### Scenario: The executor shows the stock dialog and maps the daemon answer

- **WHEN** the bus request reaches the executor in the Setting process
- **THEN** the OEM dialog is shown with the shared bilingual copy, confirm delivers exactly the `uninstall-request` envelope, and the terminal outcome is published back on the bus

# Gate: ./gradlew :test --tests 'ru.voboost.ui.qinggan.SettingsUninstallFlowTest.requestOpensTheDialogWithTheSharedCopyAndConfirmDeliversTheRpc'

Gate contract: Maps: Requirement `The Uninstall section hands removal to the daemon through the Settings-host dialog`; Scenario `The executor shows the stock dialog and maps the daemon answer`. Preconditions: the captured dialog seam and the scripted daemon channel. Observable result: the shared copy reaches the dialog and the exact outcome event returns (the envelope grammar is pinned by AgentDaemonClientTest). Evidence boundary: JVM seams; the real OEM dialog and socket need the live Setting process.

### Requirement: Expired Settings dialog requests cannot deliver terminal callbacks

A Settings dialog request SHALL atomically choose either expiry or one terminal listener delivery. Timeout or interruption that wins this choice SHALL suppress confirmation and cancellation, and SHALL dismiss a window that attaches before or during expiry on the owning UI thread. A terminal delivery that wins first SHALL prevent the waiting caller from publishing a second failure outcome.

#### Scenario: Timeout occurs while the OEM show call is running

- **WHEN** the waiting caller times out during the OEM window show call
- **THEN** the returning UI task SHALL close the expired dialog and later button or dismiss callbacks SHALL deliver no outcome

#### Scenario: Interruption occurs while the OEM show call is running

- **WHEN** the waiting caller is interrupted during the OEM window show call
- **THEN** its interrupted status SHALL be preserved and the returning UI task SHALL close the dialog without terminal delivery

#### Scenario: Confirmation precedes attach-wait expiry

- **WHEN** a confirmation has already claimed terminal delivery before the attach wait times out
- **THEN** the caller SHALL not also report an attach failure and the listener SHALL receive confirmation once

# Gate: ./gradlew verifyDialogTimeout

Gate contract:
Maps: `Expired Settings dialog requests cannot deliver terminal callbacks`; `Timeout occurs while the OEM show call is running`.
Preconditions: Robolectric API28/API30, a queued owner executor and a shadow that keeps the production show call running until the waiting caller times out.
Observable result: The caller receives attach-timeout; the dialog is closed and both retained button callbacks plus passive dismiss deliver zero outcomes.
Evidence boundary: Production lifecycle and OEM API fixture on the host; this does not prove an actual OEM window attach.

# Gate: ./gradlew verifyDialogInterruption

Gate contract:
Maps: `Expired Settings dialog requests cannot deliver terminal callbacks`; `Interruption occurs while the OEM show call is running`.
Preconditions: The same host fixture interrupts the waiting caller inside the production show call.
Observable result: Attach-interrupted and preserved interrupt status; no visible dialog or terminal listener delivery remains.
Evidence boundary: Host UI lifecycle only.

# Gate: ./gradlew verifyDialogTerminal

Gate contract:
Maps: `Expired Settings dialog requests cannot deliver terminal callbacks`; `Confirmation precedes attach-wait expiry`.
Preconditions: The fixture delivers a real OEM API button callback while the attach task remains inside show until the wait deadline.
Observable result: Exactly one confirmation, no attach failure, and no cancellation or later duplicate delivery.
Evidence boundary: Production callback arbitration on the host; target acceptance remains separate.

### Requirement: Pending mutation ownership remains concurrent and bounded

The mutation queue SHALL serialize submits without holding its map monitor during native emission. Polling SHALL operate on a stable snapshot outside the map monitor, remove only its own request identity, and schedule the next sweep under the same ownership monitor as pending insertion. A late ACK SHALL clear only its own row token. Deadlines SHALL use monotonic elapsed time, and no more than 64 requests SHALL be outstanding.

#### Scenario: A submission arrives during an earlier ACK

- **WHEN** polling one ACK is held while another row is submitted
- **THEN** both ready ACKs are processed and neither row remains stranded by iterator invalidation or a lost wakeup

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsPendingMapReviewTest.newSubmissionDuringAnAckCannotStrandEitherPendingRow'

Gate contract: Maps: Requirement `Pending mutation ownership remains concurrent and bounded`; Scenario `A submission arrives during an earlier ACK`. Preconditions: A host native bridge and held first ACK permit a concurrent second submit. Observable result: Releasing the first ACK clears both rows within the polling bound. Evidence boundary: Host ownership and queue scheduling only; live JNI/daemon/OEM UI delivery requires device evidence.

### Requirement: Hidden mode retains a TBOX recovery gesture

The Settings executor SHALL remain resident in hidden mode without publishing the Voboost tab. Five consecutive taps on the stock TBOX hardware-version row, separated by no more than 500 milliseconds, SHALL submit only the typed interface-mode request. At most one request SHALL remain in flight. The executor SHALL preserve a pre-existing stock listener, bind newly created and resumed System views, and revoke its listeners and ACK task when stopped. Only the daemon's authorized confirmed document SHALL make the settings tab appear.

#### Scenario: Five taps recover the interface

- **WHEN** hidden mode has no Voboost tab and the TBOX row receives five quick taps
- **THEN** the executor emits one ui-qinggan radio request for voboost-startup:interface and waits for the daemon-confirmed projection

#### Scenario: A cached System view is resumed

- **WHEN** the executor starts after the System view was already created
- **THEN** resuming the stock view binds the gesture without requiring view recreation

#### Scenario: The executor stops or a stock listener exists

- **WHEN** the executor stops while an ACK is pending or the TBOX row already has a stock click listener
- **THEN** no expired callback emits another request and the stock listener remains unchanged

# Gate: ./gradlew verifyTboxGesture

Gate contract: Maps Requirement `Hidden mode retains a TBOX recovery gesture`; all three scenarios. Preconditions: Robolectric API28 drives the production hook callbacks around the symbolic System fixture, with a held native ACK. Observable result: Five taps emit one exact request, a resumed cached view is wired, stop removes both hooks and the own listener, and a stock listener is preserved. Evidence boundary: Host lifecycle and wire request only; actual JNI, daemon confirmation and visible OEM tab recovery require the Voyemu acceptance cycle.

### Requirement: Published tab replacement preserves OEM radio selection

The Settings executor SHALL preserve a selected published tab when replacing its menu button with the same OEM resource ID. It SHALL invalidate a stale RadioGroup checked-ID cache before selecting the new button, and the OEM last-click and current-menu fields SHALL point at that new button.

#### Scenario: A checked tab button is replaced with the same ID

- **WHEN** the selected tab button is removed and the replacement inherits its resource ID while the RadioGroup retains that ID
- **THEN** the replacement remains visibly checked, the group reports that ID, and both OEM selection fields retain it

# Gate: ./gradlew verifyTabRadioReplacement

Gate contract: Maps: Requirement `Published tab replacement preserves OEM radio selection`; Scenario `A checked tab button is replaced with the same ID`. Preconditions: Robolectric API28 and API30 replace a checked child of the real RadioGroup and invoke the executor's restoration path. Observable result: Both SDK cases assert the replacement checkbox state, group checked ID, and two owner fields. Evidence boundary: Android host simulation; real language round-trips and OEM listener behavior require the Voyemu cycle.

### Requirement: The uninstall socket exists before timeout options are applied

The Settings executor SHALL connect its fresh LocalSocket to the fixed filesystem daemon endpoint before applying the three-second socket timeout. It SHALL send one big-endian length-prefixed uninstall request, accept only a bounded correlated reply, and close the socket after success or failure.

#### Scenario: Android creates the descriptor during connect

- **WHEN** the Android socket rejects options until its descriptor is created by connect
- **THEN** the production client connects before setting its timeout, transfers the exact uninstall frame, accepts the correlated reply and closes the socket

# Gate: ./gradlew verifyDaemonSocketLifecycle

Gate contract: Maps: Requirement `The uninstall socket exists before timeout options are applied`; Scenario `Android creates the descriptor during connect`. Preconditions: SDK28 and SDK30 production LocalSocketChannel with a socket shadow reproducing the real pre-connect IOException. Observable result: connect precedes options, the exact request and bounded correlated response are exchanged, and close is observed. Evidence boundary: SDK28 and SDK30 host transport fixtures; actual Enforcing Settings-to-daemon delivery remains a target gate.

### Requirement: Settings vertical spacing derives from the reviewed component source

The Settings materializer SHALL use a generated Java 8 accessor extracted from the verified `voboost-components` source snapshot. Every snapshot SHALL carry its original relative source path and SHA-256; missing, altered or ambiguous declarations SHALL reject generation. CI and runtime SHALL NOT require the external components repository, component AAR, font assets or layout resources.

#### Scenario: Reviewed source declarations generate the accessor

- **WHEN** the fixed source inventory and its snapshots match their recorded identities
- **THEN** generation extracts the complete typed defaults, including the checkbox description branch, without a second handwritten numeric table

#### Scenario: Source authority differs

- **WHEN** a snapshot byte changes without its provenance update, or a required default declaration is missing or ambiguous
- **THEN** generation fails before publishing an accessor

# Gate: ./gradlew :test --tests 'ru.voboost.ui.qinggan.ComponentSpacingProvenanceTest.generationVerifiesSourceIdentityAndTracksTheReviewedDefaultsWithoutExternalRepo'

Gate contract: Maps: Requirement `Settings vertical spacing derives from the reviewed component source`; Scenarios `Reviewed source declarations generate the accessor` and `Source authority differs`. Preconditions: The checked-in source snapshots and generator are available without the external repository. Observable result: Exact snapshot identities and source inventory are validated, extracted values drive the complete accessor, source-value changes propagate, and changed or ambiguous source authority is rejected. Evidence boundary: Host source generation only; this does not prove Android rendering.

### Requirement: Settings sections apply component spacing once

Each titled Settings section SHALL apply one shared content-top and content-bottom from the generated accessor. Radio, checkbox and action rows SHALL use their component-owned top/bottom defaults; described Settings radio rows SHALL apply the reviewed component demo's zero external bottom override while retaining the Radio description's intrinsic bottom gap; descriptions and authored radio titles SHALL retain their source-owned spacing. Checkbox defaults SHALL distinguish description and no-description. Existing OEM internal checkbox offsets SHALL be normalized before applying those defaults. Action sections SHALL retain the shared bottom inset. The materializer SHALL apply the inter-section and trailing panel gaps once, preserve publication order and event ownership, and retain OEM control classes and theme lookup.

#### Scenario: Checkbox rows have different description states

- **WHEN** a section contains a checkbox with description followed by one without description
- **THEN** the shared top is applied once, both rows use their respective default margins, and old OEM internal offsets are not added again

#### Scenario: Two radios share a section

- **WHEN** two authored titled radio rows are composed in one section
- **THEN** both titles and intrinsic description spacing remain visible, the described row does not repeat a generic external bottom gap, the bare row retains its generic bottom, and the section top is not repeated before the second row

#### Scenario: An action closes the panel

- **WHEN** the last section contains an action button with its status as a side description
- **THEN** the status remains to the right of the button with source-owned text size and horizontal gap, the action uses component vertical defaults, the section retains its bottom inset and panel gaps are not doubled

# Unverified: Live component-derived Settings spacing

Supporting host measurements: `./gradlew :stubs:settings:testReleaseUnitTest --tests 'ru.voboost.ui.qinggan.SectionSpacingTest'` measures the real composed View tree against the generated source defaults using OEM-shaped application fixtures. Native OEM widgets and actual screenshot acceptance require a live target.

### Requirement: Qinggan action buttons measure translated content

Every authored Qinggan ButtonSpec action SHALL use content-measured width bounded by its parent's available width, preserving OEM vertical padding and style and applying the verified components horizontal padding on both sides. The native minimum width and a positive default width from the owning action layout SHALL remain minimums; longer captions SHALL grow beyond them within the parent bounds. An inherited fixed width SHALL NOT crop a translated caption. Wrapped text SHALL grow in height while retaining the existing minimum height. Editor action pairs SHALL remain horizontal while their combined content fits and stack with the existing OEM gap otherwise. Action clicks and section status text SHALL retain their ownership and content.

#### Scenario: A short caption retains the native default size

- **WHEN** a native button or owning action layout supplies a minimum or positive default width and its caption needs less space
- **THEN** the measured action retains that default as a minimum and a later longer caption can grow beyond it

#### Scenario: A translated caption exceeds the inherited fixed slot

- **WHEN** an English or Russian action caption needs more space than the inherited fixed layout width
- **THEN** the action measures content within the parent bounds and renders every character without ellipsis or vertical clipping

#### Scenario: Two translated editor actions exceed the row width

- **WHEN** the combined content width of two editor actions exceeds available width
- **THEN** both remain visible in a vertical action row rather than consuming each other's width

# Unverified: Live content-sized Qinggan actions

Supporting host measurements: `./gradlew :stubs:settings:testReleaseUnitTest --tests 'ru.voboost.ui.qinggan.ActionButtonContentTest'` verifies translated text layout, parent width bounds, source-derived horizontal padding, preserved vertical padding, click events and editor action stacking. Its named `nativeMinimumWidthRemainsVisibleWithAShortCaption` and `owningFixedSlotBecomesAMinimumAndLongCaptionsCanGrow` tests measure retained native/default minimums and content growth on API28 and API30. Actual native OEM padding, rasterization and Settings screenshots remain live-target evidence.

### Requirement: Localized copy follows the system without a persisted language override

The Settings profile SHALL NOT contain a language field or a language mutation. Copy maps MAY contain EN/RU/ZH translations; legacy maps without Chinese SHALL retain English fallback. The baseline resolver SHALL follow Simplified Chinese system locales and use English for all other locales, including Russian until a separate admitted Russian capability is active. Invalid copy maps and legacy language override fields SHALL be rejected. Rendering SHALL NOT mutate the system locale or vehicle facts.

#### Scenario: Chinese and legacy text are resolved

- **WHEN** the system uses Simplified Chinese or a copy API resolves a Chinese display alias
- **THEN** Chinese text is selected where available, legacy maps use English, and stored RU translations do not admit Russian system selection

#### Scenario: A malformed language contract arrives

- **WHEN** the profile contains a language override or the locale map has unknown keys or invalid text
- **THEN** the projection is rejected without replacing the last confirmed model

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentProfileTest.chineseProfileAcceptsLegacyFallbackAndNewLocaleMapsButRejectsUnknownShapes'

Gate contract: Maps: Requirement `Localized copy follows the system without a persisted language override`; Scenarios `Chinese and legacy text are resolved` and `A malformed language contract arrives`. Preconditions: Revisioned snapshots without a language override contain legacy or three-language text maps. Observable result: Chinese and English fallback resolve, while all language fields in the wire profile and invalid copy maps are rejected. Evidence boundary: Host projection parser only.

# Gate: ./gradlew :test --tests 'ru.voboost.ui.qinggan.ChineseLanguageTest.chineseUiAliasesAndSystemLocaleKeepEnglishFallbackWithoutChangingSystemLanguage'

Gate contract: Maps: Requirement `Localized copy follows the system without a persisted language override`; Scenario `Chinese and legacy text are resolved`. Preconditions: Explicit and system display locales cover EN/RU, Simplified Chinese and unsupported alternatives. Observable result: Canonical Chinese/display alias resolve, missing Chinese and unsupported locales retain English fallback and the resolver leaves the system locale unchanged. Evidence boundary: Host display-locale policy only; target screenshot rendering remains separate.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentChineseCatalogTest.allSevenMetadataMapsAndGeneratedCheckboxCaptionsRetainChinese'

Gate contract: Maps: Requirement `Localized copy follows the system without a persisted language override`; Scenario `Chinese and legacy text are resolved`. Preconditions: All current metadata sources and the real generated checkbox catalog are available. Observable result: Every metadata title/description has EN/RU/ZH within the catalog text bound, and generated checkbox captions retain Chinese. Evidence boundary: Host metadata generation; native catalog consumer integration is verified by the root lane.

# Gate: ./gradlew :test --tests 'ru.voboost.ui.qinggan.ChineseLanguageTest.everySharedRemovalMessageAndDialogActionHasSimplifiedChineseCopy'

Gate contract: Maps: Requirement `Localized copy follows the system without a persisted language override`; Scenario `Chinese and legacy text are resolved`. Preconditions: The common removal copy owner resolves the Chinese language. Observable result: Section/button, confirm/cancel and every removal status return the translated copy with English fallback preserved. Evidence boundary: Host copy policy only; real OEM dialog presentation requires the target.

### Requirement: Startup descriptions follow the selected option and confirmed projection

The startup radio SHALL show the description of its selected option in EN/RU/ZH. The visible options SHALL be Normal, Hidden, Do not start in that order while preserving wire values `interface`, `hidden`, `none`. Do not start SHALL explain that Voboost does not start with the vehicle until this setting is changed through a computer using `voboost-installer`. Hidden SHALL explain that Voboost works with its tab hidden and rapid taps on the TBOX version under System can request its return. Normal SHALL explain that Voboost works with the tab visible after the next vehicle start. All startup radio choices SHALL describe next-boot behavior and SHALL only commit configuration; current-session visibility and agent execution SHALL remain unchanged. The confirmed radio SHALL render configuredStartup, while HookSetting and lifecycle consumers retain effective startup. Local selection SHALL update the hint through the OEM checked callback without claiming persistence; pending or rejected changes SHALL retain confirmed projection authority and rebuilding from that projection SHALL restore its selection and description.

#### Scenario: A local choice explains its mode

- **WHEN** the user selects none, hidden or interface
- **THEN** its matching description is shown without a claim that the change was committed

#### Scenario: Confirmed state is rebuilt

- **WHEN** no new confirmation has replaced the prior startup projection
- **THEN** a rebuilt panel retains the confirmed selection and matching description

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsPanelSpecTest.selectedModeDescriptionAndChineseCopyFollowTheConfirmedProjection'

Gate contract: Maps: Requirement `Startup descriptions follow the selected option and confirmed projection`; Scenarios `A local choice explains its mode` and `Confirmed state is rebuilt`. Preconditions: Canonical Chinese confirmed projections cover every startup mode and a local unconfirmed choice. Observable result: All three locale descriptions follow selection, the confirmed model is unchanged by the local choice, and rebuilding restores the prior confirmed option. Evidence boundary: Host panel/model semantics; real checked callbacks are additionally covered by the named StartupDescriptionSelectionTest fixture, and target ACK persistence remains a separate native/root gate.

### Requirement: Production ACK and desired updates retain startup while the system owns language

The outer desired parser and inner profile parser SHALL reject a persisted language override. Valid startup ACKs SHALL republish the existing Settings mount and preserve the confirmed startup selection. Text SHALL follow the independently observed current system locale; ACK delivery SHALL NOT select a language or withdraw the tab.

#### Scenario: Startup ACK and system locale are independent

- **WHEN** AgentEntry applies interface, hidden and none confirmations while the system locale changes independently
- **THEN** the same Settings lifecycle and mount retain confirmed startup while text follows the system resolver, and a legacy language field is rejected

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentChineseAckIntegrationTest.productionAckRetainsStartupWhileSystemLocaleOwnsText'

Gate contract: Maps: Requirement `Production ACK and desired updates retain startup while the system owns language`; Scenario `Startup ACK and system locale are independent`. Preconditions: Real AgentEntry, runtime controller, SettingsAgent and the profile bus receive startup confirmations and independent Java system locales. Observable result: Startup and desired revision update without mount withdrawal; system ZH selects Chinese, unadmitted RU uses English, and profile language fields fail parsing. Evidence boundary: Host client/parser/publication only; Android broadcasts and daemon persistence have separate gates.

### Requirement: Settings content sizing and queued refresh preserve the latest confirmed state

The first Settings section SHALL contain startup as its only radio. Described Settings radio rows SHALL use the existing power-mode demo composition role with zero external bottom margin, retaining the intrinsic component description gap and bare-radio defaults. Settings radio options SHALL each measure their own rendered caption in component-owned pixels and use `max(minimum, caption width + side padding)`. The selected indicator SHALL follow the selected child's actual width. OEM editor row conventions SHALL remain independent. The first version section and last uninstall section SHALL apply source defaults once in the complete production panel, with the permanent functional uninstall description beside the button. Confirmed projection and same-revision terminal updates SHALL coalesce into one queued main-thread reconciliation/render of the latest state. Compatible panel publications SHALL update the existing controls and their listeners in place; a changed owner or control topology SHALL require composition of the new structure. Config-only notification SHALL NOT confirm a language change or duplicate publication; close SHALL fence queued rendering. Human startup descriptions SHALL treat Voboost as one product.

#### Scenario: Actual beta1 panel is composed in several locales and densities

- **WHEN** the actual generated beta1 catalog builds the production Settings panel in EN/RU/ZH at density 1, 1.5 and 2 with fontScale 1.3 and uninstall idle, error or accepted status
- **THEN** no language radio is present, Startup retains its mandatory selected-mode explanation with the intrinsic gap and zero external row bottom, own-caption widths and functional description side placement remain source-faithful, and section/panel gaps are not duplicated

#### Scenario: Several confirmed updates and a terminal status share one queue turn

- **WHEN** several confirmed startup updates, an actual system locale event and a same-revision uninstall error arrive before the main queue drains
- **THEN** the existing page and radio controls retain their identity while their text/state use the latest language, the error uses transient feedback without replacing the description, and a later accepted result repaints busy state, and close prevents a queued later update

# Gate: ./gradlew verifySettingsPanelGeometry

Gate contract: Maps: Requirement `Settings content sizing and queued refresh preserve the latest confirmed state`; Scenario `Actual beta1 panel is composed in several locales and densities`. Preconditions: The actual SettingsPanelSpec is built from the generated beta1 catalog and rendered with native text in the OEM-shaped Android fixture for every named locale/density/status. Observable result: Independent source defaults, per-caption width, native content-adaptive button text, functional side description and undoubled section/panel gaps are asserted on the full View tree. Evidence boundary: Android host fixture only; exact OEM rasterization and screenshots remain live-target evidence.

# Gate: ./gradlew verifySettingsQueuedRefresh

Gate contract: Maps: Requirement `Settings content sizing and queued refresh preserve the latest confirmed state`; Scenario `Several confirmed updates and a terminal status share one queue turn`. Preconditions: Real SettingsAgent, State bus, HookSetting and attached PanelFragment run under a paused main queue with test-owned installed hooks. Observable result: Config-only notification keeps pre-confirmation language, several updates rebind the actual page and radio controls with system Chinese and an unchanged uninstall description without replacing them, an accepted result later repaints busy state and close fences queued updates. Evidence boundary: Android host confirmed projection pipeline only; native RPC/daemon ACK latency remains target evidence.

### Requirement: Settings radio selection preserves the OEM transition

Settings Radio SHALL preserve the OEM callback's prior-to-new animated transition while updating the indicator to each selected caption's width. It SHALL retain the OEM duration, interpolator and animation admission. Startup ACK delivery SHALL update compatible controls without canceling the selected group's transition. An earlier request's terminal repaint SHALL preserve a newer pending radio input and its native transition; effective text language SHALL remain owned by the system locale. A system locale change SHALL update all existing panel captions, descriptions and caption widths together after every active OEM radio transition finishes, rather than translating other controls before the radio options. Longer translated options SHALL fit their measured content width after the same refresh. Caption-width changes SHALL follow animation completion; a retired publication or detached view SHALL fence deferred updates. Render/rebind SHALL NOT emit new user mutations.

#### Scenario: A wider option is clicked

- **WHEN** the real checked callback selects a wider caption after initial layout
- **THEN** one event is emitted, the OEM animator starts at the prior option, passes an intermediate position and ends at the selected child with its width and 400 ms duration

#### Scenario: A startup ACK arrives during the transition

- **WHEN** the real Settings Radio click emits a startup mutation and its correlated ACK enters the production desired parser/controller
- **THEN** the confirmed startup/revision and selected state are committed while system-owned text remains coherent in the existing View tree, the same OEM animator is not canceled, and rebind or retapping the selected option emits no duplicate mutation

#### Scenario: A newer choice arrives before an earlier terminal repaint

- **WHEN** an earlier startup ACK has published its confirmed profile but its terminal callback is still in flight, and the user clicks another startup mode
- **THEN** the earlier terminal preserves the newer pending selection and native animator without changing the system locale, and the newer ACK updates the complete existing panel with no duplicate mutation

#### Scenario: The publication or view disappears before animation completion

- **WHEN** a caption translation is deferred by an active OEM animator and its publication is retired or its View detaches
- **THEN** completion does not update the retired or detached caption

#### Scenario: Ownership or radio topology changes

- **WHEN** a compatible refresh is requested for a different owner or a different option set
- **THEN** it rejects in-place reuse so the caller can compose the new structure

# Gate: ./gradlew verifySettingsRadioAnimation

Gate contract: Maps: Requirement `Settings radio selection preserves the OEM transition`; Scenarios `A wider option is clicked`, `A startup ACK arrives during the transition`, `A newer choice arrives before an earlier terminal repaint`, `The publication or view disappears before animation completion`, and `Ownership or radio topology changes`. Preconditions: The production Radio and attached SettingsAgent/HookSetting/PanelFragment run with a test-only Free A9 OEM control-flow extract whose callback order and geometry setter semantics were checked against the retained original APK DEX; the native transport boundary supplies correlated ACKs with the full generated catalog. Observable result: The exact RadioAnimationTest callback test asserts a moving 400 ms transition and one event, and the exact HookSettingRefreshTest ACK test cycles startup modes through actual clicks, asserting production confirmation, persistent identity of all generated OEM controls across four sections, no transition cancellation, every translated section/field caption and description, and no duplicate event; newerLanguageClickSurvivesAnEarlierAcknowledgementTerminalRepaint holds the earlier production terminal after profile publication, clicks the next startup mode, then observes that released old terminal preserve the new pending selection/animator and confirmed startup until the latest ACK updates the complete existing panel; allLocaleCaptionsChangeTogetherAfterOemAnimationWithoutClipping covers all six EN/RU/ZH directions over headings, radio options, checkbox descriptions and button copy, retaining the running native animator and fitting the longest translated caption after measure/layout; the named deferred-caption test covers retirement and detachment, and the named topology test covers changed owner/options. Evidence boundary: Android host and production client ACK path only; OEM skin rasterization and daemon durable commit remain live-target checks.

### Requirement: Passive Settings layout receipts preserve exact bounded identity

The passive Settings layout capture SHALL emit exactly eleven bounded identity/measurement fields: captureId, desiredRevision as an exact decimal string, snapshotSha256 as lowercase SHA-256 of the full original desired document UTF-8 bytes, generationId and catalogSha256 as validated lowercase 64-character hexadecimal values or unavailable, effectiveLanguage, count, rootWidth, surface, phase, and sections. Panel captures SHALL measure every section, its content-body insets, every checkbox control, and every authored text target. Dialog captures SHALL identify both confirmation actions before use. It SHALL NOT expose a truncated raw snapshot as identity. A successful compatible refresh SHALL emit ui.render with effectiveLanguage, defaultLocale, resourceLocale and elapsed_ms; ui.compose SHALL describe only complete composition. Measurements SHALL emit once per capture and remain fenced by publication ownership, profile identity, executor lifecycle epoch and stop, without changing system locale.

#### Scenario: A large confirmed snapshot and revision are measured

- **WHEN** the complete production panel is measured from a confirmed snapshot longer than 256 characters with a 19-digit desired revision
- **THEN** the receipt preserves that revision exactly as a string, carries the full raw snapshot hash and both bounded generation/catalog fields without truncation, emits each target once, and a later retired or stopped capture emits nothing

#### Scenario: A compatible language refresh is observed

- **WHEN** a confirmed Chinese publication rebinds the existing English panel
- **THEN** one ui.render observation identifies the actual effective, default and resource locales and measured elapsed time; no ui.compose observation claims a full composition and system locale is unchanged

#### Scenario: Both dialog actions are measured before use

- **WHEN** the current owned uninstall confirmation dialog is laid out
- **THEN** its receipt identifies both actual actions with dialog surface and pre-click phase, while a retired panel cannot produce a receipt

#### Scenario: Every language is captured across executor lifetimes

- **WHEN** the full production panel is measured in EN/RU/ZH and the executor then stops and starts
- **THEN** each current capture measures every section in its effective language and the previous executor lifetime cannot emit a later receipt

#### Scenario: Actual body and checkbox geometry differs

- **WHEN** content-body padding or checkbox control height differs from the usual defaults
- **THEN** passive measurements report the actual altered geometry of those Views

# Gate: ./gradlew verifySettingsLayoutEvidence

Gate contract: Maps: Requirement `Passive Settings layout receipts preserve exact bounded identity`; Scenarios `A large confirmed snapshot and revision are measured`, `A compatible language refresh is observed`, `Both dialog actions are measured before use`, `Every language is captured across executor lifetimes`, and `Actual body and checkbox geometry differs`. Preconditions: The actual production panel and passive producer run in a native Android host fixture with a full seven-agent snapshot, the exact revision 1791464893125469712 and named generation/catalog hashes. Observable result: SettingsLayoutEvidenceTest.actualRadioAndUninstallReceiptsAreBoundedSingleCaptureAndStopFenced observes exactly eleven capture fields, every expected text/section/body/checkbox measurement, the exact string revision and SHA-256 of the complete raw identity, no truncation or duplicates, retired/stopped silence and unchanged locale; compatibleRefreshLogsItsRealLanguageWithoutClaimingFullComposition separately observes one truthful ui.render with the actual locales/elapsed and no ui.compose. dialogMeasuresBothActualActionsBeforeClickAndRejectsRetiredPanel, allLocalesMeasureEverySectionAndExecutorRestartRejectsOldReceipt and receiptsReflectAlteredActualBodyPaddingAndSwitchHeight measure the actual action identities, all three languages, restart fencing and changed geometry. Evidence boundary: Host diagnostic producer only; independently obtaining and correlating the full original desired bytes on a live target remains a product acceptance check.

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

### Requirement: Settings publication progresses without the rendering host monitor

Mount publication SHALL schedule the coalesced Settings refresh without acquiring the rendering host monitor. Refresh queue ownership SHALL remain independent of rendering ownership, and closing the host SHALL fence queued refresh work.

#### Scenario: Publication arrives while the rendering host monitor is held

- **WHEN** a background confirmed-profile publisher runs while the rendering host monitor is held
- **THEN** publication completes without waiting for that monitor, compatible queued updates remain in place and host close prevents queued work from replacing the page

# Gate: ./gradlew verifySettingsQueuedRefresh

Gate contract: Maps: Requirement `Settings publication progresses without the rendering host monitor`; Scenario `Publication arrives while the rendering host monitor is held`. Preconditions: The exact receipted method `HookSettingRefreshTest.confirmedLanguageAndSameRevisionTerminalRenderLatestOnceAndCloseFencesTheQueue` starts the production Settings publisher and host on Robolectric, holds the host monitor and waits for a background publication with a bounded latch and finally-joined thread. Observable result: Publication completes while the monitor is held; queued language/status refresh retains the page and radio identity, and close fences a subsequent queued update. Evidence boundary: Production publication/refresh locking and lifecycle on the host; live JNI/daemon/OEM responsiveness remains unverified below.

# Unverified: Live Settings mutation publication progress

### Requirement: Confirmed removal shows immediate progress without blocking Settings

After explicit confirmation, the executor SHALL publish progress before scheduling the daemon RPC on its worker. The action SHALL preserve its measured translated-caption dimensions, replace the visible caption with the host Wi-Fi SEARCH `com.qinggan.setting.netlib.widget.LoadingView` from `fragment_network/network_wifi_rescan_loading_icon`, configured with the native `setRadiusSize(6, 2)` and `updateTheme(color_loading)` calls, and reject repeat clicks. Awaiting the dialog SHALL NOT show removal progress. An undeliverable request SHALL restore the action for retry; accepted or busy SHALL retain progress until teardown. Detach SHALL stop and release the animation; theme changes SHALL rebind the native view through its host color resource. No uninstall authority or cleanup predicate changes.

#### Scenario: Confirmation returns before socket work

- **WHEN** the user confirms and the daemon worker has not run yet
- **THEN** progress is already published and only one worker can be queued; cancellation or a failed delivery does not claim completed removal

Verification: `SettingsUninstallFlowTest` covers queued work and worker rejection, `SettingsUninstallTest` covers progress/retry/latch states, and `ActionButtonContentTest.busyActionKeepsCaptionGeometryAndUsesNativeViewLifecycleOnRetryAndDetach` covers Android measurement, native View overlay ownership, symbolic theme binding and cleanup on API28/30 with a lifecycle-only OEM fixture; the fixture does not prove OEM pixels or animation. These are host checks; actual OEM appearance and confirmation-to-reboot time require a targeted emulator run.

### Requirement: Voboost follows the confirmed system locale

Voboost surfaces SHALL use the current system locale without a persisted Voboost language override or language radio. English and simplified Chinese SHALL remain available independently of Russian support. Russian and unknown locales SHALL resolve to English while an admitted Russian generation is unavailable. The settings projection SHALL reject a legacy language field.

#### Scenario: The system locale differs from the former override

- **WHEN** the system uses simplified Chinese and a former override requests English
- **THEN** the composed language remains simplified Chinese

#### Scenario: A profile carries a language override

- **WHEN** a confirmed profile contains the legacy language field
- **THEN** the projection is rejected rather than partially interpreted

# Gate: ./gradlew :test --tests 'ru.voboost.ui.qinggan.ChineseLanguageTest.systemLocaleOwnsLanguageAndRussianNeedsAdmission'

Gate contract: Maps: Requirement `Voboost follows the confirmed system locale`; Scenario `The system locale differs from the former override`. Preconditions: The host changes and restores Java default locales. Observable result: The production resolver follows EN/ZH and maps unavailable RU and unknown locales to EN. Evidence boundary: Pure resolver on the host; live Android configuration dispatch is separate.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentProfileTest.systemLanguageIsNotPersistedInTheProjection'

Gate contract: Maps: Requirement `Voboost follows the confirmed system locale`; Scenario `A profile carries a language override`. Preconditions: The production parser receives canonical and legacy profile shapes. Observable result: The language-free shape succeeds and legacy language is rejected. Evidence boundary: Host JSON parser only.

### Requirement: A9 unknown locale fallback uses the original English owner branch

Settings unknown locale requests SHALL flow through existing English LocaleUtils and SettingApp signal branches after exact setter, presenter, signal and platform Configuration readback capabilities are verified. APK or firmware identity and SDK level SHALL NOT select the contract. Missing or partial native multi-signal capabilities SHALL prevent admission. Before the original DisplayPresenter unknown branch can select Chinese, the adapter SHALL synchronously request the original English setter and confirm English through ActivityManager Configuration; the original presenter SHALL own radio, QGSettings and SP writes. Failed or unconfirmed platform delivery SHALL suppress the contradictory Chinese branch. Manual EN/ZH, exact-probed native Russian/Arabic LocaleLists with the complete native multi-signal contract, and an actually admitted translation SHALL remain unchanged. Partial hook installation SHALL roll back and stopped callbacks SHALL be inert.

#### Scenario: Unknown locale and manual choices reach the original owner

- **WHEN** an exactly probed target receives unknown, English, Chinese or admitted translated locale
- **THEN** only unknown enters the existing English branch, and the presenter proceeds only after actual platform English readback

#### Scenario: Capabilities select compatible targets independently of artifact identity

- **WHEN** complete A9 or A11 method contracts exist on a different SDK or APK
- **THEN** exact contracts are admitted without digest or SDK admission, while missing, static, malformed or partial capabilities are rejected

# Gate: ./gradlew verifySystemLanguage

Gate contract: Maps: Requirement `A9 unknown locale fallback uses the original English owner branch`; Scenarios `Unknown locale and manual choices reach the original owner` and `Capabilities select compatible targets independently of artifact identity`. Named test: `OemLanguageFallbackTest`. Host reflection and Configuration adapters verify delegation, admission and failed delivery; actual A9/A11 Binder/rendered acceptance remains unverified.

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

## Unverified

### Unverified: Live independent section metadata

Maps: Requirement `Section metadata owners remain independent`; Scenario `Theme changes while section metadata exists`. Unavailable observation: The actual OEM skin and animation frames on a checkbox section during theme changes and collapse. Why unavailable: The host fixture verifies Android View background rebinding, independent metadata and unchanged layout parameters, but uses synthetic OEM resources. Closure evidence: Target Settings theme and collapse/expand observations with the coherent candidate.

### Unverified: Live queued tab margin cleanup

Maps: Requirement `Tab cleanup restores only owned OEM margins`; Scenario `Queued cleanup follows synchronous ownership release`. Unavailable observation: A live OEM menu during asynchronous host teardown and replacement publication. Why unavailable: The focused lane executes queued cleanup with real Android Views under Robolectric, including successor ownership and external edits, without the target process. Closure evidence: Target tab publication, disable/re-enable and teardown with exact before/after OEM margin readback and no surviving owned buttons.

### Unverified: Daemon-confirmed republish on a live process

Affected Requirement: User input routes into the daemon mutation contracts; Scenario `Confirmed changes republish the same mount`. Unavailable observation: a live Settings process with the daemon pipe, where a checkbox toggle is acknowledged and the projection bus redelivers the confirmed snapshot. Reason: the current lane has no live daemon round-trip. Closure evidence: an on-device run showing emit, correlated acknowledgement, and tab upsert.

### Unverified: Live component-derived Settings spacing

Maps: Requirement `Settings sections apply component spacing once`; Scenarios `Checkbox rows have different description states`, `Two radios share a section`, and `An action closes the panel`.

Unavailable observation: Target OEM typography, native widget drawing and screenshots for every section top/bottom are not observed by host fixture measurement.

Why unavailable: Host fixtures reproduce symbolic widget structure and layout contracts, while native widget implementation and framebuffer rendering require a running emulator or vehicle.

Closure evidence: Root repeats the complete Settings tab screenshot comparison after installing the coherent kit; inspect every section in both languages and themes, keep the component originals immutable, and retain physical-vehicle acceptance separately.

### Unverified: Live content-sized Qinggan actions

Maps: Requirement `Qinggan action buttons measure translated content`; Scenarios `A short caption retains the native default size`, `A translated caption exceeds the inherited fixed slot`, and `Two translated editor actions exceed the row width`.

Unavailable observation: Actual OEM action-background padding, translated caption pixels and native editor action layout are not observed by the framework widget fixture.

Why unavailable: Host Android measurement checks use OEM-shaped source fixtures; the exact native widget rendering requires the running target application.

Closure evidence: Root compares the final Settings Uninstall action and translated editor actions after installing the coherent kit, retaining full captions, clicks and status screenshots.

Supporting measurement regression: `ActionButtonContentTest.sourceDefaultPaddingAddsMeasuredSpaceForEnglishRussianAndChinese` measures EN/RU/ZH caption width including both source-derived horizontal insets and retains asymmetric OEM vertical padding. The shared adapter applies these defaults to section and editor buttons.

### Unverified: Live Settings mutation feedback

Maps: Requirement `Unconfirmed Settings changes retain checkbox input and show retry feedback`; Scenarios `A current mutation expires or its receipt cannot be accepted`, `Submission fails or repeats an input already awaiting its result`, and `A fresh retry receives a current acknowledgement`. Unavailable observation: Actual target Settings feedback for controlled daemon/pipe failures, delayed or missing Saved receipts, invalid receipts and successful retry, with EN/RU/ZH screenshots, retained checkbox input, confirmed startup selection and unchanged section content. Why unavailable: Host regressions use the existing native boundary and monotonic clock seams and cannot attest the real injected process or its daemon transport. Closure evidence: The complete runtime fault acceptance run on the coherent source-bound kit, including the actual no-acknowledgement policy-rejection case; host results do not remove that obligation.

### Unverified: Live Settings mutation publication progress

Maps: Requirement `Settings publication progresses without the rendering host monitor`; Scenario `Publication arrives while the rendering host monitor is held`. Unavailable observation: Concurrent real target main-thread rendering and JNI/daemon-confirmed publication with responsive Settings and correctly fenced teardown. Why unavailable: The deterministic held-monitor host regression proves the production lock boundary but does not observe target thread scheduling or the OEM process. Closure evidence: Source-bound runtime acceptance with responsive controls during failure/retry/acknowledgement and clean host teardown; vehicle acceptance remains separate.
