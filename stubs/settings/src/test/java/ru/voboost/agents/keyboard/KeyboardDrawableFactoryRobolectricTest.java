package ru.voboost.agents.keyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.drawable.Drawable;

import java.util.Map;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import ru.voboost.reflect.Reflect;

@RunWith(RobolectricTestRunner.class)
public final class KeyboardDrawableFactoryRobolectricTest {
    private static final String PNG_1X1 =
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUB"
                    + "AScY42YAAAAASUVORK5CYII=";

    @Test
    public void validPngIsDecodedWhileMissingEmptyAndWrongTypedEntriesAreSkipped()
            throws Exception {
        Application application = RuntimeEnvironment.getApplication();
        JSONObject drawables =
                new JSONObject()
                        .put("valid", PNG_1X1)
                        .put("empty", "")
                        .put("wrong", 7)
                        .put("malformed", "not-base64");
        JSONObject config = new JSONObject().put("drawable", drawables);
        KeyboardDrawableFactory factory = new KeyboardDrawableFactory(new Reflect(), "keyboard");

        Map<String, Drawable> result =
                factory.createDrawableIcons(
                        config,
                        application,
                        new String[] {"valid", "empty", "wrong", "malformed", "missing", null});

        assertEquals(1, result.size());
        assertTrue(result.get("valid") != null);
    }

    @Test
    public void missingInputsAndDrawableSectionReturnAnEmptyResult() {
        Application application = RuntimeEnvironment.getApplication();
        KeyboardDrawableFactory factory = new KeyboardDrawableFactory(new Reflect(), "keyboard");

        assertTrue(factory.createDrawableIcons(null, application, new String[] {"x"}).isEmpty());
        assertTrue(
                factory.createDrawableIcons(new JSONObject(), application, new String[] {"x"})
                        .isEmpty());
        assertTrue(
                factory.createDrawableIcons(new JSONObject(), null, new String[] {"x"}).isEmpty());
        assertTrue(factory.createDrawableIcons(new JSONObject(), application, null).isEmpty());
    }
}
