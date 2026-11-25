package io.github.akulebyakin.qopt.api.endpoint.service;

import java.util.List;

import io.github.akulebyakin.qopt.api.endpoint.persistence.EndpointRepository;
import io.github.akulebyakin.qopt.api.project.service.ProjectService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Endpoints with collected queries (operation {@code listEndpoints}), the options of the problem list's filter. */
@Service
public class EndpointService {

    private final EndpointRepository endpoints;
    private final ProjectService projects;

    public EndpointService(EndpointRepository endpoints, ProjectService projects) {
        this.endpoints = endpoints;
        this.projects = projects;
    }

    /**
     * Endpoint names of a project, e.g. {@code GET /owners}.
     *
     * @throws io.github.akulebyakin.qopt.api.error.ApiException {@code NOT_FOUND} for an unknown project
     */
    @Transactional(readOnly = true)
    public List<String> listEndpoints(long projectId) {
        projects.requireExists(projectId);
        return endpoints.findNames(projectId);
    }
}
