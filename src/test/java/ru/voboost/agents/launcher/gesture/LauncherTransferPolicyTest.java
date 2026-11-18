package ru.voboost.agents.launcher.gesture;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class LauncherTransferPolicyTest {
    private static final List<String> LIST = Arrays.asList("oem.member");
    private static final LauncherTransferPolicy.OemCheck ALLOWLIST =
            new LauncherTransferPolicy.OemCheck() {
                @Override
                public boolean admits(String pkg) {
                    return LIST.contains(pkg);
                }
            };
    private static final LauncherTransferPolicy.OemCheck DENYLIST =
            new LauncherTransferPolicy.OemCheck() {
                @Override
                public boolean admits(String pkg) {
                    return !LIST.contains(pkg);
                }
            };

    @Test
    void a9AndA11AllowlistCanAdmitKnownLaunchableThirdParty() throws Throwable {
        assertTrue(extend(28, "f0505h", 1, LIST, "third.party", true, ALLOWLIST));
        assertTrue(extend(30, "f0505h", 1, LIST, "third.party", true, ALLOWLIST));
        assertTrue(extend(30, "f6811", null, LIST, "third.party", true, ALLOWLIST));
    }

    @Test
    void a11H97xDenylistRemainsAuthoritative() throws Throwable {
        assertFalse(extend(30, "f6811", null, LIST, "oem.member", true, DENYLIST));
        assertFalse(extend(30, "f6811", null, LIST, "third.party", true, DENYLIST));
        // Unlisted packages already pass the actual H97X OEM predicate; no extension is needed.
        assertTrue(DENYLIST.admits("third.party"));
        // Runtime semantics wins even when ro.product.name is not H97X but thirdparty property is.
        assertFalse(extend(30, "other", null, LIST, "third.party", true, DENYLIST));
    }

    @Test
    void explicitHardwareGateAndUnknownStateStayClosed() throws Throwable {
        assertFalse(extend(28, "f0505h", 0, LIST, "third.party", true, ALLOWLIST));
        assertFalse(extend(30, "f0505h", 0, LIST, "third.party", true, ALLOWLIST));
        assertFalse(extend(30, "f0505h", null, LIST, "third.party", true, ALLOWLIST));
        assertFalse(extend(30, "f0505h", -1, LIST, "third.party", true, ALLOWLIST));
    }

    @Test
    void additionalLiveOemRejectionCannotBeBypassed() throws Throwable {
        LauncherTransferPolicy.OemCheck gated =
                new LauncherTransferPolicy.OemCheck() {
                    @Override
                    public boolean admits(String pkg) {
                        return false;
                    }
                };
        assertFalse(extend(28, "other", null, LIST, "third.party", true, gated));
        assertFalse(extend(30, "other", null, LIST, "third.party", true, gated));
        assertFalse(extend(30, "other", null, LIST, "oem.member", true, ALLOWLIST));
    }

    @Test
    void unavailablePackageListOrPlatformNeverExtends() throws Throwable {
        assertFalse(extend(30, null, 1, LIST, "third.party", true, ALLOWLIST));
        assertFalse(extend(30, "", 1, LIST, "third.party", true, ALLOWLIST));
        assertFalse(extend(30, "other", null, null, "third.party", true, ALLOWLIST));
        assertFalse(
                extend(30, "other", null, Collections.emptyList(), "third.party", true, ALLOWLIST));
        assertFalse(extend(30, "other", null, LIST, "third.party", false, ALLOWLIST));
        assertFalse(extend(29, "other", null, LIST, "third.party", true, ALLOWLIST));
    }

    @Test
    void originalPredicateFailureIsNotTurnedIntoAdmission() {
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        extend(
                                30,
                                "other",
                                null,
                                LIST,
                                "third.party",
                                true,
                                new LauncherTransferPolicy.OemCheck() {
                                    @Override
                                    public boolean admits(String pkg) {
                                        throw new IllegalStateException("oem-gate-unavailable");
                                    }
                                });
                    }
                });
    }

    @Test
    void transferCanStopTwiceWithoutPersistentMutation() {
        LauncherTransferAgent agent = new LauncherTransferAgent();
        assertEquals(ru.voboost.agents.AgentStopMode.IN_PLACE, agent.stopMode());
        agent.stop();
        agent.stop();
    }

    private static boolean extend(
            int sdk,
            String product,
            Integer hardware,
            List<?> list,
            String pkg,
            boolean thirdParty,
            LauncherTransferPolicy.OemCheck original)
            throws Throwable {
        return LauncherTransferPolicy.extend(
                sdk, product, hardware, list, pkg, thirdParty, original);
    }
}
