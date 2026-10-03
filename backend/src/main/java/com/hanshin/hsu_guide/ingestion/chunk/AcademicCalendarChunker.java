package com.hanshin.hsu_guide.ingestion.chunk;

import com.hanshin.hsu_guide.ingestion.pdf.ExtractedPage;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Keeps each calendar date and its following event together, including across PDF pages. */
public final class AcademicCalendarChunker implements DocumentChunker {

	static final String ALGORITHM_VERSION = "academic-calendar-event-v1";
	private static final Pattern YEAR = Pattern.compile("(?m)^\\s*[◀<]?\\s*((?:19|20|21)\\d{2})\\s*년\\s*[▶>]?\\s*$");
	private static final Pattern DATE = Pattern.compile(
			"^(\\d{2})-(\\d{2})\\s*(?:\\([^)]*\\))?(?:\\s*[~∼～]\\s*(\\d{2})-(\\d{2})\\s*(?:\\([^)]*\\))?)?$");
	private static final Pattern MONTH = Pattern.compile("^(?:[1-9]|1[0-2])월$");
	private static final Pattern SEMESTER_START = Pattern.compile("([12])\\s*학기\\s*(?:개강|수업시작)");
	private final DocumentChunker fallback;
	private final ChunkTokenCounter tokenCounter;
	private final ChunkingProperties properties;

	AcademicCalendarChunker(DocumentChunker fallback, ChunkTokenCounter tokenCounter, ChunkingProperties properties) {
		this.fallback = fallback;
		this.tokenCounter = tokenCounter;
		this.properties = properties;
	}

	@Override
	public List<DocumentChunkDraft> chunk(List<ExtractedPage> pages, ChunkMetadata metadata) {
		if (pages == null || pages.isEmpty() || metadata == null || !pages.getFirst().text().contains("학사일정")) {
			return fallback.chunk(pages, metadata);
		}
		var yearMatch = YEAR.matcher(pages.getFirst().text());
		if (!yearMatch.find()) return fallback.chunk(pages, metadata);
		int year = Integer.parseInt(yearMatch.group(1));
		if (metadata.academicYear() != null && metadata.academicYear() != year) {
			return fallback.chunk(pages, metadata);
		}
		List<Event> events;
		try {
			events = parse(pages, year);
		}
		catch (DateTimeException | IllegalArgumentException exception) {
			return fallback.chunk(pages, metadata);
		}
		if (events.size() < 2) return fallback.chunk(pages, metadata);
		ChunkMetadata dated = new ChunkMetadata(metadata.documentType(), metadata.category(), metadata.department(),
				year, metadata.admissionYearFrom(), metadata.admissionYearTo(), metadata.effectiveFrom(),
				metadata.effectiveTo(), metadata.revision(), metadata.sourceUrl());
		List<DocumentChunkDraft> chunks = new ArrayList<>();
		Integer semester = null;
		for (Event event : events) {
			var semesterMatch = SEMESTER_START.matcher(event.title());
			if (semesterMatch.find()) semester = Integer.valueOf(semesterMatch.group(1));
			String heading = year + "년 학사일정 > " + (semester == null ? "" : semester + "학기 > ")
					+ event.start().getMonthValue() + "월 > " + event.title();
			String content = heading + "\n일정: " + event.title() + "\n기간: " + event.start()
					+ (event.start().equals(event.end()) ? "" : " ~ " + event.end());
			int tokens = tokenCounter.count(content);
			// Fall back for the whole document rather than losing or splitting an unusually long event.
			if (tokens > properties.maxTokens()) return fallback.chunk(pages, metadata);
			chunks.add(new DocumentChunkDraft(content, heading, event.pageStart(), event.pageEnd(), chunks.size(),
					tokens, dated, ALGORITHM_VERSION));
		}
		return List.copyOf(chunks);
	}

	private List<Event> parse(List<ExtractedPage> pages, int year) {
		List<Event> events = new ArrayList<>();
		LocalDate start = null;
		LocalDate end = null;
		int pageStart = 0;
		int pageEnd = 0;
		StringBuilder title = new StringBuilder();
		for (ExtractedPage page : pages) {
			for (String raw : page.text().split("\\n")) {
				String line = raw.strip();
				if (line.isEmpty()) continue;
				if (line.startsWith("개인정보처리방침") || line.startsWith("Copyright")) {
					if (start != null) events.add(event(start, end, title, pageStart, pageEnd));
					return events;
				}
				var date = DATE.matcher(line);
				if (date.matches() || MONTH.matcher(line).matches()) {
					if (start != null) events.add(event(start, end, title, pageStart, pageEnd));
					start = null;
					title.setLength(0);
					if (date.matches()) {
						start = LocalDate.of(year, Integer.parseInt(date.group(1)), Integer.parseInt(date.group(2)));
						end = date.group(3) == null ? start : LocalDate.of(year,
								Integer.parseInt(date.group(3)), Integer.parseInt(date.group(4)));
						if (end.isBefore(start)) end = end.plusYears(1);
						pageStart = pageEnd = page.pageNumber();
					}
				}
				else if (start != null) {
					if (!title.isEmpty()) title.append(' ');
					title.append(line);
					pageEnd = page.pageNumber();
				}
			}
		}
		if (start != null) events.add(event(start, end, title, pageStart, pageEnd));
		return events;
	}

	private Event event(LocalDate start, LocalDate end, StringBuilder title, int pageStart, int pageEnd) {
		if (title.isEmpty()) throw new IllegalArgumentException("A calendar date has no event title.");
		return new Event(start, end, title.toString(), pageStart, pageEnd);
	}

	private record Event(LocalDate start, LocalDate end, String title, int pageStart, int pageEnd) { }
}
