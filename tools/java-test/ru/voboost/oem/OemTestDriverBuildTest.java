package ru.voboost.oem;

import static org.junit.jupiter.api.Assertions.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/**
 * OEM test driver builder contract: fail-closed argument handling, cargo JSON
 * artifact selection, byte-exact stdout/--out document shape (indent 2) and
 * the offline flag propagation. The pinned expected documents are byte pins of
 * the accepted producer output.
 */
class OemTestDriverBuildTest {
    /** build/oem-driver-baseline below the Gradle test task's project directory, else the working directory. */
    static final Path BUILD_DIR =
            Paths.get(System.getProperty("i18n.projectDirectory", "."), "build", "oem-driver-baseline")
                    .toAbsolutePath()
                    .normalize();
    /** Inject project resolution mirrors the QNX tool tests: system property first, then the workspace sibling. */
    static final Path REAL_INJECT = injectProject();

    static Path injectProject() {
        String explicit = System.getProperty("voboost.inject.dir");
        Path base = explicit != null ? Paths.get(explicit) : Paths.get("..", "voboost-inject");
        return base.toAbsolutePath().normalize();
    }

    @TempDir Path tempDir;

    @Test
    void ownerAndForeignSuffixAreNeverSelectedAsInjectDriver() throws Exception {
        Path executable = tempDir.resolve("foreign-driver");
        Files.writeString(executable, "foreign");
        Path repo = checkout();
        Files.writeString(repo.resolve("cargo-stdout.txt"),
                artifact(true, "voboost-daemon", "[\"bin\"]", executable.toString()) + "\n"
                        + artifact(true, "foreign-voboost-inject", "[\"bin\"]", executable.toString()));
        assertEquals(1, run(newEnv(), new String[] {"--inject-project-dir", repo.toString()}));
        assertEquals("", stdout());
        assertTrue(stderr().contains("voboost-inject test executable not found"));
    }

    @Test
    void missingInjectProjectDirArgumentFailsClosed() throws Exception {
        assertEquals(1, run(newEnv(), new String[] {}));
        assertEquals(1, run(newEnv(), new String[] {"--inject-project-dir"}));
        assertEquals(1, run(newEnv(), new String[] {"--inject-project-dir", "x", "--bogus", "y"}));
        assertEquals("", stdout());
        assertTrue(stderr().startsWith("usage:"), stderr());
    }

    @Test
    void missingDaemonManifestFailsClosed() throws Exception {
        Path empty = tempDir.resolve("empty-checkout");
        Files.createDirectories(empty);
        assertEquals(1, run(newEnv(), new String[] {"--inject-project-dir", empty.toString()}));
        assertTrue(stderr().startsWith("FATAL: daemon Cargo.toml not found at "), stderr());
        assertEquals("", stdout());
    }

    @Test
    void cargoFailureProducesNoArtifact() throws Exception {
        Path repo = checkout();
        simulator(repo, "cargo", "#!/bin/sh\nexit 3\n");
        assertEquals(1, run(newEnv(), new String[] {"--inject-project-dir", repo.toString()}));
        assertTrue(stderr().startsWith("FATAL: cargo build failed (exit 3)"), stderr());
        assertEquals("", stdout());
    }

    @Test
    void noDaemonTestExecutableInCargoJsonFailsClosed() throws Exception {
        Path repo = checkout();
        Files.writeString(
                repo.resolve("cargo-stdout.txt"),
                String.join(
                        System.lineSeparator(),
                        artifact(
                                false,
                                "voboost-inject",
                                "[\"bin\"]",
                                tempDir.resolve("other").toString()),
                        "not json at all",
                        artifact(
                                true,
                                "voboost-inject",
                                "[\"lib\"]",
                                tempDir.resolve("lib.rlib").toString()),
                        artifact(
                                true,
                                "not-daemon-suffix",
                                "[\"bin\"]",
                                tempDir.resolve("second").toString())));
        assertEquals(1, run(newEnv(), new String[] {"--inject-project-dir", repo.toString()}));
        assertTrue(
                stderr().startsWith(
                                "FATAL: voboost-inject test executable not found in cargo JSON"),
                stderr());
        assertEquals("", stdout());
    }

    @Test
    void executableMissingOnDiskFailsClosed() throws Exception {
        Path repo = checkout();
        Path vanished = tempDir.resolve("vanished");
        Files.writeString(
                repo.resolve("cargo-stdout.txt"),
                artifact(true, "voboost-inject", "[\"bin\"]", vanished.toString()));
        assertEquals(1, run(newEnv(), new String[] {"--inject-project-dir", repo.toString()}));
        assertTrue(
                stderr().startsWith(
                                "FATAL: voboost-inject test executable not found in cargo JSON"),
                stderr());
    }

    @Test
    void successfulBuildEmitsPinnedStdoutDocument() throws Exception {
        Path executable = tempDir.resolve("deps/voboost-inject-hash");
        Files.createDirectories(executable.getParent());
        Files.write(
                executable, "oem-test-driver-payload-0123456789".getBytes(StandardCharsets.UTF_8));
        Path repo = checkout();
        Files.writeString(
                repo.resolve("cargo-stdout.txt"),
                String.join(
                        System.lineSeparator(),
                        "   Compiling voboost-inject v0.1.0", // non-JSON line: skipped like the
                        // ValueError path
                        artifact(
                                false,
                                "voboost-inject",
                                "[\"bin\"]",
                                executable.resolveSibling("bin-other").toString()),
                        artifact(
                                true,
                                "support-daemon",
                                "[\"lib\"]",
                                executable.resolveSibling("lib.rlib").toString()),
                        artifact(true, "voboost-inject", "[\"bin\"]", executable.toString())));
        Map<String, String> environment = newEnv();
        String expected =
                "{\"executable\": \""
                        + executable
                        + "\", \"sha256\": \""
                        + sha256(executable)
                        + "\", \"manifest\": \""
                        + repo.resolve("daemon/Cargo.toml")
                        + "\"}";
        assertEquals(0, run(environment, new String[] {"--inject-project-dir", repo.toString()}));
        assertEquals(expected, stdout().stripTrailing());
    }

    @Test
    void offlineFlagIsAddedOnlyWhenOemCargoOfflineIsOne() throws Exception {
        Path repo = checkout();
        Files.writeString(repo.resolve("cargo-stdout.txt"), "");
        Path argv = repo.resolve("cargo-argv.txt");
        simulator(
                repo,
                "cargo",
                "#!/bin/sh\nfor arg in \"$@\"; do echo \"$arg\" >> \""
                        + argv
                        + "\"; done\ncat \""
                        + repo.resolve("cargo-stdout.txt")
                        + "\"\nexit 0\n");
        Map<String, String> off = newEnv();
        run(off, new String[] {"--inject-project-dir", repo.toString()});
        assertFalse(Files.readAllLines(argv).contains("--offline"));
        off.put("OEM_CARGO_OFFLINE", "1");
        run(off, new String[] {"--inject-project-dir", repo.toString()});
        assertTrue(Files.readAllLines(argv).contains("--offline"));
        assertTrue(
                Files.readAllLines(argv)
                        .containsAll(
                                List.of("test", "--bin", "voboost-inject", "--locked", "--no-run", "--message-format=json")));
    }

    @Test
    void outPathWritesPinnedIndentTwoDocument() throws Exception {
        Path executable = tempDir.resolve("bin/voboost-inject");
        Files.createDirectories(executable.getParent());
        Files.write(executable, "deadbeef".getBytes(StandardCharsets.UTF_8));
        Path repo = checkout();
        Files.writeString(
                repo.resolve("cargo-stdout.txt"),
                artifact(true, "voboost-inject", "[\"bin\"]", executable.toString()));
        Path outPath = tempDir.resolve("driver.json");
        assertEquals(
                0,
                run(
                        newEnv(),
                        new String[] {
                            "--inject-project-dir", repo.toString(), "--out", outPath.toString()
                        }));
        String manifest = repo.resolve("daemon/Cargo.toml").toString();
        String expected =
                String.join(
                                "\n",
                                List.of(
                                        "{",
                                        "  \"executable\": \"" + executable + "\",",
                                        "  \"sha256\": \"" + sha256(executable) + "\",",
                                        "  \"manifest\": \"" + manifest + "\"",
                                        "}"))
                        + "\\n";
        assertEquals(expected, Files.readString(outPath));
    }

    @Test
    void realInjectProjectBuildsAndMatchesPinnedBaseline() throws Exception {
        // The whole real inject checkout must build the driver through the Java
        // producer. The pinned baseline json (if present) must byte-match.
        Map<String, String> environment = new HashMap<>(System.getenv());
        environment.remove("OEM_CARGO_OFFLINE");
        Path javaOut = BUILD_DIR.resolve("java-baseline.json");
        Files.createDirectories(BUILD_DIR);
        assertEquals(
                0, run(environment, new String[] {"--inject-project-dir", REAL_INJECT.toString()}));
        Files.writeString(javaOut, stdout());
        if (Files.isRegularFile(BUILD_DIR.resolve("accepted-baseline.json"))) {
            byte[] accepted = Files.readAllBytes(BUILD_DIR.resolve("accepted-baseline.json"));
            byte[] produced = Files.readAllBytes(javaOut);
            if (!Arrays.equals(accepted, produced))
                fail(
                        "byte-mismatch"
                                + System.lineSeparator()
                                + "accepted="
                                + new String(accepted, StandardCharsets.UTF_8)
                                + System.lineSeparator()
                                + "produced="
                                + new String(produced, StandardCharsets.UTF_8));
        }
    }

    @Test
    void fullCargoStderrCannotBlockArtifactSelection() throws Exception {
        Path repo = checkout();
        Path executable = tempDir.resolve("driver");
        Files.writeString(executable, "driver bytes");
        Files.writeString(
                repo.resolve("cargo-stdout.txt"),
                artifact(true, "voboost-inject", "[\"bin\"]", executable.toString()));
        simulator(
                repo,
                "cargo",
                "#!/bin/sh\nhead -c 524288 /dev/zero >&2\nprintf '\n' >&2\ncat \""
                        + repo.resolve("cargo-stdout.txt")
                        + "\"\n");
        String classpath =
                Paths.get(
                                OemTestDriverBuild.class
                                        .getProtectionDomain()
                                        .getCodeSource()
                                        .getLocation()
                                        .toURI())
                        + File.pathSeparator
                        + Paths.get(
                                org.json.JSONObject.class
                                        .getProtectionDomain()
                                        .getCodeSource()
                                        .getLocation()
                                        .toURI());
        Path stdout = tempDir.resolve("builder.stdout");
        Path stderr = tempDir.resolve("builder.stderr");
        ProcessBuilder builder =
                new ProcessBuilder(
                        Paths.get(System.getProperty("java.home"), "bin", "java").toString(),
                        "-cp",
                        classpath,
                        OemTestDriverBuild.class.getName(),
                        "--inject-project-dir",
                        repo.toString());
        builder.environment().clear();
        builder.environment().putAll(newEnv());
        Process process =
                builder.redirectOutput(stdout.toFile()).redirectError(stderr.toFile()).start();
        try {
            assertTrue(
                    process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS),
                    "cargo stderr filled while the builder waited for stdout EOF");
            assertEquals(0, process.exitValue(), Files.readString(stderr));
            assertEquals(
                    executable.toString(),
                    new org.json.JSONObject(Files.readString(stdout)).getString("executable"));
        } finally {
            process.descendants().forEach(child -> child.destroyForcibly());
            process.destroyForcibly();
            process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
        }
    }

    // fixture helpers

    private ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
    private final ByteArrayOutputStream errBytes = new ByteArrayOutputStream();

    private int run(Map<String, String> environment, String[] args) throws Exception {
        outBytes.reset();
        errBytes.reset();
        return OemTestDriverBuild.run(
                outBytes,
                new PrintStream(errBytes, true, StandardCharsets.UTF_8),
                environment,
                args);
    }

    private String stdout() {
        return outBytes.toString(StandardCharsets.UTF_8);
    }

    private String stderr() {
        return errBytes.toString(StandardCharsets.UTF_8);
    }

    /** Child environment with the fixture cargo simulator dir (tempDir/bin) prepended to PATH and OEM_CARGO_OFFLINE removed. */
    private Map<String, String> newEnv() {
        Map<String, String> environment = new HashMap<>(System.getenv());
        environment.remove("OEM_CARGO_OFFLINE");
        environment.put(
                "PATH",
                tempDir.resolve("repo/bin")
                        + File.pathSeparator
                        + environment.getOrDefault("PATH", ""));
        return environment;
    }

    /** Minimal checkout plus a cargo simulator that prints cargo-stdout.txt and records argv. */
    private Path checkout() throws IOException {
        Path repo = tempDir.resolve("repo");
        Files.createDirectories(repo.resolve("daemon"));
        Files.createDirectories(repo.resolve("bin"));
        Files.writeString(repo.resolve("daemon/Cargo.toml"), "[package]\nname=\"x\"\n");
        Files.writeString(repo.resolve("cargo-stdout.txt"), "");
        simulator(
                repo,
                "cargo",
                "#!/bin/sh\nfor arg in \"$@\"; do echo \"$arg\" >> \""
                        + repo.resolve("cargo-argv.txt")
                        + "\"; done\ncat \""
                        + repo.resolve("cargo-stdout.txt")
                        + "\"\nexit 0\n");
        return repo;
    }

    private void simulator(Path repo, String name, String script) throws IOException {
        Path bin = repo.resolve("bin").resolve(name);
        Files.createDirectories(bin.getParent());
        Files.writeString(bin, script);
        bin.toFile().setExecutable(true);
    }

    private static String artifact(
            boolean testProfile, String targetName, String kind, String executable) {
        return "{\"reason\":\"compiler-artifact\",\"profile\":{\"test\":"
                + testProfile
                + "},\"target\":{\"name\":\""
                + targetName
                + "\",\"kind\":"
                + kind
                + "},\"executable\":\""
                + executable
                + "\"}";
    }

    private static String sha256(Path file) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file));
        StringBuilder hex = new StringBuilder();
        for (byte b : digest) hex.append(String.format("%02x", b));
        return hex.toString();
    }
}
