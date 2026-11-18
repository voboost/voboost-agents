package ru.voboost.agents.launcher.apps;

import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;

/** Observe only this process; failure cannot affect icon preparation or binding. */
final class LauncherAppsIconProcess {
    static final String START_TICKS = startTicks();
    static final String BOOT_ID = bootId();

    private LauncherAppsIconProcess() {}

    private static String bootId() {
        try (FileInputStream input = new FileInputStream("/proc/sys/kernel/random/boot_id")) {
            byte[] bytes = new byte[64];
            int length = 0, count;
            while (length < bytes.length
                    && (count = input.read(bytes, length, bytes.length - length)) != -1) {
                if (count == 0) return "unknown";
                length += count;
            }
            if (length == 0 || length == bytes.length) return "unknown";
            return bootIdentity(new String(bytes, 0, length, StandardCharsets.US_ASCII));
        } catch (Throwable failure) {
            ru.voboost.agents.AgentContractFailures.rethrowIfFatal(failure);
            return "unknown";
        }
    }

    static String bootIdentity(String value) {
        if (value == null) return "unknown";
        String id = value.trim();
        return id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                ? id
                : "unknown";
    }

    private static String startTicks() {
        try (FileInputStream input = new FileInputStream("/proc/self/stat")) {
            byte[] bytes = new byte[4096];
            int length = 0, count;
            while (length < bytes.length
                    && (count = input.read(bytes, length, bytes.length - length)) != -1) {
                if (count == 0) return "unknown";
                length += count;
            }
            if (length == 0 || length == bytes.length) return "unknown";
            String stat = new String(bytes, 0, length, StandardCharsets.US_ASCII);
            int end = stat.lastIndexOf(')');
            if (end < 0) return "unknown";
            String[] fields = stat.substring(end + 1).trim().split("\\s+");
            if (fields.length <= 19 || !fields[19].matches("[0-9]{1,20}")) return "unknown";
            return fields[19];
        } catch (Throwable failure) {
            ru.voboost.agents.AgentContractFailures.rethrowIfFatal(failure);
            return "unknown";
        }
    }
}
