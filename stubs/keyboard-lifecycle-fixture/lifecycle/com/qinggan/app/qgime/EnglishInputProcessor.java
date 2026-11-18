package com.qinggan.app.qgime;

import android.view.KeyEvent;
import android.view.inputmethod.InputConnection;

import com.qinggan.util.debug.CommandExecution;

/**
 * OEM slice member extracted verbatim from the retained A09 CN 6.0.3 origin
 * (QGIME b4ed93c09a9a, app/src/main/java/com/qinggan/app/qgime/
 * EnglishInputProcessor.java) by stage 031; see
 * stubs/fixtures/free09-cn-603/ime-a09-slice-manifest.json. Compilation of
 * the extracted body against android.jar requires only the CommandExecution
 * constant (carried below with the same constant definition as the origin);
 * no other adaptation is applied.
 *
 * Stage 032: the OEM entry {@link #processKey} owns the hook dispatch (the
 * LSPlant-backed agent registers on this member in process); the origin body
 * is preserved VERBATIM and renamed in {@link #processKeyOriginal}. The
 * dispatch contract: no registration -> the original body runs exactly
 * once; a hook result -> the hook owns the call and the original does not
 * run; unhook -> back to stock. The original never re-enters the dispatch
 * (no recursion: processKeyOriginal contains no dispatch call).
 */
public class EnglishInputProcessor {
    private int mLastKeyCode = 0;

    /**
     * The OEM-owned entry point: the hook target member the production
     * RU-agent contract binds as processor-process-key.
     */
    public boolean processKey(InputConnection inputConnection, KeyEvent keyEvent, boolean z, boolean z2) {
        ImeHookAdapter.Outcome outcome =
                ImeHookAdapter.interceptDispatch(this, inputConnection, keyEvent, z, z2);
        if (outcome.throwable != null) {
            // A failing hook chain must fail loudly, not silently degrade to
            // stock (silent stock is the exact production hazard the bounded
            // terminal-callback contract exists to expose).
            throw new IllegalStateException("ime-hook-dispatch-failed", outcome.throwable);
        }
        if (outcome.consumed && outcome.resultTouched) {
            return Boolean.TRUE.equals(outcome.result);
        }
        return processKeyOriginal(inputConnection, keyEvent, z, z2);
    }

    /** The origin body, extracted verbatim; renamed only. */
    public boolean processKeyOriginal(InputConnection inputConnection, KeyEvent keyEvent, boolean z, boolean z2) {
        int i;
        if (inputConnection == null || keyEvent == null) {
            return false;
        }
        int keyCode = keyEvent.getKeyCode();
        inputConnection.getTextBeforeCursor(2, 0);
        if (keyCode < 29 || keyCode > 54) {
            i = (keyCode < 7 || keyCode > 16) ? keyCode == 55 ? 44 : keyCode == 56 ? 46 : keyCode == 75 ? 39 : keyCode == 77 ? 64 : keyCode == 76 ? 47 : 0 : (keyCode - 7) + 48;
        } else {
            i = (keyCode - 29) + 97;
            if (z) {
                i = (i + 65) - 97;
            }
        }
        if (i != 0) {
            if (!z2) {
                return true;
            }
            int i2 = this.mLastKeyCode;
            if ((59 == i2 || 59 == i2) && i >= 97 && i <= 122) {
                i = (i - 97) + 65;
            }
            String strValueOf = String.valueOf((char) i);
            inputConnection.commitText(strValueOf, strValueOf.length());
            this.mLastKeyCode = keyCode;
            return true;
        }
        this.mLastKeyCode = keyCode;
        String str = null;
        if (67 == keyCode) {
            if (z2) {
                inputConnection.deleteSurroundingText(1, 0);
            }
        } else if (66 == keyCode) {
            str = CommandExecution.COMMAND_LINE_END;
        } else {
            if (62 != keyCode) {
                return false;
            }
            str = " ";
        }
        if (str != null && z2) {
            inputConnection.commitText(str, str.length());
        }
        return true;
    }
}
