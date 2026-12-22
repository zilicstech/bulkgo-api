package com.bulkorder.api.progress;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
public class BatchStreams {
    private final List<Subscription> subscriptions = new CopyOnWriteArrayList<>();

    public SseEmitter subscribe(UUID batchId) {
        SseEmitter emitter = new SseEmitter(0L);
        Subscription subscription = new Subscription(batchId, emitter);
        subscriptions.add(subscription);
        emitter.onCompletion(() -> subscriptions.remove(subscription));
        emitter.onTimeout(() -> subscriptions.remove(subscription));
        return emitter;
    }

    public void emit(UUID batchId, String status, long total, long terminal) {
        for (Subscription subscription : subscriptions) {
            if (!subscription.batchId.equals(batchId)) {
                continue;
            }
            try {
                subscription.emitter.send(SseEmitter.event()
                        .name("batch")
                        .data(status + " " + terminal + "/" + total));
            } catch (IOException ex) {
                subscriptions.remove(subscription);
            }
        }
    }

    private record Subscription(UUID batchId, SseEmitter emitter) {
    }
}
