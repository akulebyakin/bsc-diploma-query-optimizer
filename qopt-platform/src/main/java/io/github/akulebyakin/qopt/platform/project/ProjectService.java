package io.github.akulebyakin.qopt.platform.project;

import java.util.List;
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

    /**
     * Registers a project and returns its plain token once.
     *
     * @throws IllegalArgumentException      if the name is blank or longer than {@link #MAX_NAME_LENGTH}
     * @throws DuplicateProjectNameException if the name is taken
     */
    public RegisteredProject register(String name) {
        String trimmed = name == null ? "" : name.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Project name must have 1 to " + MAX_NAME_LENGTH + " characters");
        }
        String token = ProjectTokens.generate();
        try {
            Project project = repository.insert(trimmed, ProjectTokens.sha256(token));
            return new RegisteredProject(project, token);
        } catch (DuplicateKeyException e) {
            // a token digest collision is practically impossible (256 random bits), so this is the name
            throw new DuplicateProjectNameException(trimmed);
        }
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
