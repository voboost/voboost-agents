package ru.voboost.agents.launcher.apps;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.AtomicFile;

/** Process-owned immutable icon pixels. Disk entries contain verified generated derivatives only. */
final class LauncherAppsIconCache implements AutoCloseable {
    private static final int MAGIC = 0x56424931;
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final int MAX_EXTENT = 4096;
    private static final int MAX_FILES = 128;
    private static final long DISK_BUDGET = 64L * 1024 * 1024;
    private static final long MEMORY_BUDGET = 32L * 1024 * 1024;
    private static final String ALGORITHM = "native-icon-v6-unblended-details";

    interface Renderer {
        Bitmap render() throws Throwable;
    }

    interface Publication {
        boolean current();
    }

    static final class Result {
        final Bitmap pixels;
        final String source;
        final long elapsedNanos;

        Result(Bitmap pixels, String source, long elapsedNanos) {
            this.pixels = pixels;
            this.source = source;
            this.elapsedNanos = elapsedNanos;
        }
    }

    private final File directory;
    private final LinkedHashMap<String, Bitmap> memory = new LinkedHashMap<>(16, .75f, true);
    private long memoryBytes;
    private long readNanos, decodeNanos;
    private boolean closed;

    LauncherAppsIconCache(File launcherCacheDirectory) throws IOException {
        if (launcherCacheDirectory == null)
            throw new IllegalArgumentException("cache-dir-required");
        directory = new File(launcherCacheDirectory.getCanonicalFile(), "icons");
        if (!directory.isDirectory() && !directory.mkdirs())
            throw new IOException("icon-cache-dir");
        if (!directory.getCanonicalFile().equals(directory.getAbsoluteFile()))
            throw new IOException("icon-cache-symlink");
        trimDisk();
    }

    private LauncherAppsIconCache() {
        directory = null;
    }

    static LauncherAppsIconCache memoryOnly() {
        return new LauncherAppsIconCache();
    }

    /** Caller supplies every source/config identity; length framing prevents ambiguous concatenation. */
    static String key(String... identities) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(ALGORITHM.getBytes(StandardCharsets.UTF_8));
            for (String identity : identities) {
                if (identity == null || identity.isEmpty())
                    throw new IllegalArgumentException("icon-cache-identity-required");
                byte[] bytes = identity.getBytes(StandardCharsets.UTF_8);
                digest.update(
                        new byte[] {
                            (byte) (bytes.length >>> 24), (byte) (bytes.length >>> 16),
                            (byte) (bytes.length >>> 8), (byte) bytes.length
                        });
                digest.update(bytes);
            }
            return hex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    /** Invalidate only one owned variant; existing Views keep their immutable pixels. */
    synchronized void invalidate(String key, Publication publication) {
        if (closed || !publication.current()) return;
        if (key == null || !key.matches("[0-9a-f]{64}"))
            throw new IllegalArgumentException("icon-cache-key");
        Bitmap previous = memory.remove(key);
        if (previous != null) memoryBytes -= previous.getAllocationByteCount();
        if (directory != null) new AtomicFile(file(key)).delete();
    }

    /** Run on the single catalog worker. Shared pixels must never be recycled by a holder. */
    synchronized Result prepare(String key, Renderer renderer, Publication publication)
            throws Throwable {
        if (key == null || !key.matches("[0-9a-f]{64}"))
            throw new IllegalArgumentException("icon-cache-key");
        if (closed || !publication.current()) return null;
        long started = System.nanoTime();
        readNanos = decodeNanos = 0;
        long renderNanos = 0;
        Bitmap bitmap = memory.get(key);
        String source = "memory";
        if (bitmap == null) {
            bitmap = read(key);
            source = "disk";
        }
        if (bitmap == null) {
            long renderStarted = System.nanoTime();
            Bitmap rendered = renderer.render();
            renderNanos = System.nanoTime() - renderStarted;
            if (rendered == null
                    || rendered.isRecycled()
                    || rendered.getWidth() <= 0
                    || rendered.getHeight() <= 0
                    || rendered.getWidth() > MAX_EXTENT
                    || rendered.getHeight() > MAX_EXTENT)
                throw new IOException("invalid-rendered-icon");
            bitmap = rendered.copy(Bitmap.Config.ARGB_8888, false);
            if (bitmap == null) throw new IOException("icon-cache-copy");
            source = "render";
            if (closed || !publication.current()) return null;
            try {
                write(key, bitmap);
            } catch (IOException failure) {
                // Cache storage is optional; valid prepared pixels must remain usable.
                ru.voboost.agents.AgentDiagnostics.debug(
                        "launcher-apps",
                        "icon.cache",
                        "disk-write-failed",
                        "error_type",
                        failure.getClass().getSimpleName());
            }
        }
        if (closed || !publication.current()) {
            if ("render".equals(source) && directory != null) new AtomicFile(file(key)).delete();
            return null;
        }
        remember(key, bitmap);
        long elapsed = System.nanoTime() - started;
        ru.voboost.agents.AgentDiagnostics.debug(
                "launcher-apps",
                "icon.cache",
                source,
                "elapsed_us",
                elapsed / 1000L,
                "disk_read_us",
                readNanos / 1000L,
                "decode_us",
                decodeNanos / 1000L,
                "render_us",
                renderNanos / 1000L);
        return new Result(bitmap, source, elapsed);
    }

    private Bitmap read(String key) {
        if (directory == null) return null;
        File file = file(key);
        if (!file.isFile() && !new File(file.getPath() + ".bak").isFile()) return null;
        long readStarted = System.nanoTime();
        try {
            if (file.length() > MAX_BYTES
                    || !file.getCanonicalFile().equals(file.getAbsoluteFile()))
                throw new IOException("invalid-cache-file");
            try (DataInputStream input = new DataInputStream(new AtomicFile(file).openRead())) {
                if (input.readInt() != MAGIC) throw new IOException("invalid-cache-magic");
                int width = input.readInt(), height = input.readInt(), length = input.readInt();
                if (width <= 0
                        || height <= 0
                        || width > MAX_EXTENT
                        || height > MAX_EXTENT
                        || length <= 0
                        || length > MAX_BYTES - 48
                        || file.length() != length + 48L)
                    throw new IOException("invalid-cache-size");
                byte[] expected = new byte[32];
                input.readFully(expected);
                byte[] bytes = new byte[length];
                input.readFully(bytes);
                if (!MessageDigest.isEqual(expected, sha256(bytes)))
                    throw new IOException("invalid-cache-digest");
                readNanos = System.nanoTime() - readStarted;
                long decodeStarted = System.nanoTime();
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
                if (bounds.outWidth != width || bounds.outHeight != height)
                    throw new IOException("invalid-cache-dimensions");
                Bitmap decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (decoded == null) throw new IOException("invalid-cache-image");
                Bitmap immutable = decoded.copy(Bitmap.Config.ARGB_8888, false);
                decoded.recycle();
                if (immutable == null) throw new IOException("icon-cache-copy");
                decodeNanos = System.nanoTime() - decodeStarted;
                file.setLastModified(System.currentTimeMillis());
                return immutable;
            }
        } catch (IOException | RuntimeException failure) {
            new AtomicFile(file).delete();
            return null;
        }
    }

    private void write(String key, Bitmap bitmap) throws IOException {
        if (directory == null) return;
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, encoded))
            throw new IOException("icon-cache-encode");
        byte[] bytes = encoded.toByteArray();
        if (bytes.length > MAX_BYTES - 48) throw new IOException("icon-cache-too-large");
        AtomicFile atomic = new AtomicFile(file(key));
        FileOutputStream output = null;
        try {
            output = atomic.startWrite();
            DataOutputStream data = new DataOutputStream(output);
            data.writeInt(MAGIC);
            data.writeInt(bitmap.getWidth());
            data.writeInt(bitmap.getHeight());
            data.writeInt(bytes.length);
            data.write(sha256(bytes));
            data.write(bytes);
            data.flush();
            atomic.finishWrite(output);
            output = null;
            trimDisk();
        } finally {
            if (output != null) atomic.failWrite(output);
        }
    }

    private void remember(String key, Bitmap bitmap) {
        Bitmap previous = memory.put(key, bitmap);
        if (previous != null) memoryBytes -= previous.getAllocationByteCount();
        memoryBytes += bitmap.getAllocationByteCount();
        java.util.Iterator<Map.Entry<String, Bitmap>> iterator = memory.entrySet().iterator();
        while (memoryBytes > MEMORY_BUDGET && iterator.hasNext()) {
            Bitmap removed = iterator.next().getValue();
            memoryBytes -= removed.getAllocationByteCount();
            iterator.remove();
            // A visible BitmapDrawable may still own these immutable pixels.
        }
    }

    private void trimDisk() {
        if (directory == null) return;
        File[] entries = directory.listFiles();
        if (entries == null) return;
        for (File entry : entries) {
            if (entry.getName().matches("\\.vbi1-[0-9a-f]{64}\\.bin\\.bak")) {
                File base =
                        new File(
                                directory,
                                entry.getName().substring(0, entry.getName().length() - 4));
                try (java.io.FileInputStream ignored = new AtomicFile(base).openRead()) {
                    // Recover a complete previous entry after an interrupted atomic write.
                } catch (IOException failure) {
                    new AtomicFile(base).delete();
                }
            }
        }
        entries = directory.listFiles();
        if (entries == null) return;
        Arrays.sort(
                entries,
                new Comparator<File>() {
                    @Override
                    public int compare(File first, File second) {
                        return Long.compare(second.lastModified(), first.lastModified());
                    }
                });
        long bytes = 0;
        int count = 0;
        for (File entry : entries) {
            if (!entry.isFile()) continue;
            if (!entry.getName().matches("\\.vbi1-[0-9a-f]{64}\\.bin")) continue;
            bytes += entry.length();
            if (++count > MAX_FILES || bytes > DISK_BUDGET) new AtomicFile(entry).delete();
        }
    }

    private File file(String key) {
        return new File(directory, ".vbi1-" + key + ".bin");
    }

    /** Explicit uninstall only. Ordinary stop and cold boot retain valid generated pixels. */
    synchronized void clearOwnedFiles() {
        memory.clear();
        memoryBytes = 0;
        if (directory == null) return;
        File[] files = directory.listFiles();
        if (files == null) return;
        for (File entry : files) {
            if (entry.isFile()
                    && entry.getName().matches("\\.vbi1-[0-9a-f]{64}\\.bin(?:\\.bak|\\.new)?"))
                entry.delete();
        }
        // The generic icons directory may also contain OEM files; never remove it.
    }

    @Override
    public synchronized void close() {
        closed = true;
        memory.clear();
        memoryBytes = 0;
    }

    private static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (java.security.NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder();
        for (byte value : bytes)
            result.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
        return result.toString();
    }
}
