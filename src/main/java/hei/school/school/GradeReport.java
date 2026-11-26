package hei.school.school;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class GradeReport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    public Map<String, Object> build(long studentId) {
        List<Map<String, Object>> students = jdbcTemplate.queryForList(
                "SELECT * FROM student WHERE id = ?", studentId);
        if (students.isEmpty()) {
            return null;
        }
        Map<String, Object> student = students.get(0);

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT e.title, e.deadline, e.max_points, e.duration_minutes, "
                        + "s.id AS submission_id, s.submitted_at, s.raw_points, s.feedback, "
                        + "a.started_at "
                        + "FROM exercise e "
                        + "LEFT JOIN submission s ON s.exercise_id = e.id AND s.student_id = ? "
                        + "LEFT JOIN exercise_attempt a ON a.exercise_id = e.id AND a.student_id = ? "
                        + "ORDER BY e.deadline NULLS LAST",
                studentId, studentId);

        List<Map<String, Object>> lines = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        int graded = 0;

        for (Map<String, Object> row : rows) {
            Map<String, Object> line = new LinkedHashMap<>();
            Date sqlDeadline = (Date) row.get("deadline");
            LocalDate deadline = sqlDeadline == null ? null : sqlDeadline.toLocalDate();

            line.put("exercise", row.get("title"));
            line.put("deadline", deadline);

            Timestamp startedTimestamp = (Timestamp) row.get("started_at");
            Timestamp submittedTimestamp = (Timestamp) row.get("submitted_at");

            if (row.get("submission_id") == null) {
                line.put("status",
                        deadline != null && deadline.isBefore(LocalDate.now()) ? "NON RENDU" : "À RENDRE");
                line.put("grade", null);
            } else {
                LocalDateTime submittedAt = submittedTimestamp.toLocalDateTime();
                long lateDays = LatePenalty.daysLate(deadline, submittedAt);

                line.put("submittedAt", submittedAt);
                line.put("late", lateDays > 0);
                line.put("lateDays", lateDays);

                if (row.get("raw_points") == null) {
                    line.put("status", "EN ATTENTE DE CORRECTION");
                    line.put("grade", null);
                } else {
                    BigDecimal raw = (BigDecimal) row.get("raw_points");
                    BigDecimal max = (BigDecimal) row.get("max_points");
                    BigDecimal grade = LatePenalty.calculate(raw, max, deadline, submittedAt);

                    line.put("status", "CORRIGÉ");
                    line.put("grade", grade);
                    line.put("feedback", row.get("feedback"));
                    total = total.add(grade);
                    graded++;
                }
            }

            if (row.get("duration_minutes") != null) {
                line.put("durationMinutes", row.get("duration_minutes"));
                if (startedTimestamp != null) {
                    LocalDateTime startedAt = startedTimestamp.toLocalDateTime();
                    LocalDateTime endTime = submittedTimestamp == null
                            ? LocalDateTime.now()
                            : submittedTimestamp.toLocalDateTime();
                    long usedMinutes = Math.max(0, Duration.between(startedAt, endTime).toMinutes());

                    line.put("startedAt", startedAt);
                    line.put("timeUsedMinutes", usedMinutes);
                }
            }

            lines.add(line);
        }

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("reference", student.get("reference"));
        report.put("student", student.get("full_name"));
        report.put("email", student.get("email"));
        report.put("cohort", student.get("cohort"));
        report.put("exercises", lines);
        report.put("average", graded == 0
                ? null
                : total.divide(BigDecimal.valueOf(graded), 2, RoundingMode.HALF_UP));
        return report;
    }
}
