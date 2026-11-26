package hei.school.school;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ExerciseStartController {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @PostMapping("/exercises/{id}/start")
    public ResponseEntity<?> start(
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {

        if (body.get("studentId") == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "studentId est obligatoire"));
        }
        long studentId = ((Number) body.get("studentId")).longValue();

        List<Map<String, Object>> exercises = jdbcTemplate.queryForList(
                "SELECT id, duration_minutes FROM exercise WHERE id = ?", id);
        if (exercises.isEmpty()) {
            return ResponseEntity.status(404)
                    .body(Map.of("error", "Exercice introuvable"));
        }

        List<Map<String, Object>> students = jdbcTemplate.queryForList(
                "SELECT id FROM student WHERE id = ?", studentId);
        if (students.isEmpty()) {
            return ResponseEntity.status(404)
                    .body(Map.of("error", "Étudiant introuvable"));
        }

        Object durationValue = exercises.get(0).get("duration_minutes");
        if (durationValue == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Cet exercice n'est pas minuté"));
        }

        int durationMinutes = ((Number) durationValue).intValue();
        if (durationMinutes <= 0) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "La durée de l'exercice est invalide"));
        }

        jdbcTemplate.update(
                "INSERT INTO exercise_attempt (exercise_id, student_id, started_at) "
                        + "VALUES (?, ?, now()) "
                        + "ON CONFLICT (exercise_id, student_id) DO NOTHING",
                id, studentId);

        Timestamp timestamp = jdbcTemplate.queryForObject(
                "SELECT started_at FROM exercise_attempt "
                        + "WHERE exercise_id = ? AND student_id = ?",
                Timestamp.class, id, studentId);

        LocalDateTime startedAt = timestamp.toLocalDateTime();

        Map<String, Object> result = new HashMap<>();
        result.put("exerciseId", id);
        result.put("studentId", studentId);
        result.put("durationMinutes", durationMinutes);
        result.put("startedAt", startedAt);
        result.put("expiresAt", startedAt.plusMinutes(durationMinutes));

        return ResponseEntity.ok(result);
    }
}
