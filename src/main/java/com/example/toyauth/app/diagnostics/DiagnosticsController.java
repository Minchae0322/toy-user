package com.example.toyauth.app.diagnostics;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/diagnostics")
@RequiredArgsConstructor
public class DiagnosticsController {

    private static final int MAX_LAST_ERROR_LEN = 500;
    private static final int MAX_UA_LEN = 500;
    private static final int MAX_DEVICE_ID_LEN = 80;
    private static final int MAX_WS_URL_LEN = 255;

    @PostMapping("/ws-fail")
    public ResponseEntity<Void> reportWsFail(
            @RequestBody(required = false) WsFailReport body,
            HttpServletRequest request) {

        String ip = clientIp(request);
        if (body == null) {
            log.warn("[diagnostics] ip={} empty-body", ip);
            return ResponseEntity.noContent().build();
        }

        log.warn("[diagnostics] ip={} userId={} deviceId={} attempts={} online={} ua=\"{}\" wsURL={} lastError=\"{}\" ts={}",
                ip,
                body.userId(),
                truncate(body.deviceId(), MAX_DEVICE_ID_LEN),
                body.attempts(),
                body.online(),
                truncate(safe(body.ua()), MAX_UA_LEN),
                truncate(body.wsURL(), MAX_WS_URL_LEN),
                truncate(safe(body.lastError()), MAX_LAST_ERROR_LEN),
                body.ts());

        return ResponseEntity.noContent().build();
    }

    private String clientIp(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) return xff.split(",")[0].trim();
        return req.getRemoteAddr();
    }

    private String safe(String s) {
        if (s == null) return null;
        return s.replace("\"", "'").replace("\n", " ");
    }

    private String truncate(String s, int max) {
        if (s == null || s.length() <= max) return s;
        return s.substring(0, max);
    }
}
