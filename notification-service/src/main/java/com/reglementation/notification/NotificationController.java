package com.reglementation.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sent log, polled by swagger.html. It shows everyone's messages, so the administration only. */
@RestController
class NotificationController {

    record NotificationResponse(UUID id, String type, String destinataires, String sujet, String texte, Instant creeeLe) {
    }

    private final JdbcTemplate jdbc;

    NotificationController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/notifications")
    @PreAuthorize("hasRole('ADMINISTRATION')")
    List<NotificationResponse> dernieres() {
        return jdbc.query("""
                select event_id, type, destinataires, sujet, texte, creee_le from notification
                order by creee_le desc limit 50""",
                (rs, i) -> new NotificationResponse(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant()));
    }
}
