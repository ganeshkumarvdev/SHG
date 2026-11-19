package org.shg.bootstrap.security;

import java.io.IOException;
import java.util.UUID;
import jakarta.servlet.http.HttpServletResponse;

final class SecurityProblems {
    private SecurityProblems() { }
    static void write(HttpServletResponse response, int status, String code) throws IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"Request denied\",\"status\":"
                + status + ",\"code\":\"" + code + "\",\"correlationId\":\"" + UUID.randomUUID() + "\"}");
    }
}
