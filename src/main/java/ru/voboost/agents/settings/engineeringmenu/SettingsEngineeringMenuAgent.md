# Engineering menu without a password

Agent: settings-engineering-menu
Status: stable
Target process: com.qinggan.app.setting

## Compatibility

chip = 8155
vehicle = free
android = 9 | 11
powertrain = ev | hybrid
market = china

## Purpose

The stock Settings application asks for a password after the hidden engineering-menu gesture. The agent preserves the stock gesture but opens the selected built-in menu without showing the password screen.

## Functionality

After the stock sequence of five quick taps on a version row, the agent opens the hardware or client engineering menu according to the selected row. Other protected actions continue to use the stock password check.

If the required menu or current screen is unavailable, the agent leaves the stock password screen in place.

## Implementation details

The agent intercepts only `ValidationView.showValidationView()` and handles validation types `1` and `2`. Type `1` invokes the stock hardware engineering destination, type `2` invokes the client destination, and every other value passes through to the stock implementation.

Before installing the hook, the agent validates the exact classes, methods, fields, and modifiers. An incomplete or ambiguous contract is rejected before the interface is changed.

If destination invocation fails, the agent restores the stock password check and removes its hook.

## Current port status

Metadata classifies the agent as stable; runtime acceptance remains separate. Its checkbox is unchecked by default. Host policy, capability, ownership and cancellation-boundary fixtures do not prove the OEM gesture, hook installation, actual destinations, or lifecycle on A9/A11. Runtime registration is generated from metadata; no separate AgentEntry dispatch branch is required.
