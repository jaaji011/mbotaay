package sn.mbotaay.service;

/** Adaptateur de livraison extensible (in-app, SMS, WhatsApp, e-mail). */
public interface NotificationChannel {
    enum Type { IN_APP, SMS, WHATSAPP, PUSH }
    Type type();
    void deliver(NotificationMessage message);
    default boolean availableFor(java.util.UUID memberId) { return true; }
}
