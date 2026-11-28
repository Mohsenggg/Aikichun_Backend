package com.aikichun.domain.progress.engine;

import com.aikichun.domain.progress.entity.TaskProgressStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DynamicProgressEngineTest {

    @Test
    @DisplayName("Should return 0% and NOT_STARTED when all checkboxes are false")
    void testAllFalse() {
        BigDecimal percentage = DynamicProgressEngine.calculateTaskProgressPercentage(false, false, false, false);
        TaskProgressStatus status = DynamicProgressEngine.deriveStatus(false, false, false, false);

        assertEquals(new BigDecimal("0.00"), percentage);
        assertEquals(TaskProgressStatus.NOT_STARTED, status);
    }

    @Test
    @DisplayName("Should return 25% and IN_PROGRESS when 1 checkbox is true")
    void testOneChecked() {
        BigDecimal percentage = DynamicProgressEngine.calculateTaskProgressPercentage(true, false, false, false);
        TaskProgressStatus status = DynamicProgressEngine.deriveStatus(true, false, false, false);

        assertEquals(new BigDecimal("25.00"), percentage);
        assertEquals(TaskProgressStatus.IN_PROGRESS, status);
    }

    @Test
    @DisplayName("Should return 50% and IN_PROGRESS when 2 checkboxes are true")
    void testTwoChecked() {
        BigDecimal percentage = DynamicProgressEngine.calculateTaskProgressPercentage(true, true, false, false);
        TaskProgressStatus status = DynamicProgressEngine.deriveStatus(true, true, false, false);

        assertEquals(new BigDecimal("50.00"), percentage);
        assertEquals(TaskProgressStatus.IN_PROGRESS, status);
    }

    @Test
    @DisplayName("Should return 75% and IN_PROGRESS when 3 checkboxes are true")
    void testThreeChecked() {
        BigDecimal percentage = DynamicProgressEngine.calculateTaskProgressPercentage(true, true, true, false);
        TaskProgressStatus status = DynamicProgressEngine.deriveStatus(true, true, true, false);

        assertEquals(new BigDecimal("75.00"), percentage);
        assertEquals(TaskProgressStatus.IN_PROGRESS, status);
    }

    @Test
    @DisplayName("Should return 100% and COMPLETED when all 4 checkboxes are true")
    void testAllChecked() {
        BigDecimal percentage = DynamicProgressEngine.calculateTaskProgressPercentage(true, true, true, true);
        TaskProgressStatus status = DynamicProgressEngine.deriveStatus(true, true, true, true);

        assertEquals(new BigDecimal("100.00"), percentage);
        assertEquals(TaskProgressStatus.COMPLETED, status);
    }

    @Test
    @DisplayName("Should compute dynamic check counts and non-terminating rounding accurately")
    void testDynamicCheckCountsAndRounding() {
        assertEquals(new BigDecimal("0.00"), DynamicProgressEngine.calculateTaskProgressPercentage(0, 0));
        assertEquals(TaskProgressStatus.NOT_STARTED, DynamicProgressEngine.deriveStatus(0, 0));

        assertEquals(new BigDecimal("33.33"), DynamicProgressEngine.calculateTaskProgressPercentage(1, 3));
        assertEquals(new BigDecimal("0.333333"), DynamicProgressEngine.calculateChecksFraction(1, 3));
        assertEquals(TaskProgressStatus.IN_PROGRESS, DynamicProgressEngine.deriveStatus(1, 3));

        assertEquals(new BigDecimal("66.67"), DynamicProgressEngine.calculateTaskProgressPercentage(2, 3));
        assertEquals(new BigDecimal("0.666667"), DynamicProgressEngine.calculateChecksFraction(2, 3));

        assertEquals(new BigDecimal("100.00"), DynamicProgressEngine.calculateTaskProgressPercentage(3, 3));
        assertEquals(TaskProgressStatus.COMPLETED, DynamicProgressEngine.deriveStatus(3, 3));
    }

    @Test
    @DisplayName("Should guard null and zero denominators safely in calculatePercentage and calculateFraction")
    void testZeroAndNullDenominators() {
        assertEquals(new BigDecimal("0.00"), DynamicProgressEngine.calculatePercentage(BigDecimal.TEN, BigDecimal.ZERO));
        assertEquals(new BigDecimal("0.00"), DynamicProgressEngine.calculatePercentage(BigDecimal.TEN, null));
        assertEquals(new BigDecimal("0.00"), DynamicProgressEngine.calculatePercentage(null, BigDecimal.TEN));
        assertEquals(new BigDecimal("0.000000"), DynamicProgressEngine.calculateFraction(BigDecimal.ONE, BigDecimal.ZERO));
        assertEquals(new BigDecimal("41.67"), DynamicProgressEngine.calculatePercentage(BigDecimal.valueOf(50), BigDecimal.valueOf(120)));
    }
}
