package ru.voboost.agents.steering.mediasession;

import java.util.List;

/** Android-free active-session selection and advertised-action policy. */
final class SteeringMediaSessionPolicy {
    static final int STATE_PAUSED = 2;
    static final int STATE_PLAYING = 3;
    static final int USAGE_MEDIA = 1;

    static final long ACTION_PAUSE = 2L;
    static final long ACTION_PLAY = 4L;
    static final long ACTION_SKIP_TO_PREVIOUS = 16L;
    static final long ACTION_SKIP_TO_NEXT = 32L;
    static final long ACTION_PLAY_PAUSE = 512L;

    enum Command {
        NONE,
        NEXT,
        PREVIOUS,
        PLAY,
        PAUSE
    }

    static final class Session {
        final int index;
        final int usage;
        final int state;
        final long actions;

        Session(int index, int usage, int state, long actions) {
            this.index = index;
            this.usage = usage;
            this.state = state;
            this.actions = actions;
        }
    }

    static final class Decision {
        final int sessionIndex;
        final Command command;

        Decision(int sessionIndex, Command command) {
            this.sessionIndex = sessionIndex;
            this.command = command;
        }
    }

    Decision select(int code, List<Session> sessions) {
        if (sessions == null) return null;
        Decision paused = null;
        for (Session session : sessions) {
            if (session == null || session.usage != USAGE_MEDIA) continue;
            Command command = command(code, session.state, session.actions);
            if (command == Command.NONE) continue;
            Decision decision = new Decision(session.index, command);
            if (session.state == STATE_PLAYING) return decision;
            if (paused == null) paused = decision;
        }
        return paused;
    }

    private static Command command(int code, int state, long actions) {
        if (code == SteeringMediaSessionTranslatorAdapter.NEXT) {
            return state == STATE_PLAYING && supports(actions, ACTION_SKIP_TO_NEXT)
                    ? Command.NEXT
                    : Command.NONE;
        }
        if (code == SteeringMediaSessionTranslatorAdapter.PREVIOUS) {
            return state == STATE_PLAYING && supports(actions, ACTION_SKIP_TO_PREVIOUS)
                    ? Command.PREVIOUS
                    : Command.NONE;
        }
        if (code != SteeringMediaSessionTranslatorAdapter.PLAY_PAUSE) return Command.NONE;
        if (state == STATE_PLAYING
                && (supports(actions, ACTION_PAUSE) || supports(actions, ACTION_PLAY_PAUSE))) {
            return Command.PAUSE;
        }
        if (state == STATE_PAUSED
                && (supports(actions, ACTION_PLAY) || supports(actions, ACTION_PLAY_PAUSE))) {
            return Command.PLAY;
        }
        return Command.NONE;
    }

    private static boolean supports(long actions, long action) {
        return (actions & action) != 0;
    }
}
