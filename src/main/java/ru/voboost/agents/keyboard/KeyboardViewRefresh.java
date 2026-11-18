package ru.voboost.agents.keyboard;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Publishes the OEM hide-and-cache-reset transition used when a keyboard agent
 * releases a currently visible keyboard. Free 6.0.3 uses the same order in
 * {@code QingganIME.updateThemeStyle}: {@code requestHideSelf(0)}, then
 * {@code SkbPool.resetCachedSkb()}. The next OEM {@code onStartInputView}
 * recreates the container and loads an uncached keyboard.
 */
public final class KeyboardViewRefresh {
    /** Synchronous main-thread publication seam. */
    public interface MainThreadRunner {
        void runAndWait(Runnable action);
    }

    /** Exact OEM operations needed by the stop transition. */
    public interface OemContract {
        Object currentImeService() throws Throwable;

        void requestHideSelf(Object imeService) throws Throwable;

        void resetCachedKeyboard() throws Throwable;
    }

    private KeyboardViewRefresh() {}

    /**
     * Run the exact OEM transition on the main thread. Any dispatch, hide, or
     * cache-reset failure is propagated so the caller keeps cleanup pending.
     */
    public static void publishRequired(MainThreadRunner mainThread, final OemContract contract) {
        if (mainThread == null || contract == null) {
            throw new IllegalStateException("keyboard-view-refresh-contract-unavailable");
        }
        mainThread.runAndWait(
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            Object imeService = contract.currentImeService();
                            if (imeService != null) contract.requestHideSelf(imeService);
                            contract.resetCachedKeyboard();
                        } catch (RuntimeException failure) {
                            throw failure;
                        } catch (Error failure) {
                            throw failure;
                        } catch (Throwable failure) {
                            throw new IllegalStateException(
                                    "keyboard-view-refresh-publication-failed", failure);
                        }
                    }
                });
    }

    /** Resolve and validate the exact Free 6.0.3 OEM members before hooks are installed. */
    public static OemContract resolveRequired(
            final KeyboardOemContract.EnglishProfile profile,
            final Object inputModeSwitcher,
            final String agentId) {
        if (profile == null || inputModeSwitcher == null) {
            throw new IllegalStateException("keyboard-view-refresh-target-unavailable");
        }
        try {
            final java.lang.reflect.Field imeServiceField = profile.field("switcher-ime-service");
            if (Modifier.isStatic(imeServiceField.getModifiers())
                    || imeServiceField.getType() != profile.type("qinggan-ime-class")) {
                throw new IllegalStateException("keyboard-ime-service-field-mismatch");
            }
            final Method requestHideSelf = profile.method("ime-request-hide");
            if (Modifier.isStatic(requestHideSelf.getModifiers())
                    || requestHideSelf.getReturnType() != Void.TYPE) {
                throw new IllegalStateException("keyboard-hide-contract-mismatch");
            }
            return new OemContract() {
                @Override
                public Object currentImeService() {
                    return profile.get("switcher-ime-service", inputModeSwitcher);
                }

                @Override
                public void requestHideSelf(Object imeService) throws Throwable {
                    profile.invoke("ime-request-hide", imeService, Integer.valueOf(0));
                }

                @Override
                public void resetCachedKeyboard() {
                    KeyboardModeUtils.resetCachedSkbRequired(profile, agentId);
                }
            };
        } catch (RuntimeException failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("keyboard-view-refresh-contract-mismatch", failure);
        }
    }
}
