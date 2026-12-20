package br.com.travelvibe.config;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Writes simple JSON error responses from the security filters. */
final class JsonResponses {

    private JsonResponses() {}

    static void error(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        // Messages are code constants with no user input: nothing to escape.
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }
}
