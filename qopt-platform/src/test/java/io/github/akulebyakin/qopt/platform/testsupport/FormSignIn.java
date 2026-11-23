package io.github.akulebyakin.qopt.platform.testsupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** Signs in through the form of SCR-01 (ADR 0009) and returns the session for the following requests. */
public final class FormSignIn {

    private FormSignIn() {
    }

    /** Posts the sign-in form and returns the redirect target ({@code /} on success, {@code /login?error=...} else). */
    public static MvcResult post(MockMvc mvc, String email, String password) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/login")
                .with(csrf()).param("email", email).param("password", password)).andReturn();
    }

    /** Signs in and fails the test unless the sign-in succeeds. */
    public static MockHttpSession session(MockMvc mvc, String email, String password) throws Exception {
        MvcResult result = post(mvc, email, password);
        assertThat(result.getResponse().getRedirectedUrl()).as("sign-in of %s", email).isEqualTo("/");
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
