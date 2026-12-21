package io.github.jhipster.sample.reports;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;

/** Injected defect J-I4 (C06): sequence with allocationSize = 1. */
@Entity
@Table(name = "transfer_log")
public class TransferLog {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "transfer_log_seq")
    @SequenceGenerator(name = "transfer_log_seq", sequenceName = "transfer_log_seq", allocationSize = 1)
    private Long id;

    private Long bankAccountId;

    private String note;

    protected TransferLog() {}

    public TransferLog(Long bankAccountId, String note) {
        this.bankAccountId = bankAccountId;
        this.note = note;
    }
}
