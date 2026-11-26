package hei.school.school;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

public final class LatePenalty {

    private static final BigDecimal TWENTY = new BigDecimal("20");
    private static final BigDecimal TEN_PERCENT = new BigDecimal("0.10");
    private static final BigDecimal MAX_PENALTY = new BigDecimal("0.50");

    private LatePenalty() {
    }

    public static long daysLate(LocalDate deadline, LocalDateTime submittedAt) {
        if (deadline == null || submittedAt == null) {
            return 0;
        }
        return Math.max(0, ChronoUnit.DAYS.between(deadline, submittedAt.toLocalDate()));
    }

    public static BigDecimal calculate(
            BigDecimal rawPoints,
            BigDecimal maxPoints,
            LocalDate deadline,
            LocalDateTime submittedAt) {

        if (rawPoints == null || maxPoints == null || maxPoints.signum() <= 0) {
            return BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
        }

        BigDecimal gradeOutOf20 = rawPoints.multiply(TWENTY)
                .divide(maxPoints, 10, RoundingMode.HALF_UP);

        long lateDays = daysLate(deadline, submittedAt);
        BigDecimal penalty = TEN_PERCENT.multiply(BigDecimal.valueOf(lateDays))
                .min(MAX_PENALTY);

        return gradeOutOf20.multiply(BigDecimal.ONE.subtract(penalty))
                .max(BigDecimal.ZERO)
                .setScale(1, RoundingMode.HALF_UP);
    }
}
