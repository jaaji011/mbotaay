package sn.mbotaay.service;

/** Exceptions métier, traduites en réponses HTTP par ApiExceptionHandler. */
public final class Exceptions {
    private Exceptions() {}

    /** 404 : ressource absente OU appartenant à un autre tenant (on ne révèle jamais la différence). */
    public static class NotFoundException extends RuntimeException {
        public NotFoundException(String message) { super(message); }
    }

    /** 422 : règle métier violée. */
    public static class BusinessRuleException extends RuntimeException {
        public BusinessRuleException(String message) { super(message); }
    }

    /** 429 : trop de tentatives ; retryAfterSeconds alimente l'en-tête Retry-After. */
    public static class TooManyRequestsException extends RuntimeException {
        private final long retryAfterSeconds;
        public TooManyRequestsException(long retryAfterSeconds) {
            super("Trop de tentatives. Réessayez dans " + format(retryAfterSeconds) + ".");
            this.retryAfterSeconds = retryAfterSeconds;
        }
        public long getRetryAfterSeconds() { return retryAfterSeconds; }
        private static String format(long s) {
            return s < 90 ? s + " secondes" : ((s + 59) / 60) + " minutes";
        }
    }

    /** 409 : conflit (doublon). */
    public static class ConflictException extends RuntimeException {
        public ConflictException(String message) { super(message); }
    }
}
