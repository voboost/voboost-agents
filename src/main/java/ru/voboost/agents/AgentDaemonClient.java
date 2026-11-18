package ru.voboost.agents;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;

import org.json.JSONObject;

/**
 * Client of the resident daemon's fixed filesystem socket
 * ({@code /data/voboost/run/daemon.sock}). Framing mirrors the app log
 * channel: one big-endian u32 length plus the UTF-8 JSON payload in each
 * direction. The one supported RPC today is {@code uninstall-request},
 * delivered by the Settings host process after its OEM confirm dialog; the
 * daemon attests the peer (SO_PEERCRED uid plus the exact process name) per
 * operation, so a transport failure is always reported as
 * {@link UninstallOutcome#UNAVAILABLE} and never throws into host UI code.
 */
public final class AgentDaemonClient {

    /** Fixed daemon socket path (server-owned name). */
    public static final String SOCKET_PATH = "/data/voboost/run/daemon.sock";

    private static final int SOCKET_TIMEOUT_MS = 3000;
    private static final int MAX_RESPONSE_BYTES = 4096;
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    /** Terminal outcomes of one uninstall request. */
    public enum UninstallOutcome {
        ACCEPTED,
        BUSY,
        WRONG_PEER,
        UNAVAILABLE
    }

    /** Transport seam: one framed request/response exchange. */
    public interface Channel {
        /** Sends the request payload, returns the response payload. */
        String call(String requestJson) throws Exception;
    }

    private final Channel channel;

    public AgentDaemonClient(Channel channel) {
        if (channel == null) throw new IllegalArgumentException("daemon-channel-required");
        this.channel = channel;
    }

    /** Production client over a fresh filesystem LocalSocket per request. */
    public static AgentDaemonClient overLocalSocket() {
        return new AgentDaemonClient(new LocalSocketChannel());
    }

    /** Deliver one uninstall request; never throws. */
    public UninstallOutcome requestUninstall(String requestId) {
        if (!isCanonicalRequestId(requestId)) {
            throw new IllegalArgumentException("uninstall-request-id-invalid");
        }
        String response;
        try {
            response =
                    channel.call(
                            "{\"requestId\":\""
                                    + requestId
                                    + "\",\"operation\":\"uninstall-request\"}");
        } catch (Throwable failure) {
            AgentLog.error("daemon-client", "uninstall-request delivery failed: " + failure);
            return UninstallOutcome.UNAVAILABLE;
        }
        return parseOutcome(requestId, response);
    }

    /** Map one daemon response envelope onto the terminal outcome. */
    static UninstallOutcome parseOutcome(String requestId, String response) {
        try {
            JSONObject json = new JSONObject(response);
            if (!requestId.equals(json.optString("requestId"))) {
                return UninstallOutcome.UNAVAILABLE;
            }
            if (json.optBoolean("accepted", false)) {
                return UninstallOutcome.ACCEPTED;
            }
            String reason = json.optString("reason", "");
            if ("busy".equals(reason)) {
                return UninstallOutcome.BUSY;
            }
            if ("wrong-peer".equals(reason)) {
                return UninstallOutcome.WRONG_PEER;
            }
            return UninstallOutcome.UNAVAILABLE;
        } catch (Throwable failure) {
            return UninstallOutcome.UNAVAILABLE;
        }
    }

    /** Fresh request id matching the daemon's id grammar (alnum, '-', '_'). */
    public static String newRequestId() {
        byte[] random = new byte[8];
        new SecureRandom().nextBytes(random);
        StringBuilder encoded = new StringBuilder("uninstall-");
        for (byte value : random) {
            int unsigned = value & 0xff;
            encoded.append(HEX[unsigned >>> 4]);
            encoded.append(HEX[unsigned & 0x0f]);
        }
        return encoded.toString();
    }

    public static boolean isCanonicalRequestId(String requestId) {
        if (requestId == null || requestId.isEmpty() || requestId.length() > 64) {
            return false;
        }
        for (int index = 0; index < requestId.length(); index++) {
            char value = requestId.charAt(index);
            boolean allowed =
                    (value >= '0' && value <= '9')
                            || (value >= 'a' && value <= 'z')
                            || (value >= 'A' && value <= 'Z')
                            || value == '-'
                            || value == '_';
            if (!allowed) {
                return false;
            }
        }
        return true;
    }

    /** One fresh filesystem LocalSocket per exchange, three-second deadline. */
    static final class LocalSocketChannel implements Channel {
        @Override
        public String call(String requestJson) throws Exception {
            byte[] payload = requestJson.getBytes(StandardCharsets.UTF_8);
            LocalSocket socket = new LocalSocket();
            try {
                socket.connect(
                        new LocalSocketAddress(
                                SOCKET_PATH, LocalSocketAddress.Namespace.FILESYSTEM));
                socket.setSoTimeout(SOCKET_TIMEOUT_MS);
                DataOutputStream output = new DataOutputStream(socket.getOutputStream());
                output.writeInt(payload.length);
                output.write(payload);
                output.flush();
                DataInputStream input = new DataInputStream(socket.getInputStream());
                int length = input.readInt();
                if (length <= 0 || length > MAX_RESPONSE_BYTES) {
                    throw new IOException("invalid daemon rpc response frame");
                }
                byte[] bytes = new byte[length];
                input.readFully(bytes);
                return new String(bytes, StandardCharsets.UTF_8);
            } finally {
                try {
                    socket.close();
                } catch (IOException ignored) {
                    // The exchange is complete or failed; close is best effort.
                }
            }
        }
    }
}
