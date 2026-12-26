package com.judamar.aqhelper.common.index;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class TickBudgetTest {
    @Test
    void timeRunsOut() {
        long[] clock = {0};
        TickBudget budget = new TickBudget(100, () -> clock[0]);
        budget.start();
        clock[0] = 99;
        assertTrue(budget.hasTime());
        clock[0] = 100;
        assertFalse(budget.hasTime());
        assertEquals(100, budget.spentNanos());
    }
}
