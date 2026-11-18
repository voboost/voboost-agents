package ru.voboost.agents.font.cyrillic;

import ru.voboost.agents.AgentBinaryPatchPlan;

/** Exact binary transformation for the one explicitly allowlisted OEM font binary. */
final class FontCyrillicPatchPlan {
    private static final AgentBinaryPatchPlan GENERATED =
            new AgentBinaryPatchPlan(
                    "semibold-font",
                    1_644_272,
                    "305f942097a1b65d1dca1c357c0197acf62346eea83e2fbe95cc55f62821f000",
                    new AgentBinaryPatchPlan.Operation[] {
                        new AgentBinaryPatchPlan.Operation(144, "05c48489", "b3eb5b61"),
                        new AgentBinaryPatchPlan.Operation(1548032, "f903c470", "9cb616c0"),
                        new AgentBinaryPatchPlan.Operation(1548856, "0400", "0286"),
                        new AgentBinaryPatchPlan.Operation(1548859, "f00400", "33031d"),
                        new AgentBinaryPatchPlan.Operation(1548863, "a50400", "3302b9"),
                        new AgentBinaryPatchPlan.Operation(1548867, "d70400", "3302b8"),
                        new AgentBinaryPatchPlan.Operation(
                                1548871, "d7040001030400", "33026000330327"),
                        new AgentBinaryPatchPlan.Operation(1548879, "a00400", "330286"),
                        new AgentBinaryPatchPlan.Operation(1548883, "f0", "33"),
                        new AgentBinaryPatchPlan.Operation(1548888, "0400", "0299"),
                        new AgentBinaryPatchPlan.Operation(1548891, "e70400", "3302c4"),
                        new AgentBinaryPatchPlan.Operation(1548895, "d10400", "3302c4"),
                        new AgentBinaryPatchPlan.Operation(1548899, "d10400", "3302c5"),
                        new AgentBinaryPatchPlan.Operation(1548903, "d10400", "3302fe"),
                        new AgentBinaryPatchPlan.Operation(1548907, "b40400", "330373"),
                        new AgentBinaryPatchPlan.Operation(1548911, "7a0400", "3302c8"),
                        new AgentBinaryPatchPlan.Operation(1548915, "cf0400", "33032d"),
                        new AgentBinaryPatchPlan.Operation(1548919, "9d0400", "3302bf"),
                        new AgentBinaryPatchPlan.Operation(1548923, "d40400", "33029f"),
                        new AgentBinaryPatchPlan.Operation(1548927, "e40400", "3302fa"),
                        new AgentBinaryPatchPlan.Operation(1548931, "b60400", "3302bd"),
                        new AgentBinaryPatchPlan.Operation(1548935, "d50400", "3302fc"),
                        new AgentBinaryPatchPlan.Operation(1548939, "b50400", "330340"),
                        new AgentBinaryPatchPlan.Operation(1548943, "930400", "330304"),
                        new AgentBinaryPatchPlan.Operation(1548947, "b10400", "330306"),
                        new AgentBinaryPatchPlan.Operation(1548951, "b00400", "330298"),
                        new AgentBinaryPatchPlan.Operation(1548955, "e70400", "33039f"),
                        new AgentBinaryPatchPlan.Operation(1548959, "64", "33"),
                        new AgentBinaryPatchPlan.Operation(1548964, "0400", "0370"),
                        new AgentBinaryPatchPlan.Operation(1548967, "7b0400", "33037d"),
                        new AgentBinaryPatchPlan.Operation(1548971, "750400", "3302b9"),
                        new AgentBinaryPatchPlan.Operation(1548975, "d70400", "3302fa"),
                        new AgentBinaryPatchPlan.Operation(1548979, "b6", "33"),
                        new AgentBinaryPatchPlan.Operation(1548984, "0400", "02c6"),
                        new AgentBinaryPatchPlan.Operation(
                                1548987, "d00400010a0400", "3302660033026e"),
                        new AgentBinaryPatchPlan.Operation(
                                1548995, "fc040001170400013f0400", "330239003301e900330298"),
                        new AgentBinaryPatchPlan.Operation(1549007, "e70400", "33026d"),
                        new AgentBinaryPatchPlan.Operation(1549011, "fd0400", "330363"),
                        new AgentBinaryPatchPlan.Operation(
                                1549015,
                                "820400011304000111040001110400010e0400",
                                "33024000330244003302440033024a00330284"),
                        new AgentBinaryPatchPlan.Operation(1549035, "f10400", "3302f0"),
                        new AgentBinaryPatchPlan.Operation(
                                1549039, "bb040001170400", "3302380033027a"),
                        new AgentBinaryPatchPlan.Operation(
                                1549047, "f6040001160400", "33023a00330268"),
                        new AgentBinaryPatchPlan.Operation(
                                1549055, "ff040001060400011a0400", "33025b0033023200330276"),
                        new AgentBinaryPatchPlan.Operation(1549067, "f80400", "33035e"),
                        new AgentBinaryPatchPlan.Operation(1549071, "840400", "330281"),
                        new AgentBinaryPatchPlan.Operation(1549075, "f30400", "330277"),
                        new AgentBinaryPatchPlan.Operation(
                                1549079, "f8040001260400", "33021a003302fc"),
                        new AgentBinaryPatchPlan.Operation(1549087, "b50400", "330343"),
                        new AgentBinaryPatchPlan.Operation(1549091, "b50400", "3302ae"),
                        new AgentBinaryPatchPlan.Operation(1549095, "dc0400", "3302db"),
                        new AgentBinaryPatchPlan.Operation(
                                1549099, "c60400011d040001090400", "33022c003302580033032b"),
                        new AgentBinaryPatchPlan.Operation(
                                1549111, "9e0400011a0400", "3302330033026d"),
                        new AgentBinaryPatchPlan.Operation(1549119, "fd", "33")
                    },
                    1_644_272,
                    "e8e460cdb59f41367d7c345aa1004f7d65c14c27685e60da5646a1385e846777",
                    true);

    private FontCyrillicPatchPlan() {}

    static boolean matchesInput(byte[] bytes) {
        return GENERATED.matchesInput(bytes);
    }

    static byte[] apply(byte[] bytes) {
        GENERATED.applyInPlace(bytes);
        return bytes;
    }

    static AgentBinaryPatchPlan generated() {
        return GENERATED;
    }
}
