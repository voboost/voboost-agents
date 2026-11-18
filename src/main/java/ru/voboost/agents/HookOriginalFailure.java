package ru.voboost.agents;

import java.lang.reflect.Member;
import java.lang.reflect.Method;

/** Failure-only, bounded diagnostics; no user object values enter a log. */
final class HookOriginalFailure {
    interface Sink {
        void android(String message);

        void daemon(String message);
    }

    static final Sink PRODUCTION =
            new Sink() {
                public void android(String message) {
                    // Production has one sink: the owned daemon logger below.
                }

                public void daemon(String message) {
                    AgentLog.error("voboost-hooker", message);
                }
            };

    private HookOriginalFailure() {}

    static void report(
            Sink sink,
            Object callback,
            HookMethod hook,
            Member target,
            Method backup,
            Object receiver,
            Object[] args,
            Throwable failure,
            boolean originalThrew,
            int sequence) {
        String message;
        try {
            StringBuilder out = new StringBuilder("hook.original-failure");
            out.append(" callback=").append(System.identityHashCode(callback));
            out.append(" sequence=").append(sequence);
            out.append(" thread=").append(Thread.currentThread().getId());
            out.append(" phase=")
                    .append(originalThrew ? "original-threw" : "backup-invocation-failed");
            type(out, "hook", hook == null ? null : hook.getClass());

            type(out, "receiver", receiver == null ? null : receiver.getClass());
            out.append(" normalized_count=").append(args == null ? -1 : args.length);
            int count = args == null ? 0 : Math.min(args.length, 9);
            for (int i = 1; i < count; i++) {
                Object value = args[i];
                out.append(" arg").append(i - 1).append('=');
                out.append(value == null ? "null" : bounded(value.getClass().getName()));
                if (value instanceof Integer) out.append(':').append(((Integer) value).intValue());
            }
            out.append(" throwable=").append(bounded(failure.getClass().getName()));
            member(out, "target", target);
            member(out, "backup", backup);
            message = boundedMessage(out.toString());
        } catch (Throwable ignored) {
            return;
        }
        // Each sink is independent; diagnostics must preserve every original outcome.
        try {
            sink.android(message);
        } catch (Throwable ignored) {
        }
        try {
            sink.daemon(message);
        } catch (Throwable ignored) {
        }
    }

    private static void type(StringBuilder out, String label, Class<?> type) {
        out.append(' ').append(label).append('=');
        if (type == null) {
            out.append("null");
            return;
        }
        out.append(bounded(type.getName())).append('@').append(System.identityHashCode(type));
        out.append("/loader:").append(System.identityHashCode(type.getClassLoader()));
    }

    private static void member(StringBuilder out, String label, Member member) {
        if (member == null) {
            out.append(' ').append(label).append("=null");
            return;
        }
        type(out, label, member.getDeclaringClass());
        out.append('#').append(bounded(member.getName())).append('(');
        if (member instanceof Method) {
            Class<?>[] types = ((Method) member).getParameterTypes();
            for (int i = 0; i < Math.min(types.length, 8); i++) {
                if (i > 0) out.append(',');
                out.append(bounded(types[i].getName()));
            }
            out.append("):").append(bounded(((Method) member).getReturnType().getName()));
        } else out.append(')');
    }

    static String boundedMessage(String message) {
        int bytes = 0;
        for (int i = 0; i < message.length(); i++) {
            char value = message.charAt(i);
            bytes += value != 0 && value <= 0x7f ? 1 : value <= 0x7ff ? 2 : 3;
        }
        if (bytes <= 3000) return message;
        bytes = 0;
        int end = 0;
        while (end < message.length()) {
            char value = message.charAt(end);
            int chars =
                    Character.isHighSurrogate(value)
                                    && end + 1 < message.length()
                                    && Character.isLowSurrogate(message.charAt(end + 1))
                            ? 2
                            : 1;
            int cost = chars == 2 ? 6 : value != 0 && value <= 0x7f ? 1 : value <= 0x7ff ? 2 : 3;
            if (bytes + cost > 2988) break;
            bytes += cost;
            end += chars;
        }
        return message.substring(0, end) + " [truncated]";
    }

    private static String bounded(String value) {
        return value.length() <= 96 ? value : value.substring(0, 96);
    }
}
