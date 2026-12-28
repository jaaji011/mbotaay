package sn.mbotaay.service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Réalisation en mémoire : valable pour UNE instance du backend ; l'état disparaît au redémarrage. */
public final class MemoryRateStore implements RateStore {

    private final Map<String, SlidingWindowLimiter> limiters = new HashMap<>();
    private final Map<String, Integer> accountStrikes = new HashMap<>();
    private final Set<UUID> lockedAccounts = new HashSet<>();

    private synchronized SlidingWindowLimiter limiter(String bucket, int max, long window) {
        return limiters.computeIfAbsent(bucket + "/" + max + "/" + window, k -> new SlidingWindowLimiter(max, window));
    }

    private static long now() {
        return System.currentTimeMillis() / 1000;
    }

    @Override
    public long retryAfter(String bucket, String key, int max, long windowSeconds) {
        return limiter(bucket, max, windowSeconds).retryAfterSeconds(key, now());
    }

    @Override
    public void record(String bucket, String key, int max, long windowSeconds) {
        limiter(bucket, max, windowSeconds).record(key, now());
    }

    @Override
    public synchronized long hit(String bucket, String key, int max, long windowSeconds) {
        long wait = retryAfter(bucket, key, max, windowSeconds);
        if (wait == 0) {
            record(bucket, key, max, windowSeconds);
        }
        return wait;
    }

    @Override
    public synchronized void clear(String bucket, String key) {
        limiters.forEach((k, l) -> {
            if (k.startsWith(bucket + "/")) {
                l.clear(key);
            }
        });
    }

    @Override
    public synchronized boolean accountLocked(UUID userId) {
        return lockedAccounts.contains(userId);
    }

    @Override
    public synchronized boolean recordAccountStrike(UUID userId, String bucket) {
        String key = userId + "/" + bucket;
        accountStrikes.merge(key, 1, Integer::sum);
        int total = accountStrikes.entrySet().stream().filter(e -> e.getKey().startsWith(userId + "/"))
                .mapToInt(Map.Entry::getValue).sum();
        if (total >= 3) lockedAccounts.add(userId);
        return lockedAccounts.contains(userId);
    }

    @Override
    public synchronized void clearAccountStrikes(UUID userId, String bucket) {
        accountStrikes.remove(userId + "/" + bucket);
    }
}
