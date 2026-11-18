package ru.voboost.agents;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;

/**
 * Test-only transport client for the OEM offline daemon driver
 * (DEV-PLAN 2026-09-22-22-51-oem-tests, step 2). Starts the pinned
 * voboost-daemon TEST executable ({@code oem_test_driver::tests::serve},
 * selected from Cargo JSON by tools/build-oem-test-driver.py) and speaks the
 * bounded JSON-lines protocol over loopback TCP:
 *
 * <pre>{id, op, payload}} → {{id, ok, payload|error}}</pre>
 *
 * <p>Contract: version 1 handshake (atomic file in a unique temp dir), frame
 * cap 1 MiB, 10 s connect/request deadline, 5 s shutdown deadline with
 * kill/reap. stdout/stderr of the driver stay logs; the protocol runs on the
 * socket only. The client never fabricates an acknowledgement: bytes that
 * the production handler produced are returned to the caller as-is.
 */
public final class AgentOemDaemonClient implements AutoCloseable {

    /** Protocol version pinned by the driver handshake. */
    public static final int VERSION = 1;

    private static final int MAX_FRAME_BYTES = 1024 * 1024;
    private static final Duration DEADLINE = Duration.ofSeconds(10);
    private static final Duration SHUTDOWN = Duration.ofSeconds(5);

    private final Process process;
    private final Path handshakeDir;
    private final int port;
    private Socket socket;
    private OutputStream out;
    private BufferedReader in;
    private long nextId = 1;

    private AgentOemDaemonClient(
            Process process,
            Path handshakeDir,
            int port,
            Socket socket,
            OutputStream out,
            BufferedReader in) {
        this.process = process;
        this.handshakeDir = handshakeDir;
        this.port = port;
        this.socket = socket;
        this.out = out;
        this.in = in;
    }

    private static Socket open(int port) throws Exception {
        Socket socket = new Socket("127.0.0.1", port);
        socket.setSoTimeout((int) DEADLINE.toMillis());
        return socket;
    }

    /**
     * Starts the driver executable and connects. The executable must come
     * from the Java OEM builder's Cargo JSON receipt for the configured checkout,
     * never from PATH.
     */
    public static AgentOemDaemonClient start(Path driverExecutable) throws Exception {
        verifyExecutable(driverExecutable, System.getProperty("oemDriverSha"));
        Path handshakeDir = Files.createTempDirectory("oem-driver-handshake-");
        ProcessBuilder builder =
                new ProcessBuilder(
                        driverExecutable.toAbsolutePath().toString(),
                        "--exact",
                        "oem_test_driver::tests::serve",
                        "--ignored",
                        "--nocapture",
                        "--test-threads=1");
        builder.redirectErrorStream(true);
        builder.environment().put("OEM_DRIVER_HANDSHAKE", handshakeDir.toAbsolutePath().toString());
        Process process = builder.start();
        Path handshake = handshakeDir.resolve("handshake.json");
        long deadline = System.nanoTime() + DEADLINE.toNanos();
        while (!Files.exists(handshake)) {
            if (!process.isAlive()) {
                throw new IllegalStateException("driver exited before handshake");
            }
            if (System.nanoTime() > deadline) {
                process.destroyForcibly();
                throw new IllegalStateException("driver handshake deadline exceeded");
            }
            Thread.sleep(50);
        }
        JSONObject meta =
                new JSONObject(new String(Files.readAllBytes(handshake), StandardCharsets.UTF_8));
        if (meta.getInt("version") != VERSION) {
            process.destroyForcibly();
            throw new IllegalStateException("driver protocol version mismatch");
        }
        int port = meta.getInt("port");
        Socket socket = open(port);
        OutputStream out = socket.getOutputStream();
        BufferedReader in =
                new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        return new AgentOemDaemonClient(process, handshakeDir, port, socket, out, in);
    }

    /** Verifies the actual bytes before either direct or client-managed launch. */
    public static void verifyExecutable(Path executable, String expectedSha) throws Exception {
        if (expectedSha == null || !expectedSha.matches("[0-9a-f]{64}")) {
            throw new IllegalStateException("driver sha256 pin required");
        }
        if (!Files.isRegularFile(executable, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                || !Files.isExecutable(executable)) {
            throw new IllegalStateException("driver executable missing: " + executable);
        }
        java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
        try (java.io.InputStream input = Files.newInputStream(executable)) {
            byte[] buffer = new byte[65536];
            int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        StringBuilder actual = new StringBuilder();
        for (byte value : digest.digest()) actual.append(String.format("%02x", value & 0xff));
        if (!expectedSha.equals(actual.toString())) {
            throw new IllegalStateException("driver executable sha256 mismatch");
        }
    }

    /**
     * Reconnects to the SAME driver session after an idle connection drop.
     * The driver serves connections sequentially and keeps one state
     * (confirmed plan, pending ack targets, document-generation counter), so
     * a client whose socket hit the per-frame io deadline during a long
     * bounded wait resumes exactly where it left off — the same endpoint
     * reconnect semantics the resident daemon exposes.
     */
    private void reconnect() throws Exception {
        if (!process.isAlive()) {
            throw new IllegalStateException("driver process is gone");
        }
        try {
            socket.close();
        } catch (Exception ignored) {
        }
        Socket fresh = open(port);
        this.socket = fresh;
        this.out = fresh.getOutputStream();
        this.in =
                new BufferedReader(
                        new InputStreamReader(fresh.getInputStream(), StandardCharsets.UTF_8));
    }

    /** One request/response exchange; one idle-drop reconnect, then fails. */
    public JSONObject call(String op, JSONObject payload) throws Exception {
        try {
            return exchange(op, payload);
        } catch (IOException dropped) {
            // The per-frame io deadline may have closed an idle connection
            // during a long bounded wait: retry once on a fresh socket against
            // the same driver state (never fabricates a reply).
            reconnect();
            return exchange(op, payload);
        } catch (IllegalStateException closed) {
            if (closed.getMessage() == null
                    || !closed.getMessage().startsWith("driver closed before reply")) {
                throw closed;
            }
            reconnect();
            return exchange(op, payload);
        }
    }

    private JSONObject exchange(String op, JSONObject payload) throws Exception {
        JSONObject request = new JSONObject();
        request.put("id", nextId++);
        request.put("op", op);
        request.putOpt("payload", payload);
        String frame = request.toString();
        if (frame.getBytes(StandardCharsets.UTF_8).length > MAX_FRAME_BYTES) {
            throw new IllegalStateException("request exceeds 1 MiB frame budget");
        }
        out.write((frame + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
        String line = in.readLine();
        if (line == null) {
            throw new IllegalStateException("driver closed before reply to " + op);
        }
        if (line.getBytes(StandardCharsets.UTF_8).length > MAX_FRAME_BYTES) {
            throw new IllegalStateException("reply exceeds 1 MiB frame budget");
        }
        JSONObject response = new JSONObject(line);
        response.put("_id", response.opt("id"));
        if (!response.optBoolean("ok", false)) {
            throw new IllegalStateException(
                    "driver-op-failed:" + op + ":" + response.optString("error"));
        }
        return response;
    }

    @Override
    public void close() throws Exception {
        // Best-effort close op, then bounded shutdown deadline with reap.
        try {
            if (socket.isConnected() && !socket.isClosed()) {
                call("close", new JSONObject());
            }
        } catch (Exception ignored) {
            // The socket may already be gone; reap below still applies.
        }
        socket.close();
        if (!process.waitFor(SHUTDOWN.toMillis(), TimeUnit.MILLISECONDS)) {
            process.destroyForcibly();
            if (!process.waitFor(SHUTDOWN.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("driver did not reap after kill");
            }
        }
        // Shutdown completion marker check (the driver writes it after serve
        // returns): proves the process ended through its own close path.
        if (!Files.exists(handshakeDir.resolve("shutdown.complete"))) {
            throw new IllegalStateException("driver shutdown marker missing");
        }
    }
}
