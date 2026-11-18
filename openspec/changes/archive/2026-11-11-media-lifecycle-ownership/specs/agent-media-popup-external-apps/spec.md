## ADDED Requirements

### Requirement: Late enable reuses the existing stock media client

The agent SHALL resolve exactly one initialized media client from the existing IslandCenter singleton on the main thread and retain the init hook for early startup. It SHALL reject missing or ambiguous required methods, fields and stock placeholder resources before mutation.

#### Scenario: The client initialized before enable

- **WHEN** the stock singleton already owns an initialized media client
- **THEN** late enable captures that instance and renders into its existing views

Supporting host command: `./gradlew :stubs:extra-oem:testReleaseUnitTest -PoemFamily=island -PoemProfile=free09-cn-603 -PoemProfileSdk=28 --tests 'com.pateo.voyah.mediaLand.isLand.view.MediaPopupOemChainTest.lateEnableCapturesInitializedSingletonAndNoArtworkRestoresStockPlaceholder'`

Supporting evidence: Maps: Requirement `Late enable reuses the existing stock media client`; Scenario `The client initialized before enable`. Preconditions: The retained singleton fixture owns an initialized client before production agent start. Observable result: Main-thread lookup captures that client and explicit production render updates its views. Evidence boundary: Host fixture and render path; native hooks and device media-session authority remain unverified.

# Unverified: Popup existing-client target integration

### Requirement: Stock takeover requires an actual attached media update

The agent SHALL relinquish external hide ownership only for a successful stock attach of its media item or a successful stock UI update of the currently attached item. Empty or duplicate OEM requests SHALL retain the external hide. External renders SHALL NOT identify their own attach as stock takeover.

#### Scenario: Empty and duplicate requests do not show stock content

- **WHEN** the external popup is owned and OEM receives empty or duplicate requests
- **THEN** its pending external hide still detaches once, while a later actual stock update cancels external stop-detach

Supporting host command: `./gradlew :stubs:extra-oem:testReleaseUnitTest -PoemFamily=island -PoemProfile=free09-cn-603 -PoemProfileSdk=28 --tests 'com.pateo.voyah.mediaLand.isLand.view.MediaPopupOemChainTest.duplicateAndEmptyOemRequestsKeepExternalHideWhileActualUpdateYields'`

Supporting evidence: Maps: Requirement `Stock takeover requires an actual attached media update`; Scenario `Empty and duplicate requests do not show stock content`. Preconditions: The production external popup rendered into the retained client fixture. Observable result: No-op OEM requests retain exactly one delayed detach; a manually driven native-hook callback after actual current-item update relinquishes ownership. Evidence boundary: Host callback driving replaces LSPlant call-site rewriting; actual device hook composition remains unverified.

# Unverified: Popup takeover target integration

### Requirement: Every render replaces stock artwork

Each render SHALL assign its current bitmap or the symbolic stock `medialand_icon` resource when artwork is missing. It SHALL NOT retain the previous track bitmap.

#### Scenario: A track without artwork follows a track with artwork

- **WHEN** two production renders supply a bitmap and then no bitmap
- **THEN** the same stock ImageView changes from that bitmap to the stock placeholder

Supporting host command: `./gradlew :stubs:extra-oem:testReleaseUnitTest -PoemFamily=island -PoemProfile=free09-cn-603 -PoemProfileSdk=28 --tests 'com.pateo.voyah.mediaLand.isLand.view.MediaPopupOemChainTest.lateEnableCapturesInitializedSingletonAndNoArtworkRestoresStockPlaceholder'`

Supporting evidence: Maps: Requirement `Every render replaces stock artwork`; Scenario `A track without artwork follows a track with artwork`. Preconditions: Production render uses one captured fixture client. Observable result: Its ImageView first contains the supplied bitmap and then the resolved stock placeholder resource. Evidence boundary: Host Android view behavior; vehicle appearance remains unverified.

# Unverified: Popup artwork target integration


## Unverified

### Unverified: Popup existing-client target integration

Maps: Requirement `Late enable reuses the existing stock media client`; Scenario `The client initialized before enable`. Unavailable observation: Native hook execution and singleton discovery on a supported Android host require target runtime evidence. The fixture command directly checks host behavior but has no canonical root gate entry point.

### Unverified: Popup takeover target integration

Maps: Requirement `Stock takeover requires an actual attached media update`; Scenario `Empty and duplicate requests do not show stock content`. Unavailable observation: LSPlant call-site rewriting and actual OEM nested update/attach execution require a supported target. Host callbacks are driven explicitly, and the canonical root gate runner does not accept the fixture command.

### Unverified: Popup artwork target integration

Maps: Requirement `Every render replaces stock artwork`; Scenario `A track without artwork follows a track with artwork`. Unavailable observation: Appearance in the actual OEM island and resource ownership on a supported target require runtime evidence. Host ImageView checks are available through the supporting fixture command, outside the canonical root gate runner.
