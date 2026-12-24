package com.rikkei.jobs.gateway;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** Single-gateway rolling window. One timestamp for each accepted request, never for rejections. */
final class RequestWindow {
    private static final long MINUTE = Duration.ofMinutes(1).toNanos();
    private final LinkedHashMap<String, Bucket> clients = new LinkedHashMap<>(16, 0.75f, true);
    private final int limit;
    private final int maxClients;
    private final LongSupplier clock;

    RequestWindow(int limit, int maxClients, LongSupplier clock) {
        if (limit < 1 || maxClients < 1 || (long) limit * maxClients > 6_000_000L) {
            throw new IllegalArgumentException("Gateway rate limits must be positive and fit 6 million timestamps");
        }
        this.limit = limit;
        this.maxClients = maxClients;
        this.clock = clock;
    }

    record Decision(int remaining, long retrySeconds) {
        boolean allowed() { return retrySeconds == 0; }
    }

    private static Decision waitFor(long nanos) {
        return new Decision(0, 1 + TimeUnit.NANOSECONDS.toSeconds(nanos - 1));
    }

    synchronized Decision acquire(String client) {
        long now = clock.getAsLong();
        // Access order matches lastSeen. Never evict an active IP to make room for another.
        while (!clients.isEmpty() && now - clients.firstEntry().getValue().lastSeen >= MINUTE) {
            clients.pollFirstEntry();
        }
        Bucket bucket = clients.get(client);
        if (bucket == null) {
            if (clients.size() >= maxClients) {
                return waitFor(MINUTE - (now - clients.firstEntry().getValue().lastSeen));
            }
            bucket = new Bucket(limit);
            clients.put(client, bucket);
        }
        return bucket.acquire(now);
    }

    private static final class Bucket {
        private final long[] times;
        private int head;
        private int size;
        private long lastSeen;

        Bucket(int limit) {
            times = new long[limit];
        }

        Decision acquire(long now) {
            lastSeen = now;
            while (size > 0 && now - times[head] >= MINUTE) {
                head = (head + 1) % times.length;
                size--;
            }
            if (size == times.length) return waitFor(MINUTE - (now - times[head]));
            times[(head + size) % times.length] = now;
            size++;
            return new Decision(times.length - size, 0);
        }
    }
}
