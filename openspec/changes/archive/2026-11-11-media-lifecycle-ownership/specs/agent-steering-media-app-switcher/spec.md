## ADDED Requirements

### Requirement: Each star press uses the current shared selection

The switcher SHALL read shared selection before each owned star press. A durable changed package or clear SHALL replace the cursor; temporary state unavailability SHALL retain the local cursor.

#### Scenario: Media selection changes after switcher startup

- **WHEN** media-apps selects a different package or clears the durable selection after switcher startup
- **THEN** the next star press advances from that current selection or the first entry after clear

Supporting host command: `./gradlew :stubs:extra-oem:testReleaseUnitTest -PoemFamily=keys -PoemProfile=free11-ru-rc1 -PoemProfileSdk=30 --tests 'com.qinggan.keymanager.service.sinks.SteeringMediaSessionOemChainTest.starUsesCurrentSharedSelectionAndDurableClearAfterStartup'`

Supporting evidence: Maps: Requirement `Each star press uses the current shared selection`; Scenario `Media selection changes after switcher startup`. Preconditions: The production switcher uses retained OEM translate hooks, real host package discovery and a synthetic shared-state backend. Observable result: Post-start selection and clear each change the next launched package. Evidence boundary: Host production callback and launch activity selection; daemon JNI and physical steering buttons remain unverified.

# Unverified: Switcher shared-state target integration


## Unverified

### Unverified: Switcher shared-state target integration

Maps: Requirement `Each star press uses the current shared selection`; Scenario `Media selection changes after switcher startup`. Unavailable observation: The supporting host fixture drives the production translator callback with a synthetic shared-state backend. Actual daemon JNI state delivery and physical steering buttons require a supported target; the fixture command lacks a canonical root gate entry point.
