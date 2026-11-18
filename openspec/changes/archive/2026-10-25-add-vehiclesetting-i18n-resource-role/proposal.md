# Add an inactive VehicleSetting resource role

## Why

VehicleSetting has its own locale refresh route and resource context. Its source capability support must remain separate from Settings language controls and from later delivery registration.

## What Changes

- Extend the closed admission model with the two exact VehicleSetting variants.
- Probe the actual activity, active-fragment routing and dialog refresh signatures.
- Separately require observed English samples under English and unsupported locales, without claiming full fallback or Russian admission from those samples.
- Keep metadata targets, delivered resource inventory and native owner registration unchanged.

## Impact

Only Java role/probe/tests and this source contract change. No runtime installation, CAN, language picker, global text interception or policy changes.
