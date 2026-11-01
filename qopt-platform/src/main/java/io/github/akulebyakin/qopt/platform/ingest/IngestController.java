package io.github.akulebyakin.qopt.platform.ingest;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import io.github.akulebyakin.qopt.platform.security.ProjectPrincipal;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.Protocol;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Ingest API of the collector contract (qopt-protocol README). Authentication happens before this controller
 * (SecurityConfig); here the body is read with a size limit, parsed into the protocol records and stored.
 * Request bodies, SQL text and parser messages (which may quote input) are never logged; only counts are.
 */
@RestController
class IngestController {

    private static final Logger log = LoggerFactory.getLogger(IngestController.class);

    private final IngestRepository repository;
    private final BatchValidator validator;
    private final ObjectReader reader;
    private final int maxBodyBytes;
    private final Clock clock;

    IngestController(IngestRepository repository, JsonMapper json, IngestProperties properties, Clock clock) {
        this.repository = repository;
        this.validator = new BatchValidator(properties.maxStatements());
        this.reader = json.readerFor(EventBatch.class)
                .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                // a field outside the contract may carry a value (NFR4); reject it instead of dropping it silently
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        this.maxBodyBytes = (int) properties.maxBodySize().toBytes();
        this.clock = clock;
    }

    @PostMapping(path = Protocol.INGEST_PATH, consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Map<String, Object>> ingest(@AuthenticationPrincipal ProjectPrincipal project,
                                               HttpServletRequest request) throws IOException {
        if (request.getContentLengthLong() > maxBodyBytes) {
            return reject(project, "request body larger than " + maxBodyBytes + " bytes");
        }
        byte[] body;
        try (InputStream in = request.getInputStream()) {
            body = in.readNBytes(maxBodyBytes + 1);
        }
        if (body.length > maxBodyBytes) {
            return reject(project, "request body larger than " + maxBodyBytes + " bytes");
        }

        EventBatch batch;
        try {
            batch = reader.readValue(body);
        } catch (JacksonException e) {
            // the exception message can quote parts of the body, so only its type is logged
            log.info("Ingest batch rejected: project={} malformed JSON ({})", project.projectId(),
                    e.getClass().getSimpleName());
            return ResponseEntity.badRequest().body(Map.of("error", "malformed JSON or contract violation"));
        }
        if (batch == null) {
            return reject(project, "empty batch");
        }
        try {
            validator.validate(batch);
        } catch (InvalidBatchException e) {
            return reject(project, e.getMessage());
        }

        long batchId = repository.store(project.projectId(), batch, clock.instant());
        log.info("Ingest batch stored: project={} batch={} statements={} droppedEvents={}",
                project.projectId(), batchId, batch.statements().size(), batch.droppedEvents());
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(Map.of("batchId", batchId, "statements", batch.statements().size()));
    }

    /**
     * A database failure should not happen for a validated batch. Its message (and that of its causes) contains
     * the bound INSERT row, i.e. SQL text, so only the exception type is logged. The transaction is rolled back.
     */
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<Map<String, Object>> storageFailed(DataAccessException e,
                                                      @AuthenticationPrincipal ProjectPrincipal project) {
        log.error("Ingest batch not stored: project={} database error ({})",
                project == null ? null : project.projectId(), e.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "batch not stored"));
    }

    private static ResponseEntity<Map<String, Object>> reject(ProjectPrincipal project, String reason) {
        log.info("Ingest batch rejected: project={} {}", project.projectId(), reason);
        return ResponseEntity.badRequest().body(Map.of("error", reason));
    }
}
