package ru.voboost.reflect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * JVM coverage tails for {@link Reflect}: the required-field/method mutators
 * (which wrap any failure in an observable IllegalStateException unwrapping
 * reflective causes), the pending host loader in use(), and the
 * constructor-failure swallow inside newInstance().
 */
class ReflectRequiredTailsTest {

    private ClassLoader savedAuthority;

    @BeforeEach
    void saveHostAuthority() throws Exception {
        Field field = Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        savedAuthority = (ClassLoader) field.get(null);
    }

    @AfterEach
    void restoreHostAuthority() throws Exception {
        Field field = Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        field.set(null, savedAuthority);
    }

    @Test
    void setFieldRequiredWritesTheValueAndReportsMissingFields() {
        Reflect reflect = new Reflect();
        Fixture fixture = new Fixture();
        reflect.setFieldRequired(fixture, "name", "pinned");
        assertEquals("hi-pinned", reflect.call(fixture, "greet"));
        // A missing field fails observably instead of returning silently.
        IllegalStateException missing =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                new Reflect().setFieldRequired(new Fixture(), "noSuch", "x");
                            }
                        });
        assertTrue(missing.getMessage().contains("setFieldRequired(noSuch)"));
        assertNotNull(missing.getCause(), "the NoSuchFieldException is preserved as the cause");
    }

    @Test
    void callRequiredInvokesTheMethodAndUnwrapsReflectiveCauses() throws Exception {
        Reflect reflect = new Reflect();
        Fixture fixture = new Fixture();
        assertEquals("hi-default", reflect.callRequired(fixture, "greet"));
        // A failing method surfaces its ORIGINAL exception, not the wrapper.
        IllegalStateException failure =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() throws Throwable {
                                new Reflect().callRequired(new Fixture(), "explode");
                            }
                        });
        assertTrue(failure.getCause() instanceof IllegalStateException, "cause is unwrapped");
        assertEquals("boom", failure.getCause().getMessage());
        // An unknown method keeps the NoSuchMethodException as the cause.
        IllegalStateException missing =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                new Reflect().callRequired(new Fixture(), "noSuch");
                            }
                        });
        assertTrue(missing.getCause() instanceof NoSuchMethodException);
        // requiredFailure also handles an empty reflective wrapper: an
        // InvocationTargetException without a cause passes through itself.
        InvocationTargetException emptyWrapper = new InvocationTargetException(null);
        IllegalStateException bare =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() throws Throwable {
                                throw wrapThroughReflect(emptyWrapper);
                            }
                        });
        assertSame(emptyWrapper, bare.getCause());
    }

    @Test
    void noFallbackIsInventedWhileNoHostIsProven() throws Exception {
        // With no pinned authority and no ActivityThread (plain JVM), the
        // loader walk accepts the runner's own non-boot loader — the
        // documented non-production topology — and then serves every
        // lookup through it, including the null-object branch of use().
        setAuthority(null);
        Reflect reflect = new Reflect();
        ClassLoader resolved = Reflect.targetClassLoader();
        assertNotNull(resolved, "the flat non-InMemory topology accepts our own loader");
        assertEquals(String.class, reflect.use("java.lang.String"));
        assertNull(
                reflect.use("ru.voboost.does.NotExist"), "unknown classes still degrade to null");
        // newInstance on a failing classpath entry degrades to null as well.
        assertNull(reflect.newInstance("ru.voboost.does.NotExist"));
    }

    @Test
    void aPinnedHostAuthorityServesEveryLookup() throws Exception {
        ClassLoader pinned = getClass().getClassLoader();
        setAuthority(pinned);
        Reflect reflect = new Reflect();
        assertEquals(String.class, reflect.use("java.lang.String"));
        assertSame(pinned, Reflect.targetClassLoader());
        Object created = reflect.newInstance("java.lang.StringBuilder");
        assertTrue(created instanceof StringBuilder);
    }

    @Test
    void newInstanceSwallowsConstructorFailuresAndStaysNull() {
        Reflect reflect = new Reflect();
        // The constructor lookup matches by argument types: a byte[] arg
        // cannot satisfy any private Fixture constructor path that throws,
        // but an abstract class has no instantiable constructor at all.
        assertNull(reflect.newInstance("java.lang.Runnable"));
        assertNull(reflect.newInstance("ru.voboost.does.NotExist"));
        // A constructor that does exist but throws still degrades to null.
        assertNull(reflect.newInstance(ThrowingCtor.class.getName()));
    }

    private static IllegalStateException wrapThroughReflect(Throwable cause) {
        try {
            java.lang.reflect.Method m =
                    Reflect.class.getDeclaredMethod(
                            "requiredFailure", String.class, String.class, Throwable.class);
            m.setAccessible(true);
            return (IllegalStateException) m.invoke(null, "call", "wrapped", cause);
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    private static void setAuthority(ClassLoader loader) throws Exception {
        Field field = Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        field.set(null, loader);
    }

    /** Minimal fixture mirroring the plain ReflectTest target shape. */
    public static class Fixture {
        private String name = "default";

        public String greet() {
            return "hi-" + name;
        }

        @SuppressWarnings("unused")
        private void explode() {
            throw new IllegalStateException("boom");
        }
    }

    public static class ThrowingCtor {
        public ThrowingCtor() {
            throw new IllegalStateException("ctor-refused");
        }
    }
}
