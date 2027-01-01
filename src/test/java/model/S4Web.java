/*
 * Manaf - R16-R20
 * Provides a separate HTTP session for each test user.
 * Manages cookies and form tokens and exposes response details so
 * tests can check page content, status codes and redirects.
 */
package model;

import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.regex.Pattern;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

/** One browser session per actor, with redirects disabled so tests can check the response itself. */
public final class S4Web {
    private static final Pattern TOKEN = Pattern.compile("name=\"token\" value=\"([^\"]+)\"");
    private final HttpClient client = HttpClient.newBuilder()
            .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private String token;

    public record Reply(int status, String location, String mime, String nosniff, byte[] bytes) {
        public String html() { return new String(bytes, UTF_8); }
        public void expect(int code) {
            assertEquals("HTTP response: " + html().substring(0, Math.min(180, html().length())), code, status);
            if (code == 400 || code == 403 || code == 404 || code == 503)
                assertTrue("Missing error page", html().contains("Resource request failed"));
        }
        public void redirect(String path) {
            expect(302);
            assertEquals("/L.R.M" + path, URI.create(location).getPath());
        }
    }

    private static String token(Reply page) {
        page.expect(200);
        var match = TOKEN.matcher(page.html());
        assertTrue("No form token found", match.find());
        return match.group(1);
    }

    public S4Web(String email, String password) throws Exception {
        token = token(get("/user/login"));
        post("/user/login", "email", email, "password", password).redirect("/user/account");
        token = token(get("/user/account"));
    }

    public Reply get(String path) throws Exception {
        return send(path, null);
    }

    public Reply post(String path, String... fields) throws Exception {
        StringBuilder form = new StringBuilder("token=").append(URLEncoder.encode(token, UTF_8));
        for (int i = 0; i < fields.length; i += 2) {
            if (fields[i + 1] != null)
                form.append('&').append(fields[i]).append('=').append(URLEncoder.encode(fields[i + 1], UTF_8));
        }
        return send(path, form.toString());
    }

    private Reply send(String path, String form) throws Exception {
        var b = HttpRequest.newBuilder(URI.create(S4Fixture.baseUrl + path)).timeout(Duration.ofSeconds(45));
        if (form != null) b.header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form));
        var result = client.send(b.build(), HttpResponse.BodyHandlers.ofByteArray());
        var h = result.headers();
        return new Reply(result.statusCode(), h.firstValue("Location").orElse(""),
                h.firstValue("Content-Type").orElse(""), h.firstValue("X-Content-Type-Options").orElse(""),
                result.body());
    }
}
