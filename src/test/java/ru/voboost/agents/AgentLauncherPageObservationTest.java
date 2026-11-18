package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class AgentLauncherPageObservationTest {
    @Test
    void unavailableAndroidClockRejectsCaptureBeforeAnyBindingCallback() throws Exception {
        AgentLauncherPageRequest request = validRequest();
        java.util.concurrent.atomic.AtomicInteger callbacks =
                new java.util.concurrent.atomic.AtomicInteger();
        UnsatisfiedLinkError failure =
                assertThrows(
                        UnsatisfiedLinkError.class,
                        new org.junit.jupiter.api.function.Executable() {
                            @Override
                            public void execute() throws Throwable {
                                AgentLauncherPageObservation.capture(
                                        request,
                                        new AgentLauncherPageObservation.Binding() {
                                            @Override
                                            public boolean current() {
                                                callbacks.incrementAndGet();
                                                return true;
                                            }
                                        });
                            }
                        });
        assertTrue(failure.getMessage().contains("android.os.SystemClock.elapsedRealtime"));
        assertEquals(0, callbacks.get());
    }

    @Test
    void entryFailsClosedWithoutAndroidRuntimeAndForMalformedCommands() throws Exception {
        assertNull(AgentEntry.observeLauncherPage(validRequest().command.toString()));
        assertNull(AgentEntry.observeLauncherPage("{}"));
        assertNull(AgentEntry.observeLauncherPage(null));
    }

    private static AgentLauncherPageRequest validRequest() throws Exception {
        return AgentLauncherPageRequest.parse(
                new JSONObject()
                        .put("schemaVersion", 1)
                        .put("operation", "launcher-page-observe")
                        .put("requestId", "a".repeat(64))
                        .put("generationId", "runtime")
                        .put("catalogSha256", "b".repeat(64))
                        .put("documentGeneration", 1)
                        .toString());
    }

    public static final class Pager {
        public int getCurrentItem() {
            return 1;
        }

        public void setCurrentItem(int value) {
            fail("Observer mutated outer pager");
        }
    }

    public static final class Manager {
        int first = 12, offset = 1920;

        public int getCurrentPageFirstPosition() {
            return first;
        }

        public int getTotalPageCount() {
            return 3;
        }

        public int getOffsetX() {
            return offset;
        }

        public void scrollToPosition(int value) {
            fail("Observer mutated inner pager");
        }
    }

    public static final class Adapter {
        public int getItemCount() {
            return 25;
        }
    }

    public static final class Grid {
        public Adapter getAdapter() {
            return new Adapter();
        }

        public int getScrollState() {
            return 0;
        }

        public boolean isComputingLayout() {
            return false;
        }

        public void scrollToPosition(int value) {
            fail("Observer mutated grid");
        }
    }

    @Test
    void observesActualInnerPageWithoutReplacingItWithFirstPageOrBackendOrder() throws Exception {
        Manager manager = new Manager();
        JSONObject later = AgentLauncherPageObservation.metrics(new Pager(), new Grid(), manager);
        assertEquals(1, later.getInt("outerCurrentItem"));
        assertEquals(12, later.getInt("firstPosition"));
        assertEquals(1920, later.getInt("offsetX"));
        assertEquals(3, later.getInt("pageCount"));
        assertEquals(25, later.getInt("itemCount"));
        manager.first = 0;
        manager.offset = 0;
        JSONObject first = AgentLauncherPageObservation.metrics(new Pager(), new Grid(), manager);
        assertEquals(0, first.getInt("firstPosition"));
        assertEquals(0, first.getInt("offsetX"));
        assertEquals(1, first.getInt("outerCurrentItem"));
        manager.offset = 40;
        assertEquals(
                40,
                AgentLauncherPageObservation.metrics(new Pager(), new Grid(), manager)
                        .getInt("offsetX"));
    }

    @Test
    void absentOemGetterCannotBecomeAFirstPageWitness() throws Exception {
        try {
            AgentLauncherPageObservation.metrics(new Pager(), new Grid(), new Object());
            fail("Missing OEM manager was accepted");
        } catch (NoSuchMethodException expected) {
        }
    }

    @Test
    void sortsAttachedChildrenByActualPositionWithoutChangingLabelsOrGeometry() throws Exception {
        JSONObject later =
                new JSONObject()
                        .put("position", 14)
                        .put("label", "Later")
                        .put("bounds", new JSONArray().put(10).put(20).put(30).put(40));
        JSONObject earlier =
                new JSONObject()
                        .put("position", 12)
                        .put("label", "Earlier")
                        .put("bounds", new JSONArray().put(50).put(60).put(70).put(80));
        JSONArray input = new JSONArray().put(later).put(earlier);
        JSONArray result = AgentLauncherPageObservation.orderedItems(input);
        assertSame(earlier, result.getJSONObject(0));
        assertSame(later, result.getJSONObject(1));
        assertSame(later, input.getJSONObject(0));
        assertSame(earlier, input.getJSONObject(1));
        try {
            AgentLauncherPageObservation.orderedItems(new JSONArray().put(later).put(later));
            fail("Duplicate adapter position was accepted");
        } catch (Exception expected) {
            assertEquals("unstable", expected.getMessage());
        }
    }

    @Test
    void asciiSerializationPreservesUnicodeAndRejectsEscapedOverflowExplicitly() throws Exception {
        String label = "\u4e2d\u6587\ud83d\ude80";
        AgentLauncherPageRequest request =
                AgentLauncherPageRequest.parse(
                        new JSONObject()
                                .put("schemaVersion", 1)
                                .put("operation", "launcher-page-observe")
                                .put("requestId", "a".repeat(64))
                                .put("generationId", "runtime")
                                .put("catalogSha256", "b".repeat(64))
                                .put("documentGeneration", 1)
                                .toString());
        String raw =
                AgentLauncherPageObservation.serialize(
                        request, "observed", 10, 11, new JSONObject().put("label", label));
        for (int index = 0; index < raw.length(); index++) assertTrue(raw.charAt(index) < 128);
        assertEquals(label, new JSONObject(raw).getJSONObject("observation").getString("label"));
        JSONObject oversized = new JSONObject().put("label", "\u4e2d".repeat(3000));
        assertTrue(
                oversized.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length
                        < 16384);
        String bounded =
                AgentLauncherPageObservation.serialize(request, "observed", 10, 11, oversized);
        JSONObject rejected = new JSONObject(bounded);
        assertTrue(bounded.length() <= 16384);
        assertEquals("unavailable", rejected.getString("outcome"));
        assertEquals("capture-failed", rejected.getString("reason"));
        assertFalse(rejected.has("observation"));
        assertEquals(10, rejected.getLong("captureStartedBootMs"));
        assertEquals(11, rejected.getLong("captureFinishedBootMs"));
        assertEquals(request.command.getString("requestId"), rejected.getString("requestId"));
    }
}
