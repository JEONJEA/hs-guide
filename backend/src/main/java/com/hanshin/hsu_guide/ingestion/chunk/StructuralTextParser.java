package com.hanshin.hsu_guide.ingestion.chunk;

import com.hanshin.hsu_guide.ingestion.pdf.ExtractedPage;

import java.util.ArrayList;
import java.util.List;

final class StructuralTextParser {

	private final HeadingDetector headingDetector;

	StructuralTextParser(HeadingDetector headingDetector) {
		this.headingDetector = headingDetector;
	}

	List<TextUnit> parse(List<ExtractedPage> pages) {
		List<TextUnit> units = new ArrayList<>();
		String activeHeading = null;
		String sectionHeading = null;
		for (ExtractedPage page : pages) {
			String[] lines = page.text().split("\\n", -1);
			StringBuilder paragraph = new StringBuilder();
			for (int index = 0; index < lines.length; index++) {
				String line = lines[index].strip();
				if (line.isEmpty()) {
					addParagraph(units, paragraph, activeHeading, page.pageNumber());
					continue;
				}

				if (headingDetector.isHeading(line)) {
					addParagraph(units, paragraph, activeHeading, page.pageNumber());
					if (headingDetector.isSectionHeading(line)) {
						sectionHeading = line;
						activeHeading = line;
					} else if (sectionHeading != null && (headingDetector.isSubheading(line) || line.endsWith(">"))) {
						// A bare section title belongs to its first child, not to a separate search hit.
						if (!units.isEmpty() && units.getLast().headingBoundary()
								&& units.getLast().text().equals(sectionHeading)) units.removeLast();
						activeHeading = sectionHeading + " > " + line;
					} else {
						sectionHeading = null;
						activeHeading = line;
					}
					units.add(new TextUnit(activeHeading, activeHeading, page.pageNumber(), page.pageNumber(), true));
				}
				else {
					if (!paragraph.isEmpty()) {
						paragraph.append('\n');
					}
					paragraph.append(line);
				}
			}
			addParagraph(units, paragraph, activeHeading, page.pageNumber());
		}
		return List.copyOf(units);
	}

	private void addParagraph(
			List<TextUnit> units,
			StringBuilder paragraph,
			String heading,
			int pageNumber) {
		if (paragraph.isEmpty()) {
			return;
		}
		units.add(new TextUnit(paragraph.toString(), heading, pageNumber, pageNumber, false));
		paragraph.setLength(0);
	}
}
