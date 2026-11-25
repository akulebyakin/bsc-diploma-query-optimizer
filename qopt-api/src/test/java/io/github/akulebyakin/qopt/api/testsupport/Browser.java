package io.github.akulebyakin.qopt.api.testsupport;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A minimal browser for the sign-in round trip over real HTTP: follows no redirects on its own, keeps cookies per host
 * and port (also {@code Secure} ones, because the test runs over plain HTTP on localhost, which browsers treat as a
 * secure context), and fills in Keycloak's login form. Requests to Keycloak's browser host
 * ({@link TestSecrets#KEYCLOAK_BROWSER_HOST}, which does not resolve) are sent to {@code localhost}, the way a host
 * entry would do it for a real browser; cookies stay filed under the address the page used.
 */
public final class Browser {

    private static final Pattern FORM_ACTION = Pattern.compile("<form[^>]*id=\"kc-form-login\"[^>]*action=\"([^\"]+)\"");

    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    private final Map<String, Map<String, String>> cookies = new LinkedHashMap<>();
    private final List<String> setCookieHeaders = new ArrayList<>();

    public HttpResponse<String> get(String url) {
        return send(HttpRequest.newBuilder(URI.create(url)).GET());
    }

    public HttpResponse<String> get(String url, String accept) {
        return send(HttpRequest.newBuilder(URI.create(url)).header("Accept", accept).GET());
    }

    /** Form POST ({@code application/x-www-form-urlencoded}). */
    public HttpResponse<String> postForm(String url, Map<String, String> fields) {
        String body = fields.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        return send(HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    /** JSON POST with optional extra headers (name, value, name, value, ...). */
    public HttpResponse<String> postJson(String url, String json, String... headers) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        for (int i = 0; i + 1 < headers.length; i += 2) {
            builder.header(headers[i], headers[i + 1]);
        }
        return send(builder);
    }

    /**
     * Full browser sign-in: the service's sign-in address, Keycloak's login form with the given credentials, and the
     * redirect back to the service.
     *
     * @return the service's last response (the redirect after the code exchange)
     */
    public HttpResponse<String> signIn(String appUrl, String username, String password) {
        HttpResponse<String> start = get(appUrl + "/oauth2/authorization/keycloak");
        requireRedirect(start);
        HttpResponse<String> loginPage = get(location(start));
        Matcher action = FORM_ACTION.matcher(loginPage.body());
        if (!action.find()) {
            throw new IllegalStateException("no Keycloak login form (HTTP " + loginPage.statusCode() + ")");
        }
        HttpResponse<String> afterLogin = postForm(action.group(1).replace("&amp;", "&"),
                Map.of("username", username, "password", password, "credentialId", ""));
        requireRedirect(afterLogin);
        String callback = location(afterLogin);
        if (!callback.startsWith(appUrl)) {
            throw new IllegalStateException("Keycloak did not return to the service: " + afterLogin.statusCode());
        }
        return get(callback);
    }

    /** Value of a cookie of the host and port of the URL. */
    public Optional<String> cookie(String url, String name) {
        return Optional.ofNullable(cookies.getOrDefault(origin(URI.create(url)), Map.of()).get(name));
    }

    /** Every {@code Set-Cookie} header received so far, in order. */
    public List<String> setCookieHeaders() {
        return List.copyOf(setCookieHeaders);
    }

    /** Decoded query parameters of a URL (last value wins). */
    public static Map<String, String> queryParameters(String url) {
        Map<String, String> parameters = new LinkedHashMap<>();
        String query = URI.create(url).getRawQuery();
        if (query == null) {
            return parameters;
        }
        for (String pair : query.split("&")) {
            int equals = pair.indexOf('=');
            String name = equals < 0 ? pair : pair.substring(0, equals);
            String value = equals < 0 ? "" : pair.substring(equals + 1);
            parameters.put(java.net.URLDecoder.decode(name, StandardCharsets.UTF_8),
                    java.net.URLDecoder.decode(value, StandardCharsets.UTF_8));
        }
        return parameters;
    }

    public static String location(HttpResponse<?> response) {
        String location = response.headers().firstValue("Location").orElseThrow(
                () -> new IllegalStateException("no Location header (HTTP " + response.statusCode() + ")"));
        return response.uri().resolve(location).toString();
    }

    private static void requireRedirect(HttpResponse<String> response) {
        if (response.statusCode() != 302 && response.statusCode() != 303) {
            throw new IllegalStateException("expected a redirect, got HTTP " + response.statusCode() + " from "
                    + response.uri());
        }
    }

    private HttpResponse<String> send(HttpRequest.Builder builder) {
        HttpRequest draft = builder.build();
        URI address = draft.uri();
        Map<String, String> jar = cookies.getOrDefault(origin(address), Map.of());
        if (!jar.isEmpty()) {
            builder.header("Cookie", jar.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue())
                    .collect(Collectors.joining("; ")));
        }
        builder.uri(resolveHost(address));
        try {
            HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            response.headers().allValues("Set-Cookie").forEach(header -> store(address, header));
            return response;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** The browser host of Keycloak is reached on {@code localhost}; every other address is used as it is. */
    static URI resolveHost(URI uri) {
        if (!TestSecrets.KEYCLOAK_BROWSER_HOST.equals(uri.getHost())) {
            return uri;
        }
        return URI.create(uri.toString().replaceFirst(Pattern.quote("//" + TestSecrets.KEYCLOAK_BROWSER_HOST),
                "//localhost"));
    }

    private void store(URI uri, String header) {
        setCookieHeaders.add(header);
        String pair = header.split(";", 2)[0];
        int equals = pair.indexOf('=');
        String name = pair.substring(0, equals).trim();
        String value = pair.substring(equals + 1).trim();
        Map<String, String> jar = cookies.computeIfAbsent(origin(uri), key -> new LinkedHashMap<>());
        String lower = header.toLowerCase(java.util.Locale.ROOT);
        if (value.isEmpty() || lower.contains("max-age=0") || lower.contains("expires=thu, 01 jan 1970")) {
            jar.remove(name);
        } else {
            jar.put(name, value);
        }
    }

    private static String origin(URI uri) {
        return uri.getHost() + ":" + uri.getPort();
    }
}
