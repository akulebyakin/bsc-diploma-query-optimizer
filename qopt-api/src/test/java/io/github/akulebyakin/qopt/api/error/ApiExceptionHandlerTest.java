package io.github.akulebyakin.qopt.api.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.Set;

import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.micrometer.tracing.Tracer;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Every error path of {@link ApiExceptionHandler}: status, {@code code}, {@code fieldErrors}, no leaked details. */
class ApiExceptionHandlerTest {

    private static final String REFERENCE = "[0-9A-F]{4}-[0-9A-F]{4}";

    private final ApiExceptionHandler handler =
            new ApiExceptionHandler(new ProblemFactory(new StaticListableBeanFactory().getBeanProvider(Tracer.class)));

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new ProbeController())
            .setControllerAdvice(handler)
            .setValidator(validator())
            .build();

    private static LocalValidatorFactoryBean validator() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        return validator;
    }

    @ParameterizedTest
    @EnumSource(ErrorCode.class)
    void everyErrorCodeLeavesWithItsStatusAndCode(ErrorCode code) throws Exception {
        mvc.perform(get("/probe/api-exception").param("code", code.name()))
                .andExpect(status().is(code.httpStatus()))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(code.httpStatus()))
                .andExpect(jsonPath("$.code").value(code.name()))
                .andExpect(jsonPath("$.title").value(HttpStatus.valueOf(code.httpStatus()).getReasonPhrase()))
                .andExpect(jsonPath("$.reference").value(matchesPattern(REFERENCE)));
    }

    @Test
    void extraMembersOfTheContractAreAdded() throws Exception {
        mvc.perform(get("/probe/running"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERIFICATION_RUNNING"))
                .andExpect(jsonPath("$.detail").value("verification 77 is running"))
                .andExpect(jsonPath("$.runningVerificationId").value(77));
    }

    @Test
    void unexpectedExceptionGives500WithoutItsMessage() throws Exception {
        mvc.perform(get("/probe/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INTERNAL"))
                .andExpect(jsonPath("$.reference").value(matchesPattern(REFERENCE)))
                .andExpect(jsonPath("$.detail").doesNotExist())
                .andExpect(content().string(not(containsString("secret-table"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))));
    }

    @Test
    void bodyValidationMapsEveryConstraintToTheContractCodes() throws Exception {
        String body = """
                {"name": " ", "shortCode": "a", "longCode": "abcdefghijk", "pattern": "x y", "email": "not-an-email",
                 "count": -1, "required": null}""";
        ResultActions result = mvc.perform(post("/probe/body").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(7));
        expectFieldError(result, "name", "REQUIRED");
        expectFieldError(result, "required", "REQUIRED");
        expectFieldError(result, "shortCode", "TOO_SHORT");
        expectFieldError(result, "longCode", "TOO_LONG");
        expectFieldError(result, "pattern", "FORMAT");
        expectFieldError(result, "email", "FORMAT");
        expectFieldError(result, "count", "OUT_OF_RANGE");
    }

    @Test
    void queryParameterValidation() throws Exception {
        ResultActions result = mvc.perform(get("/probe/page").param("page", "-1").param("size", "201"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        expectFieldError(result, "page", "OUT_OF_RANGE");
        expectFieldError(result, "size", "OUT_OF_RANGE");
    }

    @Test
    void missingParameterIsRequired() throws Exception {
        expectFieldError(mvc.perform(get("/probe/required-param")).andExpect(status().isUnprocessableContent()),
                "q", "REQUIRED");
    }

    @Test
    void malformedParameterIsFormat() throws Exception {
        expectFieldError(mvc.perform(get("/probe/page").param("page", "abc")).andExpect(status().isUnprocessableContent()),
                "page", "FORMAT");
    }

    @Test
    void wrongTypeInsideTheBodyNamesTheField() throws Exception {
        expectFieldError(mvc.perform(post("/probe/body").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"n\", \"required\": \"r\", \"count\": \"many\"}"))
                .andExpect(status().isUnprocessableContent()), "count", "FORMAT");
    }

    @Test
    void unreadableBodyIsValidationFailedWithoutFields() throws Exception {
        mvc.perform(post("/probe/body").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void springMvcErrorsKeepTheirStatus() throws Exception {
        mvc.perform(delete("/probe/boom"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.reference").value(matchesPattern(REFERENCE)));
        mvc.perform(post("/probe/body").contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void serverSideMvcErrorsHideTheirDetail() throws Exception {
        mvc.perform(get("/probe/missing-path-variable"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL"))
                .andExpect(jsonPath("$.detail").doesNotExist());
    }

    @Test
    void unknownResourceIsNotFound() throws Exception {
        ResponseEntity<Object> response = handler.handleException(
                new NoResourceFoundException(org.springframework.http.HttpMethod.GET, "/nothing", "nothing"),
                new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isNotNull();
        ProblemDetail problem = (ProblemDetail) response.getBody();
        assertThat(problem.getStatus()).isEqualTo(404);
        assertThat(problem.getProperties()).containsEntry("code", "NOT_FOUND");
    }

    @Test
    void asyncTimeoutIsAServerErrorWithoutDetail() throws Exception {
        ResponseEntity<Object> response = handler.handleException(new AsyncRequestTimeoutException(),
                new ServletWebRequest(new MockHttpServletRequest()));

        ProblemDetail problem = (ProblemDetail) response.getBody();
        assertThat(problem.getStatus()).isEqualTo(503);
        assertThat(problem.getDetail()).isNull();
        assertThat(problem.getProperties()).containsEntry("code", "INTERNAL");
        assertThat(response.getHeaders().getContentType()).isNotEqualTo(MediaType.TEXT_HTML);
    }

    @Test
    void accessDeniedInsideAControllerIsForbidden() throws Exception {
        mvc.perform(get("/probe/denied"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void missingAuthenticationInsideAControllerIsUnauthenticated() throws Exception {
        mvc.perform(get("/probe/unauthenticated"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void constraintViolationsOutsideTheSignatureAreValidationFailed() throws Exception {
        expectFieldError(mvc.perform(get("/probe/service-validation")).andExpect(status().isUnprocessableContent()),
                "name", "REQUIRED");
    }

    @Test
    void parameterNamesFollowTheAnnotations() throws Exception {
        expectFieldError(mvc.perform(get("/probe/named").param("q-name", "")).andExpect(status().isUnprocessableContent()),
                "q-name", "TOO_SHORT");
    }

    @Test
    void httpHeadersOfSpringErrorsAreKept() throws Exception {
        mvc.perform(delete("/probe/boom")).andExpect(result ->
                assertThat(result.getResponse().getHeader(HttpHeaders.ALLOW)).contains("GET"));
    }

    private static void expectFieldError(ResultActions result, String field, String code) throws Exception {
        result.andExpect(jsonPath("$.fieldErrors[?(@.field == '" + field + "')].code").value(code));
    }

    /** Request body with one constraint of each kind. */
    record ProbeBody(
            @NotBlank String name,
            @Size(min = 2, max = 50) String shortCode,
            @Size(min = 2, max = 10) String longCode,
            @Pattern(regexp = "[a-z]+") String pattern,
            @Email String email,
            @Min(0) Integer count,
            @NotNull String required) {
    }

    record ServiceInput(@NotBlank String name) {
    }

    @RestController
    static class ProbeController {

        @GetMapping("/probe/api-exception")
        void apiException(@RequestParam ErrorCode code) {
            throw new ApiException(code, null);
        }

        @GetMapping("/probe/running")
        void running() {
            throw new ApiException(ErrorCode.VERIFICATION_RUNNING, "verification 77 is running",
                    Map.of("runningVerificationId", 77L));
        }

        @GetMapping("/probe/boom")
        void boom() {
            throw new IllegalStateException("relation secret-table does not exist");
        }

        @PostMapping("/probe/body")
        void body(@Valid @RequestBody ProbeBody body) {
            // validation only
        }

        @GetMapping("/probe/page")
        void page(@RequestParam(defaultValue = "0") @Min(0) int page,
                @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
            // validation only
        }

        @GetMapping("/probe/required-param")
        void requiredParam(@RequestParam String q) {
            // validation only
        }

        @GetMapping("/probe/named")
        void named(@RequestParam("q-name") @Size(min = 1) String name) {
            // validation only
        }

        @GetMapping("/probe/missing-path-variable")
        void missingPathVariable(@PathVariable("id") long id) {
            // never reached: the path has no {id}
        }

        @GetMapping("/probe/denied")
        void denied() {
            throw new AccessDeniedException("no role");
        }

        @GetMapping("/probe/unauthenticated")
        void unauthenticated() {
            throw new BadCredentialsException("no session");
        }

        @GetMapping("/probe/service-validation")
        void serviceValidation() {
            Set<jakarta.validation.ConstraintViolation<ServiceInput>> violations = Validation
                    .buildDefaultValidatorFactory().getValidator().validate(new ServiceInput(""));
            throw new ConstraintViolationException(violations);
        }
    }
}
