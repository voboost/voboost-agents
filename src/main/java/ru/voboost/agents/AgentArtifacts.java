package ru.voboost.agents;

import java.util.HashMap;
import java.util.Map;

/** Verified immutable ancillary artifacts registered by native bootstrap.
 *
 * <p>Artifacts are sealed memfds on the native side; SELinux forbids opening
 * their {@code /proc/self/fd} paths from Java, so the native bootstrap reads
 * the fd and passes the exact bytes here. Registered content is therefore
 * immutable by construction: the array is never replaced or mutated after
 * registration, matching the sealed-fd lifetime it was copied from. */
public final class AgentArtifacts {
    private static final Map<String, byte[]> CONTENT = new HashMap<>();
    private static long nextProfileGeneration;
    private static final Map<String, ProfileActivation> ACTIVE_PROFILES = new HashMap<>();

    private AgentArtifacts() {}

    public static synchronized void register(String id, byte[] content) {
        if (id == null
                || id.isEmpty()
                || content == null
                || content.length == 0
                || content.length > 256 * 1024 * 1024) {
            throw new IllegalArgumentException("empty artifact registration");
        }
        byte[] previous = CONTENT.get(id);
        if (previous != null) {
            if (!java.util.Arrays.equals(previous, content)) {
                throw new IllegalStateException("artifact registered twice: " + id);
            }
            return;
        }
        CONTENT.put(id, content.clone());
    }

    public static synchronized byte[] requireContent(String id) {
        byte[] content = CONTENT.get(id);
        if (content == null) {
            throw new IllegalStateException("artifact not registered: " + id);
        }
        return content.clone();
    }

    /** Resolve one exact member of a cataloged artifact family. */
    public static synchronized byte[] requireProfileContent(String family, String profileId) {
        if (family == null || family.isEmpty() || profileId == null || profileId.isEmpty()) {
            throw new IllegalArgumentException("empty artifact profile");
        }
        return requireContent(family + ":" + profileId);
    }

    /** Activate one exact family member and return an identity-safe cleanup token. */
    public static synchronized ProfileActivation activateProfile(String family, String profileId) {
        byte[] content = requireProfileContent(family, profileId);
        ProfileActivation existing = ACTIVE_PROFILES.get(family);
        if (existing != null) {
            if (existing.profileId.equals(profileId)) {
                return existing;
            }
            throw new IllegalStateException("different artifact profile already active: " + family);
        }
        ProfileActivation created =
                new ProfileActivation(++nextProfileGeneration, family, profileId, content);
        ACTIVE_PROFILES.put(family, created);
        return created;
    }

    public static synchronized byte[] requireActiveProfileContent(String family) {
        ProfileActivation active = ACTIVE_PROFILES.get(family);
        if (active == null) {
            throw new IllegalStateException("artifact profile not active: " + family);
        }
        return active.content.clone();
    }

    /** A stale owner cannot deactivate a newer activation. */
    public static synchronized void deactivateProfile(ProfileActivation activation) {
        if (activation != null && ACTIVE_PROFILES.get(activation.family) == activation) {
            ACTIVE_PROFILES.remove(activation.family);
        }
    }

    public static final class ProfileActivation {
        private final long generation;
        private final String family;
        private final String profileId;
        private final byte[] content;

        private ProfileActivation(
                long generation, String family, String profileId, byte[] content) {
            this.generation = generation;
            this.family = family;
            this.profileId = profileId;
            this.content = content;
        }
    }
}
