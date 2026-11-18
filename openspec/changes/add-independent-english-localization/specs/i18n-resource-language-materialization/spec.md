## MODIFIED Requirements

### Requirement: Resource artifacts include only reviewed language qualifiers

The resource builder SHALL preserve the Russian owner's reviewed values-ru, including English fallback within that configuration, and SHALL NOT emit a full values-en dictionary for RU. It SHALL generate the independent English owner's values-en only for prepared corrections to Chinese leftovers in effective native English. Already English native wording and English leaves of mixed resources SHALL remain unchanged. Both owners SHALL have distinct artifact and overlay identities. No generated artifact SHALL contain a default or Chinese qualifier. Empty English deltas SHALL NOT generate dummy artifacts. Missing English, unequal source key inventories and incompatible source types or format contracts SHALL fail before invoking the resource compiler.

#### Scenario: English and Russian configurations are compiled

- **WHEN** a complete owner provides reviewed English and Russian resources
- **THEN** the Russian APK retains its values-ru and the independent English APK contains only the native English correction delta
- **AND** neither APK contains a default or Chinese configuration

#### Scenario: English input is incomplete or incompatible

- **WHEN** English is missing, has missing or extra keys, or changes a source type or format contract
- **THEN** the builder rejects the input before running the compiler

# Unverified: Resource builder durable gate registration
