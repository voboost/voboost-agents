package ru.voboost.agents.keyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KeyboardHostWaitTest {
    @Test
    public void workerPostedCallbackRunsOnMainBeforeTerminalWaitEnds() throws Exception {
        CountDownLatch terminal = new CountDownLatch(1);
        AtomicReference<Looper> callbackLooper = new AtomicReference<>();
        Thread worker = new Thread(() -> new Handler(Looper.getMainLooper()).post(() -> {
            callbackLooper.set(Looper.myLooper());
            terminal.countDown();
        }));
        worker.start();
        worker.join();
        assertTrue("main callback must run during the bounded wait",
                KeyboardHostWait.await(terminal, 1, TimeUnit.SECONDS));
        assertEquals(Looper.getMainLooper(), callbackLooper.get());
    }

    @Test
    public void missingTerminalCallbackStillTimesOut() throws Exception {
        assertFalse(KeyboardHostWait.await(new CountDownLatch(1), 10, TimeUnit.MILLISECONDS));
    }
}
