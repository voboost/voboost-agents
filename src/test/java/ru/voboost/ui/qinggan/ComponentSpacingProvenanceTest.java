package ru.voboost.ui.qinggan;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import ru.voboost.spacing.ComponentSpacingGenerator;

final class ComponentSpacingProvenanceTest {
    @Test
    void generationVerifiesSourceIdentityAndTracksTheReviewedDefaultsWithoutExternalRepo()
            throws Exception {
        Path root = java.nio.file.Paths.get("").toAbsolutePath();
        String generated = ComponentSpacingGenerator.generate(root);
        assertFalse(generated.isEmpty());
        assertArrayEquals(
                generated.getBytes(StandardCharsets.UTF_8),
                Files.readAllBytes(
                        root.resolve(
                                "build/generated/sources/componentSpacing/ru/voboost/ui/qinggan/ComponentSpacing.java")));
    }
}
