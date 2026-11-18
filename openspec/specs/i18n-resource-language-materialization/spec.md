# Resource language materialization

## Purpose

Compile reviewed English and Russian owner inputs without replacing OEM default or Chinese resources.

## Requirements

### Requirement: Resource artifacts include only reviewed language qualifiers

The resource builder SHALL preserve the Russian owner's reviewed values-ru, including its materialized untranslated English fallback, without publishing a full values-en dictionary. The independent English owner's values-en SHALL contain only reviewed corrections to resolved native English values that remain Chinese. Native English wording SHALL remain unchanged even when it differs from the prepared dictionary. Mixed arrays and plurals SHALL preserve their already English leaves; an unsupported or incompatible source form SHALL be excluded explicitly. Both owners SHALL have distinct artifact and overlay identities. No generated artifact SHALL contain a default or Chinese qualifier.

#### Scenario: English and Russian configurations are compiled

- **WHEN** a complete owner provides reviewed English and Russian resources
- **THEN** the Russian APK retains its exact Russian-qualified values and materialized English fallback
- **AND** the English APK contains only the Chinese-leftover delta with native English leaves preserved
- **AND** neither APK contains a default or Chinese configuration

#### Scenario: English input is incomplete or incompatible

- **WHEN** a candidate correction is missing or changes a source type or format contract
- **THEN** that unsafe resource is rejected before running the compiler

#### Scenario: Native English differs from the prepared dictionary

- **WHEN** a resolved native English value already has English text and the dictionary uses different wording
- **THEN** the native wording remains unchanged and no replacement for that leaf is generated

# Unverified: Resource builder durable gate registration

Gate contract: Maps: Requirement `Resource artifacts include only reviewed language qualifiers`, Scenario `English and Russian configurations are compiled`. Preconditions: a code-free actual source fixture and the retained Android compiler. Observable result: actual compiled EN/RU configuration values match inputs and the RU-only baseline; no default or Chinese configuration exists. Evidence boundary: host actual resource compilation, not device language selection.

```sh
./gradlew testI18nResources --tests 'ru.voboost.i18n.I18nEnglishBuildTest.compiledEnglishAndRussianPreserveRussianOnlyValues'
```

# Unverified: Resource builder durable gate registration

Gate contract: Maps: Requirement `Resource artifacts include only reviewed language qualifiers`, Scenario `English input is incomplete or incompatible`. Preconditions: missing input, unequal inventories, changed type and changed format fixtures. Observable result: every fixture returns the specific validation failure before compiler invocation. Evidence boundary: finite Java builder input admission.

```sh
./gradlew testI18nResources --tests 'ru.voboost.i18n.I18nEnglishBuildTest.invalidEnglishRejectedBeforeCompiler'
```

## Unverified

### Unverified: Resource builder durable gate registration

Maps: Requirement `Resource artifacts include only reviewed language qualifiers`; both scenarios. The two named build-tool tests above use the existing testI18nResources source set. The current repository OpenSpec gate parser accepts production :test selectors or a fixed set of dedicated tasks; it does not admit these build-tool selectors. Registering their durable gate requires a coordinated build-graph change. The commands above describe local implementation verification, not an already registered repository gate. Device language selection and runtime admission remain separate.
