## MODIFIED Requirements

### Requirement: Resource localization executes in its exact owner

The Russian language agent SHALL admit only the explicit Settings, Launcher and VehicleSetting resource variant tuples. Each preflight batch SHALL contain at most two distinct variants of the same resource owner, generation and probe revision. The executor SHALL reject a candidate whose target package differs from its actual process context. Launcher and VehicleSetting SHALL use only resource capability and readback operations; Settings language controls and global locale publication SHALL remain exclusive to Settings. Supporting a role in Java SHALL NOT register missing resource artifacts or add a target to the signed delivery declaration.

#### Scenario: A resource-only request is bound to its own process

- **WHEN** a complete Launcher or VehicleSetting variant is supplied in its exact process
- **THEN** the executor uses its own Resources without resolving Settings language controls

#### Scenario: A resource request crosses owner authority

- **WHEN** a batch mixes owner variants or a request targets another process
- **THEN** admission fails before resource mutation or language control installation

# Unverified: Multi-owner source and delivery acceptance

## ADDED Requirements

### Requirement: VehicleSetting capability probes do not imply localization readiness

VehicleSetting source admission SHALL require its activity configuration callback, supported active-fragment routing shape, fragment language callbacks and dialog refresh capabilities. Compatibility SHALL depend on actual methods, fields and resources rather than an Android version number. The English fallback probe SHALL compare bounded observed English and unsupported-locale string samples against explicit source-supported English values. A successful sample probe SHALL NOT publish Russian availability, acknowledge a complete resource owner or assert all unsupported text is English. Full Russian resource admission SHALL retain the existing authenticated payload, full typed contract and readback requirements.

#### Scenario: A supported refresh shape is available

- **WHEN** the activity uses either retained integer routing or floating routing with its Energy callback
- **THEN** capability probes accept only the matching callback and field shapes

#### Scenario: Unknown language resolves to Chinese or another unverified sample

- **WHEN** an unsupported-locale resource sample differs from the supported English value or English context
- **THEN** fallback capability is unavailable without changing process locale or installing language hooks

# Unverified: VehicleSetting inactive role and fallback acceptance

## Unverified

### Unverified: Multi-owner source and delivery acceptance

Maps: Requirement `Resource localization executes in its exact owner`; both scenarios. Missing evidence: final signed source closure, independent native delivery and actual locale transitions. VehicleSetting remains undeclared while its Java role is prepared. Existing Settings own admission remains independent from other owner readiness; full-scope readiness is a separate native observation. No complete multimedia readiness is asserted.

### Unverified: VehicleSetting inactive role and fallback acceptance

Maps: Requirement `VehicleSetting capability probes do not imply localization readiness`; both scenarios. Source evidence: the focused Java suite passed 64 tests, including nine VehicleSetting admission, callback, routing and raw unsupported-locale sample regressions. Actual A9/A11 activity, active tab and open-dialog refresh remain unverified. Closure requires a separately authorized delivered guest cycle; no new target or six-profile delivery registration is implied.
