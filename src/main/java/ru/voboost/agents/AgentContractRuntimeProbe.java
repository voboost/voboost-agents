package ru.voboost.agents;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Read-only capability surface available to generic contract selection. */
public interface AgentContractRuntimeProbe {
    String packageName();

    String processName();

    /** Root-owned immutable fact; null only for an invalid, compiler-rejected axis. */
    default AgentRuntimeFacts.Fact runtimeFact(String axis) {
        return null;
    }

    boolean hasClass(String name);

    boolean hasMethod(String owner, String name, String descriptor, boolean staticMember);

    boolean hasField(String owner, String name, String descriptor, boolean staticMember);

    boolean hasService(String name);

    default Class<?> resolveClassBinding(String name) {
        return null;
    }

    default Constructor<?> resolveConstructorBinding(String owner, String descriptor) {
        return null;
    }

    default Method resolveMethodBinding(
            String owner, String name, String descriptor, boolean staticMember) {
        return null;
    }

    default Method resolveMethodBinding(
            String owner, AgentContractDefinition.MemberSelector selector) {
        return resolveMethodBinding(
                owner, selector.name, selector.descriptor, selector.staticMember);
    }

    default Field resolveFieldBinding(
            String owner, String name, String descriptor, boolean staticMember) {
        return null;
    }

    default Field resolveFieldBinding(
            String owner, AgentContractDefinition.MemberSelector selector) {
        return resolveFieldBinding(
                owner, selector.name, selector.descriptor, selector.staticMember);
    }

    /** Resolves a packaged resource identifier without reading or mutating its value. */
    default boolean hasResource(String packageName, String type, String name) {
        return false;
    }

    default int resourceId(String packageName, String type, String name) {
        return hasResource(packageName, type, name) ? 1 : 0;
    }

    Object readStaticFieldMember(
            String owner, String name, String descriptor, String member, String memberDescriptor);

    Object read(AgentContractDefinition.ReadDefinition definition);
}
