package ru.voboost.agents.font.cyrillic;

import java.io.IOException;
import java.io.InputStream;

import android.content.res.Resources;

import ru.voboost.agents.AgentDiagnostics;

/** Bounded operation frontier; the underlying stream and exceptions retain their ownership. */
final class FontCyrillicReadDiagnostics extends InputStream {
    interface Source {
        InputStream open() throws IOException;
    }

    interface Sink {
        void emit(String operation, String outcome, int id, String error);
    }

    private final InputStream source;
    private final Sink sink;
    private final int id;

    private FontCyrillicReadDiagnostics(InputStream source, Sink sink, int id) {
        this.source = source;
        this.sink = sink;
        this.id = id;
    }

    static InputStream open(final Resources resources, final int id) throws IOException {
        return open(
                new Source() {
                    public InputStream open() {
                        return resources.openRawResource(id);
                    }
                },
                new Sink() {
                    public void emit(
                            String operation, String outcome, int resourceId, String error) {
                        AgentDiagnostics.debug(
                                FontCyrillicAgent.AGENT_ID,
                                "font.read.frontier",
                                outcome,
                                "operation",
                                operation,
                                "resource_id",
                                resourceId,
                                "error_type",
                                error);
                    }
                },
                id);
    }

    static InputStream open(Source source, Sink sink, int id) throws IOException {
        emit(sink, "open", "enter", id, "none");
        try {
            InputStream input = source.open();
            emit(sink, "open", "returned", id, "none");
            return input == null ? null : new FontCyrillicReadDiagnostics(input, sink, id);
        } catch (IOException | RuntimeException | Error failure) {
            emit(sink, "open", "failure", id, failure.getClass().getName());
            throw failure;
        }
    }

    static void readFrontier(InputStream input, String outcome, Throwable failure) {
        if (!(input instanceof FontCyrillicReadDiagnostics)) return;
        FontCyrillicReadDiagnostics scoped = (FontCyrillicReadDiagnostics) input;
        emit(
                scoped.sink,
                "read",
                outcome,
                scoped.id,
                failure == null ? "none" : failure.getClass().getName());
    }

    public int read() throws IOException {
        return source.read();
    }

    public int read(byte[] bytes, int offset, int length) throws IOException {
        return source.read(bytes, offset, length);
    }

    public void close() throws IOException {
        emit(sink, "close", "enter", id, "none");
        try {
            source.close();
            emit(sink, "close", "returned", id, "none");
        } catch (IOException | RuntimeException | Error failure) {
            emit(sink, "close", "failure", id, failure.getClass().getName());
            throw failure;
        }
    }

    private static void emit(Sink sink, String operation, String outcome, int id, String error) {
        try {
            sink.emit(operation, outcome, id, error);
        } catch (Throwable ignored) {
        }
    }
}
