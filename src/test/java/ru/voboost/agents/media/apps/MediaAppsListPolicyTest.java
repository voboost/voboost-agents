package ru.voboost.agents.media.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;

class MediaAppsListPolicyTest {
    @Test
    void keepsHardwareSourcesAndCreatesOneExactIdentityPerCatalogEntry() throws Throwable {
        final Row bluetooth = new Row("BT_MUSIC");
        final Row usb = new Row("USB_MUSIC");
        MediaAppsAppCatalog.Entry alpha = entry("org.example.alpha", "Alpha");
        MediaAppsAppCatalog.Entry beta = entry("org.example.beta", "Beta");
        MediaAppsAppCatalog catalog =
                MediaAppsAppCatalog.create(4L, Arrays.asList(beta, alpha), Locale.ROOT);

        MediaAppsListPolicy.Projection result =
                MediaAppsListPolicy.project(
                        Arrays.asList(
                                new Row("KW_MUSIC"),
                                bluetooth,
                                new Row("WECAR_FLOW"),
                                usb,
                                new Row("XMLA_MUSIC"),
                                new Row("RADIO_YUNTING"),
                                new Row("WANGYI_CLOUD"),
                                new Row("CLOUD_DESK")),
                        catalog,
                        new MediaAppsListPolicy.EnumNameReader() {
                            @Override
                            public String mediaEnumName(Object row) {
                                return ((Row) row).name;
                            }
                        },
                        new MediaAppsListPolicy.RowFactory() {
                            @Override
                            public Object create(MediaAppsAppCatalog.Entry entry) {
                                return new Row("WECAR_FLOW");
                            }
                        });

        List<Object> rows = result.rows();
        assertEquals(4, rows.size());
        assertSame(bluetooth, rows.get(0));
        assertSame(usb, rows.get(1));
        assertSame(alpha, result.identities().get(rows.get(2)));
        assertSame(beta, result.identities().get(rows.get(3)));
    }

    @Test
    void registryUsesObjectIdentityEvenWhenRowsAreEqual() {
        MediaAppsRowRegistry registry = new MediaAppsRowRegistry();
        Object surface = new Object();
        Row first = new Row("WECAR_FLOW");
        Row second = new Row("WECAR_FLOW");
        java.util.IdentityHashMap<Object, MediaAppsAppCatalog.Entry> rows =
                new java.util.IdentityHashMap<>();
        MediaAppsAppCatalog.Entry alpha = entry("org.example.alpha", "Alpha");
        MediaAppsAppCatalog.Entry beta = entry("org.example.beta", "Beta");
        rows.put(first, alpha);
        rows.put(second, beta);

        registry.replace(surface, rows);

        assertSame(alpha, registry.find(first));
        assertSame(beta, registry.find(second));
        assertNull(registry.find(new Row("WECAR_FLOW")));
    }

    private static MediaAppsAppCatalog.Entry entry(String packageName, String label) {
        return new MediaAppsAppCatalog.Entry(
                packageName,
                packageName + "/.BrowseService",
                packageName + "/.MainActivity",
                label,
                1L);
    }

    private static final class Row {
        final String name;

        Row(String name) {
            this.name = name;
        }

        @Override
        public boolean equals(Object ignored) {
            return true;
        }

        @Override
        public int hashCode() {
            return 1;
        }
    }
}
