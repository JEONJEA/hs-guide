package com.hanshin.hsu_guide.ingestion.chunk;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.ingestion.pdf.ExtractedPage;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chunks a phone directory table into searchable rows so that an organization, its duty and its
 * numbers stay in one chunk. Each chunk holds one row, or consecutive rows with the same organization
 * and duty, labelled with the table's own column names (for example 소속 | 업무명 | 전화번호 | 실번호).
 * Text outside the table and other document types use the heading-paragraph chunker.
 *
 * <p>The extracted table has one of two shapes per row: a single line "소속 업무명 전화번호 실번호", or a
 * cell wrapped over several lines that ends with the line holding the phone number. Wrapped cells are
 * joined without spaces because the PDF wraps inside words ("기부금, 예산 담" + "당").
 */
public final class PhoneDirectoryChunker implements DocumentChunker {

	static final String ALGORITHM_VERSION = "phone-directory-row-v1";

	private static final Pattern PHONE = Pattern.compile("(?<![\\d-])0\\d{1,2}-\\d{3,4}-\\d{4}(?![\\d-])");
	private static final Pattern ROOM = Pattern.compile("\\d+(?:-\\d+)*");
	private static final int COLUMN_COUNT = 4;
	private static final int PHONE_COLUMN = 2;
	private static final int MAX_HEADER_LABEL_LENGTH = 6;

	private final DocumentChunker fallback;
	private final ChunkTokenCounter tokenCounter;
	private final ChunkingProperties properties;

	PhoneDirectoryChunker(DocumentChunker fallback, ChunkTokenCounter tokenCounter, ChunkingProperties properties) {
		this.fallback = fallback;
		this.tokenCounter = tokenCounter;
		this.properties = properties;
	}

	@Override
	public List<DocumentChunkDraft> chunk(List<ExtractedPage> pages, ChunkMetadata metadata) {
		if (metadata == null || metadata.documentType() != DocumentType.PHONE_DIRECTORY || pages == null) {
			return fallback.chunk(pages, metadata);
		}
		ParsedDirectory directory = parse(pages);
		if (directory == null || directory.rows().isEmpty()) {
			return fallback.chunk(pages, metadata);
		}

		List<DocumentChunkDraft> ordered = new ArrayList<>(fallback.chunk(directory.textBefore(), metadata));
		for (List<Row> group : groupRows(directory.rows())) {
			ordered.addAll(toChunks(group, directory.labels(), metadata));
		}
		ordered.addAll(fallback.chunk(directory.textAfter(), metadata));

		List<DocumentChunkDraft> indexed = new ArrayList<>(ordered.size());
		for (DocumentChunkDraft draft : ordered) {
			indexed.add(new DocumentChunkDraft(draft.content(), draft.heading(), draft.pageStart(), draft.pageEnd(),
					indexed.size(), draft.tokenCount(), draft.metadata(), draft.algorithmVersion()));
		}
		return List.copyOf(indexed);
	}

	/** Returns null when the pages have no four-column header whose third column is the phone number. */
	static ParsedDirectory parse(List<ExtractedPage> pages) {
		List<String> labels = null;
		List<Line> tableLines = new ArrayList<>();
		Map<Integer, StringBuilder> before = new HashMap<>();
		for (ExtractedPage page : pages) {
			for (String rawLine : page.text().split("\\n", -1)) {
				String line = rawLine.strip().replaceAll("\\s+", " ");
				if (line.isEmpty()) {
					continue;
				}
				if (labels == null) {
					labels = columnLabels(line);
					if (labels == null) {
						append(before, page.pageNumber(), line);
					}
					continue;
				}
				if (!isHeader(line)) {
					tableLines.add(new Line(line, page.pageNumber()));
				}
			}
		}
		if (labels == null) {
			return null;
		}

		String phoneLabel = labels.get(PHONE_COLUMN);
		List<List<Line>> segments = segments(tableLines, phoneLabel);
		List<Row> rows = new ArrayList<>();
		Map<Integer, StringBuilder> after = new HashMap<>();
		boolean tableEnded = false;
		for (List<Line> segment : segments) {
			boolean hasPhone = segment.stream().anyMatch(line -> PHONE.matcher(line.text()).find());
			// A line naming the phone column ("담당부서 : … 전화번호 : …") is page furniture, not a row.
			if (tableEnded || segment.stream().anyMatch(line -> labelsField(line.text(), phoneLabel))) {
				tableEnded = true;
				segment.forEach(line -> append(after, line.page(), line.text()));
			}
			else if (segment.getFirst().known() || hasPhone) {
				rows.add(Row.from(segment));
			}
			else if (!rows.isEmpty()) {
				// A wrapped cell can continue at the top of the next page, after the repeated header.
				rows.add(rows.removeLast().continuedBy(segment));
			}
			else {
				segment.forEach(line -> append(before, line.page(), line.text()));
			}
		}
		return new ParsedDirectory(labels, rows, pagesWith(pages, before), pagesWith(pages, after));
	}

	/**
	 * Splits table lines into row segments. A row ends at the line holding its phone number; a line that
	 * starts with a known organization also starts a new row, so a row without a phone number does not
	 * swallow the next one. Organizations are known when they start a single-line row or several rows.
	 */
	private static List<List<Line>> segments(List<Line> lines, String phoneLabel) {
		List<List<Line>> phoneDelimited = new ArrayList<>();
		List<Line> current = new ArrayList<>();
		for (Line line : lines) {
			current.add(line);
			if (PHONE.matcher(line.text()).find() || labelsField(line.text(), phoneLabel)) {
				phoneDelimited.add(current);
				current = new ArrayList<>();
			}
		}
		if (!current.isEmpty()) {
			phoneDelimited.add(current);
		}

		Map<String, Integer> firstTokenCounts = new HashMap<>();
		Set<String> known = new HashSet<>();
		for (List<Line> rowLines : phoneDelimited) {
			String token = firstToken(rowLines.getFirst().text());
			firstTokenCounts.merge(token, 1, Integer::sum);
			if (PHONE.matcher(rowLines.getFirst().text()).find()) {
				known.add(token);
			}
		}
		firstTokenCounts.forEach((token, count) -> {
			if (count > 1) known.add(token);
		});

		List<List<Line>> segments = new ArrayList<>();
		for (List<Line> rowLines : phoneDelimited) {
			List<Line> segment = new ArrayList<>();
			for (Line line : rowLines) {
				Line marked = line.withKnown(known.contains(firstToken(line.text())));
				if (marked.known() && !segment.isEmpty()) {
					segments.add(segment);
					segment = new ArrayList<>();
				}
				segment.add(marked);
			}
			segments.add(segment);
		}
		return segments;
	}

	/** "전화번호 : 031-…" names a field in running text; table rows never repeat a column label. */
	private static boolean labelsField(String line, String label) {
		return line.matches(".*" + Pattern.quote(label) + "\\s*:.*");
	}

	private static List<String> columnLabels(String line) {
		if (!isHeader(line)) {
			return null;
		}
		List<String> tokens = List.of(line.split(" "));
		return tokens.size() == COLUMN_COUNT && tokens.get(PHONE_COLUMN).contains("전화") ? tokens : null;
	}

	/** Column header lines such as "소속 업무명 전화번호 실번호", repeated at the top of every page. */
	private static boolean isHeader(String line) {
		if (PHONE.matcher(line).find() || !line.contains("전화번호")) {
			return false;
		}
		String[] tokens = line.split(" ");
		return tokens.length >= COLUMN_COUNT && java.util.Arrays.stream(tokens)
				.allMatch(token -> token.length() <= MAX_HEADER_LABEL_LENGTH && token.matches("[가-힣]+"));
	}

	private List<List<Row>> groupRows(List<Row> rows) {
		List<List<Row>> groups = new ArrayList<>();
		for (Row row : rows) {
			if (!groups.isEmpty() && groups.getLast().getFirst().sameDuty(row)) {
				groups.getLast().add(row);
			}
			else {
				groups.add(new ArrayList<>(List.of(row)));
			}
		}
		return groups;
	}

	private List<DocumentChunkDraft> toChunks(List<Row> group, List<String> labels, ChunkMetadata metadata) {
		Row first = group.getFirst();
		String heading = first.organization() + (first.duty() == null ? "" : " > " + first.duty());
		StringBuilder header = new StringBuilder(labels.get(0)).append(": ").append(first.organization());
		if (first.duty() != null) {
			header.append('\n').append(labels.get(1)).append(": ").append(first.duty());
		}

		List<DocumentChunkDraft> chunks = new ArrayList<>();
		List<Row> current = new ArrayList<>();
		for (Row row : group) {
			List<Row> candidate = new ArrayList<>(current);
			candidate.add(row);
			if (!current.isEmpty() && tokenCounter.count(render(header, candidate, labels)) > properties.maxTokens()) {
				chunks.add(toChunk(header, current, labels, heading, metadata));
				current = new ArrayList<>();
			}
			current.add(row);
		}
		chunks.add(toChunk(header, current, labels, heading, metadata));
		return chunks;
	}

	private DocumentChunkDraft toChunk(
			CharSequence header, List<Row> rows, List<String> labels, String heading, ChunkMetadata metadata) {
		String content = render(header, rows, labels);
		int pageStart = rows.stream().mapToInt(Row::pageStart).min().orElseThrow();
		int pageEnd = rows.stream().mapToInt(Row::pageEnd).max().orElseThrow();
		return new DocumentChunkDraft(content, heading, pageStart, pageEnd, 0,
				tokenCounter.count(content), metadata, ALGORITHM_VERSION);
	}

	private static String render(CharSequence header, List<Row> rows, List<String> labels) {
		StringBuilder text = new StringBuilder(header);
		for (Row row : rows) {
			List<String> fields = new ArrayList<>();
			if (row.phone() != null) fields.add(labels.get(2) + ": " + row.phone());
			if (row.room() != null) fields.add(labels.get(3) + ": " + row.room());
			if (fields.isEmpty()) continue;
			text.append('\n').append(rows.size() > 1 ? "- " : "").append(String.join(" | ", fields));
		}
		return text.toString();
	}

	private static String firstToken(String line) {
		int space = line.indexOf(' ');
		return space < 0 ? line : line.substring(0, space);
	}

	private static void append(Map<Integer, StringBuilder> text, int page, String line) {
		StringBuilder builder = text.computeIfAbsent(page, ignored -> new StringBuilder());
		if (!builder.isEmpty()) builder.append('\n');
		builder.append(line);
	}

	/** Keeps every page so the fallback chunker sees consecutive page numbers; unused pages are blank. */
	private static List<ExtractedPage> pagesWith(List<ExtractedPage> pages, Map<Integer, StringBuilder> text) {
		return pages.stream()
				.map(page -> new ExtractedPage(page.pageNumber(),
						text.getOrDefault(page.pageNumber(), new StringBuilder()).toString()))
				.toList();
	}

	record ParsedDirectory(
			List<String> labels, List<Row> rows, List<ExtractedPage> textBefore, List<ExtractedPage> textAfter) {
	}

	private record Line(String text, int page, boolean known) {
		Line(String text, int page) {
			this(text, page, false);
		}

		Line withKnown(boolean value) {
			return new Line(text, page, value);
		}
	}

	record Row(String organization, String duty, String phone, String room, int pageStart, int pageEnd) {

		static Row from(List<Line> lines) {
			String organization = firstToken(lines.getFirst().text());
			StringBuilder duty = new StringBuilder(lines.getFirst().text().substring(organization.length()).strip());
			String phone = null;
			String room = null;
			for (int index = 1; index < lines.size() && phone == null; index++) {
				String text = lines.get(index).text();
				Matcher matcher = PHONE.matcher(text);
				if (matcher.find()) {
					duty.append(text, 0, matcher.start());
					phone = matcher.group();
					room = text.substring(matcher.end()).strip();
				}
				else {
					duty.append(text);
				}
			}
			if (phone == null) {
				Matcher matcher = PHONE.matcher(duty);
				if (matcher.find()) {
					phone = matcher.group();
					room = duty.substring(matcher.end()).strip();
					duty.setLength(matcher.start());
				}
			}
			String dutyText = duty.toString().strip();
			if (phone == null) {
				// Rows without a phone number may still give a room number as their last token.
				int space = dutyText.lastIndexOf(' ');
				String last = dutyText.substring(space + 1);
				if (space > 0 && ROOM.matcher(last).matches()) {
					room = last;
					dutyText = dutyText.substring(0, space).strip();
				}
			}
			return new Row(organization, blankToNull(dutyText), phone, blankToNull(room),
					lines.getFirst().page(), lines.getLast().page());
		}

		Row continuedBy(List<Line> lines) {
			StringBuilder text = new StringBuilder(duty == null ? "" : duty);
			lines.forEach(line -> text.append(line.text()));
			return new Row(organization, blankToNull(text.toString()), phone, room, pageStart,
					Math.max(pageEnd, lines.getLast().page()));
		}

		boolean sameDuty(Row other) {
			return organization.equals(other.organization()) && Objects.equals(duty, other.duty());
		}

		private static String blankToNull(String value) {
			return value == null || value.isBlank() ? null : value.strip();
		}
	}
}
