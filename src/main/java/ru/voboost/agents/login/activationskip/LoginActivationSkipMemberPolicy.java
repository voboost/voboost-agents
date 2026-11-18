package ru.voboost.agents.login.activationskip;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import ru.voboost.agents.*;

/** Android-free exact method-shape validator shared by runtime and host fixtures. */
final class LoginActivationSkipMemberPolicy {
    private static final int SHAPE_MASK =
            Modifier.PUBLIC
                    | Modifier.PROTECTED
                    | Modifier.PRIVATE
                    | Modifier.STATIC
                    | Modifier.ABSTRACT
                    | Modifier.NATIVE;

    private LoginActivationSkipMemberPolicy() {}

    static Method requireExactMethod(
            Class<?> owner,
            String name,
            Class<?> returnType,
            int requiredShape,
            Class<?>... parameters)
            throws Exception {
        Method method = owner.getDeclaredMethod(name, parameters);
        if (method.getDeclaringClass() != owner
                || method.getReturnType() != returnType
                || (method.getModifiers() & SHAPE_MASK) != requiredShape) {
            throw new IllegalStateException(
                    "method-shape-mismatch:" + owner.getName() + "#" + name);
        }
        method.setAccessible(true);
        return method;
    }
}
