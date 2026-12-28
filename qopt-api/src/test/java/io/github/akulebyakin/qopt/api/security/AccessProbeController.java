package io.github.akulebyakin.qopt.api.security;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoints, one per {@link Action}, guarded by {@link Allowed} exactly as the feature controllers of
 * B8-B10 will be. Outside {@code /api/v1}, so the published API document (and the contract test) never sees them.
 */
@RestController
@RequestMapping(AccessProbeController.BASE)
public class AccessProbeController {

    public static final String BASE = "/api/test/operations";

    @Allowed(Action.VIEW)
    @GetMapping("/VIEW")
    public String view() {
        return "VIEW";
    }

    @Allowed(Action.START_VERIFICATION)
    @GetMapping("/START_VERIFICATION")
    public String startVerification() {
        return "START_VERIFICATION";
    }

    @Allowed(Action.EDIT_FIX_PLAN)
    @GetMapping("/EDIT_FIX_PLAN")
    String editFixPlan() {
        return "EDIT_FIX_PLAN";
    }

    @Allowed(Action.CANCEL_OWN_VERIFICATION)
    @GetMapping("/CANCEL_OWN_VERIFICATION")
    public String cancelOwnVerification() {
        return "CANCEL_OWN_VERIFICATION";
    }

    @Allowed(Action.CANCEL_ANY_VERIFICATION)
    @GetMapping("/CANCEL_ANY_VERIFICATION")
    public String cancelAnyVerification() {
        return "CANCEL_ANY_VERIFICATION";
    }

    @Allowed(Action.DECIDE)
    @GetMapping("/DECIDE")
    public String decide() {
        return "DECIDE";
    }

    @Allowed(Action.MANAGE_PROJECT)
    @GetMapping("/MANAGE_PROJECT")
    public String manageProject() {
        return "MANAGE_PROJECT";
    }

    @Allowed(Action.ADD_SNAPSHOT)
    @GetMapping("/ADD_SNAPSHOT")
    public String addSnapshot() {
        return "ADD_SNAPSHOT";
    }

    @Allowed(Action.REGISTER_PROJECT)
    @GetMapping("/REGISTER_PROJECT")
    public String registerProject() {
        return "REGISTER_PROJECT";
    }

    @Allowed(Action.MANAGE_USERS)
    @GetMapping("/MANAGE_USERS")
    public String manageUsers() {
        return "MANAGE_USERS";
    }

    @Allowed(Action.ASK_ASSISTANT)
    @GetMapping("/ASK_ASSISTANT")
    public String askAssistant() {
        return "ASK_ASSISTANT";
    }

    @Allowed(Action.MANAGE_OWN_PROFILE)
    @GetMapping("/MANAGE_OWN_PROFILE")
    public String manageOwnProfile() {
        return "MANAGE_OWN_PROFILE";
    }

    @Allowed(Action.CONFIGURE_ASSISTANT)
    @GetMapping("/CONFIGURE_ASSISTANT")
    public String configureAssistant() {
        return "CONFIGURE_ASSISTANT";
    }

    @Allowed(Action.CONFIGURE_GITHUB)
    @GetMapping("/CONFIGURE_GITHUB")
    public String configureGitHub() {
        return "CONFIGURE_GITHUB";
    }

    @Allowed(Action.START_ANALYSIS)
    @GetMapping("/START_ANALYSIS")
    public String startAnalysis() {
        return "START_ANALYSIS";
    }
}
