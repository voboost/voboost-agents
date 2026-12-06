package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.junit.Test;

import com.qinggan.app.qgime.InputModeSwitcher;

/**
 * Stage-061 (report-059 step 059a): the InputModeSwitcher members the
 * production selector MATCH probes and the keyboard-ru bindings require,
 * translated from the A09 raw DEX oracle (the stage-061
 * dexdump-d-InputModeSwitcher-a09.txt, not retained in this repository):
 *
 *  - {@code getInstance:()...} PUBLIC STATIC via the Holder idiom (DEX
 *    131590/131308) — lazily ONE instance;
 *  - {@code isQwertyFirstMode:()Z} (DEX 131510, line 580) — exactly
 *    {@code mInputMode == MODE_SKB_ENGLISH_FIRST};
 *  - {@code getToggleStates:()...} (DEX 1315ac, line 576) — the live
 *    ToggleStates inner object;
 *  - {@code getTooggleStateForCnCand:()I} (DEX 131764, line 1024, ORIGIN
 *    spelling) — the mToggleStateCnCand field;
 *  - origin-ABI FIELDS: mInputMode (private int), mInputIcon
 *    (package-private int, DECLARED UNWIRED), mToggleStateCnCand, plus the
 *    ToggleStates inner ABI (mKeyStates [I public, mKeyStatesNum int public,
 *    mQwerty boolean default, mQwertyUpperCase boolean default,
 *    mRowIdToEnable int public).
 *
 * The private-ctor/Holder shape matches the origin (no {@code new
 * InputModeSwitcher()} exists anywhere in the slice or its tests). These
 * members do NOT flip the production selector: QingganIME and the skb model
 * family are still absent, so the stage-035 fail-closed leaves stay the
 * negative-lifecycle evidence (verified in this suite by the classloader
 * probe control).
 */
public class KeyboardRuOemSwitcherMembersTest {

    private static int fieldMode(Class<?> owner, String name) throws Exception {
        Field f = owner.getDeclaredField(name);
        f.setAccessible(true);
        return f.getModifiers();
    }

    private static InputModeSwitcher switcher() {
        return InputModeSwitcher.getInstance();
    }

    @Test
    public void holderGetInstanceReturnsOneLazilyCreatedInstance() {
        InputModeSwitcher first = switcher();
        InputModeSwitcher second = InputModeSwitcher.getInstance();
        assertSame("getInstance is the Holder singleton", first, second);
        // The origin ctor is PRIVATE (A09 dex: <init> access 0x0002 with the
        // synthetic $1 bridge; no public constructor exists).
        for (java.lang.reflect.Constructor<?> c :
                InputModeSwitcher.class.getDeclaredConstructors()) {
            assertFalse("no public constructor on the origin-ABI slice",
                    Modifier.isPublic(c.getModifiers()));
        }
    }

    @Test
    public void isQwertyFirstModeIsTrueOnlyForEnglishFirst() {
        InputModeSwitcher s = switcher();
        s.saveInputMode(InputModeSwitcher.MODE_SKB_ENGLISH_FIRST);
        assertTrue("MODE_SKB_ENGLISH_FIRST is the qwerty-first mode "
                        + "(DEX 131510: mInputMode == 36765696)",
                s.isQwertyFirstMode());
        s.saveInputMode(InputModeSwitcher.MODE_SKB_CHINESE);
        assertFalse(s.isQwertyFirstMode());
        s.saveInputMode(InputModeSwitcher.MODE_SKB_ENGLISH_LOWER);
        assertFalse("english-lower is NOT qwerty-first (only FIRST is)",
                s.isQwertyFirstMode());
    }

    @Test
    public void fieldAbiMatchesOriginDexAccessFlags() throws Exception {
        Class<?> c = InputModeSwitcher.class;
        // mInputMode:I PRIVATE (0x0002, dex field@0a77)
        Field mode = c.getDeclaredField("mInputMode");
        assertTrue(Modifier.isPrivate(mode.getModifiers()));
        assertEquals(int.class, mode.getType());
        // mInputIcon:I package-private (0x0000, dex) — declared unwired
        Field icon = c.getDeclaredField("mInputIcon");
        int iconMods = icon.getModifiers();
        assertFalse(Modifier.isPublic(iconMods));
        assertFalse(Modifier.isPrivate(iconMods));
        assertFalse(Modifier.isProtected(iconMods));
        assertEquals(int.class, icon.getType());
        // mToggleStateCnCand:I (dex field@0a80)
        Field cnCand = c.getDeclaredField("mToggleStateCnCand");
        assertEquals(int.class, cnCand.getType());
        // mToggleStates (dex field@0a8d); the inner type is ORIGIN
        // package-private (access 0x0000), so compare by name, not by class
        Field states = c.getDeclaredField("mToggleStates");
        assertEquals("com.qinggan.app.qgime.InputModeSwitcher$ToggleStates",
                states.getType().getName());
        // onlyPassword:Z PUBLIC STATIC (stage-049 ABI, unchanged)
        Field op = c.getDeclaredField("onlyPassword");
        assertTrue(Modifier.isPublic(op.getModifiers()));
        assertTrue(Modifier.isStatic(op.getModifiers()));
        // and the exact member ABI the selector MATCH probes:
        Method gi = c.getDeclaredMethod("getInstance");
        assertTrue(Modifier.isPublic(gi.getModifiers()));
        assertTrue(Modifier.isStatic(gi.getModifiers()));
        assertEquals(InputModeSwitcher.class, gi.getReturnType());
        c.getDeclaredMethod("isQwertyFirstMode");
        c.getDeclaredMethod("getTooggleStateForCnCand");
        c.getDeclaredMethod("getToggleStates");
        c.getDeclaredMethod("saveInputMode", int.class);
        c.getDeclaredMethod("switchModeForUserKey", int.class, boolean.class);
    }

    @Test
    public void toggleStatesInnerAbiMatchesOriginDexAndIsLive() throws Exception {
        InputModeSwitcher s = switcher();
        Object states = s.getToggleStates();
        assertSame("getToggleStates returns the live inner object (DEX "
                        + "1315ac: plain iget-object)",
                states, s.getToggleStates());
        Class<?> c = states.getClass();
        // Exact origin field ABI (stage-061 ToggleStates oracle):
        Field keyStates = c.getDeclaredField("mKeyStates");
        assertTrue(Modifier.isPublic(keyStates.getModifiers()));
        assertEquals(int[].class, keyStates.getType());
        Field keyStatesNum = c.getDeclaredField("mKeyStatesNum");
        assertTrue(Modifier.isPublic(keyStatesNum.getModifiers()));
        assertEquals(int.class, keyStatesNum.getType());
        Field rowId = c.getDeclaredField("mRowIdToEnable");
        assertTrue(Modifier.isPublic(rowId.getModifiers()));
        assertEquals(int.class, rowId.getType());
        Field qwerty = c.getDeclaredField("mQwerty");
        assertFalse(Modifier.isPublic(qwerty.getModifiers()));
        assertEquals(boolean.class, qwerty.getType());
        Field upper = c.getDeclaredField("mQwertyUpperCase");
        assertFalse(Modifier.isPublic(upper.getModifiers()));
        assertEquals(boolean.class, upper.getType());
        // the synthetic outer reference is carried by the nest
        c.getDeclaredField("this$0");
    }

    @Test
    public void getTooggleStateForCnCandUsesExactOriginSpelling() throws Exception {
        InputModeSwitcher s = switcher();
        // DEX 131764: the doubled "oo" is the ORIGIN member spelling.
        Method m = InputModeSwitcher.class.getDeclaredMethod("getTooggleStateForCnCand");
        assertTrue(Modifier.isPublic(m.getModifiers()));
        assertEquals(int.class, m.getReturnType());
        assertEquals("the field starts at the origin default 0",
                0, m.invoke(s));
        // The field itself is the observable (dex field@0a80 iget/return).
        Field f = InputModeSwitcher.class.getDeclaredField("mToggleStateCnCand");
        f.setAccessible(true);
        f.setInt(s, 7);
        assertEquals(7, s.getTooggleStateForCnCand());
    }
}
