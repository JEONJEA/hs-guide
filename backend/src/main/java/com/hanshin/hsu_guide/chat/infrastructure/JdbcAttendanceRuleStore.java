package com.hanshin.hsu_guide.chat.infrastructure;

import com.hanshin.hsu_guide.chat.application.AnswerSource;
import com.hanshin.hsu_guide.chat.application.AttendanceRuleStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.regex.Pattern;

@Repository
public class JdbcAttendanceRuleStore implements AttendanceRuleStore {

	private static final Pattern THREE_QUARTERS = Pattern.compile("3/4이상(?:을)?(?:수강|출석)");
	private final JdbcTemplate jdbc;

	public JdbcAttendanceRuleStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

	@Override
	public Optional<AnswerSource> findThreeQuarterRule(LocalDate referenceDate) {
		// Restrict to the school's general attendance/exam pages. Never cite a fabricated URL or
		// use a cohort-specific paragraph as a universal policy. A changed rule disables calculation.
		return jdbc.query("""
				SELECT d.title, d.source_url, c.page_start, c.page_end, c.content
				FROM documents d JOIN document_chunks c ON c.document_id = d.id
				WHERE d.status = 'READY'
				  AND d.source_url ~ '^https?://(www[.]|portal[.])?hs[.]ac[.]kr/kor/(4916|4919)/subview[.]do([?#].*)?$'
				  AND d.department IS NULL AND d.admission_year_from IS NULL AND d.admission_year_to IS NULL
				  AND (d.effective_from IS NULL OR d.effective_from <= ?)
				  AND (d.effective_to IS NULL OR d.effective_to >= ?)
				  AND coalesce(c.metadata ->> 'searchable', 'true') <> 'false'
				  AND c.metadata ->> 'admissionYearFrom' IS NULL
				  AND c.metadata ->> 'admissionYearTo' IS NULL
				ORDER BY CASE WHEN d.source_url LIKE '%/4916/%' THEN 0 ELSE 1 END, d.created_at DESC, c.chunk_index
				""", (rs, row) -> new Evidence(new AnswerSource(rs.getString("title"),
				rs.getInt("page_start"), rs.getInt("page_end"), rs.getString("source_url")), rs.getString("content")),
				java.sql.Date.valueOf(referenceDate), java.sql.Date.valueOf(referenceDate)).stream()
				.filter(evidence -> {
					String text = evidence.content().replaceAll("\\s+", "");
					return text.contains("수업시간") && THREE_QUARTERS.matcher(text).find()
							&& (text.contains("출석실격") || text.contains("학기말시험"));
				})
				.map(Evidence::source).findFirst();
	}

	private record Evidence(AnswerSource source, String content) {}
}
