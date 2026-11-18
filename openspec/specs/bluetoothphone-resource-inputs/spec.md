# Bluetooth phone source inputs

## Purpose

Preserve complete actual Bluetooth phone resource source data without runtime admission.

## Requirements

### Requirement: Bluetooth phone source inputs preserve complete resource contracts

The two Bluetooth phone source datasets SHALL account for every eligible resource using reviewed Russian or exact source-data preservation and actual English fallback. Resource names, attributes, format arguments and protocol identifiers SHALL remain source faithful. Missing English-qualified entries SHALL NOT imply missing English when the actual base text is English.

#### Scenario: Actual English exists only in base resources

- **WHEN** the eligible resource has English base text and no English-qualified entry
- **THEN** source completion retains that actual English rather than inventing a translation gap

#### Scenario: Donor meaning differs from actual source

- **WHEN** a same-key donor changes call state, action or placeholder meaning
- **THEN** source preparation corrects or rejects that candidate before dataset acceptance

# Unverified: Bluetooth phone source dataset acceptance

## Unverified

### Unverified: Bluetooth phone source dataset acceptance

Maps: Requirement `Bluetooth phone source inputs preserve complete resource contracts`; both scenarios. Owner-specific actual-source and compiled checks are prepared in a retained Java work overlay because this data-only increment does not register Gradle/runtime owners. A durable repository test selector is not registered. This gap requires integrating the finite fixture into the existing host graph; source/compiled checks do not establish installation, locale refresh, calling or reversibility.
