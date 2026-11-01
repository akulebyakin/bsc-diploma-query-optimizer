package io.github.akulebyakin.qopt.boot3.it;

import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OwnerController {

    private final JdbcTemplate jdbc;

    public OwnerController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Four statements: bound id, bound e-mail, inline literals, and one that fails. */
    @GetMapping("/owners/{ownerId}")
    public Map<String, Object> owner(@PathVariable long ownerId) {
        Long count = jdbc.queryForObject("select count(*) from owners where id = ?", Long.class, ownerId);
        jdbc.queryForList("select id from owners where email = ?", QoptTestApplication.EMAIL);
        jdbc.queryForList("select id from owners where card_number = " + QoptTestApplication.CARD
                + " and note = '" + QoptTestApplication.LONG_TEXT + "'");
        boolean failed = false;
        try {
            jdbc.queryForList("select * from no_such_table");
        } catch (DataAccessException e) {
            failed = true;
        }
        return Map.of("count", count, "failedAsExpected", failed);
    }
}
