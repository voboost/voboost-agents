package ru.voboost.agents.login.activationskip;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class LoginActivationSkipCapabilityPolicyTest {
    @Test
    void exactRootLifecycleShapesPass() throws Exception {
        Method checkActive =
                LoginActivationSkipMemberPolicy.requireExactMethod(
                        ExactRoot.class, "checkActive", Void.TYPE, Modifier.PRIVATE);
        Method onStop =
                LoginActivationSkipMemberPolicy.requireExactMethod(
                        ExactRoot.class, "onStop", Void.TYPE, Modifier.PROTECTED);
        Method onDestroy =
                LoginActivationSkipMemberPolicy.requireExactMethod(
                        ExactRoot.class, "onDestroy", Void.TYPE, Modifier.PROTECTED);

        assertEquals(ExactRoot.class, checkActive.getDeclaringClass());
        assertEquals(ExactRoot.class, onStop.getDeclaringClass());
        assertEquals(ExactRoot.class, onDestroy.getDeclaringClass());
    }

    @Test
    void exactStaticHelperShapesPass() throws Exception {
        assertEquals(
                Boolean.TYPE,
                LoginActivationSkipMemberPolicy.requireExactMethod(
                                ExactHelpers.class,
                                "isActive",
                                Boolean.TYPE,
                                Modifier.PUBLIC | Modifier.STATIC)
                        .getReturnType());
        assertEquals(
                ExactApp.class,
                LoginActivationSkipMemberPolicy.requireExactMethod(
                                ExactApp.class,
                                "getInstance",
                                ExactApp.class,
                                Modifier.PUBLIC | Modifier.STATIC)
                        .getReturnType());
        LoginActivationSkipMemberPolicy.requireExactMethod(
                ExactHelpers.class,
                "goLauncher",
                Void.TYPE,
                Modifier.PUBLIC | Modifier.STATIC,
                Object.class);
    }

    @Test
    void returnVisibilityStaticAndDescriptorMutationsFail() {
        assertMismatch(WrongReturn.class, "checkActive", Void.TYPE, Modifier.PRIVATE);
        assertMismatch(WrongVisibility.class, "checkActive", Void.TYPE, Modifier.PRIVATE);
        assertMismatch(WrongStatic.class, "checkActive", Void.TYPE, Modifier.PRIVATE);
        assertMismatch(
                WrongDescriptor.class,
                "goLauncher",
                Void.TYPE,
                Modifier.PUBLIC | Modifier.STATIC,
                Object.class);
    }

    @Test
    void inheritedMemberCannotStandInForTheExactDeclaringClass() {
        assertMismatch(InheritedRoot.class, "checkActive", Void.TYPE, Modifier.PRIVATE);
    }

    private static void assertMismatch(
            final Class<?> owner,
            final String name,
            final Class<?> returnType,
            final int modifiers,
            final Class<?>... parameters) {
        assertThrows(
                Exception.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        LoginActivationSkipMemberPolicy.requireExactMethod(
                                owner, name, returnType, modifiers, parameters);
                    }
                });
    }

    private static class ExactRoot {
        private void checkActive() {}

        protected void onStop() {}

        protected void onDestroy() {}
    }

    private static final class ExactHelpers {
        public static boolean isActive() {
            return false;
        }

        public static void goLauncher(Object context) {}
    }

    private static final class ExactApp {
        public static ExactApp getInstance() {
            return null;
        }
    }

    private static final class WrongReturn {
        private boolean checkActive() {
            return false;
        }
    }

    private static final class WrongVisibility {
        protected void checkActive() {}
    }

    private static final class WrongStatic {
        private static void checkActive() {}
    }

    private static final class WrongDescriptor {
        public static void goLauncher(String context) {}
    }

    private static final class InheritedRoot extends ExactRoot {}
}
