package com.netflix.analytics;

import com.netflix.analytics.config.DatabaseConfig;
import com.netflix.analytics.repository.ViewCountRepository;

import java.time.OffsetDateTime;
import java.util.concurrent.*;
import java.util.ArrayList;
import java.util.List;

public class ConcurrentUpdateTest {

    private static final int THREADS = 10;
    private static final int UPDATES = 1000;

    public static void main(String[] args)
            throws Exception {

        ViewCountRepository repository = new ViewCountRepository();

        ExecutorService executor = Executors.newFixedThreadPool(THREADS);

        CountDownLatch startLatch = new CountDownLatch(1);

        List<Future<?>> futures = new ArrayList<>();

        OffsetDateTime hourBucket = OffsetDateTime.parse(
                "2026-12-07T10:00:00Z");

        try {
            for (int i = 0; i < THREADS; i++) {

                futures.add(executor.submit(() -> {

                    startLatch.await();

                    for (int j = 0; j < UPDATES; j++) {

                        // repository.incrementViewCount(
                        //         "movie_concurrency",
                        //         "IN",
                        //         hourBucket,
                        //         0,
                        //         1);
                        repository.lockedIncrementViewCount(
                                    "movie_concurrency",
                                    "IN",
                                    hourBucket,
                                    0
                            );
                    }

                    return null;
                }));
            }

            long start = System.currentTimeMillis();

            // Release all threads
            startLatch.countDown();

            // Wait and detect worker failures
            for (Future<?> future : futures) {
                future.get();
            }

            long duration = System.currentTimeMillis() - start;

            System.out.println(
                    "Expected count: " + THREADS * UPDATES);

            System.out.println(
                    "Duration: " + duration + " ms");

            System.out.println(
                    "Updates/sec: "
                            + (THREADS * UPDATES * 1000.0 / duration));

        } finally {
            executor.shutdown();
            executor.awaitTermination(
                    60, TimeUnit.SECONDS);
            DatabaseConfig.close();
        }
    }
}