package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.util.Vector;

import org.junit.Test;

import com.qinggan.app.qgime.SkbPool;

/**
 * Stage 043 host oracle for the source-derived A09 QGIME SkbPool slice
 * (singleton + resetCachedSkb only; origin DEX proof in the stage-042
 * four-methods-dex-sections dump, not retained in this repository, oracle
 * O1-O7 of four-methods-exact-oracle.md).
 *
 * The reflection reads of the two cache Vector fields follow the DEX field
 * descriptors (mSkbTemplates/mSoftKeyboards, raw Ljava/util/Vector;) so the
 * tests assert the origin behavior, not accessor sugar that does not exist
 * in the slice: resetCachedSkb CLEARS both vectors in place — it must not
 * replace either Vector, must not clear only one cache, and must not touch
 * the singleton identity.
 */
public class KeyboardRuSkbPoolSliceTest {

    private static Vector<Object> getCacheVector(SkbPool pool, String name) throws Exception {
        Field field = SkbPool.class.getDeclaredField(name);
        field.setAccessible(true);
        Object value = field.get(pool);
        assertNotNull("field " + name + " must be initialized by the constructor", value);
        assertEquals("field " + name + " must hold the raw java.util.Vector of the origin descriptor",
                Vector.class, value.getClass());
        @SuppressWarnings("unchecked")
        Vector<Object> vector = (Vector<Object>) value;
        return vector;
    }

    @Test
    public void getInstanceReturnsSameNonNullSingletonOnRepeatedCalls() {
        SkbPool first = SkbPool.getInstance();
        SkbPool second = SkbPool.getInstance();
        assertNotNull(first);
        assertNotNull(second);
        assertSame("getInstance must return the lazy mInstance singleton (if-nez + sput, DEX @13d958)",
                first, second);
        assertNotNull("mInstance must be sput by the first getInstance call",
                getStaticInstance());
    }

    @Test
    public void bothCacheVectorsInitiallyEmpty() throws Exception {
        SkbPool pool = SkbPool.getInstance();
        Vector<Object> templates = getCacheVector(pool, "mSkbTemplates");
        Vector<Object> keyboards = getCacheVector(pool, "mSoftKeyboards");
        assertEquals("mSkbTemplates must start empty (<init> @13daa4: new Vector)", 0, templates.size());
        assertEquals("mSoftKeyboards must start empty (<init> @13daa4: new Vector)", 0, keyboards.size());
    }

    @Test
    public void resetCachedSkbClearsBothCachesInPlaceKeepingVectorAndSingletonIdentity() throws Exception {
        SkbPool pool = SkbPool.getInstance();
        Vector<Object> templates = getCacheVector(pool, "mSkbTemplates");
        Vector<Object> keyboards = getCacheVector(pool, "mSoftKeyboards");

        templates.addElement(new Object());
        templates.addElement(new Object());
        keyboards.addElement(new Object());

        pool.resetCachedSkb();

        assertEquals("resetCachedSkb must clear mSoftKeyboards (DEX @13dad8: Vector.clear)", 0, keyboards.size());
        assertEquals("resetCachedSkb must clear mSkbTemplates (DEX @13dad8: Vector.clear)", 0, templates.size());
        assertSame("reset must CLEAR the vectors, not replace them (oracle O6: clear-not-replace)",
                templates, getCacheVector(pool, "mSkbTemplates"));
        assertSame("reset must CLEAR the vectors, not replace them (oracle O6: clear-not-replace)",
                keyboards, getCacheVector(pool, "mSoftKeyboards"));
        assertSame("reset must not touch the singleton identity (no mInstance write in DEX body)",
                pool, SkbPool.getInstance());
        assertSame("reset must not create a new SkbPool",
                pool, getStaticInstance());
    }

    @Test
    public void repeatedResetIsIdempotent() throws Exception {
        SkbPool pool = SkbPool.getInstance();
        Vector<Object> templates = getCacheVector(pool, "mSkbTemplates");
        Vector<Object> keyboards = getCacheVector(pool, "mSoftKeyboards");
        Object template0 = new Object();
        Object template1 = new Object();
        Object keyboard0 = new Object();
        Object keyboard1 = new Object();
        templates.addElement(template0);
        templates.addElement(template1);
        keyboards.addElement(keyboard0);
        keyboards.addElement(keyboard1);

        pool.resetCachedSkb();
        Vector<Object> templatesAfterFirst = getCacheVector(pool, "mSkbTemplates");
        Vector<Object> keyboardsAfterFirst = getCacheVector(pool, "mSoftKeyboards");

        pool.resetCachedSkb();

        assertEquals(0, templatesAfterFirst.size());
        assertEquals(0, keyboardsAfterFirst.size());
        assertEquals("second reset must not resurrect cleared elements", 0, templates.size());
        assertEquals(0, keyboards.size());
        assertSame("second reset must still keep the same vector objects",
                templatesAfterFirst, getCacheVector(pool, "mSkbTemplates"));
        assertSame("second reset must still keep the same vector objects",
                keyboardsAfterFirst, getCacheVector(pool, "mSoftKeyboards"));
        assertSame("no mInstance churn across resets", pool, SkbPool.getInstance());
    }

    /**
     * Negative oracle: a reset that replaces the Vector instead of clearing
     * it (or clears only one cache) must break the identity/emptiness checks
     * above; this test pins the contract the wrong-member REDs rely on by
     * proving the sentinel objects are gone but the container identity is
     * retained.
     */
    @Test
    public void clearedSentinelsAreUnreachableAfterReset() throws Exception {
        SkbPool pool = SkbPool.getInstance();
        Vector<Object> templates = getCacheVector(pool, "mSkbTemplates");
        Vector<Object> keyboards = getCacheVector(pool, "mSoftKeyboards");
        Object onlyTemplate = new Object();
        Object onlyKeyboard = new Object();
        templates.addElement(onlyTemplate);
        keyboards.addElement(onlyKeyboard);

        pool.resetCachedSkb();

        assertTrue(templates.contains(onlyTemplate) == false);
        assertTrue(keyboards.contains(onlyKeyboard) == false);
    }

    private static Object getStaticInstance() {
        try {
            Field field = SkbPool.class.getDeclaredField("mInstance");
            field.setAccessible(true);
            return field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("SkbPool must keep the origin private static mInstance field", e);
        }
    }

}
