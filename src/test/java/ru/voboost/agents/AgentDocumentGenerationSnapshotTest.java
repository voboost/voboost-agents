package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

class AgentDocumentGenerationSnapshotTest {
    @Test
    void uninitializedSnapshotIsUnavailable() {
        AgentRuntimeController controller =
                new AgentRuntimeController("process", null, null, "generation", "catalog");
        assertEquals(-1, controller.documentGenerationSnapshot());
    }

    @Test
    void snapshotDoesNotAcquireRuntimeMonitorAndReadsLatestPublishedRevision() throws Exception {
        final AgentRuntimeController controller =
                new AgentRuntimeController("process", null, null, "generation", "catalog");
        Field revision = AgentRuntimeController.class.getDeclaredField("documentGeneration");
        revision.setAccessible(true);
        revision.setLong(controller, 17);
        final AtomicLong observed = new AtomicLong(-1);
        final CountDownLatch done = new CountDownLatch(1);
        Thread reader =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                observed.set(controller.documentGenerationSnapshot());
                                done.countDown();
                            }
                        });
        synchronized (controller) {
            reader.start();
            assertTrue(
                    done.await(2, TimeUnit.SECONDS),
                    "reader must complete while runtime monitor is held");
        }
        reader.join();
        assertEquals(17, observed.get());
        revision.setLong(controller, 18);
        assertEquals(18, controller.documentGenerationSnapshot());
    }
}
