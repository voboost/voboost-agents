package com.qinggan.bus;

/** Test-only exact publish method shape. */
public final class QGBus {
    public int originalCalls;

    public void publish(QGBusEvent event) {
        originalCalls++;
    }
}
