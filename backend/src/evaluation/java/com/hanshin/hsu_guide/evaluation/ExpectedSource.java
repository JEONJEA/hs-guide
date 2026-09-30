package com.hanshin.hsu_guide.evaluation;

import java.util.List;

/**
 * One acceptable evidence location. Sources that share a {@code group} are alternatives for the
 * same piece of evidence; a source without a group forms its own group.
 */
public record ExpectedSource(String document, List<Integer> pages, String group) {

	public ExpectedSource {
		pages = pages == null ? List.of() : List.copyOf(pages);
		group = group == null || group.isBlank() ? null : group.trim();
	}

	public boolean matches(SourceLocation location) {
		return document.equals(location.document())
				&& pages.stream().anyMatch(page -> page >= location.pageStart() && page <= location.pageEnd());
	}
}
