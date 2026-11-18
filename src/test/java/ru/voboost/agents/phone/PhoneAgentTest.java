package ru.voboost.agents.phone;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import com.qinggan.bluetoothphone.logic.manager.PbapProfileManager;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.*;

class PhoneAgentTest {
    @Test
    void preservesFullNumbers() {
        String[] values = {
            "+7 999-123-45-67",
            "007 01",
            "861234",
            "00123",
            "+86 123",
            "+",
            "",
            "1(2)3",
            "123;456",
            "0123",
            "８６１２３"
        };
        for (String value : values)
            assertEquals(value, PhoneAgent.preserveNumber("  " + value + "  "));
        assertEquals("", PhoneAgent.preserveNumber(null));
    }

    @Test
    void formatsStructuredNamesWithoutGuessing() {
        String[][] cases = {
            {"Иванов;Иван;Иванович;;", "Иван Иванович Иванов"},
            {"van der Test;Test;;Dr;Jr", "Test van der Test"},
            {"O'Test;Test-Test;;;", "Test-Test O'Test"},
            {"家;名;;;", "家名"},
            {"Test;;;;", "Test"},
            {"; Test ; ; ;", "Test"},
            {";Test Name;;;", "Test Name"},
            {"Test;名;;;", "Test名"},
            {";😀;;;", "😀"},
            {";;;;", ""}
        };
        for (String[] row : cases) assertEquals(row[1], PhoneName.format(row[0]));
        assertNull(PhoneName.format(null));
        assertNull(PhoneName.format("FirstLast"));
        assertNull(PhoneName.format("one;two"));
        assertNull(PhoneName.format("a;b;c;d;e;f"));
    }

    @Test
    void productionHooksPreserveValuesAndFenceResyncAfterStop() throws Throwable {
        Fixture fixture = new Fixture(PhoneAgent.PHONE);
        PhoneAgent agent = new PhoneAgent();
        int before = PbapProfileManager.syncs;
        agent.start(fixture.context);
        assertEquals(5, fixture.callbacks.size());
        for (HookCallback callback : fixture.callbacks.subList(0, 2))
            assertEquals("+7 001-23", callback.invoke(new Object[] {null, " +7 001-23 "}));
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        agent.start(fixture.context);
                    }
                });
        agent.stop();
        agent.stop();
        fixture.queued.get(0).run();
        assertEquals(before, PbapProfileManager.syncs);
        assertEquals(5, fixture.removed);
        assertEquals("stock", fixture.callbacks.get(0).invoke(new Object[] {null, "+7"}));
        agent.start(fixture.context);
        assertEquals("stock", fixture.callbacks.get(0).invoke(new Object[] {null, "+7"}));
        fixture.queued.get(1).run();
        assertEquals(before + 1, PbapProfileManager.syncs);
        agent.stop();
    }

    @Test
    void failedSecondHookRollsBackFirstAndRetainsFailedCleanupForRetry() throws Throwable {
        Fixture fixture = new Fixture(PhoneAgent.PHONE);
        fixture.failHook = 2;
        fixture.rejectCleanup = true;
        PhoneAgent agent = new PhoneAgent();
        Throwable failure =
                assertThrows(
                        IllegalStateException.class,
                        new org.junit.jupiter.api.function.Executable() {
                            @Override
                            public void execute() throws Throwable {
                                agent.start(fixture.context);
                            }
                        });
        assertEquals(1, failure.getSuppressed().length);
        fixture.rejectCleanup = false;
        agent.stop();
        assertEquals(1, fixture.removed);
        assertTrue(fixture.queued.isEmpty());
    }

    @Test
    void productionStructuredHookUsesOnlyQualifiedProducer() throws Throwable {
        Fixture fixture = new Fixture(PhoneAgent.BLUETOOTH);
        PhoneAgent agent = new PhoneAgent();
        agent.start(fixture.context);
        assertEquals(1, fixture.callbacks.size());
        assertEquals(
                "Test Given Test Family",
                fixture.callbacks
                        .get(0)
                        .invoke(
                                new Object[] {
                                    new com.android.bluetooth.pbapclient.BrtPbapClient(),
                                    "Test Family;Test Given;;;"
                                }));
        assertNull(
                fixture.callbacks
                        .get(0)
                        .invoke(
                                new Object[] {
                                    new com.android.bluetooth.pbapclient.BrtPbapClient(),
                                    "FirstLast"
                                }));
        assertTrue(fixture.queued.isEmpty());
        agent.stop();
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        PhoneAgent.nameMethod(String.class);
                    }
                });
    }

    @Test
    void productionA11HookPreservesFormattedNamesAndStopsWithoutStaleCallbacks() throws Throwable {
        ClassLoader a11 =
                new ClassLoader(getClass().getClassLoader()) {
                    @Override
                    protected Class<?> loadClass(String name, boolean resolve)
                            throws ClassNotFoundException {
                        if (name.equals("com.android.bluetooth.pbapclient.BrtPbapClient"))
                            throw new ClassNotFoundException(name);
                        return super.loadClass(name, resolve);
                    }
                };
        Fixture fixture = new Fixture(PhoneAgent.BLUETOOTH, a11);
        PhoneAgent agent = new PhoneAgent();
        agent.start(fixture.context);
        assertEquals(1, fixture.callbacks.size());
        com.android.vcard.VCardEntry.NameData name = new com.android.vcard.VCardEntry.NameData();
        name.given = "Иван";
        name.family = "Иванов";
        com.android.vcard.VCardEntry entry = new com.android.vcard.VCardEntry(name);
        HookCallback callback = fixture.callbacks.get(0);
        assertEquals("Иван Иванов", callback.invoke(new Object[] {null, entry}));
        name.formatted = "Авторское имя";
        assertEquals("stock", callback.invoke(new Object[] {null, entry}));
        name.formatted = null;
        name.given = "名";
        assertEquals("stock", callback.invoke(new Object[] {null, entry}));
        assertEquals("stock", callback.invoke(new Object[] {null, null}));
        agent.stop();
        name.given = "Иван";
        assertEquals("stock", callback.invoke(new Object[] {null, entry}));
        agent.start(fixture.context);
        assertEquals("stock", callback.invoke(new Object[] {null, entry}));
        assertEquals("Иван Иванов", fixture.callbacks.get(1).invoke(new Object[] {null, entry}));
        agent.stop();
        assertEquals(2, fixture.removed);
        assertTrue(fixture.queued.isEmpty());
    }

    @Test
    void missingA11ProducerInstallsNothing() {
        ClassLoader missing =
                new ClassLoader(getClass().getClassLoader()) {
                    @Override
                    protected Class<?> loadClass(String name, boolean resolve)
                            throws ClassNotFoundException {
                        if (name.equals("com.android.bluetooth.pbapclient.BrtPbapClient")
                                || name.equals(
                                        "com.barrot.bluetooth.pbapclient.BrtPullContactRequest"))
                            throw new ClassNotFoundException(name);
                        return super.loadClass(name, resolve);
                    }
                };
        assertThrows(
                ClassNotFoundException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        Fixture fixture = new Fixture(PhoneAgent.BLUETOOTH, missing);
                        try {
                            new PhoneAgent().start(fixture.context);
                        } finally {
                            assertTrue(fixture.callbacks.isEmpty());
                            assertTrue(fixture.queued.isEmpty());
                        }
                    }
                });
    }

    @Test
    void rejectsUnknownHostAndConfigWithoutHooks() throws Throwable {
        Fixture fixture = new Fixture("other");
        PhoneAgent agent = new PhoneAgent();
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        agent.start(fixture.context);
                    }
                });
        assertTrue(fixture.callbacks.isEmpty());
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        agent.onConfigChanged(
                                new AgentConfig(new JSONObject().put("enabled", true), true));
                    }
                });
    }

    @Test
    void producerProbeRejectsAmbiguousOrIncompleteShapes() throws Exception {
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        PhoneAgent.nameMethod(AmbiguousProducer.class);
                    }
                });
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        PhoneAgent.nameMethod(IncompleteProducer.class);
                    }
                });
    }

    @Test
    void missingSecondCapabilityInstallsNothingAndRejectedSchedulingRollsBackBoth()
            throws Throwable {
        ClassLoader rejecting =
                new ClassLoader(getClass().getClassLoader()) {
                    @Override
                    protected Class<?> loadClass(String name, boolean resolve)
                            throws ClassNotFoundException {
                        if (name.equals("com.qinggan.aar_phone.util.Util"))
                            throw new ClassNotFoundException(name);
                        return super.loadClass(name, resolve);
                    }
                };
        Fixture missing = new Fixture(PhoneAgent.PHONE, rejecting);
        assertThrows(
                ClassNotFoundException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        new PhoneAgent().start(missing.context);
                    }
                });
        assertTrue(missing.callbacks.isEmpty());
        Fixture rejected = new Fixture(PhoneAgent.PHONE);
        rejected.rejectSchedule = true;
        PhoneAgent agent = new PhoneAgent();
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        agent.start(rejected.context);
                    }
                });
        assertEquals(5, rejected.removed);
        agent.stop();
    }

    static final class AmbiguousProducer {
        private android.bluetooth.BluetoothContact contact;
        private android.bluetooth.BluetoothCallLog call;

        private String first(String raw) {
            return raw;
        }

        private String second(String raw) {
            return raw;
        }
    }

    static final class IncompleteProducer {
        private android.bluetooth.BluetoothContact contact;
        private android.bluetooth.BluetoothCallLog call;

        private String first(String raw) {
            return raw;
        }
    }

    @Test
    void preservedDisplayNumbersStillMatchIncomingCanonicalNumbers() throws Throwable {
        Fixture fixture = new Fixture(PhoneAgent.PHONE);
        PhoneAgent agent = new PhoneAgent();
        agent.start(fixture.context);
        com.qinggan.bluetoothphone.bean.LocalContactInfo contact =
                new com.qinggan.bluetoothphone.bean.LocalContactInfo();
        com.qinggan.bluetoothphone.bean.BTLocalPhoneNumber number =
                new com.qinggan.bluetoothphone.bean.BTLocalPhoneNumber();
        number.number = "+7 001-23";
        contact.numbers.add(number);
        assertEquals(true, fixture.callbacks.get(2).invoke(new Object[] {contact, "700123"}));
        assertEquals(false, fixture.callbacks.get(2).invoke(new Object[] {contact, "700124"}));
        assertEquals(false, fixture.callbacks.get(2).invoke(new Object[] {contact, ""}));
        assertEquals("+7 001-23", number.number);
        com.qinggan.bluetoothphone.bean.LocalCallLogInfo call =
                new com.qinggan.bluetoothphone.bean.LocalCallLogInfo();
        call.number = "+86 001-23";
        assertEquals(true, fixture.callbacks.get(3).invoke(new Object[] {call, "00123"}));
        com.qinggan.aar_phone.bean.LocalCallLogInfo card =
                new com.qinggan.aar_phone.bean.LocalCallLogInfo();
        card.number = "+7 001-23";
        assertEquals(true, fixture.callbacks.get(4).invoke(new Object[] {card, "+700123"}));
        for (int index = 3; index <= 4; index++) {
            Object receiver = index == 3 ? call : card;
            assertEquals(
                    false, fixture.callbacks.get(index).invoke(new Object[] {receiver, "900124"}));
            assertEquals(false, fixture.callbacks.get(index).invoke(new Object[] {receiver, ""}));
            assertEquals(false, fixture.callbacks.get(index).invoke(new Object[] {receiver, null}));
        }
        assertEquals("+86 001-23", call.number);
        assertEquals("+7 001-23", card.number);
        agent.stop();
    }

    @Test
    void lookupHooksPreserveBare86DigitsAndOnlyNormalizeExplicitCountryPrefix() throws Throwable {
        Fixture fixture = new Fixture(PhoneAgent.PHONE);
        PhoneAgent agent = new PhoneAgent();
        agent.start(fixture.context);
        try {
            com.qinggan.bluetoothphone.bean.LocalContactInfo contact =
                    new com.qinggan.bluetoothphone.bean.LocalContactInfo();
            com.qinggan.bluetoothphone.bean.BTLocalPhoneNumber contactNumber =
                    new com.qinggan.bluetoothphone.bean.BTLocalPhoneNumber();
            contact.numbers.add(contactNumber);
            com.qinggan.bluetoothphone.bean.LocalCallLogInfo call =
                    new com.qinggan.bluetoothphone.bean.LocalCallLogInfo();
            com.qinggan.aar_phone.bean.LocalCallLogInfo card =
                    new com.qinggan.aar_phone.bean.LocalCallLogInfo();
            Object[] receivers = {contact, call, card};
            String[][] cases = {
                {"861234", "1234", "false"},
                {"1234", "861234", "false"},
                {"8645550100", "45550100", "false"},
                {"86 123-4", "861234", "true"},
                {"+86 001-23", "00123", "true"},
                {"00123", "+86 001-23", "true"},
                {"+7 001-23", "+700123", "true"},
                {"+7 001-23", "700123", "true"},
                {"+7 001-23", "700124", "false"}
            };
            for (int index = 0; index < receivers.length; index++) {
                for (String[] row : cases) {
                    contactNumber.number = row[0];
                    call.number = row[0];
                    card.number = row[0];
                    assertEquals(
                            Boolean.valueOf(row[2]),
                            fixture.callbacks
                                    .get(index + 2)
                                    .invoke(new Object[] {receivers[index], row[1]}),
                            "lookup " + index + ": " + row[0] + " / " + row[1]);
                    assertEquals(row[0], contactNumber.number);
                    assertEquals(row[0], call.number);
                    assertEquals(row[0], card.number);
                }
            }
        } finally {
            agent.stop();
        }
    }

    @Test
    void missingOptionalDateDependencyDoesNotDisableCorePhone() throws Throwable {
        ClassLoader missingDateDependency =
                new ClassLoader(getClass().getClassLoader()) {
                    @Override
                    protected Class<?> loadClass(String name, boolean resolve)
                            throws ClassNotFoundException {
                        if (name.equals(PhoneAgent.PHONE + ".adapter.CallInfoNewAdapter"))
                            throw new NoClassDefFoundError(
                                    "optional date adapter dependency unavailable");
                        return super.loadClass(name, resolve);
                    }
                };
        Fixture fixture = new Fixture(PhoneAgent.PHONE, missingDateDependency);
        PhoneAgent agent = new PhoneAgent();
        try {
            agent.start(fixture.context);
            assertEquals(5, fixture.callbacks.size());
            assertEquals(
                    "+7 001-23",
                    fixture.callbacks.get(0).invoke(new Object[] {null, " +7 001-23 "}));
            assertEquals(0, fixture.removed);
        } finally {
            agent.stop();
        }
    }

    static final class Fixture implements AgentFixtureContexts.Hooks {
        final List<HookCallback> callbacks = new ArrayList<>();
        final List<Runnable> queued = new ArrayList<>();
        final AgentContext context;
        int failHook, throwHook, removed;
        boolean rejectCleanup, rejectSchedule;

        Fixture(String target) throws Exception {
            this(target, PhoneAgentTest.class.getClassLoader());
        }

        Fixture(String target, ClassLoader loader) throws Exception {
            AgentIdentifierProbeContext host =
                    (AgentIdentifierProbeContext) allocate(AgentIdentifierProbeContext.class);
            host.setPackageName(target);
            AgentRuntimeFacts facts = AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china");
            AgentContext first =
                    AgentFixtureContexts.createWithHooks(
                            PhoneAgent.ID, new JSONObject(), facts, host, loader, target, this);
            context =
                    AgentFixtureContexts.createWithHookEngine(
                            PhoneAgent.ID,
                            new JSONObject(),
                            facts,
                            host,
                            loader,
                            target,
                            first.hooker(),
                            new AgentScheduler() {
                                @Override
                                public boolean runOnMainThread(Runnable action) {
                                    queued.add(action);
                                    return !rejectSchedule;
                                }
                            });
        }

        public Method hook(Member target, Object callback, Method callbackMethod) {
            if (callbacks.size() + 1 == throwHook)
                throw new IllegalStateException("fixture native bridge rejected hook");
            if (callbacks.size() + 1 == failHook) return null;
            callbacks.add((HookCallback) callback);
            Method method = (Method) target;
            method.setAccessible(true);
            return method;
        }

        public boolean unhook(Member target) {
            if (rejectCleanup) return false;
            removed++;
            return true;
        }
    }

    private static Object allocate(Class<?> type) throws Exception {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field field = unsafeType.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return unsafeType.getMethod("allocateInstance", Class.class).invoke(field.get(null), type);
    }
}
