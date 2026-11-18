# Expose automatic display lift in Drive Preferences

## Why

The old agent exposes a switch in the separate system Settings app. The reference vehicle places this control in the vehicle settings app under Drive Preferences.

## What changes

- Use the existing OEM Screen Control row on the Android 9 Free Drive Preferences page.
- Connect the row to the Android 9 feedback and command state and leave it hidden if the vehicle, UI or service cannot be verified.
