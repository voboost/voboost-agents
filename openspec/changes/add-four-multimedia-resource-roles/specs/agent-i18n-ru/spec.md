## MODIFIED Requirements

### Requirement: Resource localization executes in its exact owner

The Russian language agent SHALL admit only the explicit Settings, Launcher, VehicleSetting, SettingNetwork, SystemUI, BluetoothPhone and Media resource variant tuples. Each preflight batch SHALL contain at most two distinct variants of the same resource owner, generation and probe revision. The executor SHALL reject a candidate whose target package differs from its actual process context. Resource-only owners SHALL NOT install Settings controls or publish global locale. Supporting a Java role SHALL NOT register missing artifacts or add a target to signed delivery. SystemUI locale and outside-air quality prefix helpers SHALL run only in their exact owner and release their own lifecycle state on stop.

#### Scenario: A resource-only request is bound to its own process

- **WHEN** an explicit resource-only variant is supplied in its exact process
- **THEN** the executor uses only its owner Resources and capability callbacks

#### Scenario: A resource request crosses owner authority

- **WHEN** a batch mixes owner variants or a request targets another process
- **THEN** admission fails before resource mutation or language control installation

# Unverified: Multi-owner source and delivery acceptance

## ADDED Requirements

### Requirement: Outside-air quality prefix localization preserves the OEM result

The SystemUI helper SHALL observe only the exact outside-air quality update method and its declared text field. While active with actual Russian owner configuration, it SHALL replace only the exact known hardcoded prefix and retain the original suffix, spans, color and visibility. It SHALL NOT infer a new sensor value or replace generic text APIs. Stop SHALL revoke authority, replay only the last observed integer input through the OEM method and release hooks; incomplete restoration SHALL require restart.

#### Scenario: A confirmed outside-air update has the known prefix

- **WHEN** the OEM method succeeds with nonnegative input and the active owner configuration is Russian
- **THEN** only the known prefix is localized and the OEM suffix and rendering state remain intact

#### Scenario: Stop or an unsupported update cannot gain translation authority

- **WHEN** cleanup begins, input is hidden or the original prefix is unknown
- **THEN** no replacement sensor input or generic text mutation occurs

# Unverified: Outside-air prefix and owner lifecycle acceptance

### Requirement: English owner observation is not manufactured locale proof

An English semantic witness SHALL read the actual owner configuration and Resources without creating an English configuration context. It SHALL reject a non-English actual configuration or mismatched source-supported samples. That witness alone SHALL NOT prove an unknown language entry was canonicalized, whole-owner English coverage or complete multimedia readiness. Effective unknown-to-English acceptance SHALL also require the Settings entry, actual system English readback and owner configuration delivery.

#### Scenario: An owner is actually English

- **WHEN** its actual configuration is English and its source-supported resource samples match
- **THEN** the bounded owner observation succeeds without asserting the missing system-entry sequence

#### Scenario: A manufactured English view hides unknown owner state

- **WHEN** the actual owner remains in another locale
- **THEN** a bounded English observation cannot pass by constructing a different resource context

# Unverified: Effective unknown-language acceptance

## Unverified

### Unverified: Multi-owner source and delivery acceptance

Maps: Requirement `Resource localization executes in its exact owner`; both scenarios. Four new roles remain undeclared until all reviewed data and native owner delivery are available. Source capability tests do not prove signed full closure, actual locale transitions or all activity, dialog and remote-process UI refresh. Settings retains own admission independently from aggregate multimedia observation.

### Unverified: Outside-air prefix and owner lifecycle acceptance

Maps: Requirement `Outside-air quality prefix localization preserves the OEM result`; both scenarios. Focused source tests and actual OEM guest rendering, spans, quality levels and disable restoration are required. Existing late-injected views need a real observed update; no synthetic value or immediate UI proof is supplied.

### Unverified: Effective unknown-language acceptance

Maps: Requirement `English owner observation is not manufactured locale proof`; both scenarios. A separately coordinated Settings capability repair and actual entry-to-system-to-owner English witness are required. Original raw unsupported-locale fallback is not our effective UI language repair. No default English overlay or original Chinese replacement is introduced.
