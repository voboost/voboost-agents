# Third-party media applications in the stock interface

Agent: media-apps
Status: stable
Target processes: com.qinggan.app.launcher | com.qinggan.media

## Compatibility

chip = 8155
vehicle = free
android = 9 | 11
powertrain = hybrid
market = china | global

## Purpose

The stock media interface does not show installed third-party media applications. The agent adds compatible applications to the stock source lists and lets users launch them through the vehicle's normal interface.

## Functionality

The agent adds enabled user applications that expose an accessible `MediaBrowserService` and have a launchable screen. Applications appear with their own name and icon in alphabetical order, and the list is refreshed when packages are installed, removed, or updated.

When an application is selected, the agent connects it to the stock media path, launches it, and preserves the selection across both target processes. Removing the selected application clears the saved selection. Unavailable stock online sources are excluded from the projected list.

## Implementation details

One logical agent runs in two processes: in Launcher it extends the home-screen media sources, while in `com.qinggan.media` it extends the separate source-selection window. Each side verifies the classes and methods it uses before changing the interface and aborts startup when the full contract is unavailable.

The current implementation is declared only for Free: every required contract is present in the researched Free Android 9 and 11 firmware, while researched Dreamer and electric Free variants include releases that lack some required integration points.

Removal clears the saved package with an atomic owner comparison. A newer selection made while the catalog scan was running survives the stale cleanup; the bridge re-reads shared state before adopting the result.
