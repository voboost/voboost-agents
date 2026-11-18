## ADDED Requirements

### Requirement: Resource artifacts include only reviewed language qualifiers

The resource builder SHALL package each complete reviewed owner English input in values-en and preserve its Russian input in values-ru. It SHALL NOT create a default or Chinese qualifier. Missing English, unequal key inventories and incompatible types or format contracts SHALL fail before invoking the resource compiler.

#### Scenario: English and Russian configurations are compiled

- **WHEN** a complete owner provides reviewed English and Russian resources
- **THEN** the compiled APK contains their exact language-qualified values and the Russian values remain equal to a Russian-only compilation
- **AND** the APK contains no default or Chinese resource configuration

#### Scenario: English input is incomplete or incompatible

- **WHEN** English is missing, has missing or extra keys, or changes a type or format contract
- **THEN** the builder rejects the input before running the compiler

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
