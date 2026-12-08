package sn.mbotaay.service;

/** Erreur définitive (adresse ou configuration refusée) qui ne doit pas être retentée. */
public class PermanentNotificationException extends RuntimeException {
    public PermanentNotificationException(String message) { super(message); }
    public PermanentNotificationException(String message, Throwable cause) { super(message,cause); }
}
