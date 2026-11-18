package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.qinggan.launcher.base.adapter.AllAppAdapter;
import com.qinggan.launcher.base.allapp.AllAppDataManager;
import com.qinggan.launcher.base.bean.AppBean;
import com.qinggan.theme.SkinResourceManager;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadow.api.Shadow;

import ru.voboost.agents.AgentEntry;
import ru.voboost.agents.AgentLog;
import ru.voboost.agents.HookCallback;

/** Actual original dispatch, stock boundary values and native theme result ownership. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, shadows = {
        LauncherAppsStockBindProvenanceTest.LogShadow.class,
        LauncherAppsStockBindProvenanceTest.ThemeShadow.class})
public final class LauncherAppsStockBindProvenanceTest {
    @Test
    public void stockCallbacksRetainNativeBoundaryAndObserveOriginalThemeDrawableOnBothScreens() throws Throwable {
        LogShadow.rows.clear();
        AgentEntry.registerGeneration("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
        LauncherAppsOrderPersistenceTest.Fixture fixture = new LauncherAppsOrderPersistenceTest.Fixture();
        ThemeShadow.callback = fixture.callbacks.get("getDrawable");
        assertNull("resource lookup must remain an unhooked OEM method", ThemeShadow.callback);
        assertNotNull("binding hooks must remain installed", fixture.callbacks.get("onBindViewHolder/2"));
        try {
            int resource = fixture.application.getResources().getIdentifier("all_app_music", "drawable",
                    fixture.application.getPackageName());
            Drawable nativeIcon = fixture.application.getResources().getDrawable(resource);
            SkinResourceManager.musicOverride = nativeIcon;
            for (int screen = 0; screen < 2; screen++) {
                AppBean bean = new AppBean(resource, android.R.string.ok, "com.qinggan.app.music");
                bean.setSubType("native.music");
                AllAppDataManager.getAllApps(screen).clear();
                AllAppDataManager.getAllApps(screen).add(bean);
                View icon = new View(fixture.application);
                icon.setLayoutParams(new ViewGroup.LayoutParams(150, 150));
                icon.layout(7, 11, 157, 161);
                icon.setPadding(2, 3, 4, 5);
                icon.setSelected(true);
                icon.setRotation(12f);
                icon.setBackground(new ColorDrawable(0xff123456));
                View item = new View(fixture.application);
                Object previousTag = new Object();
                item.setTag(previousTag);
                TextView label = new TextView(fixture.application);
                label.setText("recycled native label");
                bind(fixture, bean, item, icon, label);
                assertSame("the original OEM binder must install its exact native theme result", nativeIcon, icon.getBackground());
                assertSame("the real original must bind the stock bean", bean, item.getTag());
                assertEquals(fixture.application.getText(android.R.string.ok).toString(), label.getText().toString());
                assertEquals("our observer must not normalize native geometry", 12f, icon.getRotation(), 0f);
                JSONObject identity = last("stock.bind.identity", "observed");
                assertEquals(screen, identity.getJSONObject("fields").getInt("screen_id"));
                assertEquals(AgentEntry.codeGenerationId(), identity.getJSONObject("fields").getString("code_generation"));
                assertEquals(android.os.Process.myPid(), identity.getJSONObject("fields").getInt("target_pid"));
                String id = identity.getJSONObject("fields").getString("bind_id");
                String inventoryId = identity.getJSONObject("fields").getString("inventory_id");
                JSONObject inventory = last("stock.bind.inventory", "observed").getJSONObject("fields");
                assertEquals(inventoryId, inventory.getString("inventory_id"));
                assertEquals(1, inventory.getInt("count"));
                assertEquals(screen, inventory.getInt("screen_id"));
                JSONObject before = row("stock.bind.bean", "before", id), boundary = row("stock.bind.bean", "boundary", id);
                assertFieldsEqual(before, boundary);
                assertFieldsEqual(row("stock.bind.target", "before", id), row("stock.bind.target", "boundary", id));
                JSONObject after = row("stock.bind.bean", "after", id).getJSONObject("fields");
                assertEquals("native.music", after.getString("token"));
                assertEquals(resource, after.getInt("icon_resource"));
                assertEquals(fixture.application.getResources().getResourceName(resource), after.getString("icon_resource_name"));
                JSONObject target = row("stock.bind.target", "after", id).getJSONObject("fields");
                assertEquals(0, count("stock.bind.theme"));
                assertEquals(after.getString("bean_id"), target.getString("item_tag"));
                JSONObject complete = row("stock.bind.complete", "completed", id).getJSONObject("fields");
                for (String name : new String[] {"boundary_unchanged", "token_unchanged", "resource_unchanged",
                        "original_completed", "tag_matches_bean"}) {
                    assertTrue(name, complete.getBoolean(name));
                }
                assertFalse("unobserved theme results must not claim provenance", complete.getBoolean("theme_matches_background"));
                assertFalse(complete.getBoolean("managed_drawable"));
                assertNotEquals("the OEM original is allowed to update a recycled target", previousTag, item.getTag());
            }
            assertEquals(2, count("stock.bind.identity"));
            assertEquals(2, count("stock.bind.complete"));
        } finally {
            fixture.runtime.stop();
            ThemeShadow.callback = null;
            SkinResourceManager.musicOverride = null;
        }
    }

    @Test
    public void optionalStockMetadataFailureStillRunsTheNativeOriginal() throws Throwable {
        LogShadow.rows.clear();
        LauncherAppsOrderPersistenceTest.Fixture fixture = new LauncherAppsOrderPersistenceTest.Fixture();
        ThemeShadow.callback = fixture.callbacks.get("getDrawable");
        try {
            int resource = fixture.application.getResources().getIdentifier("all_app_music", "drawable", fixture.application.getPackageName());
            Drawable nativeIcon = fixture.application.getResources().getDrawable(resource);
            SkinResourceManager.musicOverride = nativeIcon;
            AppBean bean = new AppBean(resource, android.R.string.ok, "com.qinggan.app.music") {
                @Override public String getSubType() { throw new IllegalStateException("diagnostic-token-unavailable"); }
            };
            AllAppDataManager.getAllApps(0).clear();
            AllAppDataManager.getAllApps(0).add(bean);
            View item = new View(fixture.application), icon = new View(fixture.application);
            bind(fixture, bean, item, icon, new TextView(fixture.application));
            assertSame(bean, item.getTag());
            assertSame(nativeIcon, icon.getBackground());
            assertEquals("failed observation cannot claim completed provenance", 0, count("stock.bind.complete"));
        } finally {
            // The deliberately failing getter belongs only to this transient fixture bean.
            AllAppDataManager.getAllApps(0).clear();
            fixture.runtime.stop();
            ThemeShadow.callback = null;
            SkinResourceManager.musicOverride = null;
        }
    }

    @Test
    public void repeatedStockBindsAreBoundedAndStopLeavesTheThemeObserverInactive() throws Throwable {
        LogShadow.rows.clear();
        LauncherAppsOrderPersistenceTest.Fixture fixture = new LauncherAppsOrderPersistenceTest.Fixture();
        ThemeShadow.callback = fixture.callbacks.get("getDrawable");
        try {
            int resource = fixture.application.getResources().getIdentifier("all_app_music", "drawable", fixture.application.getPackageName());
            SkinResourceManager.musicOverride = fixture.application.getResources().getDrawable(resource);
            View item = new View(fixture.application), icon = new View(fixture.application);
            TextView label = new TextView(fixture.application);
            AllAppDataManager.getAllApps(0).clear();
            List<AppBean> beans = new ArrayList<>();
            for (int index = 0; index < 64; index++) {
                AppBean bean = new AppBean(resource, android.R.string.ok, "com.qinggan.app.music");
                bean.setSubType("native.music." + index);
                AllAppDataManager.getAllApps(0).add(bean);
                beans.add(bean);
            }
            for (AppBean bean : beans) for (int repeat = 0; repeat < 3; repeat++) bind(fixture, bean, item, icon, label);
            assertEquals(64, count("stock.bind.identity"));
            assertEquals(64, count("stock.bind.complete"));
            AppBean extra = new AppBean(resource, android.R.string.ok, "com.qinggan.app.music");
            extra.setSubType("native.music.extra");
            AllAppDataManager.getAllApps(0).add(extra);
            bind(fixture, extra, item, icon, label);
            assertSame("overflow must still execute the original", extra, item.getTag());
            assertEquals(64, count("stock.bind.complete"));
            assertEquals("inventory overflow invalidates prior partial proof", "invalidated",
                    last("stock.bind.inventory", "invalidated").getString("outcome"));
            fixture.runtime.stop();
            int themes = count("stock.bind.theme");
            SkinResourceManager.getInstance(fixture.application).getDrawable(resource);
            assertEquals(themes, count("stock.bind.theme"));
        } finally {
            fixture.runtime.stop();
            ThemeShadow.callback = null;
            SkinResourceManager.musicOverride = null;
        }
    }

    @Test
    public void repeatedStockBindDoesNotRebuildBothNativeScreenLists() throws Throwable {
        LogShadow.rows.clear();
        AgentEntry.registerGeneration("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
        LauncherAppsOrderPersistenceTest.Fixture fixture = new LauncherAppsOrderPersistenceTest.Fixture();
        try {
            int resource = fixture.application.getResources().getIdentifier("all_app_music", "drawable",
                    fixture.application.getPackageName());
            AppBean bean = new AppBean(resource, android.R.string.ok, "com.qinggan.app.music");
            bean.setSubType("native.music");
            AllAppDataManager.getAllApps(0).clear();
            AllAppDataManager.getAllApps(0).add(bean);
            AllAppDataManager.getAllApps(1).clear();
            View item = new View(fixture.application), icon = new View(fixture.application);
            icon.setLayoutParams(new ViewGroup.LayoutParams(150, 150));
            icon.layout(0, 0, 150, 150);
            TextView label = new TextView(fixture.application);
            bind(fixture, bean, item, icon, label);
            AllAppDataManager.getAllAppsCalls = 0;
            for (int index = 0; index < 12; index++) bind(fixture, bean, item, icon, label);
            assertEquals("steady-state binding must not reconstruct either native screen", 0,
                    AllAppDataManager.getAllAppsCalls);
        } finally { fixture.runtime.stop(); }
    }

    @Test
    public void stockBitmapRemainsUnchangedAfterBindAndStop() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture = new LauncherAppsOrderPersistenceTest.Fixture();
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(150, 150, android.graphics.Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(0xff54718b);
        android.graphics.drawable.Drawable original = new android.graphics.drawable.BitmapDrawable(fixture.application.getResources(), bitmap);
        try {
            int resource = fixture.application.getResources().getIdentifier("all_app_music", "drawable", fixture.application.getPackageName());
            AppBean bean = new AppBean(resource, android.R.string.ok, "com.qinggan.app.music");
            bean.setSubType("native.music");
            AllAppDataManager.getAllApps(0).clear();
            AllAppDataManager.getAllApps(0).add(bean);
            SkinResourceManager.musicOverride = original;
            View icon = new View(fixture.application);
            icon.setLayoutParams(new ViewGroup.LayoutParams(150, 150));
            bind(fixture, bean, new View(fixture.application), icon, new TextView(fixture.application));
            Thread.sleep(1000);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertSame(original, icon.getBackground());
            fixture.runtime.stop();
            assertSame(original, icon.getBackground());
        } finally {
            fixture.runtime.stop();
            SkinResourceManager.musicOverride = null;
            bitmap.recycle();
        }
    }

    private static void bind(LauncherAppsOrderPersistenceTest.Fixture fixture, AppBean bean,
            View item, View icon, TextView label) throws Throwable {
        Class<?> holder = Class.forName("com.qinggan.launcher.base.adapter.AllAppAdapter$AppViewHolder");
        Constructor<?> constructor = holder.getDeclaredConstructor(View.class, View.class, TextView.class);
        constructor.setAccessible(true);
        fixture.callbacks.get("onBindViewHolder/2").invoke(new Object[] {
                new AllAppAdapter(Collections.singletonList(bean)), constructor.newInstance(item, icon, label), 0});
    }

    private static int count(String event) {
        int result = 0;
        for (JSONObject row : LogShadow.rows) if (event.equals(row.optString("event"))) result++;
        return result;
    }

    private static JSONObject last(String event, String outcome) {
        for (int index = LogShadow.rows.size() - 1; index >= 0; index--) {
            JSONObject row = LogShadow.rows.get(index);
            if (event.equals(row.optString("event")) && outcome.equals(row.optString("outcome"))) return row;
        }
        throw new AssertionError("missing actual diagnostic: " + event + "/" + outcome);
    }

    private static JSONObject row(String event, String outcome, String id) {
        for (JSONObject row : LogShadow.rows) {
            if (event.equals(row.optString("event")) && outcome.equals(row.optString("outcome"))
                    && id.equals(row.optJSONObject("fields").optString("bind_id"))) return row;
        }
        throw new AssertionError("missing correlated diagnostic: " + event + "/" + outcome);
    }

    private static void assertFieldsEqual(JSONObject before, JSONObject boundary) throws Exception {
        JSONObject old = before.getJSONObject("fields"), next = boundary.getJSONObject("fields");
        assertEquals(old.length(), next.length());
        java.util.Iterator<String> keys = old.keys();
        while (keys.hasNext()) { String key = keys.next(); assertEquals(key, old.get(key), next.get(key)); }
    }

    @Implements(value = AgentLog.class, isInAndroidSdk = false)
    public static final class LogShadow {
        static final List<JSONObject> rows = new ArrayList<>();

        @Implementation
        protected static void log(long time, int level, String source, String message) throws Exception {
            if (message.startsWith("VOBDBG1 ")) rows.add(new JSONObject(message.substring(8)));
        }
    }

    /** Intercepts the native seam while its backup executes the real fixture getter. */
    @Implements(value = SkinResourceManager.class, isInAndroidSdk = false)
    public static final class ThemeShadow {
        @RealObject SkinResourceManager real;
        static HookCallback callback;
        private static final ThreadLocal<Boolean> inside = new ThreadLocal<>();

        @Implementation
        protected Drawable getDrawable(int resource) throws Throwable {
            if (callback == null || Boolean.TRUE.equals(inside.get()))
                return Shadow.directlyOn(real, SkinResourceManager.class, "getDrawable", from(int.class, resource));
            inside.set(true);
            try { return (Drawable) callback.invoke(new Object[] {real, resource}); }
            finally { inside.remove(); }
        }
    }
}
