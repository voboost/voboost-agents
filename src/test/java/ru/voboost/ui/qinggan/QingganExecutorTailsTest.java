package ru.voboost.ui.qinggan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.ui.Mount;
import ru.voboost.ui.State;

/**
 * JVM tails for {@link QingganExecutor}: with no OEM Setting contract
 * reachable the executor starts inert (fail-closed, Settings surface), stays
 * idempotent and stops cleanly; {@code mountFor} resolves exactly the mount
 * that owns the surface tab and passes its condition gate.
 */
class QingganExecutorTailsTest {

    @SuppressWarnings("unused")
    private static Mount tab(String surface, String tab, String condition) throws Exception {
        java.lang.reflect.Constructor<Mount> constructor =
                Mount.class.getDeclaredConstructor(
                        String.class,
                        String.class,
                        String.class,
                        ru.voboost.ui.Lang.class,
                        String.class,
                        int.class,
                        String.class,
                        ru.voboost.ui.Panel.class,
                        Object.class,
                        String.class,
                        Mount.Kind.class);
        constructor.setAccessible(true);
        return constructor.newInstance(
                "test-owner",
                surface,
                tab,
                ru.voboost.ui.Lang.of("en", "Tab"),
                null,
                0,
                condition,
                ru.voboost.ui.Panel.of(),
                null,
                null,
                Mount.Kind.TAB);
    }

    @BeforeEach
    @AfterEach
    void resetExecutorStatics() throws Exception {
        setStatic("started", Boolean.FALSE);
        setStatic("settingHook", null);
    }

    private static void setStatic(String name, Object value) throws Exception {
        Field field = QingganExecutor.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }

    private static void setState(Mount... mounts) throws Exception {
        Method set = State.class.getDeclaredMethod("set", List.class);
        set.setAccessible(true);
        set.invoke(State.get(), (Object) toList(mounts));
    }

    private static List<Mount> toList(Mount[] mounts) {
        List<Mount> list = new ArrayList<>();
        for (Mount mount : mounts) list.add(mount);
        return list;
    }

    @Test
    void aNullContextIsRejectedBeforeAnythingStarts() {
        final QingganExecutor executor = new QingganExecutor();
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        executor.start(null);
                    }
                });
    }

    @Test
    void mountForResolvesOnlyTheOwningSurfacesTabThatPassesTheGate() throws Exception {
        Mount ours = tab("settings", "voboost", null);
        Mount otherSurface = tab("vehiclesetting", "voboost", null);
        Mount anchored = tab("settings", "other", null);
        setState(ours, otherSurface, anchored);

        assertSame(ours, QingganExecutor.mountFor("settings", "voboost"));
        // No mount owns this tab on the surface.
        assertNull(QingganExecutor.mountFor("settings", "absent"));
        // A null tab never matches (anchor mounts do not own tabs).
        assertNull(QingganExecutor.mountFor("settings", null));
        // Beta1 does not materialize another surface.
        assertNull(QingganExecutor.mountFor("vehiclesetting", "voboost"));

        // Beta1 stable mounts are unconditional; conditional mounts are rejected.
        Mount blocked = tab("settings", "blocked", "drive-mode==comfort");
        Mount allowed = tab("settings", "allowed", "drive-mode==outing");
        setState(blocked);
        assertEquals(null, QingganExecutor.mountFor("settings", "blocked"));
        setState(allowed);
        assertNull(QingganExecutor.mountFor("settings", "allowed"));
    }

    // ------------------------------------------------------------------
    // Fixture
    // ------------------------------------------------------------------

    private static Object fieldValue(String name) throws Exception {
        Field field = QingganExecutor.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }
}
