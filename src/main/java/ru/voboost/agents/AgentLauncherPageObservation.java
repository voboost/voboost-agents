package ru.voboost.agents;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/** One bounded, read-only capture of the fixed Qinggan launcher UI profile. */
final class AgentLauncherPageObservation {
    private static final String PACKAGE = "com.qinggan.app.launcher";
    private static final String GRID = "com.qinggan.launcher.base.allapp.AllAppBarView";
    private static final String MANAGER = "com.qinggan.launcher.base.custom.PagerGridLayoutManager";

    interface Binding {
        boolean current();
    }

    static String capture(final AgentLauncherPageRequest request, final Binding binding)
            throws Exception {
        final AtomicReference<String> result = new AtomicReference<>();
        final CountDownLatch done = new CountDownLatch(1);
        final long started = SystemClock.elapsedRealtime();
        Runnable task =
                new Runnable() {
                    public void run() {
                        try {
                            if (SystemClock.elapsedRealtime() - started >= 1500) {
                                result.set(response(request, "timeout", started, null));
                                return;
                            }
                            if (!binding.current()) {
                                result.set(response(request, "binding-mismatch", started, null));
                                return;
                            }
                            JSONObject first = read();
                            JSONObject second = read();
                            String reason =
                                    first.toString().equals(second.toString())
                                            ? "observed"
                                            : "unstable";
                            if (!binding.current()) reason = "binding-mismatch";
                            result.set(
                                    response(
                                            request,
                                            reason,
                                            started,
                                            "observed".equals(reason) ? second : null));
                        } catch (Unavailable failure) {
                            result.set(response(request, failure.getMessage(), started, null));
                        } catch (Throwable failure) {
                            AgentContractFailures.rethrowIfFatal(failure);
                            result.set(response(request, "capture-failed", started, null));
                        } finally {
                            done.countDown();
                        }
                    }
                };
        if (Looper.myLooper() == Looper.getMainLooper()) task.run();
        else if (!new Handler(Looper.getMainLooper()).post(task)
                || !done.await(1500, TimeUnit.MILLISECONDS))
            return response(request, "timeout", started, null);
        return result.get();
    }

    private static String response(
            AgentLauncherPageRequest request, String reason, long started, JSONObject value) {
        return serialize(request, reason, started, SystemClock.elapsedRealtime(), value);
    }

    static String serialize(
            AgentLauncherPageRequest request,
            String reason,
            long started,
            long finished,
            JSONObject value) {
        try {
            JSONObject result = new JSONObject(request.command.toString());
            result.put("outcome", value == null ? "unavailable" : "observed");
            result.put("reason", reason);
            result.put("captureStartedBootMs", started);
            result.put("captureFinishedBootMs", finished);
            if (value != null) result.put("observation", value);
            String raw = asciiJson(result.toString());
            if (raw.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 16384)
                return serialize(request, "capture-failed", started, finished, null);
            return raw;
        } catch (Exception failure) {
            return null;
        }
    }

    static String asciiJson(String raw) {
        StringBuilder result = new StringBuilder(raw.length());
        final char[] hex = "0123456789abcdef".toCharArray();
        for (int index = 0; index < raw.length(); index++) {
            char value = raw.charAt(index);
            if (value <= 127) result.append(value);
            else {
                result.append('\\').append('u');
                result.append(hex[(value >>> 12) & 15]);
                result.append(hex[(value >>> 8) & 15]);
                result.append(hex[(value >>> 4) & 15]);
                result.append(hex[value & 15]);
            }
        }
        return result.toString();
    }

    private static JSONObject read() throws Exception {
        Activity activity = activity();
        if (activity == null) throw new Unavailable("no-activity");
        if (!"com.qinggan.app.launcher.activity.MainActivity".equals(activity.getClass().getName())
                || activity.getWindow().getAttributes().type != 1)
            throw new Unavailable("no-activity");
        if (!PACKAGE.equals(activity.getPackageName())) throw new Unavailable("wrong-process");
        View root = activity.getWindow().peekDecorView();
        if (!ready(root) || !root.hasWindowFocus()) throw new Unavailable("no-activity");
        View grid = unique(root, "all_app_view", GRID);
        View outer = unique(root, "home_view_pager", "androidx.viewpager2.widget.ViewPager2");
        if (grid == null
                || outer == null
                || !ready(grid)
                || !ready(outer)
                || grid.getRootView() != root.getRootView()
                || outer.getRootView() != root.getRootView()
                || grid.getWindowToken() != root.getWindowToken()
                || outer.getWindowToken() != root.getWindowToken())
            throw new Unavailable("no-grid");
        if (number(call(outer, "getCurrentItem")) != 1) throw new Unavailable("no-grid");
        Object manager = call(grid, "getLayoutManager");
        if (manager == null || !MANAGER.equals(manager.getClass().getName()))
            throw new Unavailable("no-grid");
        int scroll = number(call(grid, "getScrollState"));
        boolean computing = (Boolean) call(grid, "isComputingLayout");
        if (scroll != 0
                || computing
                || grid.isLayoutRequested()
                || root.isLayoutRequested()
                || number(call(outer, "getScrollState")) != 0) throw new Unavailable("unstable");
        Object adapter = call(grid, "getAdapter");
        int count = number(call(adapter, "getItemCount"));
        int pages = number(call(manager, "getTotalPageCount"));
        if (count <= 0 || pages != (count + 11) / 12) throw new Unavailable("unstable");
        JSONArray items = new JSONArray();
        ViewGroup group = (ViewGroup) grid;
        if (group.getChildCount() > 48) throw new Unavailable("capture-failed");
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            Rect visible = new Rect();
            if (!child.isShown() || !child.getGlobalVisibleRect(visible)) continue;
            String label = label(child);
            if (label == null || label.length() > 256) throw new Unavailable("capture-failed");
            int position =
                    ((Number)
                                    grid.getClass()
                                            .getMethod("getChildAdapterPosition", View.class)
                                            .invoke(grid, child))
                            .intValue();
            if (position < 0 || position >= count) throw new Unavailable("unstable");
            items.put(
                    new JSONObject()
                            .put("position", position)
                            .put("label", label)
                            .put("bounds", bounds(child)));
        }
        if (items.length() == 0) throw new Unavailable("unstable");
        items = orderedItems(items);
        JSONObject window =
                new JSONObject()
                        .put("activityClass", activity.getClass().getName())
                        .put("windowType", activity.getWindow().getAttributes().type)
                        .put("displayId", root.getDisplay().getDisplayId())
                        .put("focused", root.hasWindowFocus())
                        .put("attached", root.isAttachedToWindow())
                        .put("shown", root.isShown())
                        .put("token", root.getWindowToken().toString())
                        .put("bounds", bounds(root));
        return metrics(outer, grid, manager)
                .put("window", window)
                .put(
                        "grid",
                        new JSONObject()
                                .put("resource", PACKAGE + ":id/all_app_view")
                                .put("className", GRID)
                                .put("layoutManagerClass", MANAGER)
                                .put("bounds", bounds(grid)))
                .put("items", items);
    }

    static JSONArray orderedItems(JSONArray items) throws Exception {
        java.util.TreeMap<Integer, JSONObject> ordered = new java.util.TreeMap<>();
        for (int index = 0; index < items.length(); index++) {
            JSONObject item = items.getJSONObject(index);
            if (ordered.put(item.getInt("position"), item) != null)
                throw new Unavailable("unstable");
        }
        JSONArray result = new JSONArray();
        for (JSONObject item : ordered.values()) result.put(item);
        return result;
    }

    static JSONObject metrics(Object outer, Object grid, Object manager) throws Exception {
        Object adapter = call(grid, "getAdapter");
        return new JSONObject()
                .put("outerCurrentItem", call(outer, "getCurrentItem"))
                .put("firstPosition", call(manager, "getCurrentPageFirstPosition"))
                .put("pageCount", call(manager, "getTotalPageCount"))
                .put("offsetX", call(manager, "getOffsetX"))
                .put("itemCount", call(adapter, "getItemCount"))
                .put("scrollState", call(grid, "getScrollState"))
                .put("computingLayout", call(grid, "isComputingLayout"));
    }

    private static boolean ready(View view) {
        return view != null
                && view.isAttachedToWindow()
                && view.isShown()
                && view.getWindowToken() != null
                && view.getWidth() > 0
                && view.getHeight() > 0
                && view.getDisplay() != null
                && view.getDisplay().getDisplayId() == 0;
    }

    private static Activity activity() throws Exception {
        Class<?> type = Class.forName("android.app.ActivityThread");
        Object thread = type.getMethod("currentActivityThread").invoke(null);
        Object records = field(type, "mActivities").get(thread);
        if (!(records instanceof Map) || ((Map<?, ?>) records).size() > 32) return null;
        Activity selected = null;
        for (Object record : ((Map<?, ?>) records).values()) {
            Object value = field(record.getClass(), "activity").get(record);
            if (!(value instanceof Activity)) continue;
            Activity candidate = (Activity) value;
            if (candidate.isFinishing() || candidate.isDestroyed() || candidate.getWindow() == null)
                continue;
            View root = candidate.getWindow().peekDecorView();
            if (!ready(root) || !root.hasWindowFocus()) continue;
            if (selected != null) throw new Unavailable("no-activity");
            selected = candidate;
        }
        return selected;
    }

    private static Field field(Class<?> type, String name) throws Exception {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Field result = current.getDeclaredField(name);
                result.setAccessible(true);
                return result;
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static View unique(View root, String resource, String type) throws Exception {
        java.util.ArrayDeque<View> queue = new java.util.ArrayDeque<>();
        queue.add(root);
        View found = null;
        int visited = 0;
        while (!queue.isEmpty()) {
            if (++visited > 512) throw new Unavailable("capture-failed");
            View current = queue.removeFirst();
            if (current.getId() != View.NO_ID
                    && type.equals(current.getClass().getName())
                    && resource.equals(
                            current.getResources().getResourceEntryName(current.getId()))) {
                if (found != null) throw new Unavailable("no-grid");
                found = current;
            }
            if (current instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) current;
                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
            }
        }
        return found;
    }

    private static String label(View root) throws Exception {
        java.util.ArrayDeque<View> queue = new java.util.ArrayDeque<>();
        queue.add(root);
        String found = null;
        int visited = 0;
        while (!queue.isEmpty()) {
            if (++visited > 64) throw new Unavailable("capture-failed");
            View view = queue.removeFirst();
            if (view instanceof TextView) {
                String value = ((TextView) view).getText().toString();
                if (!value.isEmpty()) {
                    if (found != null) throw new Unavailable("capture-failed");
                    found = value;
                }
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int index = 0; index < group.getChildCount(); index++)
                    queue.add(group.getChildAt(index));
            }
        }
        return found;
    }

    private static JSONArray bounds(View view) {
        int[] position = new int[2];
        view.getLocationOnScreen(position);
        return new JSONArray()
                .put(position[0])
                .put(position[1])
                .put(position[0] + view.getWidth())
                .put(position[1] + view.getHeight());
    }

    private static Object call(Object target, String method) throws Exception {
        return target.getClass().getMethod(method).invoke(target);
    }

    private static int number(Object value) {
        return ((Number) value).intValue();
    }

    private static final class Unavailable extends Exception {
        Unavailable(String reason) {
            super(reason);
        }
    }
}
