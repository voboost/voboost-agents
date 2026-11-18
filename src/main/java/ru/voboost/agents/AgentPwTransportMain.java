package ru.voboost.agents;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/** Fixed root-child courier. Platform JSSE only; signing authority stays in the daemon. */
public final class AgentPwTransportMain {
    private static final int MAX_FRAME = 8192;
    private static final int CLUSTER_LOG_REQUEST = 2;
    private static final int MAX_LOG_REQUEST = 256;
    private static final int MAX_LOG_RESPONSE = 65536;

    private AgentPwTransportMain() {}

    public static void main(String[] args) {
        if (args == null || args.length != 0) System.exit(2);
        try {
            run(new DataInputStream(System.in), new DataOutputStream(System.out));
        } catch (Exception failure) {
            // No exception message/credential/config goes to stdout or stderr.
            System.exit(3);
        }
    }

    static void run(DataInputStream input, DataOutputStream output) throws Exception {
        if (input.readInt() != 1) throw new IOException("protocol");
        String host = new String(frame(input, 253), "US-ASCII");
        if (!host.matches("[A-Za-z0-9.:-]{1,253}")) throw new IOException("host");
        int port = input.readInt();
        if (port < 1 || port > 65535) throw new IOException("port");
        byte[] serverPin = new byte[32];
        input.readFully(serverPin);
        byte[] clientPin = new byte[32];
        input.readFully(clientPin);
        byte[] credential = frame(input, 65536);
        SSLContext context;
        try {
            context = context(credential, serverPin, clientPin);
        } finally {
            Arrays.fill(credential, (byte) 0);
        }
        // Parent owns the operation deadline and kills this child on expiry,
        // config change or daemon death. EOF closes the actor, never restarts it.
        while (true) {
            int command = input.readInt();
            if (command == 0) return;
            if (command != 1 && command != CLUSTER_LOG_REQUEST) throw new IOException("command");
            byte[] hello = frame(input, command == CLUSTER_LOG_REQUEST ? MAX_LOG_REQUEST : 1024);
            try (Socket raw = new Socket()) {
                raw.connect(new InetSocketAddress(host, port), 1000);
                try (SSLSocket socket =
                        (SSLSocket)
                                context.getSocketFactory().createSocket(raw, host, port, false)) {
                    ArrayList<String> protocols = new ArrayList<>();
                    for (String protocol : socket.getSupportedProtocols()) {
                        if ("TLSv1.2".equals(protocol) || "TLSv1.3".equals(protocol))
                            protocols.add(protocol);
                    }
                    if (protocols.isEmpty()) throw new IOException("TLS protocol");
                    socket.setEnabledProtocols(protocols.toArray(new String[0]));
                    socket.setSoTimeout(1500);
                    socket.startHandshake();
                    DataInputStream peerInput = new DataInputStream(socket.getInputStream());
                    DataOutputStream peerOutput = new DataOutputStream(socket.getOutputStream());
                    writeFrame(peerOutput, hello);
                    if (command == CLUSTER_LOG_REQUEST) {
                        byte[] response = frame(peerInput, MAX_LOG_RESPONSE);
                        writeFrame(output, response);
                        continue;
                    }
                    byte[] challenge = frame(peerInput, 3072);
                    output.writeInt(1);
                    writeFrame(output, challenge);
                    byte[] proof = frame(input, MAX_FRAME);
                    writeFrame(peerOutput, proof);
                    byte[] result = frame(peerInput, 1024);
                    if (peerInput.read() != -1) throw new IOException("trailing response");
                    output.writeInt(2);
                    writeFrame(output, result);
                }
            } catch (Exception failure) {
                // Fail closed and terminate: leftover pipe bytes must never be
                // interpreted as a new command after a partial exchange.
                output.writeInt(0);
                output.flush();
                return;
            }
        }
    }

    static byte[] frame(DataInputStream input, int maximum) throws IOException {
        int size = input.readInt();
        if (size < 1 || size > maximum) throw new IOException("frame bound");
        byte[] bytes = new byte[size];
        input.readFully(bytes);
        return bytes;
    }

    private static void writeFrame(DataOutputStream output, byte[] bytes) throws IOException {
        output.writeInt(bytes.length);
        output.write(bytes);
        output.flush();
    }

    static SSLContext context(byte[] credential, final byte[] serverPin, byte[] clientPin)
            throws Exception {
        if (credential.length == 0
                || credential.length > 65536
                || serverPin.length != 32
                || clientPin.length != 32) throw new IOException("TLS credential bound");
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(new ByteArrayInputStream(credential), new char[0]);
        String alias = null;
        Enumeration<String> aliases = store.aliases();
        while (aliases.hasMoreElements()) {
            String candidate = aliases.nextElement();
            if (!store.isKeyEntry(candidate)) continue;
            if (alias != null) throw new IOException("multiple TLS keys");
            alias = candidate;
        }
        if (alias == null) throw new IOException("TLS key absent");
        X509Certificate client = (X509Certificate) store.getCertificate(alias);
        if (!MessageDigest.isEqual(
                MessageDigest.getInstance("SHA-256").digest(client.getEncoded()), clientPin))
            throw new IOException("client pin");
        client.checkValidity();
        KeyManagerFactory keys =
                KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store, new char[0]);
        final byte[] pin = serverPin.clone();
        X509TrustManager trust =
                new X509TrustManager() {
                    public X509Certificate[] getAcceptedIssuers() {
                        return new X509Certificate[0];
                    }

                    public void checkClientTrusted(X509Certificate[] chain, String authType)
                            throws java.security.cert.CertificateException {
                        throw new java.security.cert.CertificateException(
                                "client validation unavailable");
                    }

                    public void checkServerTrusted(X509Certificate[] chain, String authType)
                            throws java.security.cert.CertificateException {
                        try {
                            if (chain == null
                                    || chain.length == 0
                                    || authType == null
                                    || !MessageDigest.isEqual(
                                            MessageDigest.getInstance("SHA-256")
                                                    .digest(chain[0].getEncoded()),
                                            pin))
                                throw new java.security.cert.CertificateException("server pin");
                            chain[0].checkValidity();
                            KeyStore roots = KeyStore.getInstance(KeyStore.getDefaultType());
                            roots.load(null, null);
                            roots.setCertificateEntry("paired-server", chain[0]);
                            TrustManagerFactory verifier =
                                    TrustManagerFactory.getInstance(
                                            TrustManagerFactory.getDefaultAlgorithm());
                            verifier.init(roots);
                            X509TrustManager platform = null;
                            for (TrustManager manager : verifier.getTrustManagers())
                                if (manager instanceof X509TrustManager) {
                                    if (platform != null)
                                        throw new java.security.cert.CertificateException(
                                                "ambiguous verifier");
                                    platform = (X509TrustManager) manager;
                                }
                            if (platform == null)
                                throw new java.security.cert.CertificateException(
                                        "verifier absent");
                            platform.checkServerTrusted(chain, authType);
                        } catch (java.security.cert.CertificateException failure) {
                            throw failure;
                        } catch (Exception failure) {
                            throw new java.security.cert.CertificateException(
                                    "platform TLS rejected");
                        }
                    }
                };
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(keys.getKeyManagers(), new TrustManager[] {trust}, new SecureRandom());
        return context;
    }
}
