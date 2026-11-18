## ADDED Requirements

### Requirement: Electric gestures release newer driver actions only after drain

The Electric action protocol SHALL distinguish a pending user command, draining earlier source work from any intent revision, and a terminal drained uncertain result. A terminal drained result SHALL never replay Electric or project Forced EV. A newer driver mode selection SHALL cancel older authority and run after its command is drained. Explicit OFF SHALL invalidate queued Electric projections even after command completion. Pending drain observation SHALL continue until terminal completion rather than permanently stopping after a UI polling deadline. A completed gesture SHALL fence automatic restoration until a new mode cycle, explicit intent or power activation without erasing saved intent. Observer shutdown SHALL preserve the newest deferred driver mode selection while older work drains; a later OFF SHALL supersede older queued selections.

#### Scenario: The command completes with an uncertain result

- **WHEN** the owner drains an Electric command with an uncertain terminal result
- **THEN** the UI releases its gesture without replaying Electric and permits the newest driver selection

#### Scenario: Automatic restoration already owns the source

- **WHEN** Electric is selected while an earlier source command from the same or an older intent revision owns the transport
- **THEN** the owner withdraws and drains that command without attributing its result to the gesture or issuing a competing command

#### Scenario: OFF precedes a queued accepted projection

- **WHEN** OFF arrives after acceptance but before the queued Electric projection runs
- **THEN** the queued projection cannot set Forced EV on

# Unverified: Installed Electric drain and OFF acceptance

### Requirement: Forced EV applicability includes the implemented roles

The authored logical and native applicability SHALL admit the implemented 8155 Free Android 9 and 11 hybrid roles. Exact structural methods, fields, resources, properties and behavior probes SHALL remain necessary. Firmware identifiers and APK hashes SHALL NOT become compatibility gates. Unsupported roles SHALL preserve the saved driver choice.

#### Scenario: A role has no implemented backend

- **WHEN** the current runtime identifies Dreamer or NXP
- **THEN** the agent is unavailable before interception without changing the saved desired choice

# Unverified: Installed Forced EV role acceptance
