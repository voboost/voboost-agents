## ADDED Requirements

### Requirement: Media resource inputs preserve complete owner and plural contracts

Media source datasets SHALL account for every eligible owner resource using reviewed Russian or explicit actual English/source-data fallback. Resource identities, attributes, references, typed data and source meaning SHALL remain intact. Russian plural quantities MAY extend the English quantity set only with valid quantity-specific format arguments and the required other quantity.

#### Scenario: Media badge plural has language-specific quantities

- **WHEN** Russian plural data adds few or many forms to the actual badge resource
- **THEN** all quantities retain the numeric argument and the other form remains present

#### Scenario: Source fallback contains a data alias

- **WHEN** an owner resource is an unresolved alias or typed data value
- **THEN** its identity remains source faithful rather than being discarded or translated by its name

# Unverified: Media source dataset verification

## Unverified

### Unverified: Media source dataset verification

Maps: Requirement `Media resource inputs preserve complete owner and plural contracts`; both scenarios. Source datasets and compiled payloads are not yet generated. Closure needs complete host source/ledger checks, actual compiled quantity/value readback, negative fixtures and independent review. Runtime localization, service-process coverage and reversibility require separate acceptance.
