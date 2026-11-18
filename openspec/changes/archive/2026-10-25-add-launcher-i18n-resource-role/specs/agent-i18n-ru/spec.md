## ADDED Requirements

### Requirement: Resource localization executes in its exact owner

The Russian language agent SHALL admit only the explicit Settings and Launcher resource variant tuples. Each preflight batch SHALL contain at most two distinct variants of the same resource owner, generation and probe revision. The executor SHALL reject a candidate whose target package differs from its actual process context. Launcher SHALL use only resource capability and readback operations; Settings language controls and global locale publication SHALL remain exclusive to Settings.

#### Scenario: A Launcher resource request is bound to Launcher

- **WHEN** a complete Launcher variant is supplied in the Launcher process
- **THEN** the executor uses its own Resources without resolving Settings language controls

#### Scenario: A resource request crosses owner authority

- **WHEN** a batch mixes Settings and Launcher variants or a request targets another process
- **THEN** admission fails before resource mutation or language control installation

# Unverified: Multi-owner source and delivery acceptance

## Unverified

### Unverified: Multi-owner source and delivery acceptance

Maps: Requirement `Resource localization executes in its exact owner`; both scenarios. Missing evidence: complete signed Launcher resource inputs, independent per-owner native delivery and readback, aggregate required-owner readiness, and actual A9/A11 locale transitions. The Java owner-role source and focused admission tests are implemented; Launcher resource APKs are not registered. Closure requires the named Java tests, actual generated resources and native admission tests before a separate guest cycle; no full multimedia readiness is asserted.
