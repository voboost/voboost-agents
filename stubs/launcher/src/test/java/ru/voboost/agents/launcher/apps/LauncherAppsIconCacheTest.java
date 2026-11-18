package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsIconCacheTest {
    private static final LauncherAppsIconCache.Publication CURRENT =
            new LauncherAppsIconCache.Publication() {
                @Override public boolean current() { return true; }
            };

    @Test public void coldRenderThenMemoryAndNewProcessDiskKeepExactAlphaPixels() throws Throwable {
        File root = Files.createTempDirectory(new File(System.getProperty("java.io.tmpdir")).toPath(), "icons-").toFile();
        AtomicInteger renders = new AtomicInteger();
        LauncherAppsIconCache.Renderer renderer = renderer(renders);
        String key = LauncherAppsIconCache.key("package/component", "version/update", "theme", "left/150/density");
        LauncherAppsIconCache first = new LauncherAppsIconCache(root);
        LauncherAppsIconCache.Result cold = first.prepare(key, renderer, CURRENT);
        assertEquals("render", cold.source);
        assertFalse(cold.pixels.isMutable());
        assertEquals(Color.TRANSPARENT, cold.pixels.getPixel(0, 0));
        assertEquals(Color.RED, cold.pixels.getPixel(8, 8));
        assertEquals("memory", first.prepare(key, renderer, CURRENT).source);
        first.close();
        assertFalse(cold.pixels.isRecycled());
        LauncherAppsIconCache second = new LauncherAppsIconCache(root);
        LauncherAppsIconCache.Result warm = second.prepare(key, renderer, CURRENT);
        assertEquals("disk", warm.source);
        assertTrue(cold.pixels.sameAs(warm.pixels));
        assertEquals(1, renders.get());
        second.close();
    }

    @Test public void corruptionRebuildsAndIdentityChangesNeverReuseOldPixels() throws Throwable {
        File root = Files.createTempDirectory(new File(System.getProperty("java.io.tmpdir")).toPath(), "icons-").toFile();
        String key = LauncherAppsIconCache.key("pkg/v1", "theme/1", "left");
        AtomicInteger renders = new AtomicInteger();
        LauncherAppsIconCache first = new LauncherAppsIconCache(root);
        first.prepare(key, renderer(renders), CURRENT); first.close();
        Files.write(new File(new File(root, "icons"), ".vbi1-" + key + ".bin").toPath(), new byte[]{1,2,3});
        LauncherAppsIconCache second = new LauncherAppsIconCache(root);
        assertEquals("render", second.prepare(key, renderer(renders), CURRENT).source);
        assertEquals("render", second.prepare(LauncherAppsIconCache.key("pkg/v2", "theme/1", "left"), renderer(renders), CURRENT).source);
        assertEquals("render", second.prepare(LauncherAppsIconCache.key("pkg/v1", "theme/2", "left"), renderer(renders), CURRENT).source);
        assertEquals("render", second.prepare(LauncherAppsIconCache.key("pkg/v1", "theme/1", "right"), renderer(renders), CURRENT).source);
        assertEquals(5, renders.get()); second.close();
    }

    @Test public void staleRenderCannotPublishOrPersistAndClosedCacheDoesNoWork() throws Throwable {
        File root = Files.createTempDirectory(new File(System.getProperty("java.io.tmpdir")).toPath(), "icons-").toFile();
        final java.util.concurrent.atomic.AtomicBoolean current = new java.util.concurrent.atomic.AtomicBoolean(true);
        LauncherAppsIconCache cache = new LauncherAppsIconCache(root);
        LauncherAppsIconCache.Result result = cache.prepare(LauncherAppsIconCache.key("stale"), new LauncherAppsIconCache.Renderer() {
            @Override public Bitmap render() { current.set(false); return Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888); }
        }, new LauncherAppsIconCache.Publication() { @Override public boolean current() { return current.get(); } });
        assertNull(result);
        assertEquals(0, new File(root,"icons").listFiles().length);
        cache.close();
        assertNull(cache.prepare(LauncherAppsIconCache.key("closed"), renderer(new AtomicInteger()), CURRENT));
    }

    @Test public void explicitCleanupPreservesUnownedOemFiles() throws Throwable {
        File root = Files.createTempDirectory(new File(System.getProperty("java.io.tmpdir")).toPath(), "icons-").toFile();
        LauncherAppsIconCache cache = new LauncherAppsIconCache(root);
        File oem = new File(new File(root, "icons"), "stock.png");
        Files.write(oem.toPath(), new byte[] {7,8,9});
        cache.prepare(LauncherAppsIconCache.key("owned"), renderer(new AtomicInteger()), CURRENT);
        cache.clearOwnedFiles();
        assertArrayEquals(new byte[] {7,8,9}, Files.readAllBytes(oem.toPath()));
        assertEquals(1, oem.getParentFile().listFiles().length);
        cache.close();
    }

    @Test public void interruptedAtomicWriteRecoversAndDiskBudgetPreservesUnownedFiles() throws Throwable {
        File root=Files.createTempDirectory(new File(System.getProperty("java.io.tmpdir")).toPath(),"atomic-").toFile();
        String key=LauncherAppsIconCache.key("recover");
        LauncherAppsIconCache first=new LauncherAppsIconCache(root);
        first.prepare(key,renderer(new AtomicInteger()),CURRENT);first.close();
        File directory=new File(root,"icons"),base=new File(directory,".vbi1-"+key+".bin");
        assertTrue(base.renameTo(new File(base.getPath()+".bak")));
        Files.write(base.toPath(),new byte[]{0});
        LauncherAppsIconCache second=new LauncherAppsIconCache(root);
        assertEquals("disk",second.prepare(key,new LauncherAppsIconCache.Renderer() {
            @Override public Bitmap render() { fail("previous committed PNG must recover");return null; }
        },CURRENT).source);
        second.close();
        File stock=new File(directory,"stock.png");Files.write(stock.toPath(),new byte[]{9});
        for(int n=0;n<130;n++) Files.write(new File(directory,".vbi1-"+LauncherAppsIconCache.key("entry"+n)+".bin").toPath(),new byte[]{1});
        LauncherAppsIconCache trimmed=new LauncherAppsIconCache(root);
        int count=0;for(File file:directory.listFiles())if(file.getName().endsWith(".bin"))count++;
        assertTrue(count<=128);assertTrue(stock.isFile());trimmed.close();
    }

    @Test public void memoryEvictionKeepsVisiblePixelsAliveAndFallsBackToDisk() throws Throwable {
        File root=Files.createTempDirectory(new File(System.getProperty("java.io.tmpdir")).toPath(),"memory-").toFile();
        LauncherAppsIconCache cache=new LauncherAppsIconCache(root);
        LauncherAppsIconCache.Renderer large=new LauncherAppsIconCache.Renderer() {
            @Override public Bitmap render() { return Bitmap.createBitmap(1024,1024,Bitmap.Config.ARGB_8888); }
        };
        LauncherAppsIconCache.Result visible=cache.prepare(LauncherAppsIconCache.key("first"),large,CURRENT);
        for(int n=0;n<9;n++)cache.prepare(LauncherAppsIconCache.key("large"+n),large,CURRENT);
        assertFalse("eviction must not recycle pixels held by an attached view",visible.pixels.isRecycled());
        assertEquals("disk",cache.prepare(LauncherAppsIconCache.key("first"),large,CURRENT).source);
        cache.close();
    }

    @Test public void cancellationAtDiskCommitRemovesTheUnpublishedNewEntry() throws Throwable {
        File root=Files.createTempDirectory(new File(System.getProperty("java.io.tmpdir")).toPath(),"cancel-").toFile();
        String key=LauncherAppsIconCache.key("cancel-during-write");
        File committed=new File(new File(root,"icons"),".vbi1-"+key+".bin");
        LauncherAppsIconCache cache=new LauncherAppsIconCache(root);
        assertNull(cache.prepare(key,renderer(new AtomicInteger()),new LauncherAppsIconCache.Publication() {
            @Override public boolean current() { return !committed.isFile(); }
        }));
        assertFalse("a generation cancelled at atomic commit cannot leave its new cache entry",committed.exists());
        cache.close();
    }

    @Test public void closeWaitsForAdmittedWriterAndCancelledWorkerCannotCreateLateFiles() throws Throwable {
        File root=Files.createTempDirectory(new File(System.getProperty("java.io.tmpdir")).toPath(),"stop-").toFile();
        LauncherAppsIconCache cache=new LauncherAppsIconCache(root);
        java.util.concurrent.CountDownLatch entered=new java.util.concurrent.CountDownLatch(1),release=new java.util.concurrent.CountDownLatch(1),closed=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean current=new java.util.concurrent.atomic.AtomicBoolean(true);
        java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
        Thread writer=new Thread(new Runnable(){@Override public void run(){try {
            cache.prepare(LauncherAppsIconCache.key("live-writer"),new LauncherAppsIconCache.Renderer(){@Override public Bitmap render() throws Throwable {
                entered.countDown();if(!release.await(2,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("release timeout");
                return Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888);
            }},new LauncherAppsIconCache.Publication(){@Override public boolean current(){return current.get();}});
        }catch(Throwable caught){failure.set(caught);}}});
        writer.start();assertTrue(entered.await(2,java.util.concurrent.TimeUnit.SECONDS));current.set(false);
        Thread closer=new Thread(new Runnable(){@Override public void run(){cache.close();closed.countDown();}});closer.start();
        assertFalse("cleanup completion must await the active writer",closed.await(50,java.util.concurrent.TimeUnit.MILLISECONDS));
        release.countDown();writer.join(2000);closer.join(2000);assertFalse(writer.isAlive());assertFalse(closer.isAlive());
        assertNull(failure.get());assertEquals(0,new File(root,"icons").listFiles().length);
    }

    @Test public void keyFramingAndAlgorithmNamespacePreventAmbiguousIdentity() {
        assertNotEquals(LauncherAppsIconCache.key("ab", "c"), LauncherAppsIconCache.key("a", "bc"));
        assertEquals(64, LauncherAppsIconCache.key("pkg", "theme").length());
    }

    @Test public void unblendedDetailsDoNotReusePersistedPreMatteAlgorithmPixels() throws Throwable {
        File root = Files.createTempDirectory(new File(System.getProperty("java.io.tmpdir")).toPath(), "algorithm-").toFile();
        // Frozen v5 key for this exact identity models a real entry from the prior build.
        String oldKey = "7aa84311b62ae0bb5fbf6e38fbfbe861c86db46e00c16dac96e22bad2823e227";
        String currentKey = LauncherAppsIconCache.key("fixture/package/metal");
        LauncherAppsIconCache prior = new LauncherAppsIconCache(root);
        prior.prepare(oldKey, renderer(new AtomicInteger()), CURRENT);
        prior.close();
        AtomicInteger renders = new AtomicInteger();
        LauncherAppsIconCache current = new LauncherAppsIconCache(root);
        LauncherAppsIconCache.Result rebuilt = current.prepare(currentKey, new LauncherAppsIconCache.Renderer() {
            @Override public Bitmap render() {
                renders.incrementAndGet();
                Bitmap bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
                bitmap.eraseColor(Color.BLUE);
                return bitmap;
            }
        }, CURRENT);
        assertEquals("render", rebuilt.source);
        assertEquals(Color.BLUE, rebuilt.pixels.getPixel(8, 8));
        assertEquals(1, renders.get());
        current.close();
        LauncherAppsIconCache reopened = new LauncherAppsIconCache(root);
        assertEquals("disk", reopened.prepare(currentKey, new LauncherAppsIconCache.Renderer() {
            @Override public Bitmap render() { fail("current algorithm entry should be reusable"); return null; }
        }, CURRENT).source);
        reopened.close();
    }

    private static LauncherAppsIconCache.Renderer renderer(final AtomicInteger count) {
        return new LauncherAppsIconCache.Renderer() {
            @Override public Bitmap render() {
                count.incrementAndGet();
                Bitmap bitmap = Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888);
                Paint paint = new Paint(); paint.setColor(Color.RED);
                new Canvas(bitmap).drawRect(4,4,12,12,paint);
                return bitmap;
            }
        };
    }
}
