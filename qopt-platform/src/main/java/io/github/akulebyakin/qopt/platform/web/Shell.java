package io.github.akulebyakin.qopt.platform.web;

import java.util.List;

import io.github.akulebyakin.qopt.platform.project.Project;

/**
 * Data of the app shell on every signed-in page (UX specification 3.2, 5.1): masked name and roles for the account
 * menu, the projects for the project switcher, the current project and whether the Administration item is shown.
 * Links of the five sections point into the current project; without a project they lead to SCR-02.
 */
public record Shell(String maskedName, String initials, String roles, boolean administrator,
                    List<Project> projects, Project currentProject) {

    public String sectionUrl(String section) {
        if ("administration".equals(section)) {
            return "/admin/users";
        }
        if (currentProject == null) {
            return "/projects";
        }
        String base = "/projects/" + currentProject.id();
        return switch (section) {
            case "problems" -> base + "/problems";
            case "suggestions" -> base + "/suggestions";
            case "verifications" -> base + "/verifications";
            case "settings" -> base + "/settings/connection";
            default -> "/projects";
        };
    }
}
