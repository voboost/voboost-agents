# Media resource inputs

## Purpose

Complete source data for the actual media resource owner without implying runtime admission.

## Requirements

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

Maps: Requirement `Media resource inputs preserve complete owner and plural contracts`; both scenarios. Local full source/ledger accounting, all compiled values and four Russian plural quantities, five negative cases and independent review passed for both datasets. A durable repository test selector for these owner-specific fixtures is not registered in this data-only increment; executable Java checks remain in the retained project overlay. Closing this gap requires integrating those checks into the existing host test graph. Runtime localization, service-process coverage and reversibility require separate acceptance.
