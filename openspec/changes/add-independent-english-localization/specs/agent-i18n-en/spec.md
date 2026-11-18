## ADDED Requirements

### Requirement: English localization is an independent resource capability

The English agent SHALL use only the declared English resource owner tuples and existing signed resource admission to complement Chinese leftovers in native English. It SHALL NOT replace already English native wording with the prepared full dictionary. Exact overlay admission SHALL check an unoverlaid native English baseline, retain already English leaves in mixed resources and remain local to its resource owner. A restart SHALL NOT treat the agent's own applied correction as the original native baseline. It SHALL remain independently enabled alongside Russian. Enabling either language agent SHALL NOT choose a system locale. English cleanup SHALL revoke only English resources and observations without changing the selected locale or Russian capability. Both disabled SHALL retain native English and Chinese. English SHALL NOT force the locale of launched applications.

#### Scenario: English is enabled without Russian

- **WHEN** a compatible English correction delta is admitted for its exact owner
- **THEN** English support is ready independently of the Russian picker or provider
- **AND** activation preserves the selected system locale

#### Scenario: Both language capabilities are enabled

- **WHEN** Russian and English have separate admitted resource identities
- **THEN** each owns its probes, observations and cleanup
- **AND** disabling English preserves Russian and the selected locale

#### Scenario: Setting has no prepared resource delta

- **WHEN** the English agent receives handler-only configuration in the Setting process
- **THEN** it reports handler readiness without claiming resource admission or changing the selected system locale

# Unverified: Independent English runtime admission

### Requirement: Selected locale governs the shared OEM language entry

The exact Settings locale entry guard SHALL retain valid selected Chinese and English requests, use Russian followed by English only while Russian is admitted, and use English for an unsupported request instead of the OEM Chinese fallback. Concurrent language agents SHALL share one hook owner for each guarded method. Registration alone SHALL NOT invoke a system locale setter. Removing one capability SHALL retain the other's hook authority. The guard SHALL NOT change Launcher application locale policy.

#### Scenario: A selected known locale reaches the OEM entry

- **WHEN** a request selects Chinese, English or admitted Russian
- **THEN** the selected language is preserved and Russian retains English fallback

#### Scenario: An unsupported locale reaches the OEM entry

- **WHEN** at least one admitted language capability observes an unsupported request
- **THEN** that entry resolves to English instead of Chinese

# Unverified: OEM selected locale runtime admission

## Unverified

### Unverified: Independent English runtime admission

Maps: Requirement `English localization is an independent resource capability`; both scenarios. Exact host lifecycle and signed delivery tests will be recorded after implementation. Actual A9/A11 OMS, ordinary and skin Resources, restart and cleanup need the delivered artifact after the current independent PW/FEV acceptance.

### Unverified: OEM selected locale runtime admission

Maps: Requirement `Selected locale governs the shared OEM language entry`; both scenarios. Reflection probes and bounded host hook tests cannot establish actual Binder configuration delivery or rendered OEM behavior. Actual A9/A11 Settings entry and affected owner rendering are required after the agreed source cut.
