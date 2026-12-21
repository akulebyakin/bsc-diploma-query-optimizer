package org.springframework.samples.petclinic.reports;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Injected defects for the evaluation (docs/experiments/evaluation). Every endpoint is a plausible reporting feature
 * written in a way that contains one known inefficiency; the defect ids match the ground-truth file.
 */
@RestController
public class ReportController {

	private final ReportRepository reports;

	private final VisitNoteRepository notes;

	public ReportController(ReportRepository reports, VisitNoteRepository notes) {
		this.reports = reports;
		this.notes = notes;
	}

	@GetMapping("/reports/recent-visits") // P-I1
	public List<Map<String, Object>> recentVisits() {
		List<Map<String, Object>> rows = new ArrayList<>();
		for (ReportVisit v : reports.findTop50ByOrderByIdDesc()) {
			rows.add(Map.of("visit", v.getId(), "pet", String.valueOf(reports.petName(v.getPetId()))));
		}
		return rows;
	}

	@GetMapping("/reports/owner-pet-counts") // P-I2
	public Map<Integer, Long> ownerPetCounts(@RequestParam(defaultValue = "0") int page) {
		Map<Integer, Long> counts = new LinkedHashMap<>();
		for (Integer id : reports.ownerIds(20, page * 20)) {
			counts.put(id, reports.petCount(id));
		}
		return counts;
	}

	@GetMapping("/reports/owners-by-phone") // P-I3
	public int ownersByPhone(@RequestParam String telephone) {
		return reports.ownersByTelephone(telephone).size();
	}

	@GetMapping("/reports/visits-since-count") // P-C1 (control)
	public long visitsSinceCount(@RequestParam String from) {
		return reports.visitsSince(LocalDate.parse(from));
	}

	@GetMapping("/reports/dashboard") // P-I5
	public Map<String, Object> dashboard() {
		Map<String, Object> d = new LinkedHashMap<>();
		d.put("filter", reports.petTypes().size());
		d.put("chart", reports.petTypes().size());
		d.put("legend", reports.petTypes().size());
		return d;
	}

	@PostMapping("/reports/visits/import") // P-I6
	@Transactional
	public int importVisits(@RequestParam int petId, @RequestParam(defaultValue = "20") int n) {
		for (int i = 0; i < n; i++) {
			reports.save(new ReportVisit(petId, LocalDate.of(2026, 1, 1).plusDays(i), "imported visit"));
		}
		return n;
	}

	@PostMapping("/reports/notes/import") // P-I7
	@Transactional
	public int importNotes(@RequestParam int visitId, @RequestParam(defaultValue = "20") int n) {
		for (int i = 0; i < n; i++) {
			notes.save(new VisitNote(visitId, "note " + i));
		}
		return n;
	}

	@GetMapping("/reports/visits") // P-I8
	public long visitsPage(@RequestParam(defaultValue = "0") int page) {
		return reports.findAllByOrderByIdAsc(PageRequest.of(page, 20)).getNumberOfElements();
	}

	@GetMapping("/reports/visits-after") // P-I9
	public int visitsAfter(@RequestParam String from) {
		return reports.findByDateAfterOrderByDateAsc(LocalDate.parse(from)).size();
	}

	@GetMapping("/reports/owners-containing") // P-I11
	public int ownersContaining(@RequestParam String part) {
		return reports.ownersContaining(part).size();
	}

	@GetMapping("/reports/owners-by-name") // P-I12
	public int ownersByName(@RequestParam String lastName) {
		return reports.ownersByLowerName(lastName).size();
	}

}
