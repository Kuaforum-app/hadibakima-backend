package com.bunyaminbanazili.berberrandevusistemi.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Sağlık kontrolü: UptimeRobot gibi bir izleme servisi bu adresi birkaç dakikada bir çağırır;
 * sunucu ya da veritabanı çökerse sana e-posta/SMS gelir. Kişisel bilgi döndürmez.
 * GET /api/public/health → 200 {"status":"UP"} ya da 503 {"status":"DOWN"}
 */
@RestController
public class HealthController {

    private final JdbcTemplate jdbc;

    public HealthController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/public/health")
    public ResponseEntity<Map<String, String>> health() {
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            return ResponseEntity.ok(Map.of("status", "UP"));
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("status", "DOWN"));
        }
    }
}
