package io.github.akulebyakin.qopt.platform.project;

import java.net.URI;
import java.time.Instant;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin REST endpoint for project registration (US7.1). Protected by HTTP Basic (SecurityConfig). */
@RestController
@RequestMapping("/api/v1/projects")
class ProjectApiController {

    private final ProjectService projects;

    ProjectApiController(ProjectService projects) {
        this.projects = projects;
    }

    record RegisterRequest(String name) {
    }

    record RegisterResponse(long id, String name, Instant createdAt, String token) {
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<RegisterResponse> register(@RequestBody RegisterRequest request) {
        RegisteredProject registered = projects.register(request.name());
        Project p = registered.project();
        return ResponseEntity.created(URI.create("/api/v1/projects/" + p.id()))
                .cacheControl(CacheControl.noStore())
                .body(new RegisterResponse(p.id(), p.name(), p.createdAt(), registered.token()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(DuplicateProjectNameException.class)
    ResponseEntity<Map<String, String>> conflict(DuplicateProjectNameException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }
}
