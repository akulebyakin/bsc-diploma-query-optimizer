package org.springframework.samples.petclinic.reports;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;

/** Injected defect P-I7 (C06): a sequence with allocationSize = 1, so every insert first runs nextval. */
@Entity
@Table(name = "visit_notes")
public class VisitNote {

	@Id
	@GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "visit_note_seq")
	@SequenceGenerator(name = "visit_note_seq", sequenceName = "visit_note_seq", allocationSize = 1)
	private Long id;

	private Integer visitId;

	private String note;

	protected VisitNote() {
	}

	public VisitNote(Integer visitId, String note) {
		this.visitId = visitId;
		this.note = note;
	}

	public Long getId() {
		return id;
	}

}
