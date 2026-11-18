package ru.voboost.ui.qinggan;

import android.content.ComponentName;
import android.os.Bundle;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentExecutor;
import ru.voboost.ui.Mount;
import ru.voboost.ui.Registration;
import ru.voboost.ui.State;

/**
 * Qinggan family UI executor agent (id {@code ui-qinggan}).
 *
 * <p>Catalog kind "executor": not plan-gated, started by AgentEntry before
 * the first desired-snapshot reconcile. Technical dependency of every
 * UI-publishing agent: it observes the
 * process-local mount projection ({@link State}) and materializes the mounts
 * as OEM-identical widgets inside the host Settings process. The Settings
 * surface ({@link HookSetting}) and VehicleSetting Outing surface share the executor.
 *
 * <p>Fail-closed capability check: in a process whose OEM contract does not
 * match, the hook cannot resolve the stock seams and the agent stays inert —
 * it never touches a foreign UI.
 */
public final class QingganExecutor implements AgentExecutor {
    static final String AGENT_ID = "ui-qinggan";

    /** Surface id of the stock Setting app. */
    static final String SURFACE_SETTING = "settings";

    /** Effective language follows the system locale and admitted translation support. */
    static String effectiveLanguage() {
        return Language.resolve();
    }

    private static volatile HookSetting settingHook;
    private static volatile HookVehicleSetting vehicleSettingHook;
    private static volatile HookSystemStartupGesture startupGesture;
    private static volatile boolean started;
    private static volatile long lifecycleEpoch;

    static long lifecycleEpoch() {
        return lifecycleEpoch;
    }

    private static volatile Registration uninstallFlowRegistration;
    private static volatile Registration toastRegistration;
    private static SystemLanguageObserver languageObserver;
    private static OemLanguageFallback languageFallback;

    static boolean active() {
        return started;
    }

    @Override
    public synchronized void start(AgentContext context) {
        if (context == null) throw new IllegalArgumentException("ui-qinggan-context-required");
        if (started) return;
        AgentDiagnostics.info(AGENT_ID, "QingganExecutor.start", "enter");
        openSettingHook(context);
        HookVehicleSetting vehicle = HookVehicleSetting.open(context);
        if (vehicle.start()) vehicleSettingHook = vehicle;
        else vehicle.close();
        if (settingHook == null && vehicleSettingHook == null) {
            AgentDiagnostics.info(AGENT_ID, "QingganExecutor.start", "no-supported-surface");
        }
        if (settingHook != null) {
            if (languageFallback != null) {
                languageFallback.close();
                if (languageFallback.cleanupComplete()) languageFallback = null;
            }
            if (languageFallback == null) {
                languageFallback = OemLanguageFallback.open(context);
                if (languageFallback != null
                        && !languageFallback.start()
                        && languageFallback.cleanupComplete()) languageFallback = null;
            }
            // The Settings-host uninstall flow (OEM confirm dialog plus the
            // daemon uninstall RPC) is resident exactly in the Setting
            // process; the settings panel module reaches it over the bus.
            uninstallFlowRegistration = SettingsUninstallFlow.production(context).subscribe();
            toastRegistration = SettingsToast.subscribe(context);
            HookSystemStartupGesture gesture = HookSystemStartupGesture.open(context);
            if (gesture.start()) startupGesture = gesture;
            else gesture.close();
        }
        android.content.Context application = context.androidContext();
        if (application != null) {
            languageObserver =
                    new SystemLanguageObserver(
                            application,
                            new Runnable() {
                                @Override
                                public void run() {
                                    HookSetting hook = settingHook;
                                    if (hook != null) hook.onSystemLanguageChanged();
                                }
                            });
            try {
                languageObserver.start();
            } catch (RuntimeException failure) {
                languageObserver.close();
                languageObserver = null;
                AgentDiagnostics.error(
                        AGENT_ID,
                        "system-language.observer",
                        "unavailable",
                        "exception",
                        AgentDiagnostics.failureClass(failure));
            }
        } else {
            AgentDiagnostics.info(AGENT_ID, "system-language.observer", "context-unavailable");
        }
        lifecycleEpoch++;
        started = true;
    }

    private static void openSettingHook(AgentContext context) {
        HookSetting opened = HookSetting.open(context);
        if (opened != null && opened.start()) {
            settingHook = opened;
            AgentDiagnostics.info(
                    AGENT_ID, "QingganExecutor.start", "active", "surface", SURFACE_SETTING);
        } else {
            // Not the Setting contract: stay inert on this surface, fail closed.
            if (opened != null) {
                opened.close();
            }
        }
    }

    @Override
    public Bundle captureRestartState(ComponentName target) {
        HookSetting hook = settingHook;
        return started && hook != null ? hook.captureRestartState(target) : null;
    }

    @Override
    public synchronized void stop() {
        started = false;
        lifecycleEpoch++;
        if (languageObserver != null) {
            languageObserver.close();
            languageObserver = null;
        }
        if (languageFallback != null) {
            languageFallback.close();
            if (languageFallback.cleanupComplete()) languageFallback = null;
        }
        if (startupGesture != null) {
            startupGesture.close();
            startupGesture = null;
        }
        if (toastRegistration != null) {
            toastRegistration.close();
            toastRegistration = null;
        }
        if (uninstallFlowRegistration != null) {
            uninstallFlowRegistration.close();
            uninstallFlowRegistration = null;
        }
        if (vehicleSettingHook != null) {
            vehicleSettingHook.close();
            vehicleSettingHook = null;
        }
        if (settingHook != null) {
            settingHook.close();
            settingHook = null;
        }
        AgentDiagnostics.info(AGENT_ID, "QingganExecutor.stop", "complete");
    }

    /**
     * Latest tab mount for the given surface/tab, or null. Null condition
     * failing the gate also reads as absent (the tab is not shown).
     */
    static Mount mountFor(String surface, String tab) {
        // Fail closed on a missing identity (a restored fragment without
        // saved arguments, or a lost saved-state Bundle): never crash the
        // OEM UI path, just resolve nothing.
        if (!SURFACE_SETTING.equals(surface) || tab == null) return null;
        for (Mount mount : State.get().latest()) {
            if (surface.equals(mount.surface())
                    && tab != null
                    && tab.equals(mount.tab())
                    && mount.ownsTab()
                    && mount.condition() == null) {
                return mount;
            }
        }
        return null;
    }
}
