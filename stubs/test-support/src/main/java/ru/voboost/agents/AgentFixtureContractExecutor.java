package ru.voboost.agents;

import android.content.res.Resources;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/** Read-only authored-contract executor over classes supplied by a host fixture. */
public final class AgentFixtureContractExecutor extends AgentContractExecutor {
    private final String packageName;
    private final ClassLoader classLoader;
    private final Resources resources;

    public AgentFixtureContractExecutor(String packageName, ClassLoader classLoader) {
        this(packageName, classLoader, null);
    }

    public AgentFixtureContractExecutor(
            String packageName, ClassLoader classLoader, Resources resources) {
        this.packageName = packageName;
        this.classLoader = classLoader;
        this.resources = resources;
    }

    @Override
    public String packageName() {
        return packageName;
    }

    @Override
    public String processName() {
        return packageName;
    }

    @Override
    public boolean hasClass(String name) {
        return resolveClassBinding(name) != null;
    }

    @Override
    public boolean hasMethod(String owner, String name, String descriptor, boolean isStatic) {
        Class<?> type = resolveClassBinding(owner);
        return type != null && declaredMethod(type, name, descriptor, isStatic) != null;
    }

    @Override
    public boolean hasField(String owner, String name, String descriptor, boolean isStatic) {
        Class<?> type = resolveClassBinding(owner);
        return type != null && declaredField(type, name, descriptor, isStatic) != null;
    }

    @Override
    public boolean hasService(String name) {
        return false;
    }

    @Override
    public boolean hasResource(String packageName, String type, String name) {
        return resourceId(packageName, type, name) != 0;
    }

    @Override
    public int resourceId(String packageName, String type, String name) {
        return resources == null ? 0 : resources.getIdentifier(name, type, packageName);
    }

    @Override
    public Class<?> resolveClassBinding(String name) {
        try {
            return Class.forName(name, false, classLoader);
        } catch (ClassNotFoundException unavailable) {
            return null;
        }
    }

    @Override
    public Constructor<?> resolveConstructorBinding(String owner, String descriptor) {
        Class<?> type = resolveClassBinding(owner);
        return type == null ? null : exactConstructor(type, descriptor);
    }

    @Override
    public Method resolveMethodBinding(
            String owner, String name, String descriptor, boolean isStatic) {
        Class<?> type = resolveClassBinding(owner);
        return type == null ? null : exactMethod(type, name, descriptor, isStatic);
    }

    @Override
    public Method resolveMethodBinding(
            String owner, AgentContractDefinition.MemberSelector selector) {
        Class<?> type = resolveClassBinding(owner);
        return type == null ? null : selectMethod(type, selector);
    }

    @Override
    public Field resolveFieldBinding(
            String owner, String name, String descriptor, boolean isStatic) {
        Class<?> type = resolveClassBinding(owner);
        return type == null ? null : exactField(type, name, descriptor, isStatic);
    }

    @Override
    public Field resolveFieldBinding(
            String owner, AgentContractDefinition.MemberSelector selector) {
        Class<?> type = resolveClassBinding(owner);
        return type == null ? null : selectField(type, selector);
    }

    @Override
    public Object readStaticFieldMember(
            String owner, String name, String descriptor, String member, String memberDescriptor) {
        return null;
    }

    @Override
    public Object read(AgentContractDefinition.ReadDefinition definition) {
        return null;
    }

    @Override
    public ActionResult execute(AgentContractDefinition.ActionDefinition action) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ObserverHandle observe(
            List<AgentContractDefinition.ReadDefinition> reads, Runnable callback) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void close() {}
}
