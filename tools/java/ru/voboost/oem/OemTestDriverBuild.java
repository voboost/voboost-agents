package ru.voboost.oem;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/**
 * Build-only OEM test driver builder.
 * Runs `cargo test --manifest-path daemon/Cargo.toml --bin voboost-inject --locked
 * --no-run --message-format=json` in the --inject-project-dir checkout and selects
 * the exact voboost-inject TEST executable from the Cargo JSON artifacts (never by glob
 * or newest file). Prints the absolute path of the executable and its sha256
 * (the receipt's driver binary hash) as JSON to stdout. Exit 1 on any missing
 * piece: a missing checkout is a setup error, not a skip.
 */
public final class OemTestDriverBuild {
    private OemTestDriverBuild() {}

    public static void main(String[] args) throws Exception {
        int exit = run(System.out, System.err, null, args);
        if (exit != 0) System.exit(exit);
    }

    /** @param environment child environment for the cargo process; null inherits this process. */
    public static int run(
            OutputStream out, PrintStream err, Map<String, String> environment, String[] args)
            throws Exception {
        String injectProjectDir = null;
        String output = "-";
        for (int i = 0; i < args.length; i++) {
            if ("--inject-project-dir".equals(args[i]) && i + 1 < args.length)
                injectProjectDir = args[++i];
            else if ("--out".equals(args[i]) && i + 1 < args.length) output = args[++i];
            else return usage(err, "unknown-or-missing-argument:" + args[i]);
        }
        if (injectProjectDir == null) return usage(err, "--inject-project-dir-required");

        Path repository = Paths.get(injectProjectDir).toAbsolutePath();
        Path manifest = repository.resolve("daemon").resolve("Cargo.toml");
        if (!Files.isRegularFile(manifest)) {
            err.println("FATAL: daemon Cargo.toml not found at " + manifest);
            return 1;
        }

        // Honor offline builds and select an artifact only after a successful Cargo exit.
        Map<String, String> effective = environment == null ? System.getenv() : environment;
        List<String> command =
                new ArrayList<>(
                        List.of(
                                resolve("cargo", effective),
                                "test",
                                "--manifest-path",
                                manifest.toString(),
                                "--bin",
                                "voboost-inject",
                                "--locked",
                                "--no-run",
                                "--message-format=json"));
        if ("1".equals(effective.get("OEM_CARGO_OFFLINE"))) command.add("--offline");
        ProcessBuilder builder =
                new ProcessBuilder(command)
                        .directory(repository.toFile())
                        .redirectErrorStream(true);
        if (environment != null) {
            builder.environment().clear();
            builder.environment().putAll(environment);
        }
        Process process;
        try {
            process = builder.start();
        } catch (IOException cargoNotFound) {
            err.println(
                    "FATAL: cargo build failed (cargo not launchable: "
                            + cargoNotFound.getMessage()
                            + ")");
            return 1;
        }
        String stdout = read(process.getInputStream());
        int code = process.waitFor();
        if (code != 0) {
            err.println("FATAL: cargo build failed (exit " + code + ")");
            err.println(tail(stdout, 2000));
            return 1;
        }

        String executable = null;
        for (String line : stdout.split("\n", -1)) {
            CargoMessage message;
            try {
                message = CargoMessage.parse(line);
            } catch (Exception invalid) {
                continue;
            }
            if (message == null || !"compiler-artifact".equals(message.reason)) continue;
            if (message.executable != null
                    && message.testProfile
                    && message.isInjectExecutable()
                    && message.isBinKind()) {
                executable = message.executable;
                break;
            }
        }
        if (executable == null || !Files.isRegularFile(Paths.get(executable))) {
            err.println("FATAL: voboost-inject test executable not found in cargo JSON");
            err.println(tail(stdout, 2000));
            return 1;
        }

        String sha256 = sha256(Paths.get(executable));
        // Preserve the receipt document separators used by existing consumers.
        String json =
                "{\"executable\": \""
                        + escape(executable)
                        + "\", \"sha256\": \""
                        + sha256
                        + "\", \"manifest\": \""
                        + escape(manifest.toString())
                        + "\"}";
        if ("-".equals(output)) {
            out.write((json + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        } else {
            Path target = Paths.get(output);
            if (target.getParent() != null) Files.createDirectories(target.getParent());
            // Preserve the existing file receipt terminator (a literal backslash followed by n).
            Files.writeString(
                    target,
                    "{\n  \"executable\": \""
                            + escape(executable)
                            + "\",\n  \"sha256\": \""
                            + sha256
                            + "\",\n  \"manifest\": \""
                            + escape(manifest.toString())
                            + "\"\n}"
                            + "\\n",
                    StandardCharsets.UTF_8);
        }
        return 0;
    }

    /** Explicit configuration wins; otherwise resolve the local sibling checkout from an ancestor. */
    public static Path injectProject(String configured) {
        if (configured != null && !configured.isEmpty()) {
            Path repository = Paths.get(configured).toAbsolutePath();
            if (!Files.isRegularFile(repository.resolve("daemon/Cargo.toml")))
                throw new IllegalStateException("OEM inject checkout missing: " + repository);
            return repository;
        }
        for (Path directory = Paths.get("").toAbsolutePath();
                directory != null;
                directory = directory.getParent()) {
            Path sibling = directory.resolveSibling("voboost-inject");
            if (Files.isRegularFile(sibling.resolve("daemon/Cargo.toml"))) return sibling;
        }
        throw new IllegalStateException(
                "oemInjectProjectDir not set and no sibling inject checkout");
    }

    /** Builds through the same Java producer used by the Gradle entry point. */
    public static org.json.JSONObject buildReceipt(Path injectProject, boolean offline)
            throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        Map<String, String> environment = new HashMap<>(System.getenv());
        if (offline) environment.put("OEM_CARGO_OFFLINE", "1");
        int code =
                run(
                        out,
                        new PrintStream(errors, true, StandardCharsets.UTF_8),
                        environment,
                        new String[] {
                            "--inject-project-dir", injectProject.toAbsolutePath().toString()
                        });
        if (code != 0)
            throw new IllegalStateException(
                    "driver build failed: " + tail(errors.toString(StandardCharsets.UTF_8), 500));
        return new org.json.JSONObject(out.toString(StandardCharsets.UTF_8));
    }

    /** Resolves a bare program name against the child environment PATH. */
    private static String resolve(String program, Map<String, String> environment) {
        if (program.contains("/")) return program;
        for (String directory : environment.getOrDefault("PATH", "").split(File.pathSeparator)) {
            if (directory.isEmpty()) continue;
            Path candidate = Paths.get(directory, program);
            if (Files.isRegularFile(candidate) && candidate.toFile().canExecute())
                return candidate.toString();
        }
        return program;
    }

    private static int usage(PrintStream err, String reason) {
        err.println(
                "usage: OemTestDriverBuild --inject-project-dir <dir> [--out <path|-; default ->] ("
                        + reason
                        + ")");
        return 1;
    }

    /** Escapes quotes, backslashes, control and non-ASCII characters for the JSON receipt. */
    private static String escape(String value) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < 0x20 || c > 0x7e) out.append(String.format("\\u%04x", (int) c));
            else out.append(c);
        }
        return out.toString();
    }

    private static String tail(String value, int limit) {
        return value.length() > limit ? value.substring(value.length() - limit) : value;
    }

    private static String read(InputStream stream) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[65536];
        for (int read; (read = stream.read(buffer)) >= 0; ) out.write(buffer, 0, read);
        return out.toString(StandardCharsets.UTF_8);
    }

    private static String sha256(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[65536];
            for (int read; (read = in.read(buffer)) >= 0; ) digest.update(buffer, 0, read);
        }
        StringBuilder out = new StringBuilder();
        for (byte b : digest.digest()) out.append(String.format("%02x", b));
        return out.toString();
    }

    /** Parses the Cargo artifact fields used for executable selection; other output is ignored. */
    static final class CargoMessage {
        final String reason;
        final String executable;
        final boolean testProfile;
        final String targetName;
        final List<String> targetKind;

        private CargoMessage(
                String reason,
                String executable,
                boolean testProfile,
                String targetName,
                List<String> targetKind) {
            this.reason = reason;
            this.executable = executable;
            this.testProfile = testProfile;
            this.targetName = targetName;
            this.targetKind = targetKind;
        }

        boolean isInjectExecutable() {
            return targetName != null && targetName.equals("voboost-inject");
        }

        boolean isBinKind() {
            return targetKind != null && targetKind.size() == 1 && "bin".equals(targetKind.get(0));
        }

        static CargoMessage parse(String line) {
            if (line.isBlank()) return null;
            org.json.JSONObject message = new org.json.JSONObject(line);
            String reason = message.optString("reason", null);
            String executable = message.optString("executable", null);
            org.json.JSONObject target = message.optJSONObject("target");
            String targetName = target == null ? null : target.optString("name", null);
            List<String> targetKind = null;
            if (target != null
                    && !target.isNull("kind")
                    && target.opt("kind") instanceof org.json.JSONArray array) {
                targetKind = new ArrayList<>();
                for (Object item : array) targetKind.add(String.valueOf(item));
            }
            boolean testProfile = false;
            org.json.JSONObject profile = message.optJSONObject("profile");
            if (profile != null && Boolean.TRUE.equals(profile.opt("test"))) testProfile = true;
            return new CargoMessage(reason, executable, testProfile, targetName, targetKind);
        }
    }
}
