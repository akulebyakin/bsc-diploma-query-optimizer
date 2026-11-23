package io.github.akulebyakin.qopt.platform.testsupport;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.Protocol;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Full platform on a real PostgreSQL 18.0 (Testcontainers). One container is shared by all integration tests
 * of the JVM so that cached Spring contexts keep a running database; tables are emptied before each test.
 */
@SpringBootTest(properties = {
        "qopt.admin.user=" + AbstractPostgresIT.ADMIN_USER,
        "qopt.admin.password=" + AbstractPostgresIT.ADMIN_PASSWORD,
        "qopt.ingest.max-statements=50",
        "qopt.ingest.max-body-size=64KB"})
@AutoConfigureMockMvc
public abstract class AbstractPostgresIT {

    public static final String ADMIN_USER = "it-admin";
    // test-only value for throwaway Testcontainers databases, not a real credential
    public static final String ADMIN_PASSWORD = "it-admin-password";

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.0");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    /**
     * Creates a database in the shared container, runs the given classpath scripts in it and returns its JDBC URL.
     * Used as an analysis database (a stand-in for a copy restored from a snapshot).
     */
    protected static String createDatabase(String name, String... classpathScripts) {
        try (Connection admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()); Statement s = admin.createStatement()) {
            s.execute("DROP DATABASE IF EXISTS " + name);
            s.execute("CREATE DATABASE " + name);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + name + "$1");
        try (Connection db = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement s = db.createStatement()) {
            for (String script : classpathScripts) {
                try (InputStream in = AbstractPostgresIT.class.getResourceAsStream(script)) {
                    s.execute(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        } catch (SQLException | IOException e) {
            throw new IllegalStateException(e);
        }
        return url;
    }

    protected static String databaseUser() {
        return POSTGRES.getUsername();
    }

    protected static String databasePassword() {
        return POSTGRES.getPassword();
    }

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JsonMapper json;

    @BeforeEach
    void emptyTables() {
        jdbc.execute("TRUNCATE statement_event, ingest_batch, project RESTART IDENTITY CASCADE");
    }

    protected int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    /** Registers a project through the admin REST endpoint and returns its plain token. */
    protected String registerProject(String name) throws Exception {
        String body = mvc.perform(post("/api/v1/projects").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("token").asString();
    }

    protected ResultActions ingest(String token, String body) throws Exception {
        return mvc.perform(post(Protocol.INGEST_PATH).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected ResultActions ingest(String token, EventBatch batch) throws Exception {
        return ingest(token, json.writeValueAsString(batch));
    }
}
