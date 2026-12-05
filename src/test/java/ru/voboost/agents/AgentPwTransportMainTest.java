package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;

import org.junit.jupiter.api.Test;

public class AgentPwTransportMainTest {
    @org.junit.jupiter.api.io.TempDir java.nio.file.Path temporary;

    @Test
    void distinguishesAndroidLazySocketCreationFromAnUnclassifiedSocketFailure() {
        java.net.SocketException failure = new java.net.SocketException();
        failure.setStackTrace(
                new StackTraceElement[] {
                    new StackTraceElement("libcore.io.IoBridge", "connect", null, -1)
                });
        assertEquals(-20, AgentPwTransportMain.connectFailure(failure));
        failure.setStackTrace(
                new StackTraceElement[] {
                    new StackTraceElement("libcore.io.IoBridge", "socket", null, -1)
                });
        assertEquals(-23, AgentPwTransportMain.connectFailure(failure));
    }

    @Test
    @org.junit.jupiter.api.Timeout(30)
    public void platformMtlsRelaysNativeProofLogsAndSignedUninstall() throws Exception {
        java.security.KeyStore serverKey = identity("server");
        java.security.KeyStore clientKey = identity("client");
        byte[] clientPin = pin(clientKey);
        javax.net.ssl.KeyManagerFactory keys =
                javax.net.ssl.KeyManagerFactory.getInstance(
                        javax.net.ssl.KeyManagerFactory.getDefaultAlgorithm());
        keys.init(serverKey, "fixture-password".toCharArray());
        javax.net.ssl.X509TrustManager trust =
                new javax.net.ssl.X509TrustManager() {
                    public java.security.cert.X509Certificate[] getAcceptedIssuers() {
                        return new java.security.cert.X509Certificate[0];
                    }

                    public void checkClientTrusted(
                            java.security.cert.X509Certificate[] chain, String auth)
                            throws java.security.cert.CertificateException {
                        try {
                            assertArrayEquals(
                                    clientPin,
                                    java.security.MessageDigest.getInstance("SHA-256")
                                            .digest(chain[0].getEncoded()));
                        } catch (Exception e) {
                            throw new java.security.cert.CertificateException("fixture pin");
                        }
                    }

                    public void checkServerTrusted(
                            java.security.cert.X509Certificate[] chain, String auth) {
                        fail("server fixture");
                    }
                };
        javax.net.ssl.SSLContext serverContext = javax.net.ssl.SSLContext.getInstance("TLS");
        serverContext.init(
                keys.getKeyManagers(),
                new javax.net.ssl.TrustManager[] {trust},
                new java.security.SecureRandom());
        javax.net.ssl.SSLServerSocket server =
                (javax.net.ssl.SSLServerSocket)
                        serverContext.getServerSocketFactory().createServerSocket(0);
        server.setNeedClientAuth(true);
        server.setSoTimeout(4000);
        java.util.concurrent.atomic.AtomicReference<Throwable> peerFailure =
                new java.util.concurrent.atomic.AtomicReference<>();
        byte[] challenge = "native-challenge".getBytes("US-ASCII"),
                proof = "opaque-root-proof".getBytes("US-ASCII");
        byte[] logRequest =
                "{\"protocolVersion\":1,\"operation\":\"clusterLog\"}\n".getBytes("US-ASCII");
        byte[] logResponse = "{\"status\":\"idle\"}\n".getBytes("US-ASCII");
        byte[] uninstallHeader =
                "{\"protocolVersion\":1,\"files\":[{\"file\":\"request.vbc\"}]}\n"
                        .getBytes("US-ASCII");
        byte[] signedRequest = "signed-uninstall-request".getBytes("US-ASCII");
        byte[] preparation = "signed-qnx-preparation".getBytes("US-ASCII");
        Thread peer =
                new Thread(
                        new Runnable() {
                            public void run() {
                                try (javax.net.ssl.SSLSocket socket =
                                        (javax.net.ssl.SSLSocket) server.accept()) {
                                    socket.setSoTimeout(3000);
                                    DataInputStream in =
                                            new DataInputStream(socket.getInputStream());
                                    DataOutputStream out =
                                            new DataOutputStream(socket.getOutputStream());
                                    assertArrayEquals(
                                            new byte[] {1, 2},
                                            AgentPwTransportMain.frame(in, 1024));
                                    out.writeInt(challenge.length);
                                    out.write(challenge);
                                    out.flush();
                                    assertArrayEquals(proof, AgentPwTransportMain.frame(in, 8192));
                                    out.writeInt(2);
                                    out.write(new byte[] {3, 4});
                                    out.flush();
                                } catch (Throwable failure) {
                                    peerFailure.set(failure);
                                    return;
                                }
                                try (javax.net.ssl.SSLSocket socket =
                                        (javax.net.ssl.SSLSocket) server.accept()) {
                                    socket.setSoTimeout(3000);
                                    DataInputStream in =
                                            new DataInputStream(socket.getInputStream());
                                    DataOutputStream out =
                                            new DataOutputStream(socket.getOutputStream());
                                    assertArrayEquals(
                                            logRequest, AgentPwTransportMain.frame(in, 256));
                                    out.writeInt(logResponse.length);
                                    out.write(logResponse);
                                    out.flush();
                                } catch (Throwable failure) {
                                    peerFailure.set(failure);
                                    return;
                                }
                                try (javax.net.ssl.SSLSocket socket =
                                        (javax.net.ssl.SSLSocket) server.accept()) {
                                    socket.setSoTimeout(3000);
                                    DataInputStream in =
                                            new DataInputStream(socket.getInputStream());
                                    DataOutputStream out =
                                            new DataOutputStream(socket.getOutputStream());
                                    assertArrayEquals(
                                            uninstallHeader, AgentPwTransportMain.frame(in, 1024));
                                    byte[] actual = new byte[signedRequest.length];
                                    in.readFully(actual);
                                    assertArrayEquals(signedRequest, actual);
                                    out.writeInt(preparation.length);
                                    out.write(preparation);
                                    out.flush();
                                } catch (Throwable failure) {
                                    peerFailure.set(failure);
                                }
                            }
                        });
        peer.start();
        java.io.PipedInputStream childInput = new java.io.PipedInputStream(65536);
        DataOutputStream parent = new DataOutputStream(new java.io.PipedOutputStream(childInput));
        java.io.PipedInputStream parentInput = new java.io.PipedInputStream(65536);
        DataInputStream result = new DataInputStream(parentInput);
        DataOutputStream childOutput =
                new DataOutputStream(new java.io.PipedOutputStream(parentInput));
        java.util.concurrent.atomic.AtomicReference<Throwable> childFailure =
                new java.util.concurrent.atomic.AtomicReference<>();
        Thread child =
                new Thread(
                        new Runnable() {
                            public void run() {
                                try {
                                    AgentPwTransportMain.run(
                                            new DataInputStream(childInput), childOutput);
                                } catch (Throwable failure) {
                                    childFailure.set(failure);
                                }
                            }
                        });
        child.start();
        try {
            parent.writeInt(1);
            byte[] host = "127.0.0.1".getBytes("US-ASCII");
            parent.writeInt(host.length);
            parent.write(host);
            parent.writeInt(server.getLocalPort());
            parent.write(pin(serverKey));
            parent.write(clientPin);
            byte[] credential = emptyPassword(clientKey);
            parent.writeInt(credential.length);
            parent.write(credential);
            parent.flush();
            java.util.Arrays.fill(credential, (byte) 0);
            parent.writeInt(1);
            parent.writeInt(2);
            parent.write(new byte[] {1, 2});
            parent.flush();
            assertEquals(1, result.readInt());
            assertArrayEquals(challenge, AgentPwTransportMain.frame(result, 3072));
            parent.writeInt(proof.length);
            parent.write(proof);
            parent.flush();
            assertEquals(2, result.readInt());
            assertArrayEquals(new byte[] {3, 4}, AgentPwTransportMain.frame(result, 1024));
            parent.writeInt(2);
            parent.writeInt(logRequest.length);
            parent.write(logRequest);
            parent.flush();
            assertArrayEquals(logResponse, AgentPwTransportMain.frame(result, 65536));
            parent.writeInt(3);
            parent.writeInt(uninstallHeader.length);
            parent.write(uninstallHeader);
            parent.writeInt(signedRequest.length);
            parent.write(signedRequest);
            parent.flush();
            assertArrayEquals(preparation, AgentPwTransportMain.frame(result, 65536));
            parent.writeInt(0);
            parent.flush();
            child.join(3000);
            peer.join(3000);
            assertFalse(child.isAlive());
            assertFalse(peer.isAlive());
            assertNull(childFailure.get());
            assertNull(peerFailure.get());
            try {
                AgentPwTransportMain.context(
                        emptyPassword(clientKey), pin(serverKey), new byte[32]);
                fail();
            } catch (java.io.IOException expected) {
            }
            Thread foreign =
                    new Thread(
                            new Runnable() {
                                public void run() {
                                    try (javax.net.ssl.SSLSocket socket =
                                            (javax.net.ssl.SSLSocket) server.accept()) {
                                        socket.setSoTimeout(3000);
                                        socket.startHandshake();
                                    } catch (Exception expected) {
                                    }
                                }
                            });
            foreign.start();
            javax.net.ssl.SSLContext rejected =
                    AgentPwTransportMain.context(emptyPassword(clientKey), new byte[32], clientPin);
            try (javax.net.ssl.SSLSocket socket =
                    (javax.net.ssl.SSLSocket)
                            rejected.getSocketFactory()
                                    .createSocket("127.0.0.1", server.getLocalPort())) {
                socket.setSoTimeout(3000);
                try {
                    socket.startHandshake();
                    fail();
                } catch (javax.net.ssl.SSLException expected) {
                }
            }
            foreign.join(3000);
            assertFalse(foreign.isAlive());
        } finally {
            parent.close();
            result.close();
            server.close();
            child.interrupt();
            peer.interrupt();
        }
    }

    @Test
    public void logHandshakeFailureReportsOnlyItsLocalStage() throws Exception {
        java.security.KeyStore client = identity("client-failure");
        try (java.net.ServerSocket server =
                new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
            java.util.concurrent.CompletableFuture<Void> peer =
                    java.util.concurrent.CompletableFuture.runAsync(
                            () -> {
                                try (java.net.Socket socket = server.accept()) {
                                    socket.shutdownOutput();
                                } catch (java.io.IOException failure) {
                                    throw new java.io.UncheckedIOException(failure);
                                }
                            });
            ByteArrayOutputStream request = new ByteArrayOutputStream();
            try (DataOutputStream input = new DataOutputStream(request)) {
                byte[] host =
                        server.getInetAddress()
                                .getHostAddress()
                                .getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                input.writeInt(1);
                input.writeInt(host.length);
                input.write(host);
                input.writeInt(server.getLocalPort());
                input.write(new byte[32]);
                input.write(pin(client));
                byte[] credential = emptyPassword(client);
                input.writeInt(credential.length);
                input.write(credential);
                java.util.Arrays.fill(credential, (byte) 0);
                input.writeInt(2);
                input.writeInt(1);
                input.writeByte(0);
            }
            ByteArrayOutputStream response = new ByteArrayOutputStream();
            AgentPwTransportMain.run(
                    new DataInputStream(new ByteArrayInputStream(request.toByteArray())),
                    new DataOutputStream(response));
            peer.get(3, java.util.concurrent.TimeUnit.SECONDS);
            try (DataInputStream result =
                    new DataInputStream(new ByteArrayInputStream(response.toByteArray()))) {
                assertEquals(-2, result.readInt());
                assertEquals(-1, result.read());
            }
        }
    }

    private java.security.KeyStore identity(String name) throws Exception {
        java.nio.file.Path file = temporary.resolve(name + ".p12");
        Process process =
                new ProcessBuilder(
                                java.nio.file.Path.of(
                                                System.getProperty("java.home"), "bin", "keytool")
                                        .toString(),
                                "-genkeypair",
                                "-alias",
                                name,
                                "-keyalg",
                                "EC",
                                "-groupname",
                                "secp256r1",
                                "-validity",
                                "2",
                                "-dname",
                                "CN=" + name,
                                "-keystore",
                                file.toString(),
                                "-storetype",
                                "PKCS12",
                                "-storepass",
                                "fixture-password",
                                "-keypass",
                                "fixture-password")
                        .redirectErrorStream(true)
                        .start();
        process.getInputStream().readAllBytes();
        assertTrue(process.waitFor(20, java.util.concurrent.TimeUnit.SECONDS));
        assertEquals(0, process.exitValue());
        java.security.KeyStore key = java.security.KeyStore.getInstance("PKCS12");
        try (java.io.InputStream input = java.nio.file.Files.newInputStream(file)) {
            key.load(input, "fixture-password".toCharArray());
        }
        return key;
    }

    private byte[] pin(java.security.KeyStore store) throws Exception {
        return java.security.MessageDigest.getInstance("SHA-256")
                .digest(store.getCertificate(store.aliases().nextElement()).getEncoded());
    }

    private byte[] emptyPassword(java.security.KeyStore source) throws Exception {
        java.security.KeyStore store = java.security.KeyStore.getInstance("PKCS12");
        store.load(null, new char[0]);
        String alias = source.aliases().nextElement();
        store.setKeyEntry(
                alias,
                source.getKey(alias, "fixture-password".toCharArray()),
                new char[0],
                source.getCertificateChain(alias));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        store.store(bytes, new char[0]);
        return bytes.toByteArray();
    }

    @Test
    public void framingRejectsNegativeOversizedAndTruncatedBeforeAllocation() throws Exception {
        for (int size : new int[] {-1, 0, 8193}) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            new DataOutputStream(bytes).writeInt(size);
            try {
                AgentPwTransportMain.frame(
                        new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())), 8192);
                fail();
            } catch (java.io.IOException expected) {
            }
        }
        byte[] truncated = new byte[] {0, 0, 0, 2, 1};
        try {
            AgentPwTransportMain.frame(new DataInputStream(new ByteArrayInputStream(truncated)), 2);
            fail();
        } catch (java.io.EOFException expected) {
        }
    }

    @Test
    public void malformedStartupCannotEmitCredentialOrPretendConnection() throws Exception {
        ByteArrayOutputStream config = new ByteArrayOutputStream();
        new DataOutputStream(config).writeInt(99);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try {
            AgentPwTransportMain.run(
                    new DataInputStream(new ByteArrayInputStream(config.toByteArray())),
                    new DataOutputStream(output));
            fail();
        } catch (java.io.IOException expected) {
        }
        assertEquals(0, output.size());
    }

    @Test
    public void malformedCredentialsHaveNoTlsFallback() throws Exception {
        for (byte[] bytes : new byte[][] {new byte[0], new byte[] {1, 2, 3}, new byte[65537]}) {
            try {
                AgentPwTransportMain.context(bytes, new byte[32], new byte[32]);
                fail();
            } catch (Exception expected) {
            }
        }
    }
}
