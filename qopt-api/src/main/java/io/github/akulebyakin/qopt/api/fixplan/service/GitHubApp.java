package io.github.akulebyakin.qopt.api.fixplan.service;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import io.github.akulebyakin.qopt.api.fixplan.persistence.GitHubAppRow;
import io.github.akulebyakin.qopt.api.fixplan.persistence.GitHubAppRows;
import io.github.akulebyakin.qopt.api.fixplan.service.GitHubException.Kind;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.security.SecretCipher;
import tools.jackson.databind.json.JsonMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The GitHub App of this deployment (ADR 0102). An administrator creates it once from a manifest, so its keys go from
 * GitHub to the database without passing through a person. People then choose repositories in GitHub, and qopt acts in
 * them with tokens that GitHub ends after an hour.
 */
public class GitHubApp {

    private static final Logger log = LoggerFactory.getLogger(GitHubApp.class);
    /** What "Create pull request" needs, and {@code workflows} for the pull request with the workflow. */
    private static final Map<String, String> PERMISSIONS = new TreeMap<>(Map.of("actions", "write",
            "contents", "write", "metadata", "read", "pull_requests", "write", "workflows", "write"));
    private static final Duration CLOCK_DIFFERENCE = Duration.ofMinutes(1);
    /** GitHub accepts at most ten minutes. */
    private static final Duration SIGNED_FOR = Duration.ofMinutes(8);
    private static final Duration RENEW_BEFORE_END = Duration.ofMinutes(5);
    private static final int NAME_SUFFIX = 6;
    /** Start of a PKCS #8 key that holds an RSA key in PKCS #1, the form in which GitHub gives it. */
    private static final byte[] RSA_IN_PKCS8 = {0x02, 0x01, 0x00, 0x30, 0x0d, 0x06, 0x09, 0x2a, (byte) 0x86, 0x48,
        (byte) 0x86, (byte) 0xf7, 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00};

    private final GitHubAppRows rows;
    private final GitHubClient github;
    private final SecretCipher cipher;
    private final JsonMapper json;
    private final CurrentUser currentUser;
    private final Clock clock;
    private final String web;
    private final Map<String, GitHubClient.Token> tokens = new ConcurrentHashMap<>();

    public GitHubApp(GitHubAppRows rows, GitHubClient github, SecretCipher cipher, JsonMapper json,
            CurrentUser currentUser, Clock clock, String web) {
        this.rows = rows;
        this.github = github;
        this.cipher = cipher;
        this.json = json;
        this.currentUser = currentUser;
        this.clock = clock;
        this.web = web;
    }

    public boolean registered() {
        return rows.app().isPresent();
    }

    /** Name of the App in the addresses of GitHub; empty when there is none. */
    public Optional<String> slug() {
        return rows.app().map(GitHubAppRow::slug);
    }

    /** Address to which the browser posts the manifest. */
    public String registrationUrl(String state) {
        return web + "/settings/apps/new?state=" + state;
    }

    /**
     * The App as GitHub shall create it. No webhook: qopt asks for the state, so a platform on localhost works too.
     *
     * @param platform public address of this platform
     * @param callback where GitHub sends the browser back to
     */
    public String manifest(String platform, String callback) {
        // sorted, because the order of Map.of differs in every process
        return json.writeValueAsString(new TreeMap<>(Map.of(
                "name", "Query Optimizer " + UUID.randomUUID().toString().substring(0, NAME_SUFFIX),
                "url", platform,
                "description", "Opens pull requests with the fixes of a Query Optimizer fix plan. Never merges.",
                "redirect_url", callback,
                "callback_urls", List.of(callback),
                "request_oauth_on_install", true,
                // others can install it only when they can reach the platform
                "public", platform.startsWith("https://"),
                "default_permissions", PERMISSIONS)));
    }

    /** Saves the App that GitHub has created. Only for an administrator, whose role may have ended on the way. */
    public void register(String code) {
        if (!currentUser.isAdministrator()) {
            throw new GitHubException(Kind.NO_ACCESS, "not an administrator", null);
        }
        Long userId = currentUser.id().orElse(null);
        GitHubClient.App app = logged("App not created", () -> github.createApp(code));
        privateKey(app.privateKey());
        rows.save(new GitHubAppRow(app.id(), app.slug(), app.clientId(), cipher.encrypt(app.clientSecret()),
                cipher.encrypt(app.privateKey())), userId);
        tokens.clear();
        log.info("GitHub App {} registered by user {}", app.slug(), userId);
    }

    /** Page on which a person lets the App act for them. */
    public String authorizationUrl(String state, String callback) {
        return web + "/login/oauth/authorize?client_id=" + app().clientId() + "&state=" + state + "&redirect_uri="
                + java.net.URLEncoder.encode(callback, StandardCharsets.UTF_8);
    }

    /** Page on which a person chooses the repositories of the App. */
    public String installationUrl() {
        return web + "/apps/" + app().slug() + "/installations/new";
    }

    public GitHubClient.Token userToken(String code) {
        GitHubAppRow app = app();
        String clientSecret = secret(app.clientSecretEncrypted());
        return logged("No sign-in at GitHub", () -> github.userToken(app.clientId(), clientSecret, code,
                clock.instant()));
    }

    /** Repositories that the App may use and the person may push to, by name. */
    public List<GitHubClient.Choice> choices(String userToken) {
        return logged("Repositories not listed", () -> github.choices(userToken)).stream()
                .sorted(Comparator.comparing(GitHubClient.Choice::fullName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /** The installation of the App for a repository; {@code NOT_FOUND} when it has none. */
    public long installation(String repository) {
        return github.installation(signed(app()), repository);
    }

    /** A token for one repository, kept until shortly before GitHub ends it. */
    public String token(long installationId, String repository) {
        String key = installationId + "/" + repository;
        GitHubClient.Token known = tokens.get(key);
        if (known != null && known.expiresAt().minus(RENEW_BEFORE_END).isAfter(clock.instant())) {
            return known.value();
        }
        try {
            GitHubClient.Token fresh = github.installationToken(signed(app()), installationId, repository);
            tokens.put(key, fresh);
            return fresh.value();
        } catch (GitHubException e) {
            tokens.remove(key);
            // the App was removed from the repository, which GitHub answers with 404 or 422
            throw e.kind() == Kind.UNAVAILABLE ? e : new GitHubException(Kind.NO_ACCESS, e.getMessage(), e);
        }
    }

    private static <T> T logged(String failure, Supplier<T> step) {
        try {
            return step.get();
        } catch (GitHubException e) {
            log.info("{}: {}", failure, e.getMessage());
            throw e;
        }
    }

    private GitHubAppRow app() {
        return rows.app().orElseThrow(() -> new GitHubException(Kind.NO_ACCESS, "no GitHub App", null));
    }

    private String secret(byte[] encrypted) {
        try {
            return cipher.decrypt(encrypted);
        } catch (IllegalStateException e) {
            throw new GitHubException(Kind.NO_ACCESS, "the keys of the GitHub App cannot be read", e);
        }
    }

    /** The JSON Web Token with which the App itself signs in (RS256). */
    private String signed(GitHubAppRow app) {
        Instant now = clock.instant();
        String content = base64("{\"alg\":\"RS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + base64(json.writeValueAsBytes(Map.of("iss", Long.toString(app.appId()),
                "iat", now.minus(CLOCK_DIFFERENCE).getEpochSecond(), "exp", now.plus(SIGNED_FOR).getEpochSecond())));
        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(privateKey(secret(app.privateKeyEncrypted())));
            signature.update(content.getBytes(StandardCharsets.UTF_8));
            return content + "." + base64(signature.sign());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("RS256 is not available", e);
        }
    }

    /** Reads a key in PEM, as PKCS #1 ("RSA PRIVATE KEY") or PKCS #8 ("PRIVATE KEY"). */
    static PrivateKey privateKey(String pem) {
        try {
            byte[] key = Base64.getMimeDecoder().decode(pem.replaceAll("-----[A-Z ]+-----", ""));
            if (pem.contains("RSA PRIVATE KEY")) {
                byte[] octets = der(0x04, key);
                key = der(0x30, ByteBuffer.allocate(RSA_IN_PKCS8.length + octets.length).put(RSA_IN_PKCS8).put(octets)
                        .array());
            }
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(key));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // without the cause, whose message may quote the key
            throw new GitHubException(Kind.REFUSED, "GitHub gave no readable private key", null);
        }
    }

    /** One DER value: tag, length in two bytes, content. */
    private static byte[] der(int tag, byte[] content) {
        return ByteBuffer.allocate(content.length + 4).put((byte) tag).put((byte) 0x82).putShort((short) content.length)
                .put(content).array();
    }

    private static String base64(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }
}
