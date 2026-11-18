package ru.voboost.agents.vehicle.drive.outing;

import ru.voboost.agents.*;

/** Exact process identity helper shared by the two Outing policy adapters. */
final class VehicleDriveOutingPolicyIdentity {
    private static final int MAX_PROCESS_NAME_BYTES = 256;

    private VehicleDriveOutingPolicyIdentity() {}

    static String readProcessCmdline() throws Exception {
        // This OEM Android 11 framework lacks Process.myProcessName()
        // (NoSuchMethodError at runtime; AgentEntry.platformProcessName
        // guards the same way). Application.getProcessName() (API 28) is the
        // fallback, /proc/self/cmdline the last resort.
        String name = null;
        try {
            android.app.Application app =
                    (android.app.Application)
                            Class.forName("android.app.ActivityThread")
                                    .getMethod("currentApplication")
                                    .invoke(null);
            if (app != null) {
                name = app.getProcessName();
            }
        } catch (Throwable unavailable) {
            name = null;
        }
        if (name == null || name.isEmpty()) {
            java.io.BufferedReader reader = null;
            try {
                reader = new java.io.BufferedReader(new java.io.FileReader("/proc/self/cmdline"));
                String line = reader.readLine();
                name = line == null ? "" : line.split("\0")[0].trim();
            } finally {
                if (reader != null) {
                    reader.close();
                }
            }
        }
        return name == null ? "" : name.trim();
    }
}
