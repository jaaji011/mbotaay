package sn.mbotaay.service;

/** Textes des e-mails (texte brut, français). Aucun mot de passe n'est jamais envoyé par e-mail : seulement un lien. */
public final class MailTemplates {

    private MailTemplates() {}

    public static String invitationSubject(String organization) {
        return "Invitation à rejoindre " + organization + " sur Mbotaay";
    }

    public static String invitationBody(String fullName, String organization, String link, int hours) {
        return "Bonjour " + fullName + ",\n\n"
                + "Vous avez été invité(e) à utiliser Mbotaay pour l'association « " + organization + " ».\n\n"
                + "Choisissez votre mot de passe en suivant ce lien (valable " + hours + " heures, utilisable une seule fois) :\n"
                + link + "\n\n"
                + "Si vous n'attendiez pas cette invitation, ignorez simplement ce message.\n\n"
                + "— Mbotaay";
    }

    public static String resetSubject() {
        return "Réinitialisation de votre mot de passe Mbotaay";
    }

    public static String registrationCodeSubject() {
        return "Code de vérification de votre inscription Mbotaay";
    }

    public static String registrationCodeBody(String code) {
        return "Bonjour,\n\n"
                + "Voici votre code pour créer une association sur Mbotaay : " + code + "\n\n"
                + "Ce code est valable 5 minutes et ne peut être utilisé qu'une seule fois. "
                + "Ne le communiquez à personne.\n\n"
                + "Si vous n'êtes pas à l'origine de cette demande, ignorez ce message.\n\n"
                + "— Mbotaay";
    }

    public static String resetBody(String fullName, String link, int minutes) {
        return "Bonjour " + fullName + ",\n\n"
                + "Une réinitialisation de votre mot de passe a été demandée.\n\n"
                + "Choisissez un nouveau mot de passe en suivant ce lien (valable " + minutes + " minutes, utilisable une seule fois) :\n"
                + link + "\n\n"
                + "Si vous n'êtes pas à l'origine de cette demande, ignorez ce message : votre mot de passe actuel reste inchangé.\n\n"
                + "— Mbotaay";
    }

    public static String blockedSubject() {
        return "Tentatives de connexion répétées sur votre compte Mbotaay";
    }

    /** reason : « de connexion » ou « du code e-mail administrateur ». Aucun lien, aucun mot de passe. */
    public static String blockedBody(String fullName, String reason, String ip, String when, String waitText) {
        return "Bonjour " + fullName + ",\n\n"
                + "Plusieurs tentatives " + reason + " ont échoué sur votre compte (dernière tentative : " + when
                + ", depuis l'adresse IP " + ip + ").\n\n"
                + "Par précaution, les nouvelles tentatives sont suspendues pendant " + waitText + ". Rien d'autre n'a été modifié.\n\n"
                + "• Si c'était vous : patientez, puis réessayez (vérifiez votre mot de passe ou l'heure de votre téléphone).\n"
                + "• Si ce n'était PAS vous : quelqu'un essaie peut-être de deviner votre mot de passe. Changez-le dès votre prochaine connexion "
                + "et prévenez l'administrateur de votre association.\n\n"
                + "— Mbotaay";
    }

    /** Lien vers la page « choisir un mot de passe ». Le jeton est en base64 URL : aucun caractère à échapper. */
    public static String link(String publicUrl, String token) {
        String base = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        return base + "/definir-mot-de-passe?token=" + token;
    }
}
