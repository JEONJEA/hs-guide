package com.hanshin.hsu_guide.ingestion.chunk;

import com.hanshin.hsu_guide.ingestion.pdf.ExtractedPage;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class HeadingParagraphChunker implements DocumentChunker {

	private static final String UNIT_SEPARATOR = "\n\n";

	private final StructuralTextParser parser;
	private final TokenBoundTextSplitter splitter;
	private final ChunkTokenCounter tokenCounter;
	private final ChunkingProperties properties;

	HeadingParagraphChunker(
			StructuralTextParser parser,
			TokenBoundTextSplitter splitter,
			ChunkTokenCounter tokenCounter,
			ChunkingProperties properties) {
		this.parser = parser;
		this.splitter = splitter;
		this.tokenCounter = tokenCounter;
		this.properties = properties;
	}

	@Override
	public List<DocumentChunkDraft> chunk(List<ExtractedPage> pages, ChunkMetadata metadata) {
		validateInput(pages, metadata);
		List<TextUnit> units = expand(parser.parse(pages));
		List<DocumentChunkDraft> chunks = new ArrayList<>();
		List<TextUnit> current = new ArrayList<>();

		for (TextUnit unit : units) {
			if (unit.headingBoundary() && !current.isEmpty()) {
				chunks.add(toChunk(current, chunks.size(), metadata));
				current = new ArrayList<>();
			}
			List<TextUnit> candidate = new ArrayList<>(current);
			candidate.add(unit);
			if (current.isEmpty() || tokenCounter.count(render(candidate)) <= properties.maxTokens()) {
				current.add(unit);
			}
			else {
				chunks.add(toChunk(current, chunks.size(), metadata));
				current = new ArrayList<>(overlap(current, unit));
				current.add(unit);
				if (tokenCounter.count(render(current)) > properties.maxTokens()) {
					throw new IllegalArgumentException("A text unit cannot fit within maxTokens.");
				}
			}
		}

		if (!current.isEmpty()) {
			chunks.add(toChunk(current, chunks.size(), metadata));
		}
		return List.copyOf(ReviewedGuideScope.apply(AdmissionYearScope.narrow(chunks, metadata), metadata));
	}

	private void validateInput(List<ExtractedPage> pages, ChunkMetadata metadata) {
		if (pages == null) {
			throw new IllegalArgumentException("Extracted pages are required.");
		}
		if (metadata == null) {
			throw new IllegalArgumentException("Chunk metadata is required.");
		}
		for (int index = 0; index < pages.size(); index++) {
			ExtractedPage page = pages.get(index);
			if (page == null) {
				throw new IllegalArgumentException("Extracted pages must not contain null.");
			}
			int expectedPageNumber = index + 1;
			if (page.pageNumber() != expectedPageNumber) {
				throw new IllegalArgumentException(
						"Extracted page number must be consecutive from 1: expected "
								+ expectedPageNumber + ", got " + page.pageNumber());
			}
		}
	}

	private List<TextUnit> overlap(List<TextUnit> previous, TextUnit next) {
		if (properties.overlapTokens() == 0
				|| next.headingBoundary()
				|| !Objects.equals(previous.get(0).heading(), next.heading())) {
			return List.of();
		}

		List<TextUnit> bodyUnits = previous.stream()
				.filter(unit -> !unit.headingBoundary())
				.toList();
		for (int limit = properties.overlapTokens(); limit > 0; limit--) {
			List<TextUnit> overlap = splitter.suffix(bodyUnits, limit);
			if (overlap.isEmpty()) {
				continue;
			}
			List<TextUnit> candidate = new ArrayList<>(overlap);
			candidate.add(next);
			if (tokenCounter.count(render(candidate)) <= properties.maxTokens()) {
				return overlap;
			}
		}
		return List.of();
	}

	private List<TextUnit> expand(List<TextUnit> units) {
		List<TextUnit> expanded = new ArrayList<>();
		for (TextUnit unit : units) {
			int budget = contentBudget(unit);
			List<TextUnit> splitUnits = splitter.split(unit, budget);
			if (unit.headingBoundary() && splitUnits.size() > 1) {
				splitUnits = splitUnits.stream()
						.map(part -> new TextUnit(
								part.text(), part.heading(), part.pageStart(), part.pageEnd(), true))
						.toList();
			}
			while (splitUnits.stream().anyMatch(part ->
					tokenCounter.count(render(List.of(part))) > properties.maxTokens())) {
				budget--;
				if (budget < 1) {
					throw new IllegalArgumentException("Heading leaves no room for chunk content.");
				}
				splitUnits = splitter.split(unit, budget);
			}
			expanded.addAll(splitUnits);
		}
		return expanded;
	}

	private int contentBudget(TextUnit unit) {
		if (unit.headingBoundary() || unit.heading() == null || !canPrefixHeading(unit.heading())) {
			return properties.maxTokens();
		}
		int headingTokens = tokenCounter.count(unit.heading() + UNIT_SEPARATOR);
		return Math.max(1, properties.maxTokens() - headingTokens);
	}

	private DocumentChunkDraft toChunk(List<TextUnit> units, int index, ChunkMetadata metadata) {
		String content = render(units);
		int pageStart = units.stream().mapToInt(TextUnit::pageStart).min().orElseThrow();
		int pageEnd = units.stream().mapToInt(TextUnit::pageEnd).max().orElseThrow();
		return new DocumentChunkDraft(
				content,
				units.get(0).heading(),
				pageStart,
				pageEnd,
				index,
				tokenCounter.count(content),
				metadata,
				properties.algorithmVersion());
	}

	private String render(List<TextUnit> units) {
		TextUnit first = units.get(0);
		String body = units.stream().map(TextUnit::text).reduce(
				(left, right) -> left + UNIT_SEPARATOR + right).orElseThrow();
		if (!first.headingBoundary() && first.heading() != null && canPrefixHeading(first.heading())) {
			return first.heading() + UNIT_SEPARATOR + body;
		}
		return body;
	}

	private boolean canPrefixHeading(String heading) {
		return tokenCounter.count(heading + UNIT_SEPARATOR) < properties.maxTokens();
	}
}
