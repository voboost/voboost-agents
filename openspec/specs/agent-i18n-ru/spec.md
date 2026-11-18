# Russian language resource owners

## Purpose

Bind resource localization to explicit process owners without extending Settings language authority.

## Requirements

### Requirement: Resource localization executes in its exact owner

The Russian language agent SHALL admit only the explicit Settings, Launcher, VehicleSetting, SettingNetwork, SystemUI, BluetoothPhone and Media resource variant tuples. Each preflight batch SHALL contain at most two distinct variants of the same resource owner, generation and probe revision. The executor SHALL reject a candidate whose target package differs from its actual process context. Resource-only owners SHALL NOT install Settings controls or publish global locale. Supporting a Java role SHALL NOT register missing artifacts or add a target to signed delivery. SystemUI locale and outside-air quality prefix helpers SHALL run only in their exact owner and release their own lifecycle state on stop.

#### Scenario: A resource-only request is bound to its own process

- **WHEN** an explicit resource-only variant is supplied in its exact process
- **THEN** the executor uses only its owner Resources and capability callbacks

#### Scenario: A resource request crosses owner authority

- **WHEN** a batch mixes owner variants or a request targets another process
- **THEN** admission fails before resource mutation or language control installation

# Unverified: Multi-owner source and delivery acceptance


### Requirement: VehicleSetting capability probes do not imply localization readiness

VehicleSetting source admission SHALL require its activity configuration callback, supported active-fragment routing shape, fragment language callbacks and dialog refresh capabilities. Compatibility SHALL depend on actual methods, fields and resources rather than an Android version number. The English fallback probe SHALL compare bounded observed English and unsupported-locale string samples against explicit source-supported English values. A successful sample probe SHALL NOT publish Russian availability, acknowledge a complete resource owner or assert all unsupported text is English. Full Russian resource admission SHALL retain the existing authenticated payload, full typed contract and readback requirements.

#### Scenario: A supported refresh shape is available

- **WHEN** the activity uses either retained integer routing or floating routing with its Energy callback
- **THEN** capability probes accept only the matching callback and field shapes

#### Scenario: Unknown language resolves to Chinese or another unverified sample

- **WHEN** an unsupported-locale resource sample differs from the supported English value or English context
- **THEN** fallback capability is unavailable without changing process locale or installing language hooks

# Unverified: VehicleSetting inactive role and fallback acceptance


### Requirement: Declared resource owners have complete source payloads

The source bundle SHALL contain exactly the two resource APK and ledger pairs for each declared Settings, Launcher or VehicleSetting Android resource target of the Russian language agent. All declared owners SHALL retain one logical agent and one shared Android DEX identity. Missing pairs, pairs for an undeclared owner and unknown extra resource files SHALL fail bundle verification.

#### Scenario: All three resource owners are declared

- **WHEN** the source catalog declares Settings, Launcher and VehicleSetting
- **THEN** the bundle includes all six APK and ledger pairs and all three Android targets share the logical agent DEX

#### Scenario: A declared owner payload is incomplete

- **WHEN** any required profile pair is absent or belongs to an undeclared owner
- **THEN** source bundle verification fails instead of reducing the declared owner set

# Gate: ./gradlew verifyAgentBundleManifestContract

Gate contract: Maps: Requirement `Declared resource owners have complete source payloads`; Scenarios `All three resource owners are declared` and `A declared owner payload is incomplete`. Preconditions: Explicit Settings, Launcher and VehicleSetting catalog targets sharing one DEX identity and six named APK/ledger pair fixtures. Observable result: The complete six-profile inventory is accepted; every individually missing profile, undeclared VehicleSetting payload, unknown staged file and conflicting shared identity is rejected. Evidence boundary: Host source catalog and bundle inventory policy; actual overlay installation and guest localization remain independent.


### Requirement: SystemUI locale preservation is a reversible process-local capability

An unregistered SystemUI locale guard SHALL probe the exact clock method shape before installing an owner-local hook. It SHALL preserve Russian only while enabled and the actual owner configuration is Russian, retain Chinese and English projection, and project unsupported languages to English. It SHALL NOT hook the global Locale setter, change Binder system locale, register language controls or imply resource translation readiness. A method-absent clock variant SHALL remain a no-op capability. Cleanup SHALL revoke callback authority before restoring the current configuration projection and removing owned callbacks and hooks; incomplete cleanup SHALL require process restart.

#### Scenario: Enabled Russian survives the destructive clock override

- **WHEN** the exact override exists and the enabled owner configuration is Russian
- **THEN** the guard sets the observed Russian process default and suppresses only that override

#### Scenario: Unsupported locale or disabled guard cannot retain Russian authority

- **WHEN** configuration is Chinese, English or unsupported, or cleanup begins
- **THEN** configuration projection is retained without stale Russian writes, and incomplete cleanup is reported

#### Scenario: A clock does not declare the destructive override

- **WHEN** the supported clock class has no declared locale override or configuration override
- **THEN** the guard installs no hook and does not mutate process locale

# Unverified: SystemUI guard source prototype and runtime acceptance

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


### Unverified: VehicleSetting inactive role and fallback acceptance

Maps: Requirement `VehicleSetting capability probes do not imply localization readiness`; both scenarios. Source evidence: the focused Java suite passed 64 tests, including nine VehicleSetting admission, callback, routing and raw unsupported-locale sample regressions. Actual A9/A11 activity, active tab and open-dialog refresh remain unverified. Closure requires a separately authorized delivered guest cycle; source registration does not prove guest refresh or English fallback for the complete owner.

### Unverified: SystemUI guard source prototype and runtime acceptance

Maps: Requirement `SystemUI locale preservation is a reversible process-local capability`; all three scenarios. The class is an unregistered source prototype. Thirteen focused host callback, reflection and cleanup tests passed. Actual A9/A11 OEM hook installation, rendered clock behavior, live configuration delivery and process restart recovery require a separately authorized guest cycle. A11 target decompiled source exists but its original APK bytecode is not retained. No SystemUI metadata target, resource artifact or root owner is registered by this change.

### Unverified: Outside-air prefix and owner lifecycle acceptance

Maps: Requirement `Outside-air quality prefix localization preserves the OEM result`; both scenarios. Focused source tests and actual OEM guest rendering, spans, quality levels and disable restoration are required. Existing late-injected views need a real observed update; no synthetic value or immediate UI proof is supplied.

### Unverified: Effective unknown-language acceptance

Maps: Requirement `English owner observation is not manufactured locale proof`; both scenarios. A separately coordinated Settings capability repair and actual entry-to-system-to-owner English witness are required. Original raw unsupported-locale fallback is not our effective UI language repair. No default English overlay or original Chinese replacement is introduced.
