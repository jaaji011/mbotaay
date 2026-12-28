package sn.mbotaay.service;

import static org.assertj.core.api.Assertions.assertThat;
import static sn.mbotaay.domain.Enums.TontineStatus.ACTIVE;
import static sn.mbotaay.domain.Enums.TontineStatus.CLOSED;
import static sn.mbotaay.domain.Enums.TontineStatus.DRAFT;
import static sn.mbotaay.domain.Enums.TontineStatus.SUSPENDED;

import org.junit.jupiter.api.Test;

class TontineLifecycleTest {

    @Test
    void transitions() {
        assertThat(TontineLifecycle.next(DRAFT)).containsExactly(ACTIVE);
        assertThat(TontineLifecycle.next(ACTIVE)).containsExactly(SUSPENDED, CLOSED);
        assertThat(TontineLifecycle.next(SUSPENDED)).containsExactly(ACTIVE, CLOSED);
        assertThat(TontineLifecycle.next(CLOSED)).isEmpty();
    }

    @Test
    void forbiddenTransitions() {
        assertThat(TontineLifecycle.canTransition(DRAFT, CLOSED)).isFalse();
        assertThat(TontineLifecycle.canTransition(DRAFT, SUSPENDED)).isFalse();
        assertThat(TontineLifecycle.canTransition(ACTIVE, DRAFT)).isFalse();
        assertThat(TontineLifecycle.canTransition(CLOSED, ACTIVE)).isFalse();
        assertThat(TontineLifecycle.canTransition(ACTIVE, ACTIVE)).isFalse();
    }

    @Test
    void reasonRequiredToSuspendOrClose() {
        assertThat(TontineLifecycle.needsReason(SUSPENDED)).isTrue();
        assertThat(TontineLifecycle.needsReason(CLOSED)).isTrue();
        assertThat(TontineLifecycle.needsReason(ACTIVE)).isFalse();
    }

    @Test
    void closedIsReadOnlyAndOnlyDraftIsDeletable() {
        assertThat(TontineLifecycle.isEditable(CLOSED)).isFalse();
        assertThat(TontineLifecycle.isEditable(DRAFT)).isTrue();
        assertThat(TontineLifecycle.isEditable(ACTIVE)).isTrue();
        assertThat(TontineLifecycle.isEditable(SUSPENDED)).isTrue();
        assertThat(TontineLifecycle.isDeletable(DRAFT)).isTrue();
        assertThat(TontineLifecycle.isDeletable(ACTIVE)).isFalse();
        assertThat(TontineLifecycle.isDeletable(SUSPENDED)).isFalse();
        assertThat(TontineLifecycle.isDeletable(CLOSED)).isFalse();
    }
}
