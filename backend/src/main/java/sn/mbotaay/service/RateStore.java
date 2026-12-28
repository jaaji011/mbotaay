package sn.mbotaay.service;

import java.util.UUID;

/**
 * Stockage des événements de limitation (échecs, appels). Deux réalisations : PostgreSQL (partagée entre toutes les
 * instances du backend, par défaut) et mémoire (une seule instance, adaptée au développement local).
 */
public interface RateStore {

    /** Secondes à attendre avant de réessayer ; 0 si la clé n'est pas bloquée. Ne compte rien. */
    long retryAfter(String bucket, String key, int max, long windowSeconds);

    /** Enregistre un événement (un échec). */
    void record(String bucket, String key, int max, long windowSeconds);

    /** Vérifie ET enregistre atomiquement : 0 = accepté et compté ; sinon secondes d'attente (rien n'est compté). */
    long hit(String bucket, String key, int max, long windowSeconds);

    void clear(String bucket, String key);

    boolean accountLocked(UUID userId);

    boolean recordAccountStrike(UUID userId, String bucket);

    void clearAccountStrikes(UUID userId, String bucket);
}
