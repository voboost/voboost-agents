package ru.voboost.agents;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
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
    private static final int CLUSTER_UNINSTALL_REQUEST = 3;
    private static final int MAX_LOG_REQUEST = 256;
    private static final int MAX_CLUSTER_DOCUMENT = 65536;
    private static final int LOG_CONNECT_FAILED = -1;
    private static final int LOG_HANDSHAKE_FAILED = -2;
    private static final int LOG_REQUEST_FAILED = -3;
    private static final int LOG_REPLY_FAILED = -4;
    private static final int TLS_CONTEXT_FAILED = -5;
    private static final int TLS_CERTIFICATE_TIME_FAILED = -6;
    private static final int TLS_CREDENTIAL_STORE_FAILED = -7;
    private static final int TLS_KEY_MANAGER_FAILED = -8;
    private static final int TLS_CLIENT_IDENTITY_FAILED = -9;
    private static final int TLS_PROVIDER_FAILED = -10;
    private static final int TLS_CERTIFICATE_DATES_FAILED = -11;
    private static final int TLS_CERTIFICATE_DATES_MISSING = -12;
    private static final int TLS_CERTIFICATE_DATES_SECURITY_FAILED = -13;
    private static final int TLS_CERTIFICATE_PARSE_FAILED = -14;
    private static final int LOG_CONNECT_TIMEOUT = -15;
    private static final int LOG_CONNECT_NO_ROUTE = -16;
    private static final int LOG_CONNECT_ERROR = -17;
    private static final int LOG_CONNECT_DENIED = -18;
    private static final int LOG_CONNECT_UNKNOWN_HOST = -19;
    private static final int LOG_CONNECT_SOCKET_ERROR = -20;
    private static final int LOG_CONNECT_BAD_DESCRIPTOR = -21;
    private static final int LOG_CONNECT_ADDRESS_UNAVAILABLE = -22;
    private static final int LOG_SOCKET_CREATE_FAILED = -23;

    private static final class ContextFailure extends IOException {
        private final int code;

        ContextFailure(int code) {
            this.code = code;
        }
    }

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
        } catch (java.security.cert.CertificateNotYetValidException
                | java.security.cert.CertificateExpiredException failure) {
            output.writeInt(TLS_CERTIFICATE_TIME_FAILED);
            output.flush();
            return;
        } catch (ContextFailure failure) {
            output.writeInt(failure.code);
            output.flush();
            return;
        } catch (Exception failure) {
            output.writeInt(TLS_CONTEXT_FAILED);
            output.flush();
            return;
        } finally {
            Arrays.fill(credential, (byte) 0);
        }
        // Parent owns the operation deadline and kills this child on expiry,
        // config change or daemon death. EOF closes the actor, never restarts it.
        while (true) {
            int command = input.readInt();
            if (command == 0) return;
            boolean uninstall = command == CLUSTER_UNINSTALL_REQUEST;
            boolean logs = command == CLUSTER_LOG_REQUEST;
            if (command != 1 && !logs && !uninstall) throw new IOException("command");
            byte[] hello = frame(input, logs ? MAX_LOG_REQUEST : 1024);
            byte[] request = uninstall ? frame(input, MAX_CLUSTER_DOCUMENT) : null;
            int transportFailure = LOG_CONNECT_FAILED;
            boolean replyStarted = false;
            try (Socket raw = new Socket()) {
                raw.connect(new InetSocketAddress(host, port), 1000);
                transportFailure = LOG_HANDSHAKE_FAILED;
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
                    transportFailure = LOG_REQUEST_FAILED;
                    DataInputStream peerInput = new DataInputStream(socket.getInputStream());
                    DataOutputStream peerOutput = new DataOutputStream(socket.getOutputStream());
                    writeFrame(peerOutput, hello);
                    if (logs || uninstall) {
                        if (uninstall) {
                            // The network header declares the signed request length.
                            peerOutput.write(request);
                            peerOutput.flush();
                        }
                        transportFailure = LOG_REPLY_FAILED;
                        byte[] response = frame(peerInput, MAX_CLUSTER_DOCUMENT);
                        if (uninstall && peerInput.read() != -1)
                            throw new IOException("trailing uninstall response");
                        replyStarted = true;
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
                if (replyStarted) return;
                if (transportFailure == LOG_CONNECT_FAILED)
                    transportFailure = connectFailure(failure);
                output.writeInt(logs || uninstall ? transportFailure : 0);
                output.flush();
                return;
            }
        }
    }

    static int connectFailure(Exception failure) {
        if (failure instanceof SocketTimeoutException) return LOG_CONNECT_TIMEOUT;
        if (failure instanceof NoRouteToHostException) return LOG_CONNECT_NO_ROUTE;
        if (failure instanceof SocketException) {
            Throwable cause = failure.getCause();
            if (cause instanceof android.system.ErrnoException) {
                int errno = ((android.system.ErrnoException) cause).errno;
                if (errno == android.system.OsConstants.EACCES
                        || errno == android.system.OsConstants.EPERM) return LOG_CONNECT_DENIED;
                if (errno == android.system.OsConstants.EBADF) return LOG_CONNECT_BAD_DESCRIPTOR;
                if (errno == android.system.OsConstants.EADDRNOTAVAIL)
                    return LOG_CONNECT_ADDRESS_UNAVAILABLE;
            }
            if (failure instanceof ConnectException) return LOG_CONNECT_ERROR;
            // Android allocates the descriptor lazily inside Socket.connect.
            for (StackTraceElement frame : failure.getStackTrace()) {
                if ("libcore.io.IoBridge".equals(frame.getClassName())
                        && "socket".equals(frame.getMethodName())) {
                    return LOG_SOCKET_CREATE_FAILED;
                }
            }
            return LOG_CONNECT_SOCKET_ERROR;
        }
        if (failure instanceof SecurityException) return LOG_CONNECT_DENIED;
        if (failure instanceof UnknownHostException) return LOG_CONNECT_UNKNOWN_HOST;
        return LOG_CONNECT_FAILED;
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

    private static byte[] pinnedClientCertificate(KeyStore store, byte[] clientPin)
            throws Exception {
        String alias = null;
        Enumeration<String> aliases = store.aliases();
        while (aliases.hasMoreElements()) {
            String candidate = aliases.nextElement();
            if (!store.isKeyEntry(candidate)) continue;
            if (alias != null) throw new IOException("multiple TLS keys");
            alias = candidate;
        }
        if (alias == null) throw new IOException("TLS key absent");
        java.security.cert.Certificate stored = store.getCertificate(alias);
        if (!(stored instanceof X509Certificate)) throw new IOException("TLS certificate absent");
        byte[] encoded = stored.getEncoded();
        if (!MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(encoded), clientPin))
            throw new IOException("client pin");
        return encoded;
    }

    static SSLContext context(byte[] credential, final byte[] serverPin, byte[] clientPin)
            throws Exception {
        if (credential.length == 0
                || credential.length > 65536
                || serverPin.length != 32
                || clientPin.length != 32) throw new IOException("TLS credential bound");
        KeyStore store;
        try {
            store = KeyStore.getInstance("PKCS12");
            store.load(new ByteArrayInputStream(credential), new char[0]);
        } catch (Exception failure) {
            throw new ContextFailure(TLS_CREDENTIAL_STORE_FAILED);
        }
        byte[] encodedClient;
        try {
            encodedClient = pinnedClientCertificate(store, clientPin);
        } catch (Exception failure) {
            throw new ContextFailure(TLS_CLIENT_IDENTITY_FAILED);
        }
        X509Certificate client;
        try {
            // Use the platform X.509 parser for dates independently of the PKCS12 provider.
            client =
                    (X509Certificate)
                            CertificateFactory.getInstance("X.509")
                                    .generateCertificate(new ByteArrayInputStream(encodedClient));
        } catch (CertificateException | RuntimeException failure) {
            throw new ContextFailure(TLS_CERTIFICATE_PARSE_FAILED);
        }
        long now = System.currentTimeMillis();
        java.util.Date notBefore;
        java.util.Date notAfter;
        try {
            notBefore = client.getNotBefore();
            notAfter = client.getNotAfter();
        } catch (SecurityException failure) {
            throw new ContextFailure(TLS_CERTIFICATE_DATES_SECURITY_FAILED);
        } catch (RuntimeException failure) {
            throw new ContextFailure(TLS_CERTIFICATE_DATES_FAILED);
        }
        if (notBefore == null || notAfter == null) {
            throw new ContextFailure(TLS_CERTIFICATE_DATES_MISSING);
        }
        if (now < notBefore.getTime() || now > notAfter.getTime()) {
            throw new ContextFailure(TLS_CERTIFICATE_TIME_FAILED);
        }
        KeyManagerFactory keys;
        try {
            keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keys.init(store, new char[0]);
        } catch (Exception failure) {
            throw new ContextFailure(TLS_KEY_MANAGER_FAILED);
        }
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
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(keys.getKeyManagers(), new TrustManager[] {trust}, new SecureRandom());
            return context;
        } catch (Exception failure) {
            throw new ContextFailure(TLS_PROVIDER_FAILED);
        }
    }
}
