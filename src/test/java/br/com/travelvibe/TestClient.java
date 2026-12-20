package br.com.travelvibe;

import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Test HTTP client that keeps cookies (session and CSRF) like a browser. */
class TestClient {

    static final JsonMapper JSON = JsonMapper.builder().build();

    record Response(int status, String body, HttpResponse<byte[]> raw) {
        JsonNode json() {
            return JSON.readTree(body);
        }
    }

    private final String base;
    private final HttpClient http;
    private String csrf;

    TestClient(int port) {
        this.base = "http://localhost:" + port;
        var cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        this.http = HttpClient.newBuilder().cookieHandler(cookies).build();
    }

    void fetchCsrf() {
        csrf = get("/api/csrf").json().get("token").asString();
    }

    void dropCsrf() {
        csrf = null;
    }

    Response get(String path) {
        return send(HttpRequest.newBuilder(URI.create(base + path)).GET());
    }

    Response post(String path, Object body) {
        return send(json(path).POST(jsonBody(body)));
    }

    Response put(String path, Object body) {
        return send(json(path).PUT(jsonBody(body)));
    }

    Response delete(String path) {
        return send(withCsrf(HttpRequest.newBuilder(URI.create(base + path))).DELETE());
    }

    Response putFile(String path, byte[] data, String fileName, String contentType) {
        String boundary = "----boundary" + System.nanoTime();
        byte[] head = ("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                + fileName + "\"\r\nContent-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[head.length + data.length + tail.length];
        System.arraycopy(head, 0, body, 0, head.length);
        System.arraycopy(data, 0, body, head.length, data.length);
        System.arraycopy(tail, 0, body, head.length + data.length, tail.length);
        return send(withCsrf(HttpRequest.newBuilder(URI.create(base + path)))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .PUT(HttpRequest.BodyPublishers.ofByteArray(body)));
    }

    private HttpRequest.Builder json(String path) {
        return withCsrf(HttpRequest.newBuilder(URI.create(base + path))).header("Content-Type", "application/json");
    }

    private static HttpRequest.BodyPublisher jsonBody(Object body) {
        return HttpRequest.BodyPublishers.ofString(body instanceof String s ? s : JSON.writeValueAsString(body));
    }

    private HttpRequest.Builder withCsrf(HttpRequest.Builder b) {
        return csrf == null ? b : b.header("X-XSRF-TOKEN", csrf);
    }

    private Response send(HttpRequest.Builder b) {
        try {
            HttpResponse<byte[]> r = http.send(b.build(), HttpResponse.BodyHandlers.ofByteArray());
            return new Response(r.statusCode(), new String(r.body(), StandardCharsets.UTF_8), r);
        } catch (IOException e) {
            throw new RuntimeException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }
}
