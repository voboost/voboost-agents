package ru.voboost.agents.keyboard.ru;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.json.JSONObject;
import org.robolectric.RuntimeEnvironment;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractExecutor;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.keyboard.KeyboardContractRuntime;

/**
 * Stage 063 (report-059 step 059c) VARIANT control gate (test-only): proves
 * the PRODUCTION selector path used inside {@code KeyboardRuAgent.startAsync}
 * behaves per the variant classloader the selector probes:
 *
 * <ul>
 *   <li><b>incomplete variant</b> — a parent-delegating loader that HIDES the
 *       stage-059b/059c faces (QingganIME, the skb model family, XmlKeyboardLoader,
 *       ThemeManager/SkinQGApplication, the pateo dialog shells) reproduces the
 *       pre-059 slice face set: the selector fails terminally with the
 *       production {@code keyboard-contract-*} reason (the fail-closed
 *       evidence of the stage-035 public lifecycle suite, now explicitly
 *       variant-scoped);</li>
 *   <li><b>complete variant</b> — the real test classloader carrying the full
 *       origin-ABI face set: {@code KeyboardContractRuntime.select}
 *       SUCCEEDS (returns the selected contract) — the stage-059 match and
 *       binding faces all resolve.</li>
 * </ul>
 *
 * <p>No production source is involved beyond calling the public selector
 * and executor factory; no member is fabricated. The public POSITIVE
 * lifecycle (ready/hooks/glyph) remains stage-059d and is not claimed
 * here.</p>
 */
final class KeyboardRuContractRuntimeSliceGate {

    /**
     * The stage-059b/059c faces the INCOMPLETE variant hides: without them
     * the slice reproduces the pre-059 face set the fail-closed evidence was
     * recorded against.
     */
    private static final Set<String> HIDDEN_PREFIXES = new HashSet<>(Arrays.asList(
            "com.qinggan.app.qgime.QingganIME",
            "com.qinggan.app.qgime.XmlKeyboardLoader",
            "com.qinggan.app.qgime.SkbTemplate",
            "com.qinggan.app.qgime.SkbContainer",
            "com.qinggan.app.qgime.SoftKey",
            "com.qinggan.app.qgime.KeyRecord",
            "com.qinggan.app.qgime.KeyIconRecord",
            "com.qinggan.theme.",
            "com.pateo.material.dialog."));

    private KeyboardRuContractRuntimeSliceGate() {}

    static boolean isIncompleteVariantHiddenFace(String name) {
        for (String prefix : HIDDEN_PREFIXES) {
            if (name.equals(prefix) || name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The incomplete-variant loader: every stage-059b/059c face raises
     * ClassNotFoundException; everything else delegates to the parent (the
     * test classloader with the full slice + production agent).
     */
    static ClassLoader incompleteVariantLoader() {
        return new ClassLoader(KeyboardRuContractRuntimeSliceGate.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve)
                    throws ClassNotFoundException {
                if (isIncompleteVariantHiddenFace(name)) {
                    throw new ClassNotFoundException(
                            name + " (incomplete variant hides the stage-059 faces)");
                }
                return super.loadClass(name, resolve);
            }
        };
    }

    /**
     * The incomplete-variant control: the probe sees the pre-059 face set
     * (InputModeSwitcher with switchModeForUserKey:(IZ)I + saveInputMode;
     * QingganIME ABSENT) and the production select over the same context
     * fails terminally with the keyboard-contract reason.
     */
    static boolean selectorFailsClosedOnIncompleteVariant() {
        AgentContractExecutor probe = null;
        try {
            probe = AgentContractExecutor.create(fixtureContext(incompleteVariantLoader()));
            if (!probe.hasClass("com.qinggan.app.qgime.InputModeSwitcher")) return false;
            if (probe.hasClass("com.qinggan.app.qgime.QingganIME")) return false;
            if (!probe.hasClass("com.qinggan.app.qgime.EnglishInputProcessor")) return false;
            if (!probe.hasMethod(
                    "com.qinggan.app.qgime.InputModeSwitcher",
                    "switchModeForUserKey",
                    "(IZ)I",
                    false)) {
                return false;
            }
            if (!probe.hasMethod(
                    "com.qinggan.app.qgime.InputModeSwitcher",
                    "saveInputMode",
                    "(I)V",
                    false)) {
                return false;
            }
        } finally {
            if (probe != null) probe.close();
        }
        try {
            KeyboardContractRuntime.select(fixtureContext(incompleteVariantLoader()),
                    "keyboard-ru");
            return false;
        } catch (IllegalStateException expected) {
            String message = expected.getMessage();
            return message != null && message.startsWith("keyboard-contract-");
        }
    }

    /**
     * The complete-variant control: over the real test classloader (every
     * stage-059 match and binding face present) the production select
     * SUCCEEDS and returns the selected contract.
     */
    static Object selectorSelectsOnCompleteVariant() {
        return KeyboardContractRuntime.select(fixtureContext(
                KeyboardRuContractRuntimeSliceGate.class.getClassLoader()),
                "keyboard-ru");
    }

    /** Diagnostics fixture for the complete-variant face probe. */
    static AgentContext fixtureContextForDiagnostics() {
        return fixtureContext(KeyboardRuContractRuntimeSliceGate.class.getClassLoader());
    }

    /** Fixture context construction with an explicit target classloader. */
    private static AgentContext fixtureContext(ClassLoader loader) {
        return AgentFixtureContexts.createWithHooks(
                "keyboard-ru",
                new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                RuntimeEnvironment.getApplication(),
                loader,
                "com.qinggan.app.qgime",
                new NoopHooks());
    }

    private static final class NoopHooks implements AgentFixtureContexts.Hooks {
        @Override
        public Method hook(Member target, Object callback, Method callbackMethod) {
            ((HookCallback) callback).setBackup((Method) target);
            return (Method) target;
        }

        @Override
        public boolean unhook(Member target) {
            return true;
        }
    }
}
