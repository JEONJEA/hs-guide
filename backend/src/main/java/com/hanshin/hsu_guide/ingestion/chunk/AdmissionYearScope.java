package com.hanshin.hsu_guide.ingestion.chunk;

import java.util.List;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Narrows a chunk's admission-year range when its heading states where a table starts, as in
 * "(별표1-21) ... 현황(2021학번부터 적용)". A document such as the 2019~2022 graduation credit PDF holds
 * one table per admission year, so the table under "2021학번부터 적용" applies from 2021 until the
 * year before the document's next table.
 *
 * <p>The chunk range only ever narrows the document range; it never widens it.
 */
final class AdmissionYearScope {

	private static final Pattern STARTS_FROM_ADMISSION_YEAR = Pattern.compile(
			"(?<!\\d)((?:19|20|21)\\d{2})\\s*학번\\s*부터\\s*적용");

	private AdmissionYearScope() {
	}

	static List<DocumentChunkDraft> narrow(List<DocumentChunkDraft> chunks, ChunkMetadata documentMetadata) {
		NavigableSet<Integer> tableStarts = new TreeSet<>();
		for (DocumentChunkDraft chunk : chunks) {
			Integer start = startYear(chunk.heading());
			if (start != null) {
				tableStarts.add(start);
			}
		}
		if (tableStarts.isEmpty()) {
			return chunks;
		}
		return chunks.stream()
				.map(chunk -> narrow(chunk, tableStarts, documentMetadata))
				.toList();
	}

	private static DocumentChunkDraft narrow(
			DocumentChunkDraft chunk,
			NavigableSet<Integer> tableStarts,
			ChunkMetadata documentMetadata) {
		Integer start = startYear(chunk.heading());
		if (start == null) {
			return chunk;
		}
		Integer nextStart = tableStarts.higher(start);
		Integer from = max(start, documentMetadata.admissionYearFrom());
		Integer to = min(nextStart == null ? null : nextStart - 1, documentMetadata.admissionYearTo());
		if (to != null && to < from) {
			return chunk;
		}
		return new DocumentChunkDraft(
				chunk.content(),
				chunk.heading(),
				chunk.pageStart(),
				chunk.pageEnd(),
				chunk.chunkIndex(),
				chunk.tokenCount(),
				chunk.metadata().withAdmissionYears(from, to),
				chunk.algorithmVersion());
	}

	private static Integer startYear(String heading) {
		if (heading == null) {
			return null;
		}
		Matcher matcher = STARTS_FROM_ADMISSION_YEAR.matcher(heading);
		return matcher.find() ? Integer.valueOf(matcher.group(1)) : null;
	}

	private static Integer max(Integer value, Integer lowerBound) {
		return lowerBound == null ? value : Math.max(value, lowerBound);
	}

	private static Integer min(Integer value, Integer upperBound) {
		if (value == null) {
			return upperBound;
		}
		return upperBound == null ? value : Math.min(value, upperBound);
	}
}
