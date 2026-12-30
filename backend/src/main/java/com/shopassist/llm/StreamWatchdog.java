package com.shopassist.llm;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Closes a stream that is silent for too long, or that runs past its total time.
 * Closing it is what wakes up the thread that is blocked reading it.
 */
class StreamWatchdog implements AutoCloseable {

    private final CountDownLatch finished = new CountDownLatch(1);
    private final long idleNanos;
    private volatile long lastData = System.nanoTime();
    private volatile boolean fired;

    StreamWatchdog(InputStream stream, long start, Duration total, Duration idle) {
        this.idleNanos = idle.toNanos();
        Thread.startVirtualThread(() -> watch(stream, start + total.toNanos()));
    }

    void sawData() {
        lastData = System.nanoTime();
    }

    boolean fired() {
        return fired;
    }

    private void watch(InputStream stream, long deadline) {
        try {
            while (true) {
                long now = System.nanoTime();
                long left = Math.min(deadline - now, lastData + idleNanos - now);
                if (left <= 0) {
                    fired = true;
                    stream.close();
                    return;
                }
                if (finished.await(left, TimeUnit.NANOSECONDS)) {
                    return;
                }
            }
        } catch (InterruptedException | IOException e) {
            // Nothing left to watch.
        }
    }

    @Override
    public void close() {
        finished.countDown();
    }
}
