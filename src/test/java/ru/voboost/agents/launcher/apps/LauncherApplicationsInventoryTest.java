package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class LauncherApplicationsInventoryTest {
    private static final class Store implements LauncherApplicationsInventory.Store {
        final Map<String, String> values = new HashMap<>();

        @Override
        public String read(String key) {
            return values.get(key);
        }

        @Override
        public void write(String key, String value) {
            values.put(key, value);
        }
    }

    private Store committed(List<LauncherApplicationsInventory.Item> items) throws Exception {
        Store store = new Store();
        LauncherApplicationsInventory.publish(store, items);
        JSONObject first = new JSONObject(store.read("inventory-0"));
        int pages = first.getInt("pages");
        for (int i = 0; i < pages; i++) {
            JSONObject page = new JSONObject(store.read("inventory-" + i));
            store.write("inventory-" + i, page.put("revision", 42).toString());
        }
        store.write(
                "inventory-index",
                new JSONObject()
                        .put("schemaVersion", 1)
                        .put("snapshot", first.getString("snapshot"))
                        .put("revision", 42)
                        .put("pages", pages)
                        .toString());
        return store;
    }

    @Test
    void originalBindingSurvivesAuthenticatedPageRoundTrip() throws Exception {
        String id = LauncherAppsIdentity.original(0, "account", "contract", "music");
        Store store =
                committed(
                        Collections.singletonList(
                                new LauncherApplicationsInventory.Item(
                                        id, "Music", "original", "com.qinggan.music", 0)));
        LauncherApplicationsInventory.Snapshot result = LauncherApplicationsInventory.read(store);
        assertNotNull(result);
        assertEquals("com.qinggan.music", result.items.get(0).packageName);
        assertEquals(0, result.items.get(0).userId);
        String before = result.identity;
        Store other =
                committed(
                        Collections.singletonList(
                                new LauncherApplicationsInventory.Item(
                                        id, "Music", "original", "com.qinggan.video", 0)));
        assertNotEquals(before, LauncherApplicationsInventory.read(other).identity);
    }

    @Test
    void readsCompleteSnapshotAndKeepsFolderSingleRow() throws Exception {
        Store store =
                committed(
                        Arrays.asList(
                                new LauncherApplicationsInventory.Item(
                                        "o.folder", "Folder", "folder"),
                                new LauncherApplicationsInventory.Item(
                                        "i.app", "App", "installed")));
        LauncherApplicationsInventory.Snapshot snapshot = LauncherApplicationsInventory.read(store);
        assertNotNull(snapshot);
        assertEquals(42, snapshot.revision);
        assertEquals(2, snapshot.items.size());
        assertEquals("folder", snapshot.items.get(0).kind);
        assertThrows(
                UnsupportedOperationException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        snapshot.items.clear();
                    }
                });
    }

    @Test
    void rejectsMissingMixedAndStalePages() throws Exception {
        Store store =
                committed(
                        Collections.singletonList(
                                new LauncherApplicationsInventory.Item(
                                        "i.app", "App", "installed")));
        String original = store.read("inventory-0");
        store.write("inventory-0", new JSONObject(original).put("revision", 43).toString());
        assertNull(LauncherApplicationsInventory.read(store));
        store.write(
                "inventory-0",
                new JSONObject(original)
                        .put("snapshot", String.join("", Collections.nCopies(64, "0")))
                        .toString());
        assertNull(LauncherApplicationsInventory.read(store));
        store.values.remove("inventory-0");
        assertNull(LauncherApplicationsInventory.read(store));
    }

    @Test
    void pagesAreBoundedAndDuplicateIdentityRejected() throws Exception {
        List<LauncherApplicationsInventory.Item> rows = new ArrayList<>();
        for (int i = 0; i < 150; i++)
            rows.add(
                    new LauncherApplicationsInventory.Item(
                            "i.app" + i,
                            "Application "
                                    + i
                                    + " "
                                    + String.join("", Collections.nCopies(80, "x")),
                            "installed"));
        List<String> pages = LauncherApplicationsInventory.pages(rows);
        assertTrue(pages.size() > 1);
        assertTrue(pages.size() <= 32);
        for (String page : pages)
            assertTrue(page.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 4096);
        assertNotNull(LauncherApplicationsInventory.read(committed(rows)));
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Exception {
                        LauncherApplicationsInventory.pages(
                                Arrays.asList(rows.get(0), rows.get(0)));
                    }
                });
    }

    @Test
    void indexChangedDuringReadDoesNotPublishMixedInventory() throws Exception {
        Store committed =
                committed(
                        Collections.singletonList(
                                new LauncherApplicationsInventory.Item(
                                        "i.app", "App", "installed")));
        LauncherApplicationsInventory.Store racing =
                new LauncherApplicationsInventory.Store() {
                    int reads;

                    @Override
                    public String read(String key) {
                        if (key.equals("inventory-index") && ++reads > 1) return null;
                        return committed.read(key);
                    }

                    @Override
                    public void write(String key, String value) {}
                };
        assertNull(LauncherApplicationsInventory.read(racing));
    }
}
