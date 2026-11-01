package io.github.akulebyakin.qopt.platform.project;

public class DuplicateProjectNameException extends RuntimeException {

    public DuplicateProjectNameException(String name) {
        super("A project with this name already exists: " + name);
    }
}
