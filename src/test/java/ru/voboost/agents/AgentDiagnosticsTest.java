package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class AgentDiagnosticsTest {
    @Test
    void emitsRequiredMachineReadableEnvelope() throws Exception {
        String encoded =
                AgentDiagnostics.format(
                        "launcher-apps",
                        "lifecycle.start",
                        "active",
                        "generation",
                        7,
                        "ready",
                        true);

        assertTrue(encoded.startsWith(AgentDiagnostics.PREFIX));
        JSONObject json = new JSONObject(encoded.substring(AgentDiagnostics.PREFIX.length()));
        assertTrue("launcher-apps".equals(json.getString("agent")));
        assertTrue("lifecycle.start".equals(json.getString("event")));
        assertTrue("active".equals(json.getString("outcome")));
        assertTrue(json.getJSONObject("fields").getBoolean("ready"));
    }

    @Test
    void sanitizesAndBoundsUntrustedScalars() throws Exception {
        StringBuilder oversized = new StringBuilder();
        for (int i = 0; i < 2000; i++) oversized.append("line\nsecret\t");

        String encoded =
                AgentDiagnostics.format(
                        "agent\nname", "event name", "ok", "value", oversized.toString());

        assertTrue(encoded.getBytes(StandardCharsets.UTF_8).length <= 3000);
        assertFalse(encoded.contains("\n"));
        assertFalse(encoded.contains("\t"));
        JSONObject json = new JSONObject(encoded.substring(AgentDiagnostics.PREFIX.length()));
        assertTrue("agent_name".equals(json.getString("agent")));
        assertTrue(json.getJSONObject("fields").getString("value").length() <= 256);
    }

    @Test
    void recordsThrowableClassWithoutMessageContent() {
        IllegalStateException failure = new IllegalStateException("phone=+79990000000");

        String encoded =
                AgentDiagnostics.format(
                        "phone-bluetooth-full-numbers", "callback", "failed", "exception", failure);

        assertTrue(encoded.contains("java.lang.IllegalStateException"));
        assertFalse(encoded.contains("79990000000"));
    }

    @Test
    void ignoresOddAndExcessFieldsWithoutThrowing() throws Exception {
        Object[] fields = new Object[31];
        for (int i = 0; i < fields.length; i++) fields[i] = "field-" + i;

        String encoded = AgentDiagnostics.format("agent", "event", "ok", fields);

        JSONObject json = new JSONObject(encoded.substring(AgentDiagnostics.PREFIX.length()));
        assertTrue(json.getBoolean("truncated"));
        assertTrue(json.getJSONObject("fields").length() <= 12);
    }

    @Test
    void nonFiniteNumbersRetainSourceAndFormattingFailureContext() throws Exception {
        for (Number value :
                new Number[] {
                    Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
                    Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY
                }) {
            // JSONObject rejects these on Android too; they cannot be JSON numbers.
            assertThrows(
                    org.json.JSONException.class,
                    new Executable() {
                        @Override
                        public void execute() throws Exception {
                            new JSONObject().put("value", value);
                        }
                    });
            String encoded =
                    AgentDiagnostics.format(
                            "launcher-apps", "icon.material.light", "source", "rim_mass", value);
            JSONObject json = new JSONObject(encoded.substring(AgentDiagnostics.PREFIX.length()));
            assertEquals("launcher-apps", json.getString("agent"));
            assertEquals("format-failed", json.getString("event"));
            assertEquals("error", json.getString("outcome"));
            JSONObject fields = json.getJSONObject("fields");
            assertEquals("icon.material.light", fields.getString("failedEvent"));
            assertEquals("source", fields.getString("failedOutcome"));
            assertEquals("rim_mass", fields.getString("failedField"));
            assertEquals("org.json.JSONException", fields.getString("failureClass"));
            assertTrue(encoded.getBytes(StandardCharsets.UTF_8).length <= 3000);
        }
    }

    @Test
    void nonFatalScalarFailureIsBoundedValidJsonWithoutSensitiveFailureMessage() throws Exception {
        char[] chars = new char[2000];
        java.util.Arrays.fill(chars, '\u0416');
        String oversized = new String(chars) + "\"\n";
        String encoded =
                AgentDiagnostics.format(
                        oversized,
                        oversized,
                        oversized,
                        oversized,
                        new Object() {
                            @Override
                            public String toString() {
                                throw new IllegalStateException("phone=+79990000000");
                            }
                        });
        JSONObject json = new JSONObject(encoded.substring(AgentDiagnostics.PREFIX.length()));
        assertEquals(AgentDiagnostics.MAX_SCALAR_CHARS, json.getString("agent").length());
        assertEquals("format-failed", json.getString("event"));
        assertEquals(
                "java.lang.IllegalStateException",
                json.getJSONObject("fields").getString("failureClass"));
        assertFalse(encoded.contains("79990000000"));
        assertFalse(encoded.contains("\n"));
        assertTrue(encoded.getBytes(StandardCharsets.UTF_8).length <= 3000);
    }

    @Test
    void fatalFormattingFailureIsNeverNormalizedIntoFallbackJson() {
        assertThrows(
                OutOfMemoryError.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentDiagnostics.format(
                                "agent",
                                "event",
                                "outcome",
                                "field",
                                new Object() {
                                    @Override
                                    public String toString() {
                                        throw new OutOfMemoryError("synthetic");
                                    }
                                });
                    }
                });
    }

    @Test
    void anOversizedRecordFallsBackToTheMinimalTruncatedEnvelope() throws Exception {
        // Drive the per-field byte guard past MAX_RECORD_BYTES: fourteen
        // maximal byte-safe scalars overwhelm the 3000-byte record bound, the
        // loop drops the pair that crosses it, marks truncated, and the
        // record still encodes under the bound (the loop-break tail, not the
        // whole-record fallback).
        char[] huge = new char[AgentDiagnostics.MAX_SCALAR_CHARS];
        java.util.Arrays.fill(huge, 'a');
        Object[] fields = new Object[14 * 2];
        for (int i = 0; i < 14; i++) {
            fields[i * 2] = "field" + i;
            fields[i * 2 + 1] = new String(huge);
        }
        String encoded = AgentDiagnostics.format("agent", "event", "ok", fields);
        JSONObject json = new JSONObject(encoded.substring(AgentDiagnostics.PREFIX.length()));
        assertTrue(json.getBoolean("truncated"));
        assertTrue(
                encoded.getBytes(StandardCharsets.UTF_8).length
                        <= AgentDiagnostics.MAX_RECORD_BYTES);
    }

    @Test
    void failureStackBoundedFramesCauseChainAndEmptyFallback() {
        RuntimeException root = new IllegalStateException("root");
        RuntimeException middle = new IllegalStateException("middle", root);
        RuntimeException top = new IllegalStateException("top", middle);
        String stack = AgentDiagnostics.failureStack(top);
        // Frames, pipe-joined, plus the bounded cause chain rendered class-only.
        assertTrue(stack.contains("AgentDiagnosticsTest"));
        assertTrue(stack.contains("||cause:java.lang.IllegalStateException"));
        // Message text is sanitized through the same text lane as values
        // (the cause chain renders class + message for the bounded depth).
        assertTrue(stack.contains("||cause:java.lang.IllegalStateException:middle"));
        // A throwable with no stack frames answers the explicit no-frames marker.
        IllegalStateException empty =
                new IllegalStateException() {
                    @Override
                    public synchronized Throwable fillInStackTrace() {
                        return this;
                    }
                };
        assertEquals("no-frames", AgentDiagnostics.failureStack(empty));
        assertEquals("unknown", AgentDiagnostics.failureStack(null));
    }

    @Test
    void scalarKindsRenderThroughTheirDedicatedLanes() throws Exception {
        // Boolean/Number ride through untouched, Throwable renders class-only,
        // null renders the literal "null", and a plain String rides the text
        // sanitizer (unsafe characters stay readable in values).
        String encoded =
                AgentDiagnostics.format(
                        "agent",
                        "event",
                        "ok",
                        "flag",
                        Boolean.TRUE,
                        "count",
                        Integer.valueOf(7),
                        "boom",
                        new IllegalStateException("x"),
                        "nothing",
                        null,
                        "note",
                        "a b(c)");
        JSONObject json = new JSONObject(encoded.substring(AgentDiagnostics.PREFIX.length()));
        JSONObject extra = json.getJSONObject("fields");
        assertEquals(Boolean.TRUE, extra.get("flag"));
        assertEquals(7, extra.get("count"));
        assertEquals("java.lang.IllegalStateException", extra.get("boom"));
        assertEquals("null", extra.get("nothing"));
        assertEquals("a b(c)", extra.get("note"));
    }

    @Test
    void tokenAcceptsOnlyRecordSafeCharactersAndTruncatesToTheScalarBound() throws Exception {
        // The private token lane is exercised through the public format:
        // punctuation becomes '_', whitespace tokens fall back, and a maximal
        // scalar is truncated at MAX_SCALAR_CHARS.
        String encoded =
                AgentDiagnostics.format(
                        "agent", "event", "ok", "punct(u)ated", "a-b_c.d:e", " ", " ");
        JSONObject json = new JSONObject(encoded.substring(AgentDiagnostics.PREFIX.length()));
        JSONObject extra = json.getJSONObject("fields");
        // The sanitized key keeps record-safe punctuation and maps unsafe to '_'.
        assertTrue(extra.has("punct_u_ated"));
        assertEquals("a-b_c.d:e", extra.getString("punct_u_ated"));
        // A whitespace-only key falls back to the positional name (field1),
        // never a blank key; its whitespace scalar stays a string.
        assertTrue(extra.has("field1"));
        // A whitespace-only scalar trims to the empty string but never vanishes.
        assertEquals("", extra.getString("field1"));
        char[] maxScalar = new char[AgentDiagnostics.MAX_SCALAR_CHARS * 2];
        java.util.Arrays.fill(maxScalar, 'z');
        String bounded =
                AgentDiagnostics.format("agent", "event", "ok", "k", new String(maxScalar));
        JSONObject boundedJson =
                new JSONObject(bounded.substring(AgentDiagnostics.PREFIX.length()));
        String value = boundedJson.getJSONObject("fields").getString("k");
        assertTrue(value.length() <= AgentDiagnostics.MAX_SCALAR_CHARS);
    }
}
