package ru.voboost.reflect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for the pure-JVM-testable surface of {@link Reflect}.
 *
 * <p>Reflect is the reflection facade replacing Frida's {@code Java.use} /
 * {@code getFieldValue} / {@code setFieldValue}. Every method catches and
 * returns null / propagates nothing, so a missing member on a stub or a
 * different ROM never crashes an agent. These tests pin that contract on a
 * plain JVM (no android.jar): a JDK class ({@link String}, {@link Integer}) is
 * the reflection target, and a small inner-static fixture exercises field and
 * method resolution through the public {@code getField}/{@code setField}/
 * {@code getStaticField}/{@code call}/{@code newInstance} call paths (the
 * private {@code findField}/{@code findMethod} helpers are covered indirectly,
 * which is how production uses them).
 *
 * <p>The Android classloader walk in {@link Reflect#targetClassLoader()} (one
 * step up from the implant's InMemoryDexClassLoader to the app's real
 * PathClassLoader) is not exercised here; on a plain JVM it resolves to the
 * system classloader, which is exactly the no-app-classes fallback the code
 * documents. We only assert it returns non-null.
 *
 * <p>No lambdas: the android.jar bootstrap / java-8 target convention used
 * across :agents and :reflect forbids them in Java sources.
 */
class ReflectTest {

    /**
     * Inner-static reflection fixture with one instance field, one static field,
     * a no-arg instance method, and a one-arg instance method. Public no-arg
     * constructor so {@code newInstance} can match it.
     */
    public static class Fixture {
        public static final String STATIC_GREETING = "hello-static";
        private String name;
        private int count;

        public Fixture() {
            this.name = "default";
            this.count = 0;
        }

        public String greet() {
            return "hi-" + name;
        }

        public String repeat(int times) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < times; i++) {
                sb.append(name);
            }
            return sb.toString();
        }
    }

    @Test
    void useResolvesRealClass() {
        Reflect reflect = new Reflect();
        Class<?> cls = reflect.use("java.lang.String");
        assertNotNull(cls);
        assertEquals("java.lang.String", cls.getName());
    }

    @Test
    void useReturnsNullForNonexistentClass() {
        Reflect reflect = new Reflect();
        // A class that does not exist anywhere must not throw; Reflect.use
        // catches ClassNotFoundException and returns null.
        assertNull(reflect.use("ru.voboost.does.NotExist"));
    }

    @Test
    void targetClassLoaderIsNonNull() {
        // On a plain JVM this resolves to the system classloader (the no-app
        // fallback). The contract is only "never null" here; the one-step-up
        // walk to the app's PathClassLoader is exercised on-device.
        assertNotNull(Reflect.targetClassLoader());
    }

    @Test
    void callInvokesNoArgInstanceMethod() {
        Reflect reflect = new Reflect();
        Fixture f = new Fixture();
        // greet() returns "hi-" + name ("default") == "hi-default".
        Object result = reflect.call(f, "greet");
        assertEquals("hi-default", result);
    }

    @Test
    void callInvokesMethodWithPrimitiveIntArg() {
        Reflect reflect = new Reflect();
        Fixture f = new Fixture();
        // repeat(3) concatenates name ("default") three times. Exercises
        // matchTypes primitive-wrap (int -> Integer) on the call path.
        Object result = reflect.call(f, "repeat", Integer.valueOf(3));
        assertEquals("defaultdefaultdefault", result);
    }

    @Test
    void callReturnsNullOnUnknownMethod() {
        Reflect reflect = new Reflect();
        Fixture f = new Fixture();
        // No such method: must not throw, returns null.
        assertNull(reflect.call(f, "noSuchMethod"));
    }

    @Test
    void callOnJdkStringResolvesLength() {
        Reflect reflect = new Reflect();
        // Sanity-check reflection against a JDK class (length() on String).
        Object result = reflect.call("hello", "length");
        assertEquals(Integer.valueOf(5), result);
    }

    @Test
    void getFieldReadsPrivateInstanceField() {
        Reflect reflect = new Reflect();
        Fixture f = new Fixture();
        // Exercises findField (private field on the declaring class).
        String name = reflect.getField(f, "name");
        assertEquals("default", name);
    }

    @Test
    void setFieldWritesPrivateInstanceField() {
        Reflect reflect = new Reflect();
        Fixture f = new Fixture();
        reflect.setField(f, "name", "changed");
        // Verify via the now-mutated name through greet() (uses the new value).
        assertEquals("hi-changed", reflect.call(f, "greet"));
    }

    @Test
    void getFieldReturnsNullForMissingField() {
        Reflect reflect = new Reflect();
        Fixture f = new Fixture();
        assertNull(reflect.getField(f, "noSuchField"));
    }

    @Test
    void getStaticFieldReadsPublicStaticFinal() {
        Reflect reflect = new Reflect();
        // Exercises findField on a static field (STATIC_GREETING).
        String value = reflect.getStaticField(Fixture.class, "STATIC_GREETING");
        assertEquals("hello-static", value);
    }

    @Test
    void getStaticFieldReturnsNullForMissingField() {
        Reflect reflect = new Reflect();
        assertNull(reflect.getStaticField(Fixture.class, "NO_SUCH_STATIC"));
    }

    @Test
    void newInstanceCreatesObjectForRealClass() {
        Reflect reflect = new Reflect();
        // StringBuilder has a public no-arg constructor; newInstance must match
        // it and return a working object.
        Object created = reflect.newInstance("java.lang.StringBuilder");
        assertTrue(created instanceof StringBuilder);
    }

    @Test
    void newInstanceReturnsNullForNonexistentClass() {
        Reflect reflect = new Reflect();
        assertNull(reflect.newInstance("ru.voboost.does.NotExist"));
    }

    @Test
    void newInstanceWithArgsMatchesParameterizedConstructor() {
        Reflect reflect = new Reflect();
        // String(byte[]) constructor: pass a byte[] to exercise matchTypes on a
        // reference-array parameter.
        Object created =
                reflect.newInstance(
                        "java.lang.String", "hi".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertTrue(created instanceof String);
        assertEquals("hi", created);
    }

    @Test
    void setFieldOnJdkObjectDoesNotThrowOnMissingField() {
        Reflect reflect = new Reflect();
        // setField is a void method; on failure it logs and returns. The
        // contract is "never throws" — verified here by the absence of an
        // exception propagating out.
        reflect.setField("aString", "noSuchField", "value");
        // String is immutable; the original value is unchanged.
        assertFalse("aString".isEmpty());
    }
}
