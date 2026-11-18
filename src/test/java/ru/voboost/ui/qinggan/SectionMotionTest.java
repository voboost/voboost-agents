package ru.voboost.ui.qinggan;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import android.view.View;

import org.junit.jupiter.api.Test;

class SectionMotionTest {
    public static class Capability {
        public void expand(View view) {}

        public static void collapse(View view) {}

        public int cancelExpand() {
            return 0;
        }

        public void failing(View view) {
            throw new IllegalStateException("unsupported view");
        }

        public void fatal(View view) {
            throw new OutOfMemoryError("fatal");
        }
    }

    @Test
    void capabilityRequiresPublicInstanceVoidMethodsWithExactArguments() throws Exception {
        assertEquals(
                "expand", SectionMotion.method(Capability.class, "expand", View.class).getName());
        assertMissing("expand");
        assertMissing("collapse", View.class);
        assertMissing("cancelExpand");
    }

    private static void assertMissing(String name, Class<?>... arguments) throws Exception {
        try {
            SectionMotion.method(Capability.class, name, arguments);
            fail("Unexpected capability: " + name);
        } catch (NoSuchMethodException expected) {
            // The host method does not meet the required signature.
        }
    }

    @Test
    void throwingOemDisablesNativeAndLaterTogglesAndDetachUseFallback() throws Exception {
        final List<String> calls = new ArrayList<>();
        final Capability capability = new Capability();
        final Method failing = SectionMotion.method(Capability.class, "failing", View.class);
        SectionMotion motion =
                new SectionMotion(
                        new SectionMotion.Animation() {
                            @Override
                            public boolean show(boolean visible) {
                                calls.add("native:" + visible);
                                return SectionMotion.invoke(
                                        capability, failing, new Object[] {null});
                            }

                            @Override
                            public boolean cancel(boolean visible) {
                                calls.add("cancel:" + visible);
                                return true;
                            }
                        },
                        new SectionMotion.Fallback() {
                            @Override
                            public void activate(boolean visible) {
                                calls.add("activate:" + visible);
                            }

                            @Override
                            public void show(boolean visible) {
                                calls.add("fallback:" + visible);
                            }

                            @Override
                            public void cancel(boolean visible) {
                                calls.add("detach:" + visible);
                            }
                        },
                        true);
        motion.update(false);
        motion.update(true);
        motion.update(false);
        motion.onViewDetachedFromWindow(null);
        assertEquals(
                Arrays.asList(
                        "cancel:true",
                        "native:false",
                        "cancel:false",
                        "activate:false",
                        "fallback:true",
                        "fallback:false",
                        "detach:false"),
                calls);
    }

    @Test
    void fatalOemFailureIsNotSwallowed() throws Exception {
        try {
            SectionMotion.invoke(
                    new Capability(),
                    SectionMotion.method(Capability.class, "fatal", View.class),
                    new Object[] {null});
            fail("Fatal error must propagate");
        } catch (OutOfMemoryError expected) {
            assertEquals("fatal", expected.getMessage());
        }
    }
}
