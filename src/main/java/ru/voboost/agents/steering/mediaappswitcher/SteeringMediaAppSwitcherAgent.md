# Switch media applications from the steering wheel

Agent: steering-media-app-switcher
Status: stable
Target process: com.qinggan.keymanager.service

## Compatibility

chip = 8155 | nxp
vehicle = free | dreamer
android = 9 | 11
powertrain = ev | hybrid
market = china | global

## Purpose

A stock short press of the star button switches the audio source but cannot cycle through user media applications. The agent assigns this action to opening the next suitable application.

## Functionality

A short press opens the next enabled user media application and returns to the first after the last. If no suitable application exists or launch fails, the stock action runs.

Installing, removing, enabling, or replacing applications updates the list. The agent does not change other presses or user-defined button assignments.

## Implementation details

Activation requires the named `TranslatorSink` and `KeyManagerSink` classes with the exact `translate(KeyEvent): List` and `onKeyEvent(KeyEvent): boolean` methods. The agent handles only one translated `KeyEvent` for original code `3090`, phase `8192`, and stock source code `65`; all other results pass through unchanged.

The list contains enabled and exported `MediaBrowserService` user applications with an available launch activity. Packages are sorted by label and package name. The stock result is suppressed only after the next application starts successfully.

Each star press reads the current shared media-apps selection, including a durable clear. Temporary state-service unavailability retains the local cursor. A successful launch publishes the new selection through the same owner/key pair.
