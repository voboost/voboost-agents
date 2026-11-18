package ru.voboost.agents.login.activationskip;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import ru.voboost.agents.*;

/** Weak identity tokens for Activities already redirected in their current resume epoch. */
final class LoginActivationSkipResumeOwnership {
    private final List<WeakReference<Object>> redirected = new ArrayList<>();

    synchronized boolean contains(Object receiver) {
        if (receiver == null) return false;
        prune();
        for (WeakReference<Object> reference : redirected) {
            if (reference.get() == receiver) return true;
        }
        return false;
    }

    synchronized void mark(Object receiver) {
        if (receiver == null) throw new IllegalArgumentException("activity-token-required");
        if (!contains(receiver)) redirected.add(new WeakReference<>(receiver));
    }

    synchronized void clear(Object receiver) {
        Iterator<WeakReference<Object>> iterator = redirected.iterator();
        while (iterator.hasNext()) {
            Object value = iterator.next().get();
            if (value == null || value == receiver) iterator.remove();
        }
    }

    synchronized void clearAll() {
        redirected.clear();
    }

    synchronized int size() {
        prune();
        return redirected.size();
    }

    private void prune() {
        Iterator<WeakReference<Object>> iterator = redirected.iterator();
        while (iterator.hasNext()) {
            if (iterator.next().get() == null) iterator.remove();
        }
    }
}
