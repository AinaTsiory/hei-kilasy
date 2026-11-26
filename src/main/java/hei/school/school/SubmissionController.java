package hei.school.school;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SubmissionController {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JavaMailSender mailSender;

    @Autowired
    private SmsSender smsSender;

    @PostMapping("/exercises/{id}/submissions")
    public ResponseEntity<?> submit(@PathVariable long id, @RequestBody Map<String, Object> body) {
        if (body.get("studentId") == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "studentId est obligatoire"));
        }
        long studentId = ((Number) body.get("studentId")).longValue();
        String content = (String) body.get("content");
        String repoUrl = (String) body.get("repoUrl");

        if ((content == null || content.isBlank()) && (repoUrl == null || repoUrl.isBlank())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Il faut du code ou un lien vers un dépôt GitHub"));
        }
        if (repoUrl != null && !repoUrl.isBlank() && !repoUrl.startsWith("https://github.com/")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Le lien doit pointer vers GitHub"));
        }

        List<Map<String, Object>> exercises = jdbcTemplate.queryForList(
                "SELECT * FROM exercise WHERE id = ?", id);
        if (exercises.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Exercice introuvable"));
        }

        List<Map<String, Object>> students = jdbcTemplate.queryForList(
                "SELECT * FROM student WHERE id = ?", studentId);
        if (students.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Étudiant introuvable"));
        }

        Integer already = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM submission WHERE exercise_id = ? AND student_id = ?",
                Integer.class, id, studentId);
        if (already != null && already > 0) {
            return ResponseEntity.status(409).body(Map.of("error", "Cet étudiant a déjà soumis cet exercice"));
        }

        Map<String, Object> exercise = exercises.get(0);

        // C3 : vérifier le chronomètre uniquement si l'exercice est minuté.
        Object durationValue = exercise.get("duration_minutes");
        if (durationValue != null) {
            int durationMinutes = ((Number) durationValue).intValue();

            List<Map<String, Object>> attempts = jdbcTemplate.queryForList(
                    "SELECT started_at FROM exercise_attempt "
                            + "WHERE exercise_id = ? AND student_id = ?",
                    id, studentId);

            if (attempts.isEmpty()) {
                return ResponseEntity.unprocessableEntity()
                        .body(Map.of("error", "Vous devez démarrer le chronomètre avant de soumettre."));
            }

            LocalDateTime startedAt = ((Timestamp) attempts.get(0).get("started_at")).toLocalDateTime();
            LocalDateTime expiresAt = startedAt.plusMinutes(durationMinutes);
            LocalDateTime currentTime = LocalDateTime.now();

            if (currentTime.isAfter(expiresAt)) {
                return ResponseEntity.unprocessableEntity()
                        .body(Map.of("error", "Le temps imparti pour cet exercice est écoulé."));
            }
        }

        java.sql.Date sqlDeadline = (java.sql.Date) exercise.get("deadline");
        LocalDate deadline = sqlDeadline == null ? null : sqlDeadline.toLocalDate();
        LocalDateTime now = LocalDateTime.now();
        boolean late = LatePenalty.daysLate(deadline, now) > 0;

        Long submissionId = jdbcTemplate.queryForObject(
                "INSERT INTO submission (exercise_id, student_id, content, repo_url, submitted_at) "
                        + "VALUES (?, ?, ?, ?, ?) RETURNING id",
                Long.class, id, studentId, content, repoUrl, Timestamp.valueOf(now));

        Map<String, Object> result = new HashMap<>();
        result.put("id", submissionId);
        result.put("submittedAt", now);
        result.put("late", late);
        result.put("lateDays", LatePenalty.daysLate(deadline, now));
        result.put("message", late ? "Soumission enregistrée, mais en retard" : "Soumission enregistrée");
        return ResponseEntity.status(201).body(result);
    }

    @GetMapping("/submissions/{id}")
    public ResponseEntity<?> get(@PathVariable long id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT s.*, e.title, e.deadline, e.max_points "
                        + "FROM submission s JOIN exercise e ON e.id = s.exercise_id WHERE s.id = ?",
                id);

        if (rows.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Soumission introuvable"));
        }

        Map<String, Object> row = rows.get(0);
        java.sql.Date sqlDeadline = (java.sql.Date) row.get("deadline");
        LocalDate deadline = sqlDeadline == null ? null : sqlDeadline.toLocalDate();
        LocalDateTime submittedAt = ((Timestamp) row.get("submitted_at")).toLocalDateTime();

        Map<String, Object> result = new HashMap<>();
        result.put("id", row.get("id"));
        result.put("exercise", row.get("title"));
        result.put("studentId", row.get("student_id"));
        result.put("content", row.get("content"));
        result.put("repoUrl", row.get("repo_url"));
        result.put("submittedAt", submittedAt);
        result.put("late", LatePenalty.daysLate(deadline, submittedAt) > 0);
        result.put("lateDays", LatePenalty.daysLate(deadline, submittedAt));

        if (row.get("raw_points") != null) {
            BigDecimal raw = (BigDecimal) row.get("raw_points");
            BigDecimal max = (BigDecimal) row.get("max_points");
            BigDecimal grade = LatePenalty.calculate(raw, max, deadline, submittedAt);
            result.put("rawPoints", raw);
            result.put("grade", grade);
            result.put("feedback", row.get("feedback"));
        }
        return ResponseEntity.ok(result);
    }

    @PutMapping("/submissions/{id}/grade")
    public ResponseEntity<?> grade(@PathVariable long id, @RequestBody Map<String, Object> body) {
        if (body.get("points") == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "points est obligatoire"));
        }

        double points = ((Number) body.get("points")).doubleValue();
        String feedback = (String) body.get("feedback");

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT s.*, e.title, e.deadline, e.max_points, st.full_name, st.email, st.phone "
                        + "FROM submission s JOIN exercise e ON e.id = s.exercise_id "
                        + "JOIN student st ON st.id = s.student_id WHERE s.id = ?",
                id);

        if (rows.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Soumission introuvable"));
        }

        Map<String, Object> row = rows.get(0);
        BigDecimal max = (BigDecimal) row.get("max_points");
        if (points < 0 || BigDecimal.valueOf(points).compareTo(max) > 0) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Les points doivent être entre 0 et " + max));
        }

        jdbcTemplate.update(
                "UPDATE submission SET raw_points = ?, feedback = ?, graded_at = now() WHERE id = ?",
                points, feedback, id);

        java.sql.Date sqlDeadline = (java.sql.Date) row.get("deadline");
        LocalDate deadline = sqlDeadline == null ? null : sqlDeadline.toLocalDate();
        LocalDateTime submittedAt = ((Timestamp) row.get("submitted_at")).toLocalDateTime();
        BigDecimal grade = LatePenalty.calculate(
                BigDecimal.valueOf(points), max, deadline, submittedAt);
        long lateDays = LatePenalty.daysLate(deadline, submittedAt);
        boolean late = lateDays > 0;

        String fullName = (String) row.get("full_name");
        String firstName = fullName.split(" ")[0];
        String title = (String) row.get("title");

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom("notes@kilasy.test");
        message.setTo((String) row.get("email"));
        message.setSubject("Kilasy : nouvelle note pour " + title);

        String emailText = "Bonjour " + firstName + ",\n\n"
                + "Ta note pour « " + title + " » est disponible : " + grade + "/20.\n";
        if (feedback != null && !feedback.isBlank()) {
            emailText += "\nCommentaire de l'enseignant : " + feedback + "\n";
        }
        emailText += "\nL'équipe Kilasy";
        message.setText(emailText);
        mailSender.send(message);
        System.out.println("Email de note envoyé à " + row.get("email"));

        // L'échec du SMS ne doit jamais empêcher la publication de la note.
        String phoneNumber = (String) row.get("phone");
        if (phoneNumber != null && !phoneNumber.isBlank()) {
            try {
                String smsGrade = grade.toPlainString().replace('.', ',');
                String smsText = "Votre note pour « " + title
                        + " » est disponible : " + smsGrade + "/20.";
                smsSender.send(phoneNumber, smsText);
            } catch (Exception exception) {
                System.err.println("Échec de l'envoi SMS : " + exception.getMessage());
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("id", id);
        result.put("rawPoints", points);
        result.put("maxPoints", max);
        result.put("grade", grade);
        result.put("late", late);
        result.put("lateDays", lateDays);
        result.put("feedback", feedback);
        return ResponseEntity.ok(result);
    }
}
