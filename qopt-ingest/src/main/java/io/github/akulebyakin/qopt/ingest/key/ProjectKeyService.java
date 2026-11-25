package io.github.akulebyakin.qopt.ingest.key;

import java.util.OptionalLong;

import org.springframework.stereotype.Service;

/** Checks a presented project key (US7.1). The key is never logged or stored; only its SHA-256 digest is used. */
@Service
public class ProjectKeyService {

    private final ProjectKeyRepository repository;

    ProjectKeyService(ProjectKeyRepository repository) {
        this.repository = repository;
    }

    /**
     * Project id for a presented key, or empty if the key is malformed or unknown. A malformed key is refused before
     * hashing. The digest is looked up by equality; knowing the timing of that lookup reveals at most something
     * about a SHA-256 digest of a 256-bit random key, which does not help to find a key.
     */
    public OptionalLong authenticate(String key) {
        if (!ProjectKeys.isWellFormed(key)) {
            return OptionalLong.empty();
        }
        Long projectId = repository.findProjectId(ProjectKeys.digestHex(key));
        return projectId == null ? OptionalLong.empty() : OptionalLong.of(projectId);
    }
}
