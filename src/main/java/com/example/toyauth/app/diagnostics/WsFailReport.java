package com.example.toyauth.app.diagnostics;

public record WsFailReport(
        String type,
        Long userId,
        String deviceId,
        String ua,
        Boolean online,
        String wsURL,
        Integer attempts,
        String lastError,
        String ts
) {}
