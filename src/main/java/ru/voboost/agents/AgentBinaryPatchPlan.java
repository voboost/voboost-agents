package ru.voboost.agents;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable, build-validated binary transformation with closed input/output identities. */
public final class AgentBinaryPatchPlan {
    public static final class Operation {
        public final int offset;
        private final byte[] before;
        private final byte[] after;

        public Operation(int offset, String beforeHex, String afterHex) {
            if (offset < 0 || beforeHex == null || afterHex == null) {
                throw new IllegalArgumentException("invalid-binary-patch-operation");
            }
            this.offset = offset;
            this.before = decode(beforeHex);
            this.after = decode(afterHex);
            if (before.length == 0 || before.length != after.length) {
                throw new IllegalArgumentException("invalid-binary-patch-operation");
            }
        }

        public byte[] before() {
            return before.clone();
        }

        public byte[] after() {
            return after.clone();
        }
    }

    private final String name;
    private final int inputBytes;
    private final String inputSha256;
    private final List<Operation> operations;
    private final int outputBytes;
    private final String outputSha256;
    private final boolean sfntChecksum;

    public AgentBinaryPatchPlan(
            String name,
            int inputBytes,
            String inputSha256,
            Operation[] operations,
            int outputBytes,
            String outputSha256,
            boolean sfntChecksum) {
        if (name == null || inputSha256 == null || outputSha256 == null || operations == null) {
            throw new IllegalArgumentException("binary-patch-plan-field-required");
        }
        if (inputBytes <= 0
                || outputBytes != inputBytes
                || !inputSha256.matches("[0-9a-f]{64}")
                || !outputSha256.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("invalid-binary-patch-plan-identity");
        }
        int previousEnd = 0;
        for (Operation operation : operations) {
            if (operation == null
                    || operation.offset < previousEnd
                    || operation.offset + operation.before.length > inputBytes) {
                throw new IllegalArgumentException("invalid-binary-patch-plan-range");
            }
            previousEnd = operation.offset + operation.before.length;
        }
        this.name = name;
        this.inputBytes = inputBytes;
        this.inputSha256 = inputSha256;
        this.operations = immutable(operations);
        this.outputBytes = outputBytes;
        this.outputSha256 = outputSha256;
        this.sfntChecksum = sfntChecksum;
    }

    public String name() {
        return name;
    }

    public int inputBytes() {
        return inputBytes;
    }

    public String inputSha256() {
        return inputSha256;
    }

    public List<Operation> operations() {
        return operations;
    }

    public int outputBytes() {
        return outputBytes;
    }

    public String outputSha256() {
        return outputSha256;
    }

    public boolean requiresSfntChecksum() {
        return sfntChecksum;
    }

    public boolean matchesInput(byte[] bytes) {
        return bytes != null && bytes.length == inputBytes && inputSha256.equals(sha256(bytes));
    }

    /** Applies this fixed-size plan in place after validating every byte precondition. */
    public void applyInPlace(byte[] bytes) {
        if (!matchesInput(bytes))
            throw new IllegalArgumentException("binary-patch-input-mismatch:" + name);
        for (Operation operation : operations) {
            for (int index = 0; index < operation.before.length; index++) {
                if (bytes[operation.offset + index] != operation.before[index]) {
                    throw new IllegalArgumentException(
                            "binary-patch-precondition-mismatch:" + name);
                }
            }
        }
        for (Operation operation : operations) {
            System.arraycopy(operation.after, 0, bytes, operation.offset, operation.after.length);
        }
        if (!matchesOutput(bytes)) {
            for (Operation operation : operations) {
                System.arraycopy(
                        operation.before, 0, bytes, operation.offset, operation.before.length);
            }
            throw new IllegalStateException("binary-patch-output-mismatch:" + name);
        }
    }

    public boolean matchesOutput(byte[] bytes) {
        return bytes != null
                && bytes.length == outputBytes
                && outputSha256.equals(sha256(bytes))
                && (!sfntChecksum || hasSfntChecksum(bytes));
    }

    private static boolean hasSfntChecksum(byte[] bytes) {
        if ((bytes.length & 3) != 0) return false;
        long sum = 0;
        for (int offset = 0; offset < bytes.length; offset += 4) {
            long word =
                    ((long) (bytes[offset] & 0xff) << 24)
                            | ((long) (bytes[offset + 1] & 0xff) << 16)
                            | ((long) (bytes[offset + 2] & 0xff) << 8)
                            | (long) (bytes[offset + 3] & 0xff);
            sum = (sum + word) & 0xffffffffL;
        }
        return sum == 0xb1b0afbaL;
    }

    private static String sha256(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte value : digest) result.append(String.format("%02x", value & 0xff));
            return result.toString();
        } catch (Exception failure) {
            throw new IllegalStateException("sha256-unavailable", failure);
        }
    }

    private static List<Operation> immutable(Operation[] values) {
        ArrayList<Operation> result = new ArrayList<>(values.length);
        Collections.addAll(result, values);
        return Collections.unmodifiableList(result);
    }

    private static byte[] decode(String value) {
        if ((value.length() & 1) != 0 || !value.matches("[0-9a-f]+")) {
            throw new IllegalArgumentException("invalid-binary-patch-hex");
        }
        byte[] result = new byte[value.length() / 2];
        for (int index = 0; index < result.length; index++) {
            result[index] = (byte) Integer.parseInt(value.substring(index * 2, index * 2 + 2), 16);
        }
        return result;
    }
}
