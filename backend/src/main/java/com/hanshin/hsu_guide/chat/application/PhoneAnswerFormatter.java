package com.hanshin.hsu_guide.chat.application;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Turns phone directory fields that a model copied from its sources ("소속: 인권센터" / "업무명: …" /
 * "- 전화번호: 031-… | 실번호: 6125") into sentences. The prompt asks for sentences, but evaluation runs
 * kept finding copied field blocks. Only those field lines change; every value is the model's own, so
 * no number is added, removed or reworded, and free text around a block is left as written.
 */
final class PhoneAnswerFormatter {

	private static final Pattern FIELD_LINE = Pattern.compile(
			"^(\\s*(?:[-*•]\\s*)?)((?:소속|업무명|전화번호|실번호)\\s*:.*)$");
	private static final Pattern FIELD = Pattern.compile("^(소속|업무명|전화번호|실번호)\\s*:\\s*(.*)$");
	private static final Pattern SEPARATOR = Pattern.compile("\\s*\\|\\s*");
	private static final Pattern MENTIONS_NUMBER = Pattern.compile("\\d{2,3}-\\d{3,4}-\\d{4}|실번호");
	/** A field label inside a line: "학생지원처, 업무명: …", "교무혁신처 / 업무명: …" or "교무혁신처 업무명: …". */
	private static final Pattern INLINE_LABEL = Pattern.compile("(?<=\\S)\\s*[,/]?\\s*(?:소속|업무명)\\s*:\\s*");
	/** A line that ends with copied number fields: "…, 전화번호: 031-…, 실번호: 6204-2". */
	private static final Pattern TRAILING_NUMBERS = Pattern.compile(
			"\\s*,?\\s*전화번호\\s*:\\s*([^,\\s]+)\\s*(?:[,|]\\s*실번호\\s*:\\s*([^,\\s]+))?\\s*$");

	private PhoneAnswerFormatter() {
	}

	static String format(String answer) {
		if (answer == null) {
			return null;
		}
		List<String> output = new ArrayList<>();
		List<String> block = new ArrayList<>();
		String bullet = "";
		for (String line : answer.split("\n", -1)) {
			Matcher field = FIELD_LINE.matcher(line);
			if (field.matches()) {
				if (block.isEmpty()) {
					bullet = field.group(1).isBlank() ? "" : field.group(1).strip() + " ";
				}
				block.add(field.group(2));
				continue;
			}
			flush(block, bullet, output);
			String text = inlineFields(line);
			// A separator copied into a sentence ("전화번호는 031-… | 실번호 6125") becomes a comma.
			output.add(MENTIONS_NUMBER.matcher(text).find() ? SEPARATOR.matcher(text).replaceAll(", ") : text);
		}
		flush(block, bullet, output);
		return String.join("\n", output);
	}

	/** Fields copied inside one line: the labels are dropped and trailing number fields become a sentence. */
	private static String inlineFields(String line) {
		String text = INLINE_LABEL.matcher(line).replaceAll(" ");
		Matcher numbers = TRAILING_NUMBERS.matcher(text);
		if (!numbers.find() || numbers.start() == 0) {
			return text;
		}
		String sentence = numbers.group(2) == null
				? " 전화번호는 " + numbers.group(1) + "입니다."
				: " 전화번호는 " + numbers.group(1) + "이고, 실번호는 " + numbers.group(2) + "입니다.";
		return text.substring(0, numbers.start()) + sentence;
	}

	private static void flush(List<String> block, String bullet, List<String> output) {
		if (block.isEmpty()) {
			return;
		}
		List<Row> rows = new ArrayList<>();
		Row row = new Row(null);
		for (String line : block) {
			for (String part : SEPARATOR.split(line.strip())) {
				Matcher field = FIELD.matcher(part.strip());
				if (!field.matches() || field.group(2).isBlank()) {
					continue;
				}
				String label = field.group(1);
				String value = field.group(2).strip();
				if (label.equals("소속") && !row.isEmpty() || label.equals("업무명") && (row.duty != null || !row.numbers.isEmpty())) {
					rows.add(row);
					row = new Row(label.equals("업무명") ? row.organization : null);
				}
				row.add(label, value);
			}
		}
		rows.add(row);
		block.clear();
		// A field value can hold more fields ("소속: 학생지원처, 업무명: …의 전화번호는 …"), cleaned like any line.
		List<String> rendered = new ArrayList<>();
		for (Row each : rows) {
			each.render(bullet, rendered);
		}
		rendered.forEach(line -> output.add(inlineFields(line)));
	}

	private static final class Row {
		private String organization;
		private String duty;
		private final List<String[]> numbers = new ArrayList<>();

		Row(String organization) {
			this.organization = organization;
		}

		boolean isEmpty() {
			return organization == null && duty == null && numbers.isEmpty();
		}

		void add(String label, String value) {
			switch (label) {
				case "소속" -> organization = value;
				case "업무명" -> duty = value;
				case "전화번호" -> numbers.add(new String[] {value, null});
				default -> {
					if (!numbers.isEmpty() && numbers.getLast()[1] == null) numbers.getLast()[1] = value;
					else numbers.add(new String[] {null, value});
				}
			}
		}

		void render(String bullet, List<String> output) {
			String subject = Stream.of(organization, duty).filter(value -> value != null)
					.collect(Collectors.joining(" "));
			String start = subject.isEmpty() ? "" : subject + " ";
			if (numbers.isEmpty()) {
				if (!subject.isEmpty()) output.add(bullet + subject);
			}
			else if (numbers.size() == 1) {
				output.add(bullet + start + sentence(numbers.getFirst()));
			}
			else {
				output.add(bullet + start + "번호는 다음과 같습니다.");
				numbers.forEach(pair -> output.add("- " + list(pair)));
			}
		}

		private static String sentence(String[] pair) {
			if (pair[0] != null && pair[1] != null) return "전화번호는 " + pair[0] + "이고, 실번호는 " + pair[1] + "입니다.";
			return pair[0] != null ? "전화번호는 " + pair[0] + "입니다." : "실번호는 " + pair[1] + "입니다.";
		}

		private static String list(String[] pair) {
			if (pair[0] != null && pair[1] != null) return "전화번호 " + pair[0] + ", 실번호 " + pair[1];
			return pair[0] != null ? "전화번호 " + pair[0] : "실번호 " + pair[1];
		}
	}
}
