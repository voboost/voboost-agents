package ru.voboost.agents.settings;

/** Panel-lifetime fence for one accepted autonomous uninstall request. */
final class SettingsUninstallRequestGate {
    private boolean requested;

    synchronized boolean reserve() {
        if (requested) return false;
        requested = true;
        return true;
    }

    synchronized void deliveryFailed() {
        requested = false;
    }

    synchronized boolean requested() {
        return requested;
    }
}
