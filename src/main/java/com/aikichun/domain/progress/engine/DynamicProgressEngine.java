package com.aikichun.domain.progress.engine;

import com.aikichun.domain.progress.entity.TaskProgressStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class DynamicProgressEngine {

    public static final int FRACTION_SCALE = 6;
    public static final int DISPLAY_SCALE = 2;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal ZERO_FRACTION = BigDecimal.ZERO.setScale(FRACTION_SCALE, RoundingMode.HALF_UP);
    private static final BigDecimal ONE_FRACTION = BigDecimal.ONE.setScale(FRACTION_SCALE, RoundingMode.HALF_UP);

    private DynamicProgressEngine() {
    }

    /**
     * Exact intermediate fraction (0.000000 to 1.000000) using BigDecimal scale 6 HALF_UP.
     */
    public static BigDecimal calculateFraction(BigDecimal part, BigDecimal total) {
        if (total == null || total.compareTo(BigDecimal.ZERO) <= 0
                || part == null || part.compareTo(BigDecimal.ZERO) <= 0) {
            return ZERO_FRACTION;
        }
        return part.divide(total, FRACTION_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * Exact intermediate check fraction (0.000000 to 1.000000) for a Leaf Task or Subtask.
     */
    public static BigDecimal calculateChecksFraction(int completedChecks, int totalChecks) {
        if (totalChecks <= 0 || completedChecks <= 0) {
            return ZERO_FRACTION;
        }
        if (completedChecks >= totalChecks) {
            return ONE_FRACTION;
        }
        return BigDecimal.valueOf(completedChecks)
                .divide(BigDecimal.valueOf(totalChecks), FRACTION_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * Converts an intermediate fraction (0..1) to a 2-decimal display percentage (0.00..100.00).
     */
    public static BigDecimal fractionToPercentage(BigDecimal fraction) {
        if (fraction == null || fraction.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(DISPLAY_SCALE, RoundingMode.HALF_UP);
        }
        return fraction.multiply(HUNDRED).setScale(DISPLAY_SCALE, RoundingMode.HALF_UP);
    }

    public static BigDecimal calculatePercentage(BigDecimal part, BigDecimal total) {
        if (total == null || total.compareTo(BigDecimal.ZERO) <= 0
                || part == null || part.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(DISPLAY_SCALE, RoundingMode.HALF_UP);
        }
        return calculateFraction(part, total)
                .multiply(HUNDRED)
                .setScale(DISPLAY_SCALE, RoundingMode.HALF_UP);
    }

    public static BigDecimal calculateTaskProgressPercentage(int completedChecks, int totalChecks) {
        if (totalChecks <= 0 || completedChecks <= 0) {
            return BigDecimal.ZERO.setScale(DISPLAY_SCALE, RoundingMode.HALF_UP);
        }
        if (completedChecks >= totalChecks) {
            return HUNDRED.setScale(DISPLAY_SCALE, RoundingMode.HALF_UP);
        }
        return fractionToPercentage(calculateChecksFraction(completedChecks, totalChecks));
    }

    public static TaskProgressStatus deriveStatus(int completedChecks, int totalChecks) {
        if (totalChecks <= 0 || completedChecks <= 0) {
            return TaskProgressStatus.NOT_STARTED;
        }
        if (completedChecks >= totalChecks) {
            return TaskProgressStatus.COMPLETED;
        }
        return TaskProgressStatus.IN_PROGRESS;
    }

    public static BigDecimal calculateTaskProgressPercentage(boolean knowledge, boolean practice, boolean pressure, boolean application) {
        int checkedCount = 0;
        if (knowledge) checkedCount++;
        if (practice) checkedCount++;
        if (pressure) checkedCount++;
        if (application) checkedCount++;
        return calculateTaskProgressPercentage(checkedCount, 4);
    }

    public static TaskProgressStatus deriveStatus(boolean knowledge, boolean practice, boolean pressure, boolean application) {
        int checkedCount = 0;
        if (knowledge) checkedCount++;
        if (practice) checkedCount++;
        if (pressure) checkedCount++;
        if (application) checkedCount++;
        return deriveStatus(checkedCount, 4);
    }
}
