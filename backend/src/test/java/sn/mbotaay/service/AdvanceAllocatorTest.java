package sn.mbotaay.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AdvanceAllocatorTest {

    @Test
    void overpaymentIsCarriedToNextInstallmentsInOrder() {
        var s = AdvanceAllocator.allocate(25000, new long[]{10000, 10000, 10000});
        assertThat(s).extracting(AdvanceAllocator.Slice::index).containsExactly(0, 1, 2);
        assertThat(s).extracting(AdvanceAllocator.Slice::amountXof).containsExactly(10000L, 10000L, 5000L);
    }

    @Test
    void exactAndPartialPaymentsAreUnchanged() {
        assertThat(AdvanceAllocator.allocate(10000, new long[]{10000, 10000})).hasSize(1);
        assertThat(AdvanceAllocator.allocate(4000, new long[]{10000}).get(0).amountXof()).isEqualTo(4000L);
    }

    @Test
    void partlyPaidTargetThenCarryOver() {
        var s = AdvanceAllocator.allocate(15000, new long[]{4000, 10000, 10000});
        assertThat(s).extracting(AdvanceAllocator.Slice::amountXof).containsExactly(4000L, 10000L, 1000L);
    }

    @Test
    void refusesBeyondCapacityAndNonPositive() {
        assertThatThrownBy(() -> AdvanceAllocator.allocate(30001, new long[]{10000, 10000, 10000})).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AdvanceAllocator.allocate(0, new long[]{10000})).isInstanceOf(IllegalArgumentException.class);
        assertThat(AdvanceAllocator.capacity(new long[]{4000, 10000})).isEqualTo(14000L);
    }
}
