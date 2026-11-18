package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.MessageDigest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class AgentBinaryPatchPlanTest {
    private static AgentBinaryPatchPlan plan() {
        return new AgentBinaryPatchPlan(
                "sample",
                4,
                "9f64a747e1b97f131fabb6b447296c9b6f0201e79fb3c5356e6c77e89b6a806a",
                new AgentBinaryPatchPlan.Operation[] {
                    new AgentBinaryPatchPlan.Operation(1, "0203", "0908")
                },
                4,
                "7f4180fb9934be1b44bb563c535ac00b4466e6706c8afb4fcdc377f56a3252b9",
                false);
    }

    @Test
    void appliesValidatedRunsToTheSameBuffer() {
        byte[] bytes = {1, 2, 3, 4};
        plan().applyInPlace(bytes);
        assertArrayEquals(new byte[] {1, 9, 8, 4}, bytes);
    }

    @Test
    void rejectsDriftBeforeMutatingAnyByte() {
        byte[] bytes = {1, 2, 7, 4};
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        plan().applyInPlace(bytes);
                    }
                });
        assertArrayEquals(new byte[] {1, 2, 7, 4}, bytes);
    }

    @Test
    void doesNotExposeMutableOperationBytes() {
        AgentBinaryPatchPlan.Operation operation = plan().operations().get(0);
        byte[] exposed = operation.before();
        exposed[0] = 99;
        assertArrayEquals(new byte[] {2, 3}, operation.before());
        assertThrows(
                UnsupportedOperationException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        plan().operations().clear();
                    }
                });
    }

    @Test
    void hostileOperationAndPlanShapesAreRejectedAtConstruction() {
        assertRejected(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentBinaryPatchPlan.Operation(-1, "01", "02");
                    }
                });
        assertRejected(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentBinaryPatchPlan.Operation(0, null, "02");
                    }
                });
        assertRejected(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentBinaryPatchPlan.Operation(0, "0", "02");
                    }
                });
        assertRejected(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentBinaryPatchPlan.Operation(0, "zz", "02");
                    }
                });
        assertRejected(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentBinaryPatchPlan.Operation(0, "", "");
                    }
                });
        assertRejected(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentBinaryPatchPlan.Operation(0, "01", "0203");
                    }
                });

        String hash = repeat('0', 64);
        assertPlanRejected(null, 4, hash, new AgentBinaryPatchPlan.Operation[0], 4, hash);
        assertPlanRejected("x", 0, hash, new AgentBinaryPatchPlan.Operation[0], 0, hash);
        assertPlanRejected("x", 4, "bad", new AgentBinaryPatchPlan.Operation[0], 4, hash);
        assertPlanRejected("x", 4, hash, new AgentBinaryPatchPlan.Operation[0], 5, hash);
        assertPlanRejected("x", 4, hash, new AgentBinaryPatchPlan.Operation[] {null}, 4, hash);
        assertPlanRejected(
                "x",
                4,
                hash,
                new AgentBinaryPatchPlan.Operation[] {
                    new AgentBinaryPatchPlan.Operation(1, "0102", "0304"),
                    new AgentBinaryPatchPlan.Operation(2, "01", "02")
                },
                4,
                hash);
        assertPlanRejected(
                "x",
                4,
                hash,
                new AgentBinaryPatchPlan.Operation[] {
                    new AgentBinaryPatchPlan.Operation(4, "01", "02")
                },
                4,
                hash);
    }

    @Test
    void sfntOutputIdentityRequiresBothDigestAndChecksumMagic() throws Exception {
        byte[] valid = {(byte) 0xb1, (byte) 0xb0, (byte) 0xaf, (byte) 0xba};
        AgentBinaryPatchPlan validPlan =
                new AgentBinaryPatchPlan(
                        "checksum",
                        4,
                        sha(valid),
                        new AgentBinaryPatchPlan.Operation[0],
                        4,
                        sha(valid),
                        true);
        assertTrue(validPlan.matchesInput(valid));
        assertTrue(validPlan.matchesOutput(valid));
        assertFalse(validPlan.matchesInput(null));
        assertFalse(validPlan.matchesOutput(null));
        assertFalse(validPlan.matchesOutput(new byte[3]));

        byte[] wrongChecksum = {1, 2, 3, 4};
        AgentBinaryPatchPlan checksumPlan =
                new AgentBinaryPatchPlan(
                        "checksum",
                        4,
                        sha(wrongChecksum),
                        new AgentBinaryPatchPlan.Operation[0],
                        4,
                        sha(wrongChecksum),
                        true);
        assertFalse(checksumPlan.matchesOutput(wrongChecksum));
    }

    private static void assertPlanRejected(
            final String name,
            final int inputBytes,
            final String inputHash,
            final AgentBinaryPatchPlan.Operation[] operations,
            final int outputBytes,
            final String outputHash) {
        assertRejected(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentBinaryPatchPlan(
                                name,
                                inputBytes,
                                inputHash,
                                operations,
                                outputBytes,
                                outputHash,
                                false);
                    }
                });
    }

    private static void assertRejected(Executable executable) {
        assertThrows(IllegalArgumentException.class, executable);
    }

    private static String repeat(char value, int count) {
        StringBuilder result = new StringBuilder(count);
        for (int index = 0; index < count; index++) result.append(value);
        return result.toString();
    }

    private static String sha(byte[] bytes) throws Exception {
        StringBuilder result = new StringBuilder();
        for (byte value : MessageDigest.getInstance("SHA-256").digest(bytes)) {
            result.append(String.format("%02x", value & 0xff));
        }
        return result.toString();
    }
}
