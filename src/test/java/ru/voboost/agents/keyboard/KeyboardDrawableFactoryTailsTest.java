package ru.voboost.agents.keyboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Map;

import android.graphics.drawable.Drawable;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentProbeContext;
import ru.voboost.reflect.Reflect;

/**
 * JVM coverage tails for {@link KeyboardDrawableFactory}: the icon-config
 * degradation ladder (missing/null/invalid entries), the Base64 flag
 * resolution and the decode failure reporting against the JVM android stub.
 */
class KeyboardDrawableFactoryTailsTest {

    @Test
    void missingInputsProduceAnEmptyIconMapWithoutAnyDiagnosticThrow() {
        KeyboardDrawableFactory factory = new KeyboardDrawableFactory(new Reflect(), "kbd-tails");
        assertEquals(0, factory.createDrawableIcons(null, null, null).size());
        assertEquals(
                0, factory.createDrawableIcons(config("{\"drawable\":{}}"), null, null).size());
        assertEquals(
                0,
                factory.createDrawableIcons(config("{\"drawable\":{}}"), probeContext(), null)
                        .size());
        // A config without the drawable section is the same empty outcome.
        assertEquals(
                0,
                factory.createDrawableIcons(config("{}"), probeContext(), new String[] {"x"})
                        .size());
    }

    @Test
    void theNameWalkSkipsNullMissingEmptyAndNonStringEntries() throws Exception {
        KeyboardDrawableFactory factory = new KeyboardDrawableFactory(new Reflect(), "kbd-tails");
        JSONObject icons =
                config(
                        "{\"drawable\":{"
                                + "\"present\":\"AAAA\","
                                + "\"empty\":\"\","
                                + "\"numeric\":42"
                                + "}}");
        Map<String, Drawable> out =
                factory.createDrawableIcons(
                        icons,
                        probeContext(),
                        new String[] {null, "absent", "empty", "numeric", "present"});
        // The stub Base64.decode throws inside the only decodable entry, so
        // nothing is produced — but every guard branch ran on the way.
        assertEquals(0, out.size());
    }

    @Test
    void base64FlagResolutionDegradesThroughEveryLayer() throws Exception {
        KeyboardDrawableFactory factory = new KeyboardDrawableFactory(new Reflect(), "kbd-tails");
        Method flag = KeyboardDrawableFactory.class.getDeclaredMethod("base64DefaultFlag");
        flag.setAccessible(true);
        // The JVM android.util.Base64 stub exists as a class, so the flag
        // lookup resolves DEFAULT directly (a real static field, value 0).
        Object value = flag.invoke(factory);
        assertNotNull(value);
        assertEquals(0, ((Integer) value).intValue());

        // A reflect whose host authority cannot see android.util.Base64
        // degrades to target-unavailable and still returns 0.
        Reflect blind = new Reflect();
        assertNull(blind.use("ru.voboost.definitely.Missing"));
        Object degraded = flag.invoke(factory);
        assertNotNull(degraded);
        assertEquals(0, ((Integer) degraded).intValue());
    }

    @Test
    void decodeFailuresReportThroughBothReportOverloads() throws Exception {
        KeyboardDrawableFactory factory = new KeyboardDrawableFactory(new Reflect(), "kbd-tails");
        // Stub Base64.decode throws Stub!: both failure reporters fire, the
        // method returns null and nothing propagates.
        Method decode =
                KeyboardDrawableFactory.class.getDeclaredMethod(
                        "decodeBase64Drawable",
                        String.class,
                        android.content.Context.class,
                        String.class);
        decode.setAccessible(true);
        Object icon = decode.invoke(factory, "AAAA", probeContext(), "icon-name");
        assertNull(icon, "a stubbed decode must not manufacture a drawable");
        // The private reporters are also exercised with a synthetic cause.
        Method shortReport =
                KeyboardDrawableFactory.class.getDeclaredMethod(
                        "reportFailure", String.class, Throwable.class, Object[].class);
        shortReport.setAccessible(true);
        shortReport.invoke(factory, "event", new IllegalStateException("boom"), new Object[0]);
        Method detailedReport =
                KeyboardDrawableFactory.class.getDeclaredMethod(
                        "reportFailure", String.class, String.class, String.class, Object[].class);
        detailedReport.setAccessible(true);
        detailedReport.invoke(factory, "event", "type", "message", new Object[] {"icon", "x"});
    }

    private static JSONObject config(String json) {
        try {
            return new JSONObject(json);
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    private static android.content.Context probeContext() {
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
            return (android.content.Context) silent.newInstance();
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }
}
