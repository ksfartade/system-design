package com.example.classifier.worker;

import org.apache.kafka.clients.producer.ProducerRecord;
import java.util.concurrent.Future;

public class TaskState {

    private final long offset;

    private final Future<ProducerRecord<String, String>> future;

    public TaskState(
            long offset,
            Future<ProducerRecord<String, String>> future
    ) {
        this.offset = offset;
        this.future = future;
    }

    public long getOffset() {
        return offset;
    }

    public boolean isCompleted() {
        return future.isDone();
    }

    public Future<ProducerRecord<String, String>> getFuture() {
        return future;
    }

    public void cancel() {
        future.cancel(true);
    }
}