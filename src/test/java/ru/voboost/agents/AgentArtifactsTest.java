package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Field;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

final class AgentArtifactsTest {
    private static final byte[] CONTENT_A = {1, 2, 3, 4};
    private static final byte[] CONTENT_B = {9, 8, 7};

    @AfterEach
    void clear() throws Exception {
        map("CONTENT").clear();
        map("ACTIVE_PROFILES").clear();
    }

    @Test
    void registrationIsIdempotentButRejectsConflictingAndMissingIdentity() {
        AgentArtifacts.register("font:a", CONTENT_A.clone());
        // Re-registering byte-identical content is idempotent even when the
        // array instance differs (native bootstrap may re-deliver the fd).
        AgentArtifacts.register("font:a", CONTENT_A.clone());
        assertArrayEquals(CONTENT_A, AgentArtifacts.requireContent("font:a"));
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentArtifacts.register("font:a", CONTENT_B);
                    }
                });
        assertArrayEquals(CONTENT_A, AgentArtifacts.requireContent("font:a"));
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentArtifacts.requireContent("missing");
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentArtifacts.register("", CONTENT_A);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentArtifacts.register("x", new byte[0]);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentArtifacts.register("x", null);
                    }
                });
    }

    @Test
    void registeredContentIsImmutableAndCallerCannotMutateItLater() {
        byte[] registered = CONTENT_A.clone();
        AgentArtifacts.register("font:a", registered);
        registered[0] = 99; // caller-side mutation must not change the artifact
        assertArrayEquals(CONTENT_A, AgentArtifacts.requireContent("font:a"));
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        // Same length, different bytes: identity fence must hold.
                        byte[] sameLength = {5, 2, 3, 4};
                        AgentArtifacts.register("font:a", sameLength);
                    }
                });
    }

    @Test
    void returnedContentCannotMutateRegisteredOrActiveArtifact() {
        AgentArtifacts.register("font:a", CONTENT_A);
        AgentArtifacts.ProfileActivation activation = AgentArtifacts.activateProfile("font", "a");
        AgentArtifacts.requireContent("font:a")[0] = 99;
        AgentArtifacts.requireProfileContent("font", "a")[1] = 99;
        AgentArtifacts.requireActiveProfileContent("font")[2] = 99;
        assertArrayEquals(CONTENT_A, AgentArtifacts.requireContent("font:a"));
        assertArrayEquals(CONTENT_A, AgentArtifacts.requireActiveProfileContent("font"));
        AgentArtifacts.register("font:a", CONTENT_A);
        AgentArtifacts.deactivateProfile(activation);
    }

    @Test
    void profileActivationIsIdentityFencedAndStaleCleanupCannotRemoveANewerOwner() {
        AgentArtifacts.register("font:a", CONTENT_A.clone());
        AgentArtifacts.register("font:b", CONTENT_B.clone());

        AgentArtifacts.ProfileActivation first = AgentArtifacts.activateProfile("font", "a");
        assertSame(first, AgentArtifacts.activateProfile("font", "a"));
        assertArrayEquals(CONTENT_A, AgentArtifacts.requireActiveProfileContent("font"));
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentArtifacts.activateProfile("font", "b");
                    }
                });

        AgentArtifacts.deactivateProfile(first);
        AgentArtifacts.ProfileActivation second = AgentArtifacts.activateProfile("font", "b");
        assertNotSame(first, second);
        AgentArtifacts.deactivateProfile(first);
        assertArrayEquals(CONTENT_B, AgentArtifacts.requireActiveProfileContent("font"));
        AgentArtifacts.deactivateProfile(second);
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentArtifacts.requireActiveProfileContent("font");
                    }
                });
        AgentArtifacts.deactivateProfile(null);
    }

    @Test
    void profileValidationRejectsIncompleteFamilyAndProfile() {
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentArtifacts.requireProfileContent(null, "a");
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentArtifacts.requireProfileContent("font", "");
                    }
                });
    }

    @SuppressWarnings("unchecked")
    private static Map<String, ?> map(String name) throws Exception {
        Field field = AgentArtifacts.class.getDeclaredField(name);
        field.setAccessible(true);
        return (Map<String, ?>) field.get(null);
    }
}
