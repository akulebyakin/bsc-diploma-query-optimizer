package io.github.akulebyakin.qopt.boot3.it;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;

/** Minimal Boot application used by {@link QoptStarterIT}; its source knows nothing about the collector. */
@SpringBootApplication
public class QoptTestApplication {

    public static final String EMAIL = "secret.person@example.org";
    public static final String CARD = "4111111111111111";
    public static final String LONG_TEXT = "confidential-" + "x".repeat(400);

    /** Runs outside any HTTP request: these statements carry no request id. */
    @Bean
    ApplicationRunner schema(JdbcTemplate jdbc) {
        return args -> {
            jdbc.execute("create table if not exists owners (id bigint primary key, email text, card_number bigint,"
                    + " note text,"
                    + " unique (email))");
            jdbc.update("insert into owners values (?, ?, ?, ?) on conflict do nothing", 1L, EMAIL,
                    Long.parseLong(CARD), LONG_TEXT);
        };
    }
}
