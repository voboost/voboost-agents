package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

final class VehicleDriveOutingOemCorpusTest {
    @Test
    void pairedDocumentsKeepTheCrossingAndServiceStartBoundary() throws Exception {
        Path root = Paths.get("src/main/java/ru/voboost/agents/vehicle/drive/outing");
        String english =
                new String(
                        Files.readAllBytes(root.resolve("VehicleDriveOutingAgent.md")),
                        StandardCharsets.UTF_8);
        String russian =
                new String(
                        Files.readAllBytes(root.resolve("VehicleDriveOutingAgent.ru.md")),
                        StandardCharsets.UTF_8);
        assertTrue(english.contains("next upward speed-limit crossing"));
        assertTrue(english.contains("immediate Comfort request performed when the service starts"));
        assertTrue(russian.contains("следующем пересечении ограничения скорости снизу вверх"));
        assertTrue(russian.contains("Немедленный переход в Comfort при запуске сервиса"));
    }
}
