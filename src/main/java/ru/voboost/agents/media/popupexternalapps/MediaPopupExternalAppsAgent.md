# Media popup for third-party applications

Agent: media-popup-external-apps
Status: stable
Target process: com.qinggan.app.islandapp

## Compatibility

chip = 8155
vehicle = free | dreamer
android = 9 | 11
powertrain = ev | hybrid
market = china | global

## Purpose

The stock media popup displays information only for sources supported by the manufacturer. The agent shows the same popup while a third-party application is playing music.

## Functionality

The agent selects the first active media session that is playing, uses the `media` audio type, and has a non-empty title. The popup displays sanitized title, artist, and artwork, closes after three seconds, and is not shown again for the same track.

The stock popup always has priority: when it appears, the agent cancels its own popup and any pending close operation.

## Implementation details

The agent renders through the stock `IsLandMediaClient` and its existing views instead of creating a separate popup. It verifies the client methods and fields before installing hooks and leaves stock behavior unchanged when active media sessions are inaccessible.

The complete `IsLandMediaClient` contract is present in every researched 8155 firmware for Free and Dreamer on Android 9 and 11, including Chinese and global variants.

Late enable resolves the already initialized media client through the existing IslandCenter singleton and its client list on the main thread; the init hook remains for early start. Ownership passes to OEM only after a successful attach or UI update of the currently attached media item. Duplicate or empty requests leave the external hide timer intact. Every track replaces the artwork, using the symbolic stock `medialand_icon` placeholder when no bitmap exists. Host fixtures do not prove native hook execution, device media-session access, or vehicle display behavior.
