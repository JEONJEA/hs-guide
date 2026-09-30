package com.hanshin.hsu_guide.ingestion.chunk;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TokenBoundTextSplitterTest {

	private final ChunkTokenCounter counter = new JTokkitChunkTokenCounter();
	private final TokenBoundTextSplitter splitter = new TokenBoundTextSplitter(counter);

	@Test
	void prefers_sentence_boundaries_for_oversized_paragraph() {
		TextUnit unit = new TextUnit(
				"첫 번째 문장입니다. 두 번째 문장도 충분히 깁니다. 세 번째 문장까지 이어집니다.",
				"제1조 목적", 1, 1, false);

		List<TextUnit> split = splitter.split(unit, 14);

		assertThat(split).hasSizeGreaterThan(1);
		assertThat(split).allSatisfy(part -> {
			assertThat(part.text()).isNotBlank();
			assertThat(counter.count(part.text())).isLessThanOrEqualTo(14);
			assertThat(part.heading()).isEqualTo("제1조 목적");
			assertThat(part.pageStart()).isEqualTo(1);
		});
		assertThat(split.get(0).text()).endsWith(".");
	}

	@Test
	void splits_oversized_text_on_code_point_boundaries_within_limit() {
		String original = "가😀".repeat(300);
		TextUnit unit = new TextUnit(original, null, 3, 3, false);

		List<TextUnit> split = splitter.split(unit, 50);

		assertThat(split).hasSizeGreaterThan(1);
		assertThat(split).allSatisfy(part -> {
			assertThat(counter.count(part.text())).isLessThanOrEqualTo(50);
			assertThat(hasUnpairedSurrogate(part.text())).isFalse();
		});
		assertThat(split.stream().map(TextUnit::text).reduce("", String::concat)).isEqualTo(original);
	}

	@Test
	void returns_longest_suffix_not_exceeding_overlap_limit() {
		List<TextUnit> units = List.of(
				new TextUnit("앞 문장입니다.", null, 1, 1, false),
				new TextUnit("가운데 문장입니다.", null, 1, 1, false),
				new TextUnit("마지막 문장입니다.", null, 2, 2, false));

		List<TextUnit> suffix = splitter.suffix(units, 10);

		String suffixText = join(suffix);
		assertThat(suffix).isNotEmpty();
		assertThat(suffixText).endsWith("마지막 문장입니다.");
		assertThat(counter.count(suffixText)).isLessThanOrEqualTo(10);
		assertThat(counter.count("앞 문장입니다.\n\n" + suffixText)).isGreaterThan(10);
	}

	@Test
	void prefers_complete_sentence_for_overlap_suffix() {
		TextUnit unit = new TextUnit(
				"This is a very long preceding sentence with many words. Last sentence.",
				null, 1, 1, false);

		List<TextUnit> suffix = splitter.suffix(List.of(unit), 8);

		assertThat(suffix).hasSize(1);
		assertThat(suffix.get(0).text()).isEqualTo("Last sentence.");
	}

	@Test
	void keeps_complete_final_paragraph_instead_of_partial_previous_paragraph() {
		TextUnit previous = new TextUnit(
				"This preceding paragraph is deliberately too long to fit in the overlap budget.",
				null, 1, 1, false);
		TextUnit last = new TextUnit("Final paragraph.", null, 2, 2, false);
		int budget = counter.count(last.text()) + 1;

		List<TextUnit> suffix = splitter.suffix(List.of(previous, last), budget);

		assertThat(suffix).containsExactly(last);
	}

	private String join(List<TextUnit> units) {
		return units.stream().map(TextUnit::text).reduce((left, right) -> left + "\n\n" + right).orElse("");
	}

	private boolean hasUnpairedSurrogate(String text) {
		for (int index = 0; index < text.length(); index++) {
			char current = text.charAt(index);
			if (Character.isHighSurrogate(current)) {
				if (index + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(index + 1))) {
					return true;
				}
				index++;
			}
			else if (Character.isLowSurrogate(current)) {
				return true;
			}
		}
		return false;
	}
}
