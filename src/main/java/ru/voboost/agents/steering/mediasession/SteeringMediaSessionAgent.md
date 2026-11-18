# Control the active media session from the steering wheel

Agent: steering-media-session
Status: stable
Target process: com.qinggan.keymanager.service

## Compatibility

chip = 8155 | nxp
vehicle = free | dreamer
android = 9 | 11
powertrain = ev | hybrid
market = china | global

## Purpose

The stock steering-wheel media buttons do not always control the active third-party media application. The agent routes next-track, previous-track, and play or pause commands to the active Android media session.

## Functionality

Short media-button presses are sent to the first playing `USAGE_MEDIA` session that advertises the corresponding action. A paused `USAGE_MEDIA` session may be selected only for play.

Calls or unknown call state at DOWN preserve immediate stock handling. If the call/session prerequisites fail at SHORT, buffered events return to the stock executor. Once dispatch succeeds, later call/session changes cannot hand half the press to the stock executor.

## Implementation details

The adapter binds only `TranslatorSink.translate(Landroid/view/KeyEvent;)Ljava/util/List;` in package and process `com.qinggan.keymanager.service`. The agent buffers exact DOWN `4096` and decides once on SHORT `8192`. Success consumes buffered edges and remaining UP `65536`; failed dispatch or a stock long-press mapping replays the buffered original events. A standalone SHORT stays stock-owned. Disable discards an undispatched pending press. Value `3` means next track, `4` means previous track, and `6` means play or pause. It accepts exactly one translated `KeyEvent` with the same code and phase.

The agent owns only its contract binding, media-session decision state, and registration in the shared steering-wheel hook. Stop closes the registration and contract binding. Unknown call state, missing media-session authority, malformed translation, unknown assignment, state, or action, an unavailable service, and any exception preserve the stock translated list. The stock result is suppressed only after a successful synchronous `MediaController.TransportControls` call.
