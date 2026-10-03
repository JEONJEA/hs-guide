package com.hanshin.hsu_guide.retrieval;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Repository
public class JdbcVectorSearchStore implements VectorSearchStore {

	private static final String LEGACY_GRADUATION_TABLE_CONTEXT = """
			[표 숫자 열 구조]
			단일전공 전공학점 | 복수전공 전공학점 | 졸업학점""";

	// The first column is a merged cell shared by every major of a track, so only the first row of a
	// track carries it; the other rows start directly with the major credits.
	private static final String TRACK_GRADUATION_TABLE_CONTEXT = """
			[표 숫자 열 구조]
			단일전공 계열공통학점 | 단일전공 전공학점 | 단일전공 합계 | 다전공 제1전공 계열공통학점 | 다전공 제1전공 전공학점 | 다전공 제2전공 전공학점 | 졸업학점
			※ 단일전공 계열공통학점은 같은 계열의 여러 전공이 한 칸을 공유한다. 숫자가 6개인 행은 첫 칸(계열공통학점)이 생략된 것이므로 첫 숫자가 단일전공 전공학점이고 둘째 숫자가 단일전공 합계이다.""";

	private static final String SELECT_PREFIX = """
			WITH scored_chunks AS (
			    SELECT dc.id AS chunk_id,
			           d.id AS document_id,
			           dc.content,
			           dc.heading,
			           dc.page_start,
			           dc.page_end,
			           d.title AS document_title,
			           d.source_url,
			           d.document_type,
			           d.admission_year_from,
			           d.admission_year_to,
			           regexp_replace(lower(coalesce(dc.heading, '')), '[[:space:]·ㆍ•∙⦁‧._-]+', '', 'g') AS search_heading,
			           dc.embedding <=> CAST(:embedding AS vector) AS distance
			    FROM document_chunks dc
			    JOIN documents d ON d.id = dc.document_id
			    WHERE d.status = 'READY'
			      AND coalesce(dc.metadata ->> 'searchable', 'true') <> 'false'
			""";

	private static final String SELECT_SUFFIX = """
			)
			SELECT chunk_id, document_id, content, heading, page_start, page_end,
			       document_title, source_url, document_type,
			       admission_year_from, admission_year_to,
			       distance, 1.0 - distance AS score
			FROM scored_chunks
			WHERE distance IS NOT NULL
			  AND 1.0 - distance >= :minScore
			ORDER BY
			    (CASE WHEN :generalGraduation AND document_type = 'GRADUATION_REQUIREMENTS'
			                AND :rankingDepartment <> '' AND strpos(content, :rankingDepartment) > 0 THEN 8 ELSE 0 END
			     + CASE WHEN coalesce(heading, '') ~ :topic THEN 4 WHEN content ~ :topic THEN 1 ELSE 0 END
			     + CASE WHEN coalesce(heading, '') ~ :topic AND heading ~ :facet THEN 3
			            WHEN content ~ :topic AND content ~ :facet THEN 2 ELSE 0 END
			     + CASE WHEN :asksLocation AND content ~ :topic
			                AND content ~ '장소|위치|주소|캠퍼스' THEN 6 ELSE 0 END
			     + CASE WHEN :calendarQuestion AND document_title ~ '학사[[:space:]]*일정'
			                AND content ~ :calendarTopic THEN 40
			                + CASE WHEN coalesce(heading, '') ~ :calendarSemester THEN 20 ELSE 0 END
			            ELSE 0 END
			     + {phoneDirectoryMatch}) DESC,
			    distance ASC, chunk_id ASC
			LIMIT :topK
			""";

	/**
	 * Rank bonus per question word found in a phone directory row's "소속 > 업무명" heading. It exceeds
	 * the other bonuses combined so a row naming more of the asked organization and duty comes first;
	 * it only applies to PHONE_DIRECTORY chunks of phone-number questions.
	 */
	private static final int PHONE_DIRECTORY_TERM_BONUS = 25;
	/**
	 * Rank penalty for phone directory rows when the question is not about contacting someone. It
	 * exceeds every bonus, so the rows only fill Top-K when the filters leave nothing else.
	 */
	private static final int PHONE_DIRECTORY_DEMOTION = 100;
	/**
	 * Location questions about a directory organization: a chunk of another document whose "위치" line
	 * belongs to the organization (see {@link #locationLinePattern}) outranks the organization's phone
	 * rows, which only give a room number.
	 */
	private static final int LOCATION_EVIDENCE_BONUS = 40;
	private static final int PHONE_DIRECTORY_LOCATION_BONUS = 10;

	private final NamedParameterJdbcTemplate jdbcTemplate;
	private final DepartmentDictionary departmentDictionary;

	public JdbcVectorSearchStore(NamedParameterJdbcTemplate jdbcTemplate, DepartmentDictionary departmentDictionary) {
		this.jdbcTemplate = jdbcTemplate;
		this.departmentDictionary = departmentDictionary;
	}

	@Override
	public List<RetrievedChunk> search(
			QueryCriteria criteria,
			float[] queryEmbedding,
			int topK,
			double minScore) {
		return search(null, criteria, queryEmbedding, topK, minScore);
	}

	@Override
	public List<RetrievedChunk> search(String question, QueryCriteria criteria,
			float[] queryEmbedding, int topK, double minScore) {
		validate(queryEmbedding, topK, minScore);
		SearchIntent intent = SearchIntent.from(question);
		AcademicCalendarQuery calendar = AcademicCalendarQuery.from(question);

		StringBuilder sql = new StringBuilder(SELECT_PREFIX);
		MapSqlParameterSource parameters = new MapSqlParameterSource()
				.addValue("embedding", serializeVector(queryEmbedding))
				.addValue("topK", topK)
				.addValue("minScore", minScore)
				.addValue("topic", intent.topicPattern())
				.addValue("facet", intent.facetPattern())
				.addValue("generalGraduation", intent.generalGraduation())
				.addValue("asksLocation", intent.asksLocation())
				.addValue("calendarQuestion", calendar.active())
				.addValue("calendarTopic", calendar.topicPattern())
				.addValue("calendarSemester", calendar.semesterPattern())
				.addValue("rankingDepartment", criteria.department() == null ? "" : criteria.department());

		if (criteria.department() != null) {
			sql.append(" AND (d.department IS NULL OR lower(btrim(d.department)) = lower(btrim(:department)))\n");
			parameters.addValue("department", criteria.department());
		}
		if (criteria.admissionYear() != null) {
			sql.append(" AND (d.admission_year_from IS NULL OR d.admission_year_from <= :admissionYear)\n");
			sql.append(" AND (d.admission_year_to IS NULL OR d.admission_year_to >= :admissionYear)\n");
			// A chunk may narrow its document's range, e.g. one admission-year table per page.
			sql.append(" AND (dc.metadata ->> 'admissionYearFrom' IS NULL"
					+ " OR (dc.metadata ->> 'admissionYearFrom')::int <= :admissionYear)\n");
			sql.append(" AND (dc.metadata ->> 'admissionYearTo' IS NULL"
					+ " OR (dc.metadata ->> 'admissionYearTo')::int >= :admissionYear)\n");
			parameters.addValue("admissionYear", criteria.admissionYear());
		}
		if (criteria.academicYear() != null) {
			sql.append(" AND (d.academic_year IS NULL OR d.academic_year = :academicYear)\n");
			sql.append(" AND (dc.metadata ->> 'academicYear' IS NULL"
					+ " OR (dc.metadata ->> 'academicYear')::int = :academicYear)\n");
			parameters.addValue("academicYear", criteria.academicYear());
		}
		if (criteria.referenceDate() != null) {
			sql.append(" AND (d.effective_from IS NULL OR d.effective_from <= :referenceDate)\n");
			sql.append(" AND (d.effective_to IS NULL OR d.effective_to >= :referenceDate)\n");
			parameters.addValue("referenceDate", criteria.referenceDate());
		}
		if (!criteria.documentTypes().isEmpty()) {
			sql.append(" AND d.document_type IN (:documentTypes)\n");
			parameters.addValue("documentTypes", criteria.documentTypes().stream().map(Enum::name).toList());
		}
		sql.append(SELECT_SUFFIX.replace("{phoneDirectoryMatch}",
				phoneDirectoryMatch(PhoneDirectoryQuery.from(question, departmentDictionary), parameters)));

		return jdbcTemplate.query(sql.toString(), parameters, (resultSet, rowNumber) -> new RetrievedChunk(
				resultSet.getLong("chunk_id"),
				resultSet.getLong("document_id"),
				enrichContent(
						resultSet.getString("content"),
						resultSet.getString("document_type"),
						resultSet.getObject("admission_year_from", Integer.class),
						resultSet.getObject("admission_year_to", Integer.class)),
				resultSet.getString("heading"),
				resultSet.getInt("page_start"),
				resultSet.getInt("page_end"),
				resultSet.getString("document_title"),
				resultSet.getString("source_url"),
				resultSet.getDouble("distance"),
				resultSet.getDouble("score"),
				resultSet.getString("document_type")));
	}

	/**
	 * Rank adjustment for phone directory questions.
	 * <ul>
	 * <li>Contact questions: question word groups found in the row heading, times the contact bonus.</li>
	 * <li>Location questions naming a directory organization ("보건실 어디야?"): other documents that
	 * mention the organization next to "위치" come first, then the organization's rows, whose room numbers
	 * are the only location the directory gives. Words that no row names (휴학, 실기고사, …) leave the
	 * question as an ordinary one.</li>
	 * <li>Other questions rank phone directory rows after every other chunk.</li>
	 * </ul>
	 */
	private String phoneDirectoryMatch(PhoneDirectoryQuery query, MapSqlParameterSource parameters) {
		String demoted = "CASE WHEN document_type = 'PHONE_DIRECTORY' THEN -" + PHONE_DIRECTORY_DEMOTION + " ELSE 0 END";
		if (query.asksContact()) {
			return query.isEmpty() ? "0" : "CASE WHEN document_type = 'PHONE_DIRECTORY' THEN " + PHONE_DIRECTORY_TERM_BONUS
					+ " * (" + matchedGroups(query.termGroups(), "search_heading", "phoneTerm", parameters) + ") ELSE 0 END";
		}
		List<List<String>> organizations = query.asksLocation() ? directoryOrganizations(query.termGroups()) : List.of();
		if (organizations.isEmpty()) {
			return demoted;
		}
		String rowMatches = matchedGroups(organizations, "search_heading", "placeTerm", parameters);
		List<String> evidence = new java.util.ArrayList<>();
		for (int group = 0; group < organizations.size(); group++) {
			for (int term = 0; term < organizations.get(group).size(); term++) {
				String name = "placeEvidence" + group + "_" + term;
				parameters.addValue(name, locationLinePattern(organizations.get(group).get(term)));
				evidence.add("lower(content) ~ :" + name);
			}
		}
		return "CASE WHEN document_type = 'PHONE_DIRECTORY' THEN"
				+ " (CASE WHEN " + rowMatches + " > 0 THEN " + PHONE_DIRECTORY_LOCATION_BONUS + " * (" + rowMatches + ")"
				+ " ELSE -" + PHONE_DIRECTORY_DEMOTION + " END)"
				+ " WHEN " + String.join(" OR ", evidence) + " THEN " + LOCATION_EVIDENCE_BONUS
				+ " ELSE 0 END";
	}

	/**
	 * A "위치" line that belongs to the organization: the name is on the same line or on the line right
	 * after it, as in guidebook office boxes ("위치: 경삼관 2층" / "학 생 복 지 팀"). A name further away
	 * belongs to a different box: p74 gives "위치: 생활관(성빈학사) 1층" for 생활관, followed by a paragraph
	 * about 학생복지팀. Letters of the name may be spaced out.
	 */
	static String locationLinePattern(String term) {
		// Letters and digits match themselves; anything else, such as "(", is escaped for PostgreSQL.
		String spaced = term.codePoints()
				.mapToObj(codePoint -> (Character.isLetterOrDigit(codePoint) ? "" : "\\") + Character.toString(codePoint))
				.collect(java.util.stream.Collectors.joining("[[:space:]·._-]*"));
		return "위치[^\\n]*(\\n[[:space:]]*)?" + spaced + "|" + spaced + "[^\\n]*위치";
	}

	/** Question word groups that some READY phone directory row names in its "소속 > 업무명" heading. */
	private List<List<String>> directoryOrganizations(List<List<String>> termGroups) {
		List<List<String>> named = new java.util.ArrayList<>();
		for (List<String> group : termGroups) {
			MapSqlParameterSource parameters = new MapSqlParameterSource();
			String matches = matchedGroups(List.of(group), "search_heading", "term", parameters);
			Boolean exists = jdbcTemplate.queryForObject("""
					SELECT EXISTS (
					    SELECT 1 FROM (
					        SELECT regexp_replace(lower(coalesce(dc.heading, '')), '[[:space:]·ㆍ•∙⦁‧._-]+', '', 'g') AS search_heading
					        FROM document_chunks dc
					        JOIN documents d ON d.id = dc.document_id
					        WHERE d.status = 'READY' AND d.document_type = 'PHONE_DIRECTORY'
					    ) rows
					    WHERE %s > 0)
					""".formatted(matches), parameters, Boolean.class);
			if (Boolean.TRUE.equals(exists)) {
				named.add(group);
			}
		}
		return named;
	}

	/** SQL counting the groups with an alternative contained in {@code column}; parameters are added. */
	private static String matchedGroups(
			List<List<String>> groups, String column, String prefix, MapSqlParameterSource parameters) {
		List<String> counts = new java.util.ArrayList<>();
		for (int group = 0; group < groups.size(); group++) {
			List<String> alternatives = new java.util.ArrayList<>();
			for (int term = 0; term < groups.get(group).size(); term++) {
				String name = prefix + group + "_" + term;
				parameters.addValue(name, groups.get(group).get(term));
				alternatives.add("strpos(" + column + ", :" + name + ") > 0");
			}
			counts.add("CASE WHEN " + String.join(" OR ", alternatives) + " THEN 1 ELSE 0 END");
		}
		return "(" + String.join(" + ", counts) + ")";
	}

	private String enrichContent(
			String content,
			String documentType,
			Integer admissionYearFrom,
			Integer admissionYearTo) {
		if (!"GRADUATION_REQUIREMENTS".equals(documentType)
				|| admissionYearFrom == null
				|| admissionYearTo == null) {
			return content;
		}
		if (admissionYearFrom >= 2019 && admissionYearTo <= 2022) {
			return LEGACY_GRADUATION_TABLE_CONTEXT + "\n\n" + content;
		}
		if (admissionYearFrom >= 2023 && admissionYearTo <= 2025) {
			return TRACK_GRADUATION_TABLE_CONTEXT + "\n\n" + ReviewedGraduationTableText.normalize(content);
		}
		return content;
	}

	private void validate(float[] embedding, int topK, double minScore) {
		if (embedding == null || embedding.length == 0) {
			throw new IllegalArgumentException("queryEmbedding must not be empty.");
		}
		if (topK < 1 || topK > 100) {
			throw new IllegalArgumentException("topK must be between 1 and 100.");
		}
		if (!Double.isFinite(minScore) || minScore < -1.0 || minScore > 1.0) {
			throw new IllegalArgumentException("minScore must be between -1.0 and 1.0.");
		}
	}

	private String serializeVector(float[] vector) {
		return IntStream.range(0, vector.length)
				.mapToObj(index -> Float.toString(vector[index]))
				.collect(Collectors.joining(",", "[", "]"));
	}
}
