package ru.voboost.agents;

/** One-shot full replacement: the original is NOT called. */
public interface HookReplacer {
    Object replace(HookParam p) throws Throwable;
}
