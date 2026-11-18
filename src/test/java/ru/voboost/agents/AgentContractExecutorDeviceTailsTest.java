package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import android.content.Context;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.reflect.Reflect;

/**
 * JVM-reachable behaviour of the device executor materialized by {@link
 * AgentContractExecutor#create}. The fixture context is a probe context (getPackageName is
 * overridden, everything else inert), the target loader is the test classloader, and every
 * reflectively invoked target is a plain Java class below — no hidden android.jar stub is
 * ever executed.
 */
final class AgentContractExecutorDeviceTailsTest {

    /** Plain Java fixture target: resolvable through the fixture's target classloader. */
    public static final class ContractTargetFixture {
        public static final String CONSTANT_FIELD = "const";

        public static String staticState = "initial";

        public final String instanceField = "instance";

        public static int counter = 7;

        public static ContractTargetFixture obtain() {
            return new ContractTargetFixture();
        }

        public static int declaredStatic() {
            return 1;
        }

        public int declaredInstance(int value) {
            return value * 2;
        }

        public String readGreeting(String who) {
            return "hi-" + who;
        }

        public int zeroArityGetter() {
            return 42;
        }

        public int notAGetter(int value) {
            return value;
        }
    }

    private static final String FIXTURE_OWNER = ContractTargetFixture.class.getName();
    private static final String FIXTURE_DESCRIPTOR = "L" + FIXTURE_OWNER.replace('.', '/') + ";";

    @Test
    void createRejectsAMissingContext() {
        try {
            AgentContractExecutor.create(null);
            fail("create(null) must throw");
        } catch (IllegalArgumentException expected) {
            assertEquals("agent-contract-context-required", expected.getMessage());
        }
        try {
            AgentContractExecutor.create(hostFixture("create-lives"));
        } catch (RuntimeException notTheSubject) {
            throw notTheSubject;
        }
    }

    @Test
    void packageAndProcessNameFallBackToTheInjectionOverrides() {
        AgentContext nullBoundary = AgentHookTestFixtures.context("probe-context", inertEngine());
        AgentContractExecutor executor = AgentContractExecutor.create(nullBoundary);
        // No android context and no process override on this fixture: packageName has
        // neither source and Application.getProcessName throws on the JVM stub path,
        // swallowed to null by the non-fatal-failure policy.
        assertNull(executor.packageName());
        assertNull(executor.processName());
        executor.close();
    }

    @Test
    void virtualContextResolvesPackageProcessAndFactsThroughTheHostSeam() {
        AgentContext context = hostFixture("virtual");
        AgentContractExecutor executor = AgentContractExecutor.create(context);
        // The silent probe context is non-null but inert: getPackageName() answers null
        // (stub body), and a null package name from a live context is passed through
        // as-is — only a *null context* falls back to the process override.
        assertNull(executor.packageName());
        assertEquals("virtual:proc", executor.processName());
        assertNotNull(
                executor.runtimeFact(
                        AgentRuntimeFacts.Axis.MARKET.name().toLowerCase(java.util.Locale.ROOT)));
        executor.close();
    }

    @Test
    void aClosedExecutorFailsClosedOnEveryReflectiveBoundary() {
        AgentContractExecutor executor = AgentContractExecutor.create(hostFixture("closed"));

        Object constant = executor.read(staticFieldRead("constant"));
        assertEquals("const", constant);

        executor.close();
        Object closedRead = executor.read(staticFieldRead("constant"));
        assertTrue(
                closedRead == AgentContractExecutor.unavailableValue(),
                "closed read: " + closedRead);
        AgentContractExecutor.ActionResult terminal =
                executor.execute(declaredInstanceAction("probe", null));
        assertFalse(terminal.attempted());
        assertEquals(0, executor.resourceId("com.voboost.fixture", "string", "name"));
        assertFalse(executor.hasResource("com.voboost.fixture", "string", "name"));
        assertFalse(executor.hasClass("java.lang.Object"));
        assertFalse(executor.hasMethod(FIXTURE_OWNER, "obtain", "()" + FIXTURE_DESCRIPTOR, true));
        assertFalse(executor.hasField(FIXTURE_OWNER, "counter", "I", true));
        assertFalse(executor.hasService("window"));
        assertNull(executor.resolveClassBinding("java.lang.Object"));
        assertNull(executor.resolveConstructorBinding(FIXTURE_OWNER, "()V"));
        assertNull(executor.resolveMethodBinding(FIXTURE_OWNER, "declaredStatic", "()I", true));
        assertNull(
                executor.resolveMethodBinding(
                        FIXTURE_OWNER,
                        new AgentContractDefinition.MemberSelector(
                                AgentContractDefinition.NamePolicy.EXACT,
                                "declaredStatic",
                                "()I",
                                true,
                                AgentContractDefinition.HierarchyPolicy.SUPERCLASSES,
                                0,
                                0,
                                true)));
        assertNull(executor.resolveFieldBinding(FIXTURE_OWNER, "counter", "I", true));
        assertNull(
                executor.resolveFieldBinding(
                        FIXTURE_OWNER,
                        new AgentContractDefinition.MemberSelector(
                                AgentContractDefinition.NamePolicy.EXACT,
                                "counter",
                                "I",
                                true,
                                AgentContractDefinition.HierarchyPolicy.SUPERCLASSES,
                                0,
                                0,
                                true)));
        executor.close();
    }

    @Test
    void openExecutorResolvesClassesConstructorsMethodsAndFieldsExactly() throws Exception {
        AgentContractExecutor executor = AgentContractExecutor.create(hostFixture("open"));
        assertTrue(executor.hasClass(FIXTURE_OWNER));
        assertFalse(executor.hasClass("com.example.MissingClass"));

        assertSame(ContractTargetFixture.class, executor.resolveClassBinding(FIXTURE_OWNER));

        Constructor<?> constructor = executor.resolveConstructorBinding(FIXTURE_OWNER, "()V");
        assertNotNull(constructor);

        Method method =
                executor.resolveMethodBinding(
                        FIXTURE_OWNER, "obtain", "()" + FIXTURE_DESCRIPTOR, true);
        assertEquals(ContractTargetFixture.class.getDeclaredMethod("obtain"), method);

        // hasMethod/hasField reject the wrong static flag and never leave the owner class.
        assertTrue(executor.hasMethod(FIXTURE_OWNER, "obtain", "()" + FIXTURE_DESCRIPTOR, true));
        assertFalse(executor.hasMethod(FIXTURE_OWNER, "obtain", "()" + FIXTURE_DESCRIPTOR, false));
        assertTrue(executor.hasField(FIXTURE_OWNER, "counter", "I", true));
        assertFalse(executor.hasField(FIXTURE_OWNER, "counter", "I", false));
        assertFalse(executor.hasMethod("java.lang.Object", "missing", "()V", false));

        // Missing members on a resolvable owner return null rather than throwing.
        assertNull(executor.resolveMethodBinding(FIXTURE_OWNER, "missing", "()V", true));
        assertNull(executor.resolveFieldBinding(FIXTURE_OWNER, "missing", "I", true));
        assertNull(executor.resolveConstructorBinding(FIXTURE_OWNER, "(I)V"));

        assertNotNull(executor.resolveFieldBinding(FIXTURE_OWNER, "counter", "I", true));

        // ServiceManager is absent from the JVM classpath: hasService verdict is "no".
        assertFalse(executor.hasService("window"));

        executor.close();
    }

    @Test
    void readDrivesStaticFieldInstanceMethodAndClosedFailures() {
        AgentContractExecutor executor = AgentContractExecutor.create(hostFixture("reads"));

        assertEquals("const", executor.read(staticFieldRead("constant")));
        assertEquals("initial", executor.read(staticFieldRead("state")));

        // Static-field read of a member that does not exist: unavailable, not a throw.
        assertTrue(
                executor.read(staticFieldRead("missing-member"))
                        == AgentContractExecutor.unavailableValue());
        assertTrue(
                executor.read(
                                new AgentContractDefinition.ReadDefinition(
                                        "missing-owner",
                                        AgentContractDefinition.ReadKind.STATIC_FIELD,
                                        "com.example.MissingOwner",
                                        "field",
                                        "Ljava/lang/String;",
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        AgentContractDefinition.ValueType.STRING,
                                        null,
                                        false,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        new AgentContractDefinition.ArgumentDefinition[0]))
                        == AgentContractExecutor.unavailableValue());

        Object greeting =
                executor.read(
                        new AgentContractDefinition.ReadDefinition(
                                "greeting",
                                AgentContractDefinition.ReadKind.INSTANCE_METHOD,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                AgentContractDefinition.ValueType.STRING,
                                null,
                                false,
                                null,
                                FIXTURE_OWNER,
                                "obtain",
                                "()" + FIXTURE_DESCRIPTOR,
                                "readGreeting",
                                "(Ljava/lang/String;)Ljava/lang/String;",
                                new AgentContractDefinition.ArgumentDefinition[] {
                                    new AgentContractDefinition.ArgumentDefinition(
                                            AgentContractDefinition.ArgumentKind.STRING,
                                            null,
                                            null,
                                            null,
                                            "world")
                                },
                                null,
                                null));
        assertEquals("hi-world", greeting);

        // A receiver that refuses to resolve makes the whole read unavailable.
        assertTrue(
                executor.read(
                                new AgentContractDefinition.ReadDefinition(
                                        "greeting-null-receiver",
                                        AgentContractDefinition.ReadKind.INSTANCE_METHOD,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        AgentContractDefinition.ValueType.STRING,
                                        null,
                                        false,
                                        null,
                                        "com.example.MissingOwner",
                                        "obtain",
                                        "()Lcom/example/MissingOwner;",
                                        "any",
                                        "()V",
                                        new AgentContractDefinition.ArgumentDefinition[0],
                                        null,
                                        null))
                        == AgentContractExecutor.unavailableValue());

        executor.close();
    }

    @Test
    void executeAcceptsAGenuineReflectiveActionAndRejectsBrokenOnes() {
        AgentContractExecutor executor = AgentContractExecutor.create(hostFixture("actions"));

        AgentContractExecutor.ActionResult accepted =
                executor.execute(declaredInstanceAction("double", 8));
        assertTrue(accepted.attempted());
        assertTrue(accepted.accepted());
        assertFalse(accepted.retryable());
        assertEquals("Integer", accepted.resultClass());

        // Non-matching acceptedResult: attempted, not accepted.
        AgentContractExecutor.ActionResult rejected =
                executor.execute(declaredInstanceAction("double-rejected", 5));
        assertTrue(rejected.attempted());
        assertFalse(rejected.accepted());

        // Argument outside its closed domain: rejected before invoking the method.
        AgentContractExecutor.ActionResult domainRejected =
                executor.execute(declaredInstanceAction("double-domain", 99));
        assertTrue(domainRejected.attempted());
        assertFalse(domainRejected.accepted());

        // Invoke method that does not exist on the receiver: rejected.
        AgentContractDefinition.ActionDefinition missingInvoke =
                new AgentContractDefinition.ActionDefinition(
                        "missing-invoke",
                        FIXTURE_OWNER,
                        "obtain",
                        "()" + FIXTURE_DESCRIPTOR,
                        "missingMethod",
                        "()V",
                        new AgentContractDefinition.ArgumentDefinition[0],
                        null);
        AgentContractExecutor.ActionResult noMethod = executor.execute(missingInvoke);
        assertTrue(noMethod.attempted());
        assertFalse(noMethod.accepted());

        // Throwing target action: the failure is converted to a rejected result.
        AgentContractDefinition.ActionDefinition throwingInvoke =
                new AgentContractDefinition.ActionDefinition(
                        "throwing",
                        ThrowingTargetFixture.class.getName(),
                        "obtain",
                        "()Lru/voboost/agents/AgentContractExecutorDeviceTailsTest$ThrowingTargetFixture;",
                        "boom",
                        "()V",
                        new AgentContractDefinition.ArgumentDefinition[0],
                        null);
        AgentContractExecutor.ActionResult threw = executor.execute(throwingInvoke);
        assertTrue(threw.attempted());
        assertFalse(threw.accepted());
        assertEquals("java.lang.reflect.InvocationTargetException", threw.resultClass());

        executor.close();
    }

    @Test
    void closedReadAndExecuteReturnTerminalBeforeTouchingTheHost() {
        AgentContractExecutor executor = AgentContractExecutor.create(hostFixture("post-close"));
        assertEquals("const", executor.read(staticFieldRead("constant")));
        executor.close();
        assertTrue(
                executor.read(staticFieldRead("constant"))
                        == AgentContractExecutor.unavailableValue());
        AgentContractExecutor.ActionResult postClose =
                executor.execute(declaredInstanceAction("post-close-double", 8));
        assertFalse(postClose.attempted());
    }

    @Test
    void observeRejectsIncompleteInputsWithoutTouchingTheHostResolver() {
        AgentContractExecutor executor =
                AgentContractExecutor.create(
                        AgentHookTestFixtures.context("observer", inertEngine()));
        try {
            executor.observe(
                    null,
                    new Runnable() {
                        @Override
                        public void run() {}
                    });
            fail("null reads must throw");
        } catch (IllegalArgumentException expected) {
            assertEquals("agent-contract-observer-input-required", expected.getMessage());
        }
        try {
            executor.observe(
                    java.util.Collections.<AgentContractDefinition.ReadDefinition>emptyList(),
                    new Runnable() {
                        @Override
                        public void run() {}
                    });
            fail("empty reads must throw");
        } catch (IllegalArgumentException expected) {
            assertEquals("agent-contract-observer-input-required", expected.getMessage());
        }
        try {
            executor.observe(
                    java.util.Collections.singletonList(staticFieldRead("constant")), null);
            fail("null callback must throw");
        } catch (IllegalArgumentException expected) {
            assertEquals("agent-contract-observer-input-required", expected.getMessage());
        }
        try {
            executor.observe(
                    java.util.Collections.singletonList(staticFieldRead("constant")),
                    new Runnable() {
                        @Override
                        public void run() {}
                    });
            fail("observer creation must need a context");
        } catch (IllegalStateException expected) {
            assertEquals("agent-contract-context-unavailable", expected.getMessage());
        }
        executor.close();
    }

    @Test
    void androidStaticFieldMemberReaderRequiresALiveReceiverAndNullaryGetter() throws Exception {
        AgentContractExecutor executor =
                AgentContractExecutor.create(
                        AgentHookTestFixtures.context("static-member", inertEngine()));

        // No android context → resolveClass fails → unavailable, no throw.
        assertTrue(
                executor.readStaticFieldMember(
                                "android.os.SystemProperties",
                                "unknown",
                                "Ljava/lang/Object;",
                                "get",
                                "(Ljava/lang/String;)Ljava/lang/String;")
                        == AgentContractExecutor.unavailableValue());

        executor.close();
    }

    @Test
    void classResolutionStaysConfinedToTheProvenHostLoader() {
        // Without a loader override, the non-production topology resolves to the
        // platform loader: boot-delegated JDK classes are visible from there, but
        // application classes below never are — the host loader stays pending.
        AgentContractExecutor executor =
                AgentContractExecutor.create(
                        AgentHookTestFixtures.context("loader-topology", inertEngine()));
        assertFalse(executor.hasClass(FIXTURE_OWNER));
        assertNull(executor.resolveClassBinding(FIXTURE_OWNER));
        assertTrue(executor.hasClass("java.lang.Object"));
        // android.os.ServiceManager resolves through the android.jar: the stub's
        // static checkService throws and the verdict degrades to "no such service".
        assertFalse(executor.hasService("window"));
        executor.close();
    }

    @Test
    void staticFieldMemberViaOverrideContextAndLoaderReadsOnlyWithinTargetLoader()
            throws Exception {
        AgentContractExecutor executor =
                AgentContractExecutor.create(hostFixture("static-member-live"));
        try {
            // The member getter runs on the *receiver value* of the static field: a
            // String receiver, so String.length() is the well-formed chained read.
            Object length =
                    executor.readStaticFieldMember(
                            FIXTURE_OWNER, "staticState", "Ljava/lang/String;", "length", "()I");
            assertEquals("initial".length(), length);

            // The int-typed counter field resolves, but its receiver (boxed Integer)
            // is ambiguous: intValue() is declared both on Integer and on Number, so
            // the exact-method contract refuses the chain instead of guessing.
            assertTrue(
                    executor.readStaticFieldMember(FIXTURE_OWNER, "counter", "I", "intValue", "()I")
                            == AgentContractExecutor.unavailableValue());

            // Ambiguity on the receiver side only: a uniquely declared receiver getter
            // (String.isEmpty) completes the chain.
            Object empty =
                    executor.readStaticFieldMember(
                            FIXTURE_OWNER, "staticState", "Ljava/lang/String;", "isEmpty", "()Z");
            assertEquals(Boolean.FALSE, empty);

            // A getter that does not exist on the receiver class → unavailable.
            assertTrue(
                    executor.readStaticFieldMember(
                                    FIXTURE_OWNER,
                                    "staticState",
                                    "Ljava/lang/String;",
                                    "notAGetter",
                                    "(I)I")
                            == AgentContractExecutor.unavailableValue());

            // Missing receiver field → unavailable.
            assertTrue(
                    executor.readStaticFieldMember(
                                    FIXTURE_OWNER,
                                    "missingField",
                                    "Ljava/lang/String;",
                                    "zeroArityGetter",
                                    "()I")
                            == AgentContractExecutor.unavailableValue());

            // Missing owner → unavailable.
            assertTrue(
                    executor.readStaticFieldMember(
                                    "com.example.MissingOwner",
                                    "staticState",
                                    "Ljava/lang/String;",
                                    "zeroArityGetter",
                                    "()I")
                            == AgentContractExecutor.unavailableValue());

            // Receiver field resolvable but null → unavailable.
            ContractTargetFixture.staticState = null;
            try {
                assertTrue(
                        executor.readStaticFieldMember(
                                        FIXTURE_OWNER,
                                        "staticState",
                                        "Ljava/lang/String;",
                                        "zeroArityGetter",
                                        "()I")
                                == AgentContractExecutor.unavailableValue());
            } finally {
                ContractTargetFixture.staticState = "initial";
            }
        } finally {
            executor.close();
        }
    }

    @Test
    void resolvedBindingsAreValidatedAgainstDescriptorAndStaticFlag() throws Exception {
        String owner =
                "ru.voboost.agents.AgentContractExecutorDeviceTailsTest$ContractTargetFixture";
        String obtainDescriptor = "()" + FIXTURE_DESCRIPTOR;
        String instanceDescriptor = "(I)I";
        Class<?> fixtureClass = ContractTargetFixture.class;
        Method declaredInstance = fixtureClass.getDeclaredMethod("declaredInstance", int.class);
        Method declaredStatic = fixtureClass.getDeclaredMethod("declaredStatic");
        Method obtain = fixtureClass.getDeclaredMethod("obtain");

        AgentContractExecutor executor = AgentContractExecutor.create(hostFixture("bindings"));
        try {
            Map<String, Object> values = new HashMap<>();
            values.put("obtain", obtain);
            values.put("instance", declaredInstance);
            values.put("static", declaredStatic);

            // Matching binding: descriptor + static flag + declaring class all check out.
            AgentContractResolvedBindings matching = AgentHookTestFixtures.bindings(values);
            AgentContractExecutor.ActionResult accepted =
                    executor.execute(
                            new AgentContractDefinition.ActionDefinition(
                                    "bound-receiver",
                                    owner,
                                    null,
                                    obtainDescriptor,
                                    "declaredInstance",
                                    instanceDescriptor,
                                    new AgentContractDefinition.ArgumentDefinition[] {
                                        new AgentContractDefinition.ArgumentDefinition(
                                                AgentContractDefinition.ArgumentKind.INTEGER,
                                                null,
                                                null,
                                                null,
                                                21)
                                    },
                                    42,
                                    "obtain",
                                    null),
                            matching);
            assertTrue(accepted.accepted());

            // Descriptor mismatch on the invoke binding: the bound method's real
            // descriptor is ()I but the action claims (I)I — the binding is refused.
            AgentContractExecutor.ActionResult descriptorMismatch =
                    executor.execute(
                            new AgentContractDefinition.ActionDefinition(
                                    "descriptor-mismatch",
                                    owner,
                                    null,
                                    obtainDescriptor,
                                    "declaredStatic",
                                    "(I)I",
                                    new AgentContractDefinition.ArgumentDefinition[0],
                                    null,
                                    "obtain",
                                    "static"),
                            AgentHookTestFixtures.bindings(values));
            assertTrue(descriptorMismatch.attempted());
            assertFalse(descriptorMismatch.accepted());

            // Declaring-class mismatch: a binding from an unrelated class is never used.
            Map<String, Object> foreign = new HashMap<>();
            foreign.put("instance", Object.class.getDeclaredMethod("toString"));
            AgentContractExecutor.ActionResult foreignBinding =
                    executor.execute(
                            new AgentContractDefinition.ActionDefinition(
                                    "foreign-binding",
                                    owner,
                                    null,
                                    obtainDescriptor,
                                    "declaredInstance",
                                    instanceDescriptor,
                                    new AgentContractDefinition.ArgumentDefinition[0],
                                    null,
                                    "obtain",
                                    "instance"),
                            AgentHookTestFixtures.bindings(foreign));
            assertTrue(foreignBinding.attempted());
            assertFalse(foreignBinding.accepted());

            // A bindingRef present without resolved bindings: always unavailable.
            AgentContractExecutor.ActionResult noBindings =
                    executor.execute(
                            new AgentContractDefinition.ActionDefinition(
                                    "no-bindings",
                                    owner,
                                    null,
                                    obtainDescriptor,
                                    "declaredInstance",
                                    instanceDescriptor,
                                    new AgentContractDefinition.ArgumentDefinition[0],
                                    null,
                                    "obtain",
                                    "instance"),
                            null);
            assertTrue(noBindings.attempted());
            assertFalse(noBindings.accepted());
        } finally {
            executor.close();
        }
    }

    @Test
    void closeIsIdempotentAndSecondCloseKeepsEveryDoorLocked() throws Exception {
        AgentContractExecutor executor = AgentContractExecutor.create(hostFixture("reclose"));
        executor.close();
        executor.close();
        assertFalse(executor.hasClass(FIXTURE_OWNER));
        assertTrue(
                executor.read(staticFieldRead("constant"))
                        == AgentContractExecutor.unavailableValue());
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    public static final class ThrowingTargetFixture {
        public static ThrowingTargetFixture obtain() {
            return new ThrowingTargetFixture();
        }

        public void boom() {
            throw new ArithmeticException("boom-target");
        }
    }

    private static AgentContractDefinition.ReadDefinition staticFieldRead(String member) {
        return new AgentContractDefinition.ReadDefinition(
                "static-" + member,
                AgentContractDefinition.ReadKind.STATIC_FIELD,
                FIXTURE_OWNER,
                fieldName(member),
                "Ljava/lang/String;",
                null,
                null,
                null,
                null,
                null,
                AgentContractDefinition.ValueType.STRING,
                null,
                false,
                null);
    }

    /** Read names map to real fixture fields; unknown names stay unknown. */
    private static String fieldName(String readName) {
        if ("constant".equals(readName)) return "CONSTANT_FIELD";
        if ("state".equals(readName)) return "staticState";
        return readName; // "missing-member" and friends do not exist
    }

    @SuppressWarnings("unused")
    private static AgentContractDefinition.ReadDefinition unusedStaticFieldRead(String member) {
        return new AgentContractDefinition.ReadDefinition(
                "static-" + member,
                AgentContractDefinition.ReadKind.STATIC_FIELD,
                FIXTURE_OWNER,
                member,
                "Ljava/lang/String;",
                null,
                null,
                null,
                null,
                null,
                AgentContractDefinition.ValueType.STRING,
                null,
                false,
                null);
    }

    private static AgentContractDefinition.ActionDefinition declaredInstanceAction(
            String name, Integer accepted) {
        AgentContractDefinition.ArgumentDefinition argument =
                new AgentContractDefinition.ArgumentDefinition(
                        AgentContractDefinition.ArgumentKind.INTEGER, null, null, null, 4);
        // default ArgumentDefinition ctor makes the domain a singleton {4}: values
        // outside it are rejected before ever reaching the reflective invoke.
        return new AgentContractDefinition.ActionDefinition(
                name,
                FIXTURE_OWNER,
                "obtain",
                "()" + FIXTURE_DESCRIPTOR,
                "declaredInstance",
                "(I)I",
                new AgentContractDefinition.ArgumentDefinition[] {argument},
                accepted);
    }

    private static HookEngine inertEngine() {
        return AgentHookTestFixtures.hookEngine(
                new AgentHookTestFixtures.Recorder() {
                    @Override
                    public void installed(Method target, HookCallback callback) {}

                    @Override
                    public void uninstalled(java.lang.reflect.Member target) {}
                });
    }

    /**
     * hostFixture: an AgentContext with a probe android context (package name overridden),
     * a real JVM classloader and a process override — everything the device executor needs
     * to exercise reflective paths on the JVM without touching a real Android runtime.
     */
    private static AgentContext hostFixture(String agentId) {
        try {
            Constructor<AgentContext> constructor =
                    AgentContext.class.getDeclaredConstructor(
                            String.class,
                            AgentConfig.class,
                            AgentRuntimeFacts.class,
                            HookEngine.class,
                            AgentScheduler.class,
                            Reflect.class,
                            Context.class,
                            ClassLoader.class,
                            String.class);
            constructor.setAccessible(true);
            return constructor.newInstance(
                    agentId,
                    new AgentConfig(new JSONObject(), true),
                    AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                    inertEngine(),
                    new AgentScheduler(agentId),
                    new Reflect(),
                    probeContext(),
                    AgentContractExecutorDeviceTailsTest.class.getClassLoader(),
                    agentId + ":proc");
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    /**
     * Silent probe context: android.jar constructors throw Stub! outside an Android
     * runtime, so the instance is materialized through the serialization factory —
     * every method body stays inert, exactly like on the other tails suites.
     */
    private static Context probeContext() {
        try {
            Class<?> factoryClass = Class.forName("sun.reflect.ReflectionFactory");
            Object factory = factoryClass.getMethod("getReflectionFactory").invoke(null);
            Constructor<?> objectCtor = Object.class.getDeclaredConstructor();
            Constructor<?> silent =
                    (Constructor<?>)
                            factoryClass
                                    .getMethod(
                                            "newConstructorForSerialization",
                                            Class.class,
                                            Constructor.class)
                                    .invoke(factory, AgentProbeContext.class, objectCtor);
            silent.setAccessible(true);
            return (Context) silent.newInstance();
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }
}
