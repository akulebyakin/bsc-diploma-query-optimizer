package io.github.jhipster.sample.reports;

import io.github.jhipster.sample.domain.BankAccount;
import io.github.jhipster.sample.domain.Operation;
import io.github.jhipster.sample.repository.BankAccountRepository;
import io.github.jhipster.sample.repository.ReportRepository;
import io.github.jhipster.sample.repository.TransferLogRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Injected defects for the evaluation (docs/experiments/evaluation); ids match the ground-truth file. */
@RestController
public class ReportController {

    private final ReportRepository reports;
    private final TransferLogRepository logs;
    private final BankAccountRepository accounts;

    public ReportController(ReportRepository reports, TransferLogRepository logs, BankAccountRepository accounts) {
        this.reports = reports;
        this.logs = logs;
        this.accounts = accounts;
    }

    @GetMapping("/api/reports/recent-operations") // J-I1
    public Map<Long, String> recentOperations() {
        Map<Long, String> rows = new LinkedHashMap<>();
        for (Object[] op : reports.newestOperations()) {
            Long account = op[1] == null ? null : ((Number) op[1]).longValue();
            rows.put(((Number) op[0]).longValue(), account == null ? "-" : String.valueOf(reports.accountName(account)));
        }
        return rows;
    }

    @GetMapping("/api/reports/label-panel") // J-I2
    public Map<String, Integer> labelPanel() {
        Map<String, Integer> d = new LinkedHashMap<>();
        d.put("filter", reports.labels().size());
        d.put("chart", reports.labels().size());
        d.put("legend", reports.labels().size());
        return d;
    }

    @PostMapping("/api/reports/operations/import") // J-I3: saveAndFlush in a loop defeats the configured JDBC batching
    @Transactional
    public int importOperations(@RequestParam long accountId, @RequestParam(defaultValue = "20") int n) {
        BankAccount account = accounts.getReferenceById(accountId);
        for (int i = 0; i < n; i++) {
            Operation op = new Operation().date(Instant.now()).description("imported " + i).amount(BigDecimal.ONE);
            op.setBankAccount(account);
            reports.saveAndFlush(op);
        }
        return n;
    }

    @PostMapping("/api/reports/transfer-log/import") // J-I4
    @Transactional
    public int importTransferLog(@RequestParam long accountId, @RequestParam(defaultValue = "20") int n) {
        for (int i = 0; i < n; i++) {
            logs.save(new TransferLog(accountId, "log " + i));
        }
        return n;
    }

    @GetMapping("/api/reports/operations-since") // J-I5
    public int operationsSince(@RequestParam String since) {
        return reports.operationsSince(Instant.parse(since)).size();
    }

    @GetMapping("/api/reports/operations-by-description") // J-I6
    public int operationsByDescription(@RequestParam String description) {
        return reports.operationsByDescription(description).size();
    }

    @GetMapping("/api/reports/accounts-containing") // J-I8
    public int accountsContaining(@RequestParam String part) {
        return reports.accountsContaining(part).size();
    }

    @GetMapping("/api/reports/operations-by-description-ci") // J-I9
    public int operationsByDescriptionCi(@RequestParam String description) {
        return reports.operationsByDescriptionIgnoringCase(description).size();
    }

    @GetMapping("/api/reports/accounts") // J-I10
    public int accountPage(@RequestParam(defaultValue = "0") int page) {
        return reports.accountPage(PageRequest.of(page, 20)).getNumberOfElements();
    }

    @GetMapping("/api/reports/operations-since-count") // J-C1 (control)
    public long operationsSinceCount(@RequestParam String since) {
        return reports.operationsSinceCount(Instant.parse(since));
    }
}
