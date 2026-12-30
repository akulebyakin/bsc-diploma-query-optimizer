package io.github.akulebyakin.qopt.ingest.batch;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import io.github.akulebyakin.qopt.ingest.batch.IngestMetrics.Result;
import io.github.akulebyakin.qopt.ingest.config.IngestProperties;
import io.github.akulebyakin.qopt.ingest.key.ProjectPrincipal;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.VersionTestReport;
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

    private final IngestService ingest;
    private final IngestMetrics metrics;
    private final BatchValidator validator;
    private final ObjectReader reader;
    private final ObjectReader mappingReader;
    private final ObjectReader versionTestReader;
    private final int maxBodyBytes;

    IngestController(IngestService ingest, IngestMetrics metrics, JsonMapper json, IngestProperties properties) {
        this.ingest = ingest;
        this.metrics = metrics;
        this.validator = new BatchValidator(properties.maxStatements());
        this.reader = strict(json.readerFor(EventBatch.class));
        this.mappingReader = strict(json.readerFor(MappingReport.class));
        this.versionTestReader = strict(json.readerFor(VersionTestReport.class));
        this.maxBodyBytes = (int) properties.maxBodySize().toBytes();
    }

    private static ObjectReader strict(ObjectReader reader) {
        return reader.with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                // a field outside the contract may carry a value (NFR4); reject it instead of dropping it silently
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    /** The body, or null if it is larger than the limit. */
    private byte[] body(HttpServletRequest request) throws IOException {
        if (request.getContentLengthLong() > maxBodyBytes) {
            return null;
        }
        byte[] body;
        try (InputStream in = request.getInputStream()) {
            body = in.readNBytes(maxBodyBytes + 1);
        }
        return body.length > maxBodyBytes ? null : body;
    }

    @PostMapping(path = Protocol.INGEST_PATH, consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Map<String, Object>> ingest(@AuthenticationPrincipal ProjectPrincipal project,
                                               HttpServletRequest request) throws IOException {
        byte[] body = body(request);
        if (body == null) {
            return reject(project, "request body larger than " + maxBodyBytes + " bytes");
        }

        EventBatch batch;
        try {
            batch = reader.readValue(body);
        } catch (JacksonException e) {
            // the exception message can quote parts of the body, so only its type is logged
            metrics.refused(Result.REJECTED);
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

        // a heartbeat (ADR 0060); an empty batch that reports dropped events is stored, so the count is kept
        if (!batch.hasData() && batch.droppedEvents() == 0) {
            ingest.heartbeat(project.projectId(), batch);
            metrics.accepted(0);
            log.debug("Ingest heartbeat: project={}", project.projectId());
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("statements", 0));
        }
        long batchId = ingest.store(project.projectId(), batch);
        metrics.accepted(batch.statements().size());
        log.info("Ingest batch stored: project={} batch={} statements={} requests={} droppedEvents={}",
                project.projectId(), batchId, batch.statements().size(),
                batch.requests() == null ? 0 : batch.requests().size(), batch.droppedEvents());
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(Map.of("batchId", batchId, "statements", batch.statements().size()));
    }

    /**
     * The JPA mapping of the application (ADR 0064), sent once after start. Same authentication, size limit and
     * strict parsing as a batch; only names and the fixed settings are stored, and nothing is logged but counts.
     */
    @PostMapping(path = Protocol.MAPPING_PATH, consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Map<String, Object>> mapping(@AuthenticationPrincipal ProjectPrincipal project,
                                                HttpServletRequest request) throws IOException {
        byte[] body = body(request);
        if (body == null) {
            return reject(project, "request body larger than " + maxBodyBytes + " bytes");
        }
        MappingReport report;
        try {
            report = mappingReader.readValue(body);
        } catch (JacksonException e) {
            metrics.refused(Result.REJECTED);
            log.info("Mapping report rejected: project={} malformed JSON ({})", project.projectId(),
                    e.getClass().getSimpleName());
            return ResponseEntity.badRequest().body(Map.of("error", "malformed JSON or contract violation"));
        }
        if (report == null) {
            return reject(project, "empty report");
        }
        try {
            validator.validate(report);
        } catch (InvalidBatchException e) {
            return reject(project, e.getMessage());
        }
        long reportId = ingest.storeMapping(project.projectId(), report);
        log.info("Mapping report stored: project={} report={} entities={} associations={}", project.projectId(),
                reportId, report.entities().size(), report.associations().size());
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(Map.of("reportId", reportId, "entities", report.entities().size()));
    }

    /**
     * The result of a test of two versions (ADR 0093), sent by the command line of {@code qopt-compare}. Same
     * authentication, size limit and strict parsing as a batch; the platform itself runs nothing.
     */
    @PostMapping(path = Protocol.VERSION_TEST_PATH, consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Map<String, Object>> versionTest(@AuthenticationPrincipal ProjectPrincipal project,
                                                    HttpServletRequest request) throws IOException {
        byte[] body = body(request);
        if (body == null) {
            return reject(project, "request body larger than " + maxBodyBytes + " bytes");
        }
        VersionTestReport report;
        try {
            report = versionTestReader.readValue(body);
        } catch (JacksonException e) {
            metrics.refused(Result.REJECTED);
            log.info("Version test rejected: project={} malformed JSON ({})", project.projectId(),
                    e.getClass().getSimpleName());
            return ResponseEntity.badRequest().body(Map.of("error", "malformed JSON or contract violation"));
        }
        if (report == null) {
            return reject(project, "empty report");
        }
        try {
            validator.validate(report);
        } catch (InvalidBatchException e) {
            return reject(project, e.getMessage());
        }
        long testId = ingest.storeVersionTest(project.projectId(), report);
        log.info("Version test stored: project={} test={} outcome={}", project.projectId(), testId, report.outcome());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("versionTestId", testId));
    }

    /**
     * A database failure should not happen for a validated batch. Its message (and that of its causes) contains
     * the bound INSERT row, i.e. SQL text, so only the exception type is logged. The transaction is rolled back and
     * no event is published.
     */
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<Map<String, Object>> storageFailed(DataAccessException e,
                                                      @AuthenticationPrincipal ProjectPrincipal project) {
        metrics.refused(Result.FAILED);
        log.error("Ingest batch not stored: project={} database error ({})",
                project == null ? null : project.projectId(), e.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "batch not stored"));
    }

    private ResponseEntity<Map<String, Object>> reject(ProjectPrincipal project, String reason) {
        metrics.refused(Result.REJECTED);
        log.info("Ingest batch rejected: project={} {}", project.projectId(), reason);
        return ResponseEntity.badRequest().body(Map.of("error", reason));
    }
}
