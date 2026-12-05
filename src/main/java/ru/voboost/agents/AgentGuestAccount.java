package ru.voboost.agents;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** A missing account bean is an unknown identity. */
public final class AgentGuestAccount {
    private final Method manager;
    private final Method current;
    private final Field guest;

    public AgentGuestAccount(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> type = Class.forName("com.qinggan.account.AccountUserManager", false, loader);
        manager = type.getMethod("getInstance");
        current = type.getMethod("AccountInfoBean");
        guest = current.getReturnType().getField("isGuest");
        if (!Modifier.isStatic(manager.getModifiers())
                || !type.equals(manager.getReturnType())
                || Modifier.isStatic(current.getModifiers())
                || Modifier.isStatic(guest.getModifiers())
                || guest.getType() != boolean.class) {
            throw new NoSuchMethodException("Unsupported guest account interface");
        }
    }

    public boolean confirmed() throws ReflectiveOperationException {
        Object owner = manager.invoke(null);
        Object account = owner == null ? null : current.invoke(owner);
        return account != null && guest.getBoolean(account);
    }
}
