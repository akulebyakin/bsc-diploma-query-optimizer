package io.github.akulebyakin.qopt.platform.project;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/** US7.1: project registration and ingest token check. */
@Service
public class ProjectService {

    public static final int MAX_NAME_LENGTH = 100;

    private final ProjectRepository repository;

    ProjectService(ProjectRepository repository) {
        this.repository = repository;
    }

    /** The access key in use, for the masked display of SCR-04; {@code hint} is null for keys from before V13. */
    public record KeyInfo(String hint, Instant createdAt) {

        public String masked() {
            return "\u2022\u2022\u2022\u2022" + (hint == null ? "" : hint);
        }
    }

    /** SCR-02 row: queries of the last 24 hours and open problems. */
    public record Overview(Project project, long queriesLast24Hours, long openProblems) {
    }

    /** SCR-04 status card: statements received so far and from how many endpoints. */
    public record Arrival(long statements, long endpoints) {
    }

    public RegisteredProject register(String name) {
        return register(name, null);
    }

    /**
     * Registers a project and returns its plain token once.
     *
     * @throws IllegalArgumentException      if the name is blank or longer than {@link #MAX_NAME_LENGTH}
     * @throws DuplicateProjectNameException if the name is taken, in any letter case (ERR-03)
     */
    public RegisteredProject register(String name, Long createdByUserId) {
        String trimmed = name == null ? "" : name.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Project name must have 1 to " + MAX_NAME_LENGTH + " characters");
        }
        String token = ProjectTokens.generate();
        try {
            Project project = repository.insert(trimmed, ProjectTokens.sha256(token), hint(token), createdByUserId);
            return new RegisteredProject(project, token);
        } catch (DuplicateKeyException e) {
            // a token digest collision is practically impossible (256 random bits), so this is the name
            throw new DuplicateProjectNameException(trimmed);
        }
    }

    /**
     * Creates a new access key for a project; the old key stops working at once (C-02). Returns the plain key, which
     * is shown once and not stored.
     */
    public Optional<String> replaceToken(long projectId) {
        String token = ProjectTokens.generate();
        return repository.replaceToken(projectId, ProjectTokens.sha256(token), hint(token))
                ? Optional.of(token) : Optional.empty();
    }

    public Optional<Project> find(long projectId) {
        return repository.find(projectId);
    }

    public Optional<KeyInfo> keyInfo(long projectId) {
        return repository.keyInfo(projectId);
    }

    public List<Overview> overview() {
        return repository.overview();
    }

    public Arrival arrival(long projectId) {
        return repository.arrival(projectId);
    }

    static String hint(String token) {
        return token.substring(token.length() - 4);
    }

    public List<Project> list() {
        return repository.findAll();
    }

    /**
     * Returns the project id for a presented token, or empty if the token is unknown or malformed.
     * The row is looked up by digest; the digest is then compared again in constant time.
     */
    public OptionalLong authenticate(String token) {
        if (!ProjectTokens.isWellFormed(token)) {
            return OptionalLong.empty();
        }
        return repository.findByTokenSha256(ProjectTokens.sha256(token))
                .filter(stored -> ProjectTokens.matches(token, stored.tokenSha256()))
                .map(stored -> OptionalLong.of(stored.projectId()))
                .orElse(OptionalLong.empty());
    }
}
