## ADDED Requirements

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

## Unverified

### Unverified: SystemUI guard source prototype and runtime acceptance

Maps: Requirement `SystemUI locale preservation is a reversible process-local capability`; all three scenarios. The class is an unregistered source prototype. Thirteen focused host callback, reflection and cleanup tests passed. Actual A9/A11 OEM hook installation, rendered clock behavior, live configuration delivery and process restart recovery require a separately authorized guest cycle. A11 target decompiled source exists but its original APK bytecode is not retained. No SystemUI metadata target, resource artifact or root owner is registered by this change.
