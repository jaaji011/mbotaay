package sn.mbotaay.service;

import java.util.UUID;

/** Message métier neutre : les adaptateurs choisissent le canal sans modifier le rappel. */
public record NotificationMessage(UUID memberId, String title, String body, String dedupeKey) {}
