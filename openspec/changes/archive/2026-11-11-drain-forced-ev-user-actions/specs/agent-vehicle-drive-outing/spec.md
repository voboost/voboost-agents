## RENAMED Requirements

- FROM: `### Requirement: Outing policy changes only the admitted delayed fallback`
- TO: `### Requirement: Outing policy handles admitted automatic fallbacks`

## MODIFIED Requirements

### Requirement: Outing policy handles admitted automatic fallbacks

`vehicle-drive-outing` SHALL admit the vehicle process only after the complete exact capability probe. Its policy SHALL suppress the delayed fallback for `above-speed=keep`, restore a confirmed previous mode from the current ACC generation for `exit-target=previous`, and otherwise preserve the OEM fallback. The same policy SHALL apply to the immediate automatic Comfort request scoped to the admitted OEM service startup while live mode is Outing. Unknown, invalid or stale mode state SHALL preserve OEM behavior. Explicit driver mode selections outside that automatic scope SHALL remain authoritative. A previous-mode notification SHALL name only a confirmed actual result; a suppressed fallback SHALL NOT announce Comfort. Stopping SHALL close callback admission before removing hooks.

#### Scenario: The previous mode is unavailable

- **WHEN** an automatic fallback runs and previous-mode state is unknown or belongs to an earlier ACC generation
- **THEN** the stock Comfort fallback remains authoritative

#### Scenario: Keep policy is confirmed

- **WHEN** a confirmed keep policy meets an admitted automatic fallback while the live mode remains Outing
- **THEN** that fallback is suppressed without an additional mode command or a Comfort announcement

#### Scenario: Startup restores the confirmed previous mode

- **WHEN** an admitted startup Comfort request observes Outing and the current ACC generation has a confirmed previous mode
- **THEN** previous-mode policy substitutes that mode and a later explicit driver selection remains available

# Unverified: Outing physical policy acceptance
