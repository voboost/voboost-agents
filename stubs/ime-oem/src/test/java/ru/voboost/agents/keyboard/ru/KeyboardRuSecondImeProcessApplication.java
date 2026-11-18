package ru.voboost.agents.keyboard.ru;

import android.content.Context;
import android.content.res.Resources;

import com.qinggan.app.qgime.SecondImeIdentity;

/**
 * review-0901 F3: the test-owned Robolectric Application of the SECOND IME
 * process. On the device the second APK (the retained binary the fixture
 * passport pins) runs as its own package/process
 * com.qinggan.app.qgime.second, so its application context reports THAT
 * package name from every observable the production contract selector
 * probes (AgentContractExecutor.packageName reads
 * Context.getPackageName()), and its resource lookups resolve against the
 * second APK's OWN resource table — the two builds' tables differ only in
 * the embedded package name (fixture resourcesParity evidence), so every
 * corpus entry exists under both names on the device.
 *
 * The Robolectric test sandbox carries exactly ONE resource namespace (the
 * test module's), so the second process's own table is modeled the same
 * minimal, declared way the outing process double does it
 * (VehicleDriveOutingAirProcessApplication overrides getPackageName):
 * getPackageName reports the second application id, and the resources view
 * answers BOTH identities — a lookup for com.qinggan.app.qgime.second is
 * served the same real corpus ids (the byte-identical entries the second
 * APK's table holds). No agent state, no resolver doubles, no selector
 * shortcuts: the production KeyboardContractRuntime.select must still
 * structurally match the second package+process anyOf node, and the
 * production KeyboardResources.required must resolve the real corpus XML
 * exactly as the second APK's own table does.
 */
public final class KeyboardRuSecondImeProcessApplication extends android.app.Application {

    /** Serves the real corpus under the second package identity. */
    private static final class SecondNamespaceResources extends Resources {

        private final Resources base;

        SecondNamespaceResources(Resources base) {
            super(base.getAssets(), new android.util.DisplayMetrics(),
                    base.getConfiguration());
            this.base = base;
        }

        @Override
        public int getIdentifier(String name, String type, String defPackage) {
            if (SecondImeIdentity.SECOND_APPLICATION_ID.equals(defPackage)) {
                // The second APK's own table: the same real corpus entry.
                return base.getIdentifier(
                        name, type, SecondImeIdentity.PRIMARY_APPLICATION_ID);
            }
            return base.getIdentifier(name, type, defPackage);
        }
    }

    @Override
    public String getPackageName() {
        return SecondImeIdentity.SECOND_APPLICATION_ID;
    }

    @Override
    public Resources getResources() {
        return new SecondNamespaceResources(super.getResources());
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
    }
}
