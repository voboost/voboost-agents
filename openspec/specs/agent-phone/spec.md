# Agent Phone specification

## Purpose

Preserve Bluetooth numbers and separators between structured contact name components at the upstream producer.

## Requirements

### Requirement: Number preservation

The phone agent SHALL preserve all characters of imported numbers except leading and trailing ASCII whitespace, including international prefixes, leading zeros and interior separators. Null input SHALL yield an empty string.

#### Scenario: Imported number is normalized

- **WHEN** a supported phone normalizer receives a number
- **THEN** its replacement preserves the complete number after outer trim

# Gate: ./gradlew :test --tests 'ru.voboost.agents.phone.PhoneAgentTest.preservesFullNumbers'

Gate contract: Maps: Number preservation / Imported number is normalized. Preconditions: synthetic strings enter the production transform. Observable result: prefixes and interior separators remain. Evidence boundary: host transform only.

### Requirement: Caller matching preserves display values

After stock matching returns false, the phone agent SHALL compare compatibility keys for contacts and both call-log namespaces without changing stored or displayed numbers. Keys SHALL remove spaces, hyphens, a leading plus and the stock leading 86 prefix; empty input SHALL NOT match.

#### Scenario: Full imported number has formatting absent in the incoming number

- **WHEN** contact or call-log storage retains a prefix and interior separators
- **THEN** the incoming equivalent matches while storage remains unchanged and unrelated or empty input does not match

# Gate: ./gradlew :test --tests 'ru.voboost.agents.phone.PhoneAgentTest.preservedDisplayNumbersStillMatchIncomingCanonicalNumbers'

Gate contract: Maps: Caller matching preserves display values / Full imported number has formatting absent in the incoming number. Preconditions: synthetic contact and both call-log fixtures pass through production callbacks. Observable result: equivalent inputs match, unrelated and empty contact inputs do not match, and all stored strings remain intact. Evidence boundary: host callbacks with synthetic OEM fixtures, not physical caller lookup.

### Requirement: Structured name spacing

The phone agent SHALL compose only a five-component structured N value. Nonempty non-Chinese given, middle and family components SHALL be separated by one space, preserving interior component text. The OEM Chinese order and malformed-input null result SHALL remain. Flattened names SHALL NOT be segmented.

#### Scenario: Structured contact name reaches the formatter

- **WHEN** a five-component structured name contains separated given and family components
- **THEN** non-Chinese components retain separators and Chinese components retain OEM order

# Gate: ./gradlew :test --tests 'ru.voboost.agents.phone.PhoneAgentTest.formatsStructuredNamesWithoutGuessing'

Gate contract: Maps: Structured name spacing / Structured contact name reaches the formatter. Preconditions: synthetic structured values enter the production transform. Observable result: exact expected strings and malformed null results. Evidence boundary: host transform only; FN is unavailable at this seam.

### Requirement: Fail-closed phone lifecycle

The agent SHALL resolve every required descriptor before installing a hook, roll back installed hooks on startup failure, retain failed cleanup handles for retry, and reject unsupported hosts. Stopping SHALL fence scheduled resynchronization. Name hooks SHALL bind only a unique private instance String(String) converter in the verified Brt owner structure, never an arbitrary flattened display-name consumer.

#### Scenario: Complete target capability is missing

- **WHEN** a required member is absent or the name converter is ambiguous
- **THEN** activation fails before partial mutation

# Unverified: Phone runtime integration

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

### Requirement: Free A11 structured-name producer

On the supported Free A11 Barrot shape, the agent SHALL preserve explicit formatted FN values and OEM CJK handling. When FN is absent, it SHALL join nonempty structured prefix, given, middle, family and suffix with spaces without splitting flattened names. The A11 shape SHALL be resolved separately from the A9 converter; an invalid existing A9 shape SHALL fail closed.

#### Scenario: A11 provides separate Cyrillic name fields

- **WHEN** the A11 producer supplies separate given and family fields without FN
- **THEN** the result contains a separator and explicit FN remains untouched

# Gate: ./gradlew :test --tests 'ru.voboost.agents.phone.PhoneVcardNameTestUnit.resolvesA11ProducerAndReadsStructuredComponents'

Gate contract: Host-only synthetic A11 reflection descriptors and structured values; does not establish firmware bytecode equivalence, Bluetooth transport, physical import or QNX propagation.

## Unverified

### Unverified: Phone runtime integration

Affected: Fail-closed phone lifecycle / Complete target capability is missing, and real import and display propagation beyond host transforms. Exact Free 6.0.3 Bluetooth VDEX and active cluster producer have not been recovered in this task. Live structural capability probes prevent unsupported descriptors from being hooked, but do not prove physical PBAP or vehicle display behavior. A supported physical Android host and vehicle with synthetic contacts are needed for import, lookup, popup, phone-card, cluster, reconnect, disable and reboot acceptance. Correcting the Android producer is the candidate path; there is no QNX module.

### Unverified: Phone date fallback vehicle rendering

Maps: Requirement `Unknown phone date locales use the admitted OEM English path`; all scenarios. Missing evidence: Native hook invocation and actual main-package call-list/matching dates, today/yesterday resources, EN/ZH preservation and disable/reboot on an authorized A9/A11 host. Host fixture paths do not prove target Resources or UI refresh; the separate AAR phone card is not corrected.
