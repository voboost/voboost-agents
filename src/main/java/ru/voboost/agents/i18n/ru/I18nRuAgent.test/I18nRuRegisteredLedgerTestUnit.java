package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import android.content.ContextWrapper;
import android.content.pm.PackageManager;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentArtifacts;

class I18nRuRegisteredLedgerTestUnit {
    private static final String LEDGER = "i18n-ru:setting-a9-ledger";
    private static final String APK = "i18n-ru:setting-a9-apk";
    private final Map<String, byte[]> previous = new HashMap<String, byte[]>();

    public static final class LedgerContext extends ContextWrapper {
        String owner;

        public LedgerContext() {
            super(null);
        }

        @Override
        public String getPackageName() {
            return owner;
        }

        @Override
        public PackageManager getPackageManager() {
            throw new AssertionError("resource admission must not inspect package files");
        }
    }

    @BeforeEach
    void isolateOwnedRegistrations() throws Exception {
        synchronized (AgentArtifacts.class) {
            Map<String, byte[]> content = registrations();
            for (String id : new String[] {LEDGER, APK}) {
                previous.put(id, content.remove(id));
            }
        }
    }

    @AfterEach
    void restoreOwnedRegistrations() throws Exception {
        synchronized (AgentArtifacts.class) {
            Map<String, byte[]> content = registrations();
            for (Map.Entry<String, byte[]> entry : previous.entrySet()) {
                content.remove(entry.getKey());
                if (entry.getValue() != null) content.put(entry.getKey(), entry.getValue());
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, byte[]> registrations() throws Exception {
        Field field = AgentArtifacts.class.getDeclaredField("CONTENT");
        field.setAccessible(true);
        return (Map<String, byte[]>) field.get(null);
    }

    private static LedgerContext context(String owner) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        LedgerContext result =
                (LedgerContext)
                        unsafe.getMethod("allocateInstance", Class.class)
                                .invoke(field.get(null), LedgerContext.class);
        result.owner = owner;
        return result;
    }

    private static JSONObject ledger() throws Exception {
        return new JSONObject()
                .put("schema", 1)
                .put("scope", "complete-ui-owner")
                .put("targetPackage", "com.qinggan.app.setting")
                .put("overlayPackage", "ru.voboost.translation.setting")
                .put("expectedReadback", new JSONObject().put("language", "Язык"))
                .put("russianResources", 1)
                .put("englishFallbackResources", 0)
                .put(
                        "resources",
                        new JSONArray()
                                .put(
                                        new JSONObject()
                                                .put("resource", "string/language")
                                                .put("source", "ru")));
    }

    private static void register(JSONObject value) {
        AgentArtifacts.register(LEDGER, value.toString().getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void registeredCoverageDoesNotRequireApkBytesOrPackageFiles() throws Exception {
        register(ledger());
        JSONObject observed =
                I18nRuResourceProbe.registeredLedger(
                        context("com.qinggan.app.setting"),
                        I18nRuAdmission.parse(I18nRuAdmissionTest.observation()));
        assertEquals("Язык", observed.getJSONObject("expectedReadback").getString("language"));
        assertFalse(registrations().containsKey(APK));
    }

    @Test
    void missingRegisteredCoverageIsRejected() throws Exception {
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.registeredLedger(
                                context("com.qinggan.app.setting"),
                                I18nRuAdmission.parse(I18nRuAdmissionTest.observation()));
                    }
                });
    }

    @Test
    void anotherOwnerCannotReuseRegisteredCoverage() throws Exception {
        register(ledger().put("targetPackage", "another.owner"));
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.registeredLedger(
                                context("com.qinggan.app.setting"),
                                I18nRuAdmission.parse(I18nRuAdmissionTest.observation()));
                    }
                });
    }

    @Test
    void anotherProcessCannotReadAdmittedCoverage() throws Exception {
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.registeredLedger(
                                context("another.owner"),
                                I18nRuAdmission.parse(I18nRuAdmissionTest.observation()));
                    }
                });
    }

    @Test
    void malformedRegisteredTextCannotAdmitCoverage() throws Exception {
        AgentArtifacts.register(LEDGER, new byte[] {(byte) 0xc3, 0x28});
        assertThrows(
                java.nio.charset.CharacterCodingException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.registeredLedger(
                                context("com.qinggan.app.setting"),
                                I18nRuAdmission.parse(I18nRuAdmissionTest.observation()));
                    }
                });
    }
}
