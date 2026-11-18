## ADDED Requirements

### Requirement: SystemUI source inputs preserve actual owner contracts

The datasets SHALL account for every eligible resource in the actual SystemUI owner on each source profile. Selected Russian and source-meaning English SHALL preserve resource names, types, attributes, format arguments and references. Font family names and status-bar component identity SHALL remain unchanged. A qualified English directory SHALL NOT establish the language or meaning of its contents. A native language self-name SHALL remain unchanged.

#### Scenario: English-qualified content is Chinese

- **WHEN** an English-qualified source value contains Chinese prose
- **THEN** the dataset supplies English from reviewed source meaning rather than silently calling the Chinese value English

#### Scenario: A donor drops an important restriction

- **WHEN** an over-temperature source specifies both voice-output and touch restrictions
- **THEN** the Russian selection preserves both restrictions rather than replacing them with a vague multimedia limitation

#### Scenario: A source identifier is not UI prose

- **WHEN** a font family, component class or source symbolic value is encountered
- **THEN** it remains included with its exact identity and explicit data classification

# Unverified: SystemUI runtime acceptance

## Unverified

### Unverified: SystemUI runtime acceptance

Maps: Requirement `SystemUI source inputs preserve actual owner contracts`; all scenarios. Source/host and compiled-data checks do not establish runtime registration, resource admission, SystemUI refresh, reversibility, persistence, accessibility or vehicle behavior. A11 retained decompiled source is not an original APK witness.
