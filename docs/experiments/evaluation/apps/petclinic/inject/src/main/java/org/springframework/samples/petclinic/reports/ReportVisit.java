package org.springframework.samples.petclinic.reports;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.springframework.samples.petclinic.model.BaseEntity;

/** Read and write view of the visits table with the pet id, which PetClinic's own Visit does not map. */
@Entity
@Table(name = "visits")
public class ReportVisit extends BaseEntity {

	@Column(name = "pet_id")
	private Integer petId;

	@Column(name = "visit_date")
	private LocalDate date;

	private String description;

	protected ReportVisit() {
	}

	public ReportVisit(Integer petId, LocalDate date, String description) {
		this.petId = petId;
		this.date = date;
		this.description = description;
	}

	public Integer getPetId() {
		return petId;
	}

	public LocalDate getDate() {
		return date;
	}

	public String getDescription() {
		return description;
	}

}
