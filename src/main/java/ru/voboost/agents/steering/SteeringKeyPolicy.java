package ru.voboost.agents.steering;

import ru.voboost.agents.*;

/** Android-free steering key ownership and MediaSession action policy. */
public final class SteeringKeyPolicy {
    public static final int PHASE_SHORT = 8192;
    static final int STAR_RAW_CODE = 3090;
    static final int SOURCE_TARGET_CODE = 65;
    public static final int NEXT_RAW_CODE = 3;
    public static final int PREVIOUS_RAW_CODE = 4;
    public static final int PLAY_PAUSE_RAW_CODE = 6;

    static final int STATE_PAUSED = 2;
    static final int STATE_PLAYING = 3;

    static final long ACTION_PAUSE = 2L;
    static final long ACTION_PLAY = 4L;
    static final long ACTION_SKIP_TO_PREVIOUS = 16L;
    static final long ACTION_SKIP_TO_NEXT = 32L;
    static final long ACTION_PLAY_PAUSE = 512L;

    public enum Command {
        NONE,
        NEXT,
        PREVIOUS,
        PLAY,
        PAUSE
    }

    private SteeringKeyPolicy() {}

    public static boolean ownsStarShort(
            int rawCode, int rawPhase, int translatedCount, int translatedCode) {
        return rawCode == STAR_RAW_CODE
                && rawPhase == PHASE_SHORT
                && translatedCount == 1
                && translatedCode == SOURCE_TARGET_CODE;
    }

    public static Command sessionCommand(
            int rawCode,
            int rawPhase,
            int translatedCount,
            int translatedCode,
            int playbackState,
            long actions) {
        if (rawPhase != PHASE_SHORT || translatedCount != 1 || translatedCode != rawCode) {
            return Command.NONE;
        }
        if (rawCode == NEXT_RAW_CODE) {
            return playbackState == STATE_PLAYING && supports(actions, ACTION_SKIP_TO_NEXT)
                    ? Command.NEXT
                    : Command.NONE;
        }
        if (rawCode == PREVIOUS_RAW_CODE) {
            return playbackState == STATE_PLAYING && supports(actions, ACTION_SKIP_TO_PREVIOUS)
                    ? Command.PREVIOUS
                    : Command.NONE;
        }
        if (rawCode != PLAY_PAUSE_RAW_CODE) return Command.NONE;
        if (playbackState == STATE_PLAYING
                && (supports(actions, ACTION_PAUSE) || supports(actions, ACTION_PLAY_PAUSE))) {
            return Command.PAUSE;
        }
        if (playbackState == STATE_PAUSED
                && (supports(actions, ACTION_PLAY) || supports(actions, ACTION_PLAY_PAUSE))) {
            return Command.PLAY;
        }
        return Command.NONE;
    }

    private static boolean supports(long actions, long action) {
        return (actions & action) != 0;
    }
}
