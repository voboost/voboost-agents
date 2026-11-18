package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.junit.runner.RunWith;
import org.robolectric.annotation.Config;

import com.pateo.material.dialog.DelayDialog;
import com.pateo.material.dialog.QGToast;
import com.qinggan.app.qgime.QingganIME;
import com.qinggan.app.qgime.SoftKey;
import com.qinggan.theme.ThemeManager;

/**
 * Stage-063 (report-059 step 059c): the minimal QingganIME face and the
 * VARIANT selector control.
 *
 * <ul>
 *   <li><b>incomplete variant</b> (stage-059b/059c faces hidden by the gate's
 *       parent-delegating loader): the production selector fails terminally
 *       with the keyboard-contract reason — the fail-closed evidence of the
 *       stage-035 suite, now explicitly variant-scoped;</li>
 *   <li><b>complete variant</b> (the real test classloader): the production
 *       selector SUCCEEDS — every match face (QingganIME.onCreate,
 *       XmlKeyboardLoader.loadKeyboard, SkinQGApplication.getInstance,
 *       InputModeSwitcher.getInstance/...) and every binding face (including
 *       the namePolicy-ignore unique fields mSkbContainer/mImeService and the
 *       MODE_SKB_SYMBOL1_HW/MODE_SKB_SYMBOL2_HW static constants) resolves;</li>
 *   <li>QingganIME minimal face per the A09 DEX
 *       (artifacts-task-052/dexdump-d-QingganIME-primary.txt): PUBLIC class
 *       extends InputMethodService; onCreate/requestHideSelf(I)/
 *       responseSoftKeyEvent(SoftKey)/getCurrentDisplayId declared public;
 *       resetToIdleState(Z) PRIVATE (origin access 0x0002); fields
 *       mSkbContainer/mImeState private. getCurrentDisplayId carries the DEX
 *       body (no container -> identity fallback 0 on the primary identity);
 *       responseSoftKeyEvent carries the null-key guard and fails closed on
 *       the dispatch (414-insns switch declared omitted).</li>
 * </ul>
 *
 * The public POSITIVE lifecycle (ready/hooks/glyph) remains stage-059d.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KeyboardRuOemQingganImeFaceTest {

    @Test
    public void selectorFailsClosedOnIncompleteVariant() {
        assertTrue("the incomplete variant reproduces the pre-059 fail-closed "
                        + "selection (QingganIME hidden)",
                KeyboardRuContractRuntimeSliceGate
                        .selectorFailsClosedOnIncompleteVariant());
    }

    @Test
    public void selectorSelectsOnCompleteVariant() {
        Object selection = KeyboardRuContractRuntimeSliceGate
                .selectorSelectsOnCompleteVariant();
        assertNotNull("the production selector SUCCEEDS on the complete "
                + "variant (every match and binding face resolves)", selection);
    }

    @Test
    public void qingganImeClassAbiMatchesOriginDex() throws Exception {
        Class<?> c = QingganIME.class;
        assertTrue("origin QingganIME is PUBLIC", Modifier.isPublic(c.getModifiers()));
        assertEquals("origin superclass is InputMethodService",
                android.inputmethodservice.InputMethodService.class,
                c.getSuperclass());
        Method onCreate = c.getDeclaredMethod("onCreate");
        assertTrue(Modifier.isPublic(onCreate.getModifiers()));
        Method hide = c.getDeclaredMethod("requestHideSelf", int.class);
        assertTrue(Modifier.isPublic(hide.getModifiers()));
        // ORIGIN access 0x0002 PRIVATE (dex 13b0d4) — resetToIdleState stays
        // private on the slice.
        Method reset = c.getDeclaredMethod("resetToIdleState", boolean.class);
        assertTrue(Modifier.isPrivate(reset.getModifiers()));
        Method response = c.getDeclaredMethod("responseSoftKeyEvent", SoftKey.class);
        assertTrue(Modifier.isPublic(response.getModifiers()));
        Method display = c.getDeclaredMethod("getCurrentDisplayId");
        assertTrue(Modifier.isPublic(display.getModifiers()));
        assertEquals(int.class, display.getReturnType());
        // Origin fields mSkbContainer (DEX field@0b6b) and mImeState (0b63);
        // both member types are ORIGIN package-private (access 0x0000), so
        // compare by name. The field ACCESS flags are private (the
        // ime-skb-container binding requires private non-static unique).
        Field container = c.getDeclaredField("mSkbContainer");
        assertEquals("com.qinggan.app.qgime.SkbContainer",
                container.getType().getName());
        assertTrue(Modifier.isPrivate(container.getModifiers()));
        assertFalse(Modifier.isStatic(container.getModifiers()));
        Field state = c.getDeclaredField("mImeState");
        assertEquals("com.qinggan.app.qgime.QingganIME$ImeState",
                state.getType().getName());
        // the lifecycle switcher-retention field the contract binds with
        // namePolicy ignore: private non-static InputModeSwitcher-typed.
        Field switcher = c.getDeclaredField("mInputModeSwitcher");
        assertEquals("com.qinggan.app.qgime.InputModeSwitcher",
                switcher.getType().getName());
        assertTrue(Modifier.isPrivate(switcher.getModifiers()));
    }

    @Test
    public void qingganImeGetCurrentDisplayIdFallsBackToZeroOnPrimaryIdentity() {
        QingganIME ime = new QingganIME();
        // No container attached (the slice never attaches a real view): the
        // DEX body takes the identity fallback branch.
        assertNull(readContainer(ime));
        assertEquals("primary identity: TextUtils.equals(IME_SECOND_NAME,"
                        + " APPLICATION_ID) is false -> display id 0",
                0, ime.getCurrentDisplayId());
        // The second-build semantics stay in SecondImeIdentity (1): the
        // discriminator is the build identity, not the class.
        assertEquals(1, com.qinggan.app.qgime.SecondImeIdentity.fallbackDisplayId(
                com.qinggan.app.qgime.SecondImeIdentity.SECOND_APPLICATION_ID));
    }

    private static Object readContainer(QingganIME ime) {
        try {
            Field f = QingganIME.class.getDeclaredField("mSkbContainer");
            f.setAccessible(true);
            return f.get(ime);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    public void responseSoftKeyEventCarriesNullGuardAndFailsClosedDispatch() {
        QingganIME ime = new QingganIME();
        // DEX 13b128 0004-0006: the null-key guard returns silently.
        ime.responseSoftKeyEvent(null);
        // The key-dispatch switch (414 insns) is a declared omission:
        // fail CLOSED, never a silent degrade.
        try {
            ime.responseSoftKeyEvent(new SoftKey());
            fail("the responseSoftKeyEvent dispatch must fail closed on the "
                    + "059c minimal face");
        } catch (UnsupportedOperationException expected) {
            assertTrue(expected.getMessage().contains("oem-ime-entry-unsupported"));
        }
    }

    @Test
    public void pateoBindingFacesResolveAndFailClosed() {
        // The contract binding makeText(Context, CharSequence, I)DelayDialog
        // resolves on the shell; the OEM toast pipeline is not built.
        DelayDialog dialog = QGToast.makeText(
                org.robolectric.RuntimeEnvironment.getApplication(), "voboost", 0);
        assertNotNull(dialog);
        try {
            dialog.show();
            fail("the DelayDialog shell must fail closed");
        } catch (UnsupportedOperationException expected) {
            assertTrue(expected.getMessage().contains("oem-pateo-dialog"));
        }
        // ThemeManager face (pulled forward per the loadSkbTemplate call
        // path): constants verbatim, instance pinned.
        assertSame(ThemeManager.getInstance(null), ThemeManager.getInstance(null));
        assertEquals("simple", ThemeManager.DEFAULT_THEME_TITLE2);
    }
}
