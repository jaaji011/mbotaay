package sn.mbotaay.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MailTemplatesTest {

    @Test
    void blockedAlertTellsWhatHappenedAndWhatToDo_withoutLinkOrPassword() {
        String body = MailTemplates.blockedBody("Awa Diop", "de connexion", "41.82.1.9", "28/11/2026 13:20 UTC", "15 minutes");
        assertThat(body).contains("Awa Diop", "41.82.1.9", "28/11/2026 13:20 UTC", "15 minutes", "de connexion",
                "Si c'était vous", "Si ce n'était PAS vous", "prévenez l'administrateur");
        assertThat(body).doesNotContain("http").doesNotContain("mot de passe provisoire");   // aucun lien : rien à cliquer, rien à hameçonner
        assertThat(MailTemplates.blockedSubject()).contains("Tentatives de connexion");
    }
}
