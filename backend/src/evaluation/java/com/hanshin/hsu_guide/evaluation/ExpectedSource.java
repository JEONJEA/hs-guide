package com.hanshin.hsu_guide.evaluation;

import java.util.List;

/**
 * One acceptable evidence location. Sources that share a {@code group} are alternatives for the
 * same piece of evidence; a source without a group forms its own group.
 */
public record ExpectedSource(String document, List<Integer> pages, String group,
		String headingPattern, String contentPattern) {

	public ExpectedSource(String document, List<Integer> pages, String group) {
		this(document, pages, group, null, null);
	}

	public ExpectedSource {
		pages = pages == null ? List.of() : List.copyOf(pages);
		group = group == null || group.isBlank() ? null : group.trim();
		if (headingPattern != null) java.util.regex.Pattern.compile(headingPattern);
		if (contentPattern != null) java.util.regex.Pattern.compile(contentPattern);
	}

	public boolean matches(SourceLocation location) {
		return matchesLocation(location) && matchesText(location.heading(), headingPattern)
				&& matchesText(location.content(), contentPattern);
	}

	/** Citation results expose page ranges only, so their precision remains a location metric. */
	public boolean matchesLocation(SourceLocation location) {
		return document.equals(location.document())
				&& pages.stream().anyMatch(page -> page >= location.pageStart() && page <= location.pageEnd());
	}

	private boolean matchesText(String text, String regex) {
		return regex == null || regex.isBlank() || text != null
				&& java.util.regex.Pattern.compile(regex, java.util.regex.Pattern.DOTALL).matcher(text).find();
	}
}
