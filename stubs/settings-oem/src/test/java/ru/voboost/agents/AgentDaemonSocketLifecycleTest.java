package ru.voboost.agents;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 30}, shadows = AgentDaemonSocketLifecycleTest.SocketShadow.class)
public class AgentDaemonSocketLifecycleTest {
    @Implements(LocalSocket.class)
    public static class SocketShadow {
        static SocketShadow latest;
        boolean connected;
        boolean closed;
        int timeout;
        final ByteArrayOutputStream sent = new ByteArrayOutputStream();

        @Implementation
        protected void __constructor__() {
            latest = this;
        }

        @Implementation
        protected void connect(LocalSocketAddress address) {
            assertEquals(AgentDaemonClient.SOCKET_PATH, address.getName());
            assertEquals(LocalSocketAddress.Namespace.FILESYSTEM, address.getNamespace());
            connected = true;
        }

        @Implementation
        protected void setSoTimeout(int value) throws IOException {
            if (!connected) throw new IOException("socket not created");
            timeout = value;
        }

        @Implementation
        protected InputStream getInputStream() throws IOException {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream frame = new DataOutputStream(bytes);
            byte[] response = "{\"requestId\":\"req-1\",\"accepted\":true}".getBytes(StandardCharsets.UTF_8);
            frame.writeInt(response.length);
            frame.write(response);
            return new ByteArrayInputStream(bytes.toByteArray());
        }

        @Implementation
        protected OutputStream getOutputStream() {
            return sent;
        }

        @Implementation
        protected void close() {
            closed = true;
        }
    }

    @Test
    public void socketCreationPrecedesOptionsAndTransfersExactUninstallFrame() throws Exception {
        SocketShadow.latest = null;
        assertEquals(AgentDaemonClient.UninstallOutcome.ACCEPTED,
                AgentDaemonClient.overLocalSocket().requestUninstall("req-1"));
        SocketShadow socket = SocketShadow.latest;
        assertTrue(socket.connected);
        assertTrue(socket.closed);
        assertEquals(3000, socket.timeout);
        DataInputStream sent = new DataInputStream(new ByteArrayInputStream(socket.sent.toByteArray()));
        int length = sent.readInt();
        byte[] body = new byte[length];
        sent.readFully(body);
        assertEquals("{\"requestId\":\"req-1\",\"operation\":\"uninstall-request\"}", new String(body, StandardCharsets.UTF_8));
        assertEquals(-1, sent.read());
    }
}
