package ru.voboost.agents.font.cyrillic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractDefinition;
import ru.voboost.agents.AgentContractExecutor;
import ru.voboost.agents.HookHandle;
import ru.voboost.reflect.Reflect;

/**
 * JVM matrix for the agent-level start/stop surface: real catalog selection over a fixture probe,
 * optional OEM getter ownership, and fail-closed cleanup. The native hook surface is absent here,
 * so every successful contract selection still fails closed at install time.
 */
class FontCyrillicAgentStartMatrixTest {

    private Object pinnedHostAuthority;

    @BeforeEach
    void pinHostLoaderOfTheFixtureHost() throws Exception {
        // The agent resolves the typeface factory through the host classloader authority; the
        // gradle worker's parent is the platform loader, which cannot see the android runtime
        // types, so pin the authority to the test classpath for the duration of each test.
        pinnedHostAuthority = hostAuthorityOf(Reflect.class.getClassLoader());
        pinHostAuthority(FontCyrillicTypefaceFactory.class.getClassLoader());
    }

    @AfterEach
    void restoreHostLoader() throws Exception {
        pinHostAuthority((ClassLoader) pinnedHostAuthority);
    }

    @AfterEach
    void clearStaticFixture() throws Exception {
        hooks().clear();
        set("active", Boolean.FALSE);
        set("runtimeContext", null);
        set("cleanupPending", Boolean.FALSE);
        set("expectedHookCount", 0);
        cache().clear();
    }

    private static void pinHostAuthority(ClassLoader loader) throws Exception {
        java.lang.reflect.Field field = Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        field.set(null, loader);
    }

    private static Object hostAuthorityOf(ClassLoader fallback) throws Exception {
        java.lang.reflect.Field field = Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        Object authority = field.get(null);
        return authority == null ? fallback : authority;
    }

    @Test
    void theDefaultFactoryRunsTheRealCatalogSelectionIntoTheInstallBoundary() throws Exception {
        // The production factory resolves the framework surface from the
        // bootclasspath, so the real catalog selects and binds; the run then
        // fail-closes at the native hook install (absent on the JVM) after the
        // revalidation and optional-OEM drift probes ran.
        FontCyrillicAgent agent = new FontCyrillicAgent();
        final AgentContext context = AgentContext.create("font-cyrillic", new JSONObject());
        IllegalStateException rejected =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                agent.start(context);
                            }
                        });
        assertTrue(
                rejected.getMessage() != null
                        && (rejected.getMessage().startsWith("font-hook-not-installed:")
                                || rejected.getMessage().startsWith("font-cyrillic-")
                                || rejected.getMessage()
                                        .startsWith("typeface-creation-capability")),
                "the real selection must fail closed at the JVM boundary: "
                        + rejected.getMessage());
        assertFalse(FontCyrillicSemiboldFix.installed());
        // stop() after a failed start must not throw: the bindings were
        // already released by the start cleanup.
        agent.stop();
    }

    @Test
    void constructorRejectsAMissingExecutorFactory() {
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new FontCyrillicAgent((FontCyrillicAgent.ContractExecutorFactory) null);
                    }
                });
    }

    @Test
    void frameworkAndOemSelectionFailsClosedWhenTheNativeHookSurfaceIsAbsent() throws Exception {
        final FontProbeExecutor primary = executor(true, true, 0);
        final FontProbeExecutor optional = executor(true, true, 0);
        FontCyrillicAgent agent = agent(primary, optional);

        final AgentContext context = AgentContext.create("font-cyrillic", new JSONObject());
        IllegalStateException rejected =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                agent.start(context);
                            }
                        });
        assertTrue(
                rejected.getMessage().startsWith("font-hook-not-installed:"),
                "the rolled-back install failure must surface unabridged: "
                        + rejected.getMessage());
        // closeBindings must close the owned optional binding and the primary binding.
        assertEquals(1, primary.closeAttempts);
        assertEquals(1, optional.closeAttempts);
        assertFalse(FontCyrillicSemiboldFix.installed());
        assertTrue(hooks().isEmpty());

        agent.stop();

        assertEquals(1, primary.closeAttempts);
        assertEquals(1, optional.closeAttempts);
    }

    @Test
    void unsupportedFrameworkSurfaceStopsBeforeHookingAndClosesTheFreshExecutor() throws Exception {
        FontProbeExecutor absent = executor(false, false, 0);
        FontCyrillicAgent agent = agent(absent);

        final AgentContext context = AgentContext.create("font-cyrillic", new JSONObject());
        IllegalStateException rejected =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                agent.start(context);
                            }
                        });
        assertEquals("font-cyrillic-contract-no-match", rejected.getMessage());
        // binding was never created: closeBindings must close the primary executor directly
        assertEquals(1, absent.closeAttempts);

        agent.stop();

        assertEquals(1, absent.closeAttempts);
        assertTrue(hooks().isEmpty());
    }

    @Test
    void aSingleCloseFailureOnTheUnselectedOptionalExecutorIsRetriedInCleanup() throws Exception {
        final FontProbeExecutor primary = executor(true, false, 0);
        final FontProbeExecutor optional = executor(true, false, 1);
        FontCyrillicAgent agent = agent(primary, optional);

        final AgentContext context = AgentContext.create("font-cyrillic", new JSONObject());
        IllegalStateException rejected =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                agent.start(context);
                            }
                        });
        // the first close (inside optional selection) failed; cleanup retry must succeed
        assertEquals("executor-close-failed", rejected.getMessage());
        assertEquals(2, optional.closeAttempts);

        agent.stop();

        assertEquals(2, optional.closeAttempts);
        assertNull(
                agentField(agent, "optionalOemExecutor"),
                "the retried cleanup must not leave the executor owned");
    }

    @Test
    void persistentOptionalCloseFailuresRetainTheExecutorUntilStopClosesIt() throws Exception {
        final FontProbeExecutor primary = executor(true, false, 0);
        final FontProbeExecutor optional = executor(true, false, 2);
        FontCyrillicAgent agent = agent(primary, optional);

        final AgentContext context = AgentContext.create("font-cyrillic", new JSONObject());
        IllegalStateException rejected =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                agent.start(context);
                            }
                        });
        assertEquals("executor-close-failed", rejected.getMessage());
        assertEquals(1, rejected.getSuppressed().length);
        // close still failing: the executor stays owned after cleanup
        assertEquals(2, optional.closeAttempts);
        assertNotNull(
                agentField(agent, "optionalOemExecutor"),
                "a close that keeps failing must retain the executor for stop");
        assertEquals(1, primary.closeAttempts);

        agent.stop();

        assertEquals(3, optional.closeAttempts);
    }

    @Test
    void optionalGetterBindingIsOwnedUntilStopClosesItAndRejectsDoubleSelection() throws Exception {
        FontProbeExecutor optional = executor(true, true, 1);
        FontCyrillicAgent agent = agent(optional);
        final AgentContext context = AgentContext.create("font-cyrillic", new JSONObject());

        Method resolved = agent.selectOptionalOemGetter(context);

        assertTrue(resolved != null, "the optional OEM getter must resolve on the fixture host");
        assertEquals("getTypeface", resolved.getName());
        assertEquals("com.pateo.material.widgets.BoldTextView", declaringOwner(resolved));

        IllegalStateException alreadyOwned =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                agent.selectOptionalOemGetter(context);
                            }
                        });
        assertEquals("font-cyrillic-optional-contract-already-owned", alreadyOwned.getMessage());

        IllegalStateException firstStop =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                agent.stop();
                            }
                        });
        assertEquals("executor-close-failed", firstStop.getMessage());
        assertEquals(1, optional.closeAttempts);

        agent.stop();

        assertEquals(2, optional.closeAttempts);
    }

    @Test
    void optionalGetterContractDriftFailsClosedToTheAbsentGetter() throws Exception {
        final FontProbeExecutor optional = executor(true, true, 0);
        optional.oemMethodBudget = 1;
        FontCyrillicAgent agent = agent(optional);
        final AgentContext context = AgentContext.create("font-cyrillic", new JSONObject());

        assertNull(agent.selectOptionalOemGetter(context));
        // drift closes the owned binding, which closes its executor exactly once
        assertEquals(1, optional.closeAttempts);
        assertNull(agentField(agent, "optionalOemBinding"));
        assertNull(agentField(agent, "optionalOemExecutor"));

        agent.stop();

        assertEquals(1, optional.closeAttempts);
    }

    private static String declaringOwner(Method method) {
        return method.getDeclaringClass().getName();
    }

    private static FontCyrillicAgent agent(AgentContractExecutor... ordered) {
        final AgentContractExecutor[] plan = ordered;
        return new FontCyrillicAgent(
                new FontCyrillicAgent.ContractExecutorFactory() {
                    private int next;

                    @Override
                    public AgentContractExecutor create(AgentContext context) {
                        if (next >= plan.length) {
                            throw new IllegalStateException("unexpected-executor-create");
                        }
                        return plan[next++];
                    }
                });
    }

    private static FontProbeExecutor executor(boolean framework, boolean oem, int closeFailures) {
        return new FontProbeExecutor(framework, oem, closeFailures);
    }

    /**
     * Answers structural probes for the real font contracts: the framework loaders on the stub
     * bootclasspath and the optional OEM helper from the test classpath.
     */
    private static final class FontProbeExecutor extends AgentContractExecutor {
        private final boolean frameworkPresent;
        private final boolean oemPresent;
        private final int closeFailures;
        int closeAttempts;
        int oemMethodBudget = Integer.MAX_VALUE;

        FontProbeExecutor(boolean frameworkPresent, boolean oemPresent, int closeFailures) {
            this.frameworkPresent = frameworkPresent;
            this.oemPresent = oemPresent;
            this.closeFailures = closeFailures;
        }

        @Override
        public String packageName() {
            return "com.fixture.font";
        }

        @Override
        public String processName() {
            return "com.fixture.font";
        }

        @Override
        public boolean hasClass(String name) {
            return resolve(name) != null;
        }

        @Override
        public boolean hasMethod(
                String owner, String name, String descriptor, boolean staticMember) {
            Method method = exactMethod(owner, name, descriptor, staticMember);
            if (method == null || !allowed(owner)) return false;
            if (isOemOwner(owner) && --oemMethodBudget < 0) return false;
            return true;
        }

        @Override
        public boolean hasField(
                String owner, String name, String descriptor, boolean staticMember) {
            return false;
        }

        @Override
        public boolean hasService(String name) {
            return false;
        }

        @Override
        public Object readStaticFieldMember(
                String owner,
                String name,
                String descriptor,
                String member,
                String memberDescriptor) {
            return null;
        }

        @Override
        public Object read(AgentContractDefinition.ReadDefinition definition) {
            return null;
        }

        @Override
        public ActionResult execute(AgentContractDefinition.ActionDefinition action) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ObserverHandle observe(
                List<AgentContractDefinition.ReadDefinition> reads, Runnable callback) {
            throw new UnsupportedOperationException("font-cyrillic never observes");
        }

        @Override
        public Class<?> resolveClassBinding(String name) {
            return allowed(name) ? resolve(name) : null;
        }

        @Override
        public Method resolveMethodBinding(
                String owner, String name, String descriptor, boolean staticMember) {
            if (!allowed(owner)) return null;
            return exactMethod(owner, name, descriptor, staticMember);
        }

        @Override
        public Method resolveMethodBinding(
                String owner, AgentContractDefinition.MemberSelector selector) {
            return resolveMethodBinding(
                    owner, selector.name, selector.descriptor, selector.staticMember);
        }

        @Override
        public java.lang.reflect.Constructor<?> resolveConstructorBinding(
                String owner, String descriptor) {
            return null;
        }

        @Override
        public java.lang.reflect.Field resolveFieldBinding(
                String owner, String name, String descriptor, boolean staticMember) {
            return null;
        }

        @Override
        public java.lang.reflect.Field resolveFieldBinding(
                String owner, AgentContractDefinition.MemberSelector selector) {
            return null;
        }

        @Override
        public void close() {
            closeAttempts++;
            if (closeAttempts <= closeFailures) {
                throw new IllegalStateException("executor-close-failed");
            }
        }

        private static boolean isFrameworkOwner(String owner) {
            return owner.startsWith("android.content.res.")
                    || owner.equals("android.graphics.Typeface");
        }

        private static boolean isOemOwner(String owner) {
            return owner.equals("com.pateo.material.widgets.BoldTextView");
        }

        private boolean allowed(String owner) {
            if (isFrameworkOwner(owner)) return frameworkPresent;
            if (isOemOwner(owner)) return oemPresent;
            return false;
        }

        private Class<?> resolve(String name) {
            if (!allowed(name)) return null;
            try {
                return Class.forName(name, false, FontProbeExecutor.class.getClassLoader());
            } catch (Throwable unresolved) {
                return null;
            }
        }

        private static Method exactMethod(
                String owner, String name, String descriptor, boolean staticMember) {
            Class<?> type;
            try {
                type = Class.forName(owner, false, FontProbeExecutor.class.getClassLoader());
            } catch (ClassNotFoundException unresolved) {
                return null;
            }
            Method found = null;
            for (Method method : type.getDeclaredMethods()) {
                if (!method.getName().equals(name)) continue;
                if (Modifier.isStatic(method.getModifiers()) != staticMember) continue;
                if (!descriptor.equals(descriptorOf(method))) continue;
                if (found != null) return null;
                found = method;
            }
            return found;
        }

        private static String descriptorOf(Method method) {
            StringBuilder descriptor = new StringBuilder("(");
            for (Class<?> parameter : method.getParameterTypes()) {
                descriptor.append(typeDescriptor(parameter));
            }
            return descriptor.append(')').append(typeDescriptor(method.getReturnType())).toString();
        }

        private static String typeDescriptor(Class<?> type) {
            if (type.isArray()) return type.getName().replace('.', '/');
            if (!type.isPrimitive()) return "L" + type.getName().replace('.', '/') + ";";
            if (type == void.class) return "V";
            if (type == boolean.class) return "Z";
            if (type == byte.class) return "B";
            if (type == char.class) return "C";
            if (type == short.class) return "S";
            if (type == int.class) return "I";
            if (type == long.class) return "J";
            if (type == float.class) return "F";
            return "D";
        }
    }

    private static Object agentField(FontCyrillicAgent agent, String name) throws Exception {
        Field field = FontCyrillicAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(agent);
    }

    private static void set(String name, Object value) throws Exception {
        Field field = FontCyrillicSemiboldFix.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }

    private static Object get(String name) throws Exception {
        Field field = FontCyrillicSemiboldFix.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    @SuppressWarnings("unchecked")
    private static List<HookHandle> hooks() throws Exception {
        return (List<HookHandle>) get("hooks");
    }

    @SuppressWarnings("unchecked")
    private static FontCyrillicIdentityCache<Object> cache() throws Exception {
        return (FontCyrillicIdentityCache<Object>) get("FIXED");
    }
}
