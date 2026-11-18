## ADDED Requirements

### Requirement: Unknown phone date locales use the admitted OEM English path

For the paired legacy BluetoothPhone call-list and matching adapters, the optional phone date correction SHALL resolve actual formatter, converter, locale-reader and adapter signatures and verify bounded OEM formatter behavior before hooking. A paired native setLocale shape that already chooses English SHALL remain unhooked; mixed or unsupported shapes SHALL leave core number and contact functions active without claiming date support. For an actual non-Chinese, non-English context locale and valid supported timestamp/reference grammar, the correction SHALL delegate the unchanged timestamp and Context to the OEM English formatter with the same cached reference dates converted through the OEM converter. It SHALL NOT substitute now, change the system/default locale, force Russian or create translated resource text. Chinese, English, null context and malformed dates SHALL retain the original path. Stop, replaced lifecycle or optional formatter failure SHALL prevent a replacement while preserving the core phone and OEM path. This correction SHALL NOT establish resource-overlay or full multimedia localization readiness.

#### Scenario: Unknown locale reaches the legacy date formatter

- **WHEN** the actual context language is unknown and timestamp/reference dates are supported
- **THEN** the OEM English formatter receives the original timestamp, Context and equivalent cached dates

#### Scenario: Existing native language behavior remains

- **WHEN** the locale is Chinese or English, or both adapters expose native setLocale
- **THEN** original behavior remains without a blind shared date patch

#### Scenario: Date data or lifecycle cannot authorize replacement

- **WHEN** dates are malformed, an OEM formatter fails or stop supersedes the callback
- **THEN** the original path remains and core phone functionality is not disabled

#### Scenario: Optional date dependency is unavailable

- **WHEN** the optional date adapter has an unavailable transitive dependency
- **THEN** core number and contact hooks remain active and the date capability is not claimed

# Gate: ./gradlew :test --tests 'ru.voboost.agents.phone.PhoneDateFallbackTest.unknownLanguageDelegatesSameTimestampContextAndCachedReferenceDates'

Gate contract: Maps: Requirement `Unknown phone date locales use the admitted OEM English path`; Scenario `Unknown locale reaches the legacy date formatter`. Preconditions: Synthetic retained-shape OEM classes, observed unknown-language getter and historic cached references. Observable result: Same timestamp/Context and equivalent cached dates reach the OEM English path without changing default locale. Evidence boundary: Host delegation only, not actual Android resources or rendered dates.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.phone.PhoneDateFallbackTest.chineseEnglishAndNullContextRetainOriginalWithoutEnglishDelegation'

Gate contract: Maps: Requirement `Unknown phone date locales use the admitted OEM English path`; Scenario `Existing native language behavior remains`. Preconditions: Host EN/ZH/null inputs. Observable result: No English delegation or override. Evidence boundary: Host branch admission.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.phone.PhoneDateFallbackTest.nativeSetLocalePairInstallsNoDateCorrectionAndMixedShapesReject'

Gate contract: Maps: Requirement `Unknown phone date locales use the admitted OEM English path`; Scenario `Existing native language behavior remains`. Preconditions: Paired native, mixed and invalid adapter signature fixtures. Observable result: Native pair yields no correction; mixed/invalid signatures reject. Evidence boundary: Host structural capability selection, not A11 device execution.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.phone.PhoneDateFallbackTest.malformedTimestampAndReferenceDatesNeverReachEnglishFormatter'

Gate contract: Maps: Requirement `Unknown phone date locales use the admitted OEM English path`; Scenario `Date data or lifecycle cannot authorize replacement`. Preconditions: Null, malformed, invalid Gregorian/leap dates and invalid time fields. Observable result: Original path and zero English calls for invalid inputs; valid leap day admits. Evidence boundary: Host input validation.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.phone.PhoneDateFallbackTest.formatterFailureAndStopDuringDelegationRetainOriginal'

Gate contract: Maps: Requirement `Unknown phone date locales use the admitted OEM English path`; Scenario `Date data or lifecycle cannot authorize replacement`. Preconditions: Production hook facade with OEM fixture failure and stop during delegation. Observable result: Original formatter result, no stale replacement, core lifecycle cleanup preserved. Evidence boundary: Host callbacks, not native LSPlant or vehicle behavior.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.phone.PhoneAgentTest.missingOptionalDateDependencyDoesNotDisableCorePhone'

Gate contract: Maps: Requirement `Unknown phone date locales use the admitted OEM English path`; Scenario `Optional date dependency is unavailable`. Preconditions: The actual PhoneAgent lifecycle uses a loader that throws NoClassDefFoundError only for the optional date adapter. Observable result: Five core hooks remain installed, a complete number is preserved and cleanup succeeds. Evidence boundary: Host lifecycle and real optional capability boundary; no native installation claim.

# Unverified: Phone date fallback vehicle rendering

## Unverified

### Unverified: Phone date fallback vehicle rendering

Maps: Requirement `Unknown phone date locales use the admitted OEM English path`; all scenarios. Missing evidence: Native hook invocation and actual main-package call-list/matching dates, today/yesterday resources, EN/ZH preservation and disable/reboot on an authorized A9/A11 host. Host fixture paths do not prove target Resources or UI refresh; the separate AAR phone card is not corrected.
