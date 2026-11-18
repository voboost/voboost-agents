# Launcher and Settings ownership fixes

## Why

The architecture review confirmed locale, live queue, metadata, inventory, description and queued cleanup ownership defects. Each fix retains the existing native controls and geometry.

## What Changes

Keep application locale overrides conditional on daemon-derived Russian enablement and the actual Russian system locale. Count only live preference requests, publish Applications only with current inventory, preserve independent theme metadata, retain functional uninstall descriptions, and restore the exact owned OEM margin after queued cleanup.
