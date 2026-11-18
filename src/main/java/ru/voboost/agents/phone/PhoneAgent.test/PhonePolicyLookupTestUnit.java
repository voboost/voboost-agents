package ru.voboost.agents.phone;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;

import android.database.Cursor;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class PhonePolicyLookupTestUnit {
    @Test
    void matchesFullNumbersWithoutChangingNamesOrGuessingCountries() {
        String[][] rows = {{"Иван Иванов", "+7 (999) 123-45-67"}};
        assertEquals("Иван Иванов", PhonePolicyLookup.find(cursor(rows), "79991234567"));
        assertEquals("Иван Иванов", PhonePolicyLookup.find(cursor(rows), " +7 999 1234567 "));
        assertNull(PhonePolicyLookup.find(cursor(rows), "89991234567"));
        assertEquals("+7 (999) 123-45-67", rows[0][1]);
        assertEquals(
                "И в а н", PhonePolicyLookup.find(cursor(new String[][] {{"И в а н", "+7"}}), "7"));
    }

    @Test
    void ambiguousNamesAndOverBudgetScansNeverChooseAnArbitraryContact() {
        assertNull(
                PhonePolicyLookup.find(
                        cursor(new String[][] {{"Иван", "+7"}, {"Пётр", "7"}}), "7"));
        assertEquals(
                "Иван",
                PhonePolicyLookup.find(
                        cursor(new String[][] {{"Иван", "+7"}, {"Иван", "7"}}), "7"));
        String[][] rows = new String[PhonePolicyLookup.MAX_ROWS + 1][2];
        for (int i = 0; i < rows.length; i++) rows[i] = new String[] {"Иван", "+7"};
        assertNull(PhonePolicyLookup.find(cursor(rows), "7"));
        assertNull(PhonePolicyLookup.find(null, "7"));
        assertNull(PhonePolicyLookup.find(cursor(new String[][] {{null, "7"}, {"", "+7"}}), "7"));
        assertNull(PhonePolicyLookup.find(cursor(rows), ""));
    }

    @Test
    void actualPolicyDescriptorsAreProbedAndPhoneCatalogIncludesProducer() throws Exception {
        ClassLoader loader = getClass().getClassLoader();
        for (String owner :
                new String[] {"infosync.InfoSyncPolicy", "infosyncbyics.InfoSyncByIcsPolicy"})
            assertEquals(
                    String.class,
                    PhonePolicyLookup.resolve(loader, "com.qinggan.systempolicy." + owner)
                            .method
                            .getReturnType());
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        PhonePolicyLookup.resolve(loader, BadPolicy.class.getName());
                    }
                });
        JSONObject metadata =
                new JSONObject(
                        new String(
                                Files.readAllBytes(
                                        Paths.get(
                                                "src/main/java/ru/voboost/agents/phone/PhoneAgent.json")),
                                java.nio.charset.StandardCharsets.UTF_8));
        boolean found = false;
        for (int i = 0; i < metadata.getJSONArray("target").length(); i++)
            found |= PhoneAgent.POLICY.equals(metadata.getJSONArray("target").getString(i));
        assertTrue(found);
    }

    @Test
    void productionPolicyHooksPreserveOemResultAndFenceAfterStop() throws Throwable {
        PhoneAgentTest.Fixture fixture = new PhoneAgentTest.Fixture(PhoneAgent.POLICY);
        PhoneAgent agent = new PhoneAgent();
        agent.start(fixture.context);
        assertEquals(2, fixture.callbacks.size());
        Object[] args = {new com.qinggan.systempolicy.infosync.InfoSyncPolicy(), "+7"};
        assertEquals("stock", fixture.callbacks.get(0).invoke(args));
        try {
            com.qinggan.systempolicy.infosync.InfoSyncPolicy.result = null;
            assertNull(fixture.callbacks.get(0).invoke(args));
            com.qinggan.systempolicy.infosync.InfoSyncPolicy.result = "";
            assertEquals("", fixture.callbacks.get(0).invoke(args));
        } finally {
            com.qinggan.systempolicy.infosync.InfoSyncPolicy.result = "stock";
        }
        assertTrue(fixture.queued.isEmpty());
        agent.stop();
        assertEquals(2, fixture.removed);
        assertEquals("stock", fixture.callbacks.get(0).invoke(args));
    }

    static class BadPolicy {
        private android.content.Context mContext;

        public static String getContactWithNumber(String number) {
            return null;
        }
    }

    @Test
    void queryCompletionCannotPublishAfterStopOrIntoRestartedGeneration() throws Throwable {
        PhoneAgentTest.Fixture fixture = new PhoneAgentTest.Fixture(PhoneAgent.POLICY);
        PhoneAgent agent = new PhoneAgent();
        agent.start(fixture.context);
        java.lang.reflect.Field generation = PhoneAgent.class.getDeclaredField("generation");
        generation.setAccessible(true);
        long started = generation.getLong(agent);
        final Object[] result = {"OEM"};
        ru.voboost.agents.HookParam param =
                (ru.voboost.agents.HookParam)
                        Proxy.newProxyInstance(
                                getClass().getClassLoader(),
                                new Class<?>[] {ru.voboost.agents.HookParam.class},
                                new java.lang.reflect.InvocationHandler() {
                                    @Override
                                    public Object invoke(
                                            Object proxy,
                                            java.lang.reflect.Method method,
                                            Object[] args) {
                                        if (method.getName().equals("setResult")) {
                                            result[0] = args[0];
                                            return null;
                                        }
                                        throw new AssertionError(method.getName());
                                    }
                                });
        agent.publishPolicyResult(started, param, "Иван Иванов");
        assertEquals("Иван Иванов", result[0]);
        result[0] = "OEM";
        agent.stop();
        agent.publishPolicyResult(started, param, "retired query");
        assertEquals("OEM", result[0]);
        agent.start(fixture.context);
        agent.publishPolicyResult(started, param, "retired query");
        assertEquals("OEM", result[0]);
        agent.publishPolicyResult(generation.getLong(agent), param, "new query");
        assertEquals("new query", result[0]);
        agent.stop();
    }

    private static Cursor cursor(final String[][] rows) {
        final int[] position = {-1};
        return (Cursor)
                Proxy.newProxyInstance(
                        Cursor.class.getClassLoader(),
                        new Class<?>[] {Cursor.class},
                        new java.lang.reflect.InvocationHandler() {
                            @Override
                            public Object invoke(
                                    Object proxy, java.lang.reflect.Method method, Object[] args) {
                                switch (method.getName()) {
                                    case "getColumnIndex":
                                        return "name".equals(args[0])
                                                ? 0
                                                : "number".equals(args[0]) ? 1 : -1;
                                    case "moveToNext":
                                        return ++position[0] < rows.length;
                                    case "getString":
                                        return rows[position[0]][(Integer) args[0]];
                                    case "close":
                                        return null;
                                    default:
                                        throw new UnsupportedOperationException(method.getName());
                                }
                            }
                        });
    }
}
