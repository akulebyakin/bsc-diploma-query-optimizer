package io.github.akulebyakin.qopt.ingest.key;

import java.time.Clock;
import java.util.OptionalLong;

import io.github.akulebyakin.qopt.ingest.contact.CollectorContactRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/** Checks a presented project key (US7.1). The key is never logged or stored; only its SHA-256 digest is used. */
@Service
public class ProjectKeyService {

    private static final Logger log = LoggerFactory.getLogger(ProjectKeyService.class);

    private final ProjectKeyRepository repository;
    private final CollectorContactRepository contacts;
    private final Clock clock;

    ProjectKeyService(ProjectKeyRepository repository, CollectorContactRepository contacts, Clock clock) {
        this.repository = repository;
        this.contacts = contacts;
        this.clock = clock;
    }

    /**
     * Project id for a presented key, or empty if the key is malformed or unknown. A malformed key is refused before
     * hashing. The digest is looked up by equality; knowing the timing of that lookup reveals at most something
     * about a SHA-256 digest of a 256-bit random key, which does not help to find a key. An unknown key that is the
     * replaced key of a project is counted for the connection state Wrong key (ADR 0058); counting never refuses
     * or delays more than the request already is.
     */
    public OptionalLong authenticate(String key) {
        if (!ProjectKeys.isWellFormed(key)) {
            return OptionalLong.empty();
        }
        String digest = ProjectKeys.digestHex(key);
        Long projectId = repository.findProjectId(digest);
        if (projectId == null) {
            countReplacedKey(digest);
            return OptionalLong.empty();
        }
        return OptionalLong.of(projectId);
    }

    private void countReplacedKey(String digest) {
        try {
            contacts.rejected(digest, clock.instant());
        } catch (DataAccessException e) {
            log.warn("Could not count a request with an unknown key ({})", e.getClass().getSimpleName());
        }
    }
}
