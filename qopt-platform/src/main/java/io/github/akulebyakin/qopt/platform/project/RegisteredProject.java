package io.github.akulebyakin.qopt.platform.project;

/** Result of a registration: the project and its plain token, which is never available again. */
public record RegisteredProject(Project project, String token) {
}
