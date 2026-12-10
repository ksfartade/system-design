package com.netflix.analytics.worker;

import com.netflix.analytics.aggregation.ViewCountBuffer;
import com.netflix.analytics.model.FlushBatch;
import com.netflix.analytics.repository.ViewCountRepository;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public class FlushWorker implements Runnable {

    private final ViewCountBuffer buffer;
    private final ViewCountRepository repository;

    private final BlockingQueue<FlushBatch> completedBatches;

    private final AtomicReference<Throwable> fatalError;

    private final AtomicBoolean failOnce = new AtomicBoolean(false);

    // Accessed only by the flush worker thread
    private FlushBatch pendingBatch;

    public FlushWorker(
            ViewCountBuffer buffer,
            ViewCountRepository repository,
            BlockingQueue<FlushBatch> completedBatches,
            AtomicReference<Throwable> fatalError) {
        this.buffer = buffer;
        this.repository = repository;
        this.completedBatches = completedBatches;
        this.fatalError = fatalError;
    }

    public void failNextFlush() {
        failOnce.set(true);
    }

    @Override
    public void run() {

        if (fatalError.get() != null) {
            return;
        }

        // Retry pending batch before freezing new events
        if (pendingBatch == null) {
            pendingBatch = buffer.freeze();
        }

        if (pendingBatch == null) {
            return;
        }

        try {
            long start = System.currentTimeMillis();

            // repository.flushBatch(
            // pendingBatch,
            // failOnce.getAndSet(false)
            // );

            // repository.flushDurably(
            // pendingBatch,
            // "durable-view-service",
            // failOnce.getAndSet(false)
            // );
            repository.flushPartially(
                    pendingBatch,
                    "partial-view-service");
                    
            System.out.printf(
                    "[FLUSH SUCCESS] events=%d, rows=%d, time=%dms%n",
                    pendingBatch.eventCount(),
                    pendingBatch.counters().size(),
                    System.currentTimeMillis() - start);

            completedBatches.add(pendingBatch);

            pendingBatch = null;

        } catch (ViewCountRepository.RetryableFlushException e) {

            System.err.println(
                    "[FLUSH FAILED] Retaining batch for retry");

        } catch (Exception e) {

            // Unknown transaction outcome or fatal error
            fatalError.compareAndSet(null, e);
        }
    }
}