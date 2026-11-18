package ru.voboost.agents;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Test-only AgentEvents.NativeBridge for the CORE07 offline chain: routes the
 * production emit/takeMutationAck calls to the host OEM daemon driver. The
 * E-line bytes are the exact wire form the native implant writes on the pipe
 * (write_pipe_record: E|id|source|type|payload with newline→CR folding); the
 * A-frame bytes come back through the driver's read-reply op, which renders
 * them with the production frame constructor on the real committed plan.
 *
 * <p>On emit the bridge only records whether the daemon accepted the frame
 * (routed=true). The ack wait is driven by the production poller via
 * takeMutationAck: the bridge forwards each poll to the driver until the
 * correlated A frame arrives, then returns the confirmed document exactly the
 * way native takeMutationAck does (the document, not the raw frame).
 */
public final class AgentOemChainBridge implements AgentEvents.NativeBridge {

    private final AgentOemDaemonClient driver;
    /** The JSON-lines socket is single-stream: emit (click thread) and ack
     * polls (the production POLLER thread) must not interleave frames. */
    private final Object wireLock = new Object();

    /** The correlated A-frame document once delivered; null before. */
    private String confirmedDocument;

    /** True once the daemon accepted the emitted E-line for this bridge. */
    private boolean routed;
    private final Map<Long, String> savedReceipts = new ConcurrentHashMap<>();

    /** The last E-line wire record the bridge produced (chain assertion). */
    private volatile String lastELine;

    public AgentOemChainBridge(AgentOemDaemonClient driver) {
        this.driver = driver;
    }

    @Override
    public void emit(long requestId, String source, String type, String payload) {
        String folded = payload.replace('\n', '\r');
        final String eLine = "E|" + requestId + "|" + source + "|" + type + "|" + folded;
        lastELine = eLine;
        // The driver's mutate op takes the fields after "E|".
        JSONObject reply = call("mutate", eventFrame(eLine));
        boolean accepted;
        try {
            JSONObject result = reply.getJSONObject("payload");
            accepted = result.getBoolean("routed");
            JSONArray frames = result.optJSONArray("savedFrames");
            String prefix = "U|" + requestId + "|";
            if (frames != null) {
                for (int i = 0; i < frames.length(); i++) {
                    String frame = frames.getString(i);
                    if (frame.startsWith(prefix) && frame.endsWith("\n")) {
                        savedReceipts.put(requestId, frame.substring(prefix.length(), frame.length() - 1));
                    }
                }
            }
        } catch (org.json.JSONException malformed) {
            accepted = false;
        }
        routed = accepted;
    }

    @Override
    public String takeSaved(long requestId) {
        return savedReceipts.remove(requestId);
    }

    @Override
    public String takeMutationAck(long requestId) {
        if (confirmedDocument != null) {
            // Replayable: once delivered the ack stays readable (native
            // contract: the confirmed snapshot remains replayable until a
            // newer ack).
            return confirmedDocument;
        }
        JSONObject reply = call("read-reply", new JSONObject());
        JSONObject payload;
        try {
            payload = reply.getJSONObject("payload");
        } catch (org.json.JSONException malformed) {
            return null;
        }
        if (!payload.optBoolean("pending", false)) {
            return null;
        }
        String frame = payload.optString("frame", "");
        // A|<requestId>|<document>\n — strip prefix and newline to yield the
        // confirmed document exactly like the native downlink framer.
        int first = frame.indexOf('|');
        int second = frame.indexOf('|', first + 1);
        if (first < 0 || second < 0 || !frame.endsWith("\n")) {
            return null;
        }
        long correlated = Long.parseLong(frame.substring(first + 1, second));
        if (correlated < requestId) {
            return null; // an older ack does not confirm this request
        }
        confirmedDocument = frame.substring(second + 1, frame.length() - 1);
        return confirmedDocument;
    }

    /** The mutate request frame; JSONException cannot occur (non-null). */
    private static JSONObject eventFrame(String eLine) {
        try {
            return new JSONObject().put("event", eLine.substring(2));
        } catch (org.json.JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** call() wrapped: the native contract never throws out of emit/poll. */
    private JSONObject call(String op, JSONObject payload) {
        synchronized (wireLock) {
            try {
                return driver.call(op, payload);
            } catch (Exception failure) {
                throw new IllegalStateException("bridge-op-failed:" + op, failure);
            }
        }
    }

    public boolean routed() {
        return routed;
    }

    public String lastELine() {
        return lastELine;
    }
}
