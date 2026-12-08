package sn.mbotaay.service;

/** Adaptateur de livraison extensible (in-app, SMS, WhatsApp, e-mail). */
public interface NotificationChannel {
    enum Type { IN_APP, SMS, WHATSAPP }
    Type type();
    void deliver(NotificationMessage message);
}
