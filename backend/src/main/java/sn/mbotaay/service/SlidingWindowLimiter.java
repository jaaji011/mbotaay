package sn.mbotaay.service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Limiteur à fenêtre glissante, en mémoire : au plus {@code max} événements par clé sur {@code windowSeconds}.
 * Limite connue : l'état est propre à CHAQUE instance du backend (avec plusieurs instances, prévoir un compteur partagé).
 */
public final class SlidingWindowLimiter {

    private final int max;
    private final long windowSeconds;
    private final Map<String, Deque<Long>> events = new HashMap<>();
    private static final int SWEEP_THRESHOLD = 20_000;

    public SlidingWindowLimiter(int max, long windowSeconds) {
        if (max < 1 || windowSeconds < 1) {
            throw new IllegalArgumentException("max et windowSeconds doivent être positifs");
        }
        this.max = max;
        this.windowSeconds = windowSeconds;
    }

    /** Vrai si la clé a déjà atteint la limite dans la fenêtre. */
    public synchronized boolean isBlocked(String key, long nowSeconds) {
        Deque<Long> q = prune(key, nowSeconds);
        return q != null && q.size() >= max;
    }

    /** Secondes à attendre avant que la plus ancienne tentative sorte de la fenêtre (0 si non bloqué). */
    public synchronized long retryAfterSeconds(String key, long nowSeconds) {
        Deque<Long> q = prune(key, nowSeconds);
        if (q == null || q.size() < max) {
            return 0;
        }
        return Math.max(1, q.peekFirst() + windowSeconds - nowSeconds);
    }

    public synchronized void record(String key, long nowSeconds) {
        if (events.size() > SWEEP_THRESHOLD) {
            events.keySet().removeIf(k -> prune(k, nowSeconds) == null);
        }
        events.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(nowSeconds);
    }

    public synchronized void clear(String key) {
        events.remove(key);
    }

    /** Retire les événements sortis de la fenêtre ; renvoie la file, ou null si elle est vide (et la supprime). */
    private Deque<Long> prune(String key, long nowSeconds) {
        Deque<Long> q = events.get(key);
        if (q == null) {
            return null;
        }
        while (!q.isEmpty() && q.peekFirst() <= nowSeconds - windowSeconds) {
            q.pollFirst();
        }
        if (q.isEmpty()) {
            events.remove(key);
            return null;
        }
        return q;
    }
}
