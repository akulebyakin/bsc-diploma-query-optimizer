package org.springframework.samples.petclinic.reports;

import org.springframework.data.jpa.repository.JpaRepository;

public interface VisitNoteRepository extends JpaRepository<VisitNote, Long> {

}
