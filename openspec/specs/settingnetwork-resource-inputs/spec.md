# Network settings resource inputs

## Purpose

Preserve complete source data for the actual network settings resource owner without implying runtime admission.

## Requirements

### Requirement: Network settings source inputs preserve actual owner contracts

The source datasets SHALL account for every eligible resource of the actual network settings owner using reviewed Russian or actual English/source-data fallback. Resource types, names, attributes, format arguments, array item multiplicity/order and protocol data identities SHALL remain source faithful. A locale-qualified directory name SHALL NOT establish the language of its contents.

#### Scenario: Qualified English values contain another language

- **WHEN** an existing English-qualified array contains non-English prose
- **THEN** generation requires source-meaning completion rather than treating it as English fallback

#### Scenario: A donor changes an argument or data identity

- **WHEN** a donor adds or changes a format argument or protocol data value
- **THEN** validation rejects it instead of silently changing the resource contract

# Unverified: Network source dataset acceptance

## Unverified

### Unverified: Network source dataset acceptance

Maps: Requirement `Network settings source inputs preserve actual owner contracts`; both scenarios. Local source accounting, five negative contract cases, compiled resource values and independent review passed for both actual owner datasets. A durable repository test selector for these owner-specific source fixtures is not registered in this data-only increment; executable Java validation remains in the retained project work overlay and its timestamped handoff. Closing this evidence gap requires integrating those fixture checks into the existing host test graph. Local validation does not establish installation, locale refresh, reboot or reversibility.
