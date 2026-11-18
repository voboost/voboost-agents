package ru.voboost.agents.launcher.apps;

import android.app.Application;

import org.json.JSONObject;

import ru.voboost.agents.Agent;
import ru.voboost.agents.AgentAsync;
import ru.voboost.agents.AgentCacheQuiescence;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.AgentStopMode;
import ru.voboost.agents.launcher.gesture.LauncherTransferAgent;
import ru.voboost.agents.launcher.sidebar.LauncherSidebarAgent;
import ru.voboost.agents.launcher.window.LauncherWindowAgent;

/** One logical launcher agent dispatching to its signed process-local executor. */
public final class LauncherAgent implements AgentAsync, AgentCacheQuiescence {
    private Agent delegate;
    private Agent sidebar;

    @Override
    public AgentStartHandle startAsync(
            AgentContext context, long generation, AgentReadinessCallback callback)
            throws Throwable {
        String process = processName();
        if ("com.qinggan.app.launcher".equals(process)) {
            return startLauncherRole(
                    context,
                    generation,
                    callback,
                    (android.os.Build.VERSION.SDK_INT == 28
                                    || android.os.Build.VERSION.SDK_INT == 30)
                            ? new LauncherSidebarAgent()
                            : null,
                    new LauncherAppsAgent());
        }
        if ("com.qinggan.systemservice".equals(process)) {
            if (android.os.Build.VERSION.SDK_INT != 28 && android.os.Build.VERSION.SDK_INT != 30) {
                ru.voboost.agents.AgentDiagnostics.debug(
                        "launcher", "transfer.start", "unsupported-android-version");
                callback.ready(
                        new JSONObject()
                                .put("executor", "three-finger-transfer")
                                .put("transferSupported", false)
                                .put("status", "unsupported-android-version"));
                return AgentStartHandle.NONE;
            }
            delegate = new LauncherTransferAgent();
            delegate.start(context);
            callback.ready(
                    new JSONObject()
                            .put("executor", "three-finger-transfer")
                            .put("transferSupported", true));
            return AgentStartHandle.NONE;
        }
        if ("com.qinggan.app.setting".equals(process)) {
            delegate = new LauncherApplicationsAgent();
            delegate.start(context);
            callback.ready(new JSONObject().put("executor", "applications-settings"));
            return AgentStartHandle.NONE;
        }
        if ("system_server".equals(process)) {
            if (android.os.Build.VERSION.SDK_INT != 28 && android.os.Build.VERSION.SDK_INT != 30) {
                callback.failed("launcher-window-android-version-unsupported", new JSONObject());
                return AgentStartHandle.NONE;
            }
            delegate = new LauncherWindowAgent();
            delegate.start(context);
            callback.ready(new JSONObject().put("executor", "application-windows"));
            return AgentStartHandle.NONE;
        }
        callback.failed("launcher-process-contract-unavailable", new JSONObject());
        return AgentStartHandle.NONE;
    }

    /** The core apps role remains available when an ancillary OEM dock contract is absent. */
    AgentStartHandle startLauncherRole(
            AgentContext context,
            long generation,
            AgentReadinessCallback callback,
            final Agent sidebarExecutor,
            AgentAsync launcher)
            throws Throwable {
        final String sidebarStatus = startSidebar(context, sidebarExecutor);
        delegate = launcher;
        try {
            return launcher.startAsync(
                    context,
                    generation,
                    new AgentReadinessCallback() {
                        @Override
                        public void ready(JSONObject details) {
                            callback.ready(withSidebarStatus(details, sidebarStatus));
                        }

                        @Override
                        public void application(
                                ru.voboost.agents.AgentStartupApplication application) {
                            callback.application(application);
                        }

                        @Override
                        public void failed(String reason, JSONObject details) {
                            try {
                                if (sidebarExecutor != null) sidebarExecutor.stop();
                            } catch (Throwable cleanup) {
                                ru.voboost.agents.AgentContractFailures.rethrowIfFatal(cleanup);
                                callback.failed(
                                        reason + "-sidebar-cleanup-pending",
                                        withSidebarStatus(details, "cleanup-pending"));
                                return;
                            }
                            callback.failed(
                                    reason,
                                    withSidebarStatus(
                                            details,
                                            "active".equals(sidebarStatus)
                                                    ? "stopped"
                                                    : sidebarStatus));
                        }
                    });
        } catch (Throwable failure) {
            try {
                stop();
            } catch (Throwable cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    private String startSidebar(AgentContext context, Agent candidate) throws Throwable {
        if (candidate == null) return "unsupported-android-version";
        sidebar = candidate;
        try {
            candidate.start(context);
            return "active";
        } catch (Throwable failure) {
            try {
                candidate.stop();
                sidebar = null;
            } catch (Throwable cleanup) {
                failure.addSuppressed(cleanup);
                ru.voboost.agents.AgentContractFailures.rethrowIfFatal(failure);
                ru.voboost.agents.AgentContractFailures.rethrowIfFatal(cleanup);
                // Retain ownership: normal apps readiness cannot certify an incomplete rollback.
                throw new IllegalStateException("launcher-sidebar-cleanup-pending", failure);
            }
            ru.voboost.agents.AgentContractFailures.rethrowIfFatal(failure);
            ru.voboost.agents.AgentDiagnostics.debug(
                    "launcher",
                    "sidebar.start",
                    "unavailable-oem-contract",
                    "failure",
                    failure.getClass().getName());
            return "unavailable-oem-contract";
        }
    }

    private static JSONObject withSidebarStatus(JSONObject details, String status) {
        try {
            return (details == null ? new JSONObject() : details).put("sidebar", status);
        } catch (org.json.JSONException failure) {
            throw new IllegalStateException("launcher-readiness-details", failure);
        }
    }

    private static String processName() {
        String platform = null;
        String application = null;
        try {
            platform = android.os.Process.myProcessName();
        } catch (Throwable failure) {
            ru.voboost.agents.AgentContractFailures.rethrowIfFatal(failure);
        }
        try {
            application = Application.getProcessName();
        } catch (Throwable failure) {
            ru.voboost.agents.AgentContractFailures.rethrowIfFatal(failure);
        }
        byte[] command = null;
        if ((platform == null || platform.isEmpty())
                && (application == null || application.isEmpty())) {
            try (java.io.FileInputStream input =
                    new java.io.FileInputStream("/proc/self/cmdline")) {
                byte[] buffer = new byte[256];
                int length = input.read(buffer);
                if (length > 0) command = java.util.Arrays.copyOf(buffer, length);
            } catch (java.io.IOException unavailable) {
                // No process identity means no executor admission.
            }
        }
        return selectProcess(platform, application, command, android.os.Process.myUid());
    }

    static String selectProcess(String platform, String application, byte[] command, int uid) {
        String process = platform == null || platform.isEmpty() ? application : platform;
        if ((process == null || process.isEmpty()) && command != null && command.length <= 256) {
            int end = 0;
            while (end < command.length && command[end] != 0) end++;
            if (end < command.length) {
                process = new String(command, 0, end, java.nio.charset.StandardCharsets.UTF_8);
            }
        }
        if ("system_server".equals(process)) return uid == 1000 ? process : null;
        return "com.qinggan.app.launcher".equals(process)
                        || "com.qinggan.app.setting".equals(process)
                        || "com.qinggan.systemservice".equals(process)
                ? process
                : null;
    }

    @Override
    public AgentStopMode stopMode() {
        if (sidebar != null && sidebar.stopMode() == AgentStopMode.RESTART_PROCESS)
            return AgentStopMode.RESTART_PROCESS;
        return delegate == null ? AgentStopMode.IN_PLACE : delegate.stopMode();
    }

    @Override
    public void onConfigChanged(AgentConfig config) {
        if (delegate != null) delegate.onConfigChanged(config);
        if (sidebar != null) sidebar.onConfigChanged(config);
    }

    @Override
    public void stop() {
        Throwable failure = null;
        if (delegate != null) {
            try {
                delegate.stop();
                delegate = null;
            } catch (Throwable stopped) {
                failure = stopped;
            }
        }
        if (sidebar != null) {
            try {
                sidebar.stop();
                sidebar = null;
            } catch (Throwable stopped) {
                if (failure == null) failure = stopped;
                else failure.addSuppressed(stopped);
            }
        }
        ru.voboost.agents.AgentContractFailures.rethrowIfFatal(failure);
        if (failure != null) throw new IllegalStateException("launcher-stop-incomplete", failure);
    }

    @Override
    public void quiesceCache() {
        if (delegate instanceof AgentCacheQuiescence)
            ((AgentCacheQuiescence) delegate).quiesceCache();
    }
}
