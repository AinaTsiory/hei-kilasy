
package hei.school;

import hei.school.school.LatePenalty;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public class LatePenaltyTest {

    public static void main(String[] args) {

        BigDecimal raw = new BigDecimal("16");
        BigDecimal max = new BigDecimal("20");
        LocalDate deadline = LocalDate.of(2026, 11, 10);

        System.out.println("À temps : " +
                LatePenalty.calculate(raw, max, deadline,
                        LocalDateTime.of(2026, 11, 10, 12, 0)));

        System.out.println("1 jour de retard : " +
                LatePenalty.calculate(raw, max, deadline,
                        LocalDateTime.of(2026, 11, 11, 12, 0)));

        System.out.println("3 jours de retard : " +
                LatePenalty.calculate(raw, max, deadline,
                        LocalDateTime.of(2026, 11, 13, 12, 0)));

        System.out.println("8 jours de retard : " +
                LatePenalty.calculate(raw, max, deadline,
                        LocalDateTime.of(2026, 11, 18, 12, 0)));
    }
}
