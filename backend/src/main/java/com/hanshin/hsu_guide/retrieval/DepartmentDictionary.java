package com.hanshin.hsu_guide.retrieval;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public final class DepartmentDictionary {

	private static final String SEPARATORS = "·ㆍ•∙⦁‧._-";
	private static final Pattern STUDENT_PREFIX = Pattern.compile(
			"(?:저는|나는|전|난|아니|학과는|전공은)?(?:\\d{2,4}학번(?:인데|이고|인|이요|입니다)?)?");
	private static final List<String> DEPARTMENT_SUFFIXES = List.of("", "과", "학과", "학부", "전공", "계열");
	private static final List<String> PARTICLES = List.of("", "이요", "요", "입니다", "인데요", "인데", "이고",
			"이야", "예요", "이에요", "은", "는", "이", "가", "을", "를", "의", "도", "와", "과", "랑", "이랑",
			"에서", "으로", "로", "에", "야");
	// Support compact questions without treating arbitrary continuations such as "사회학술" as names.
	private static final Pattern QUESTION_TAIL = Pattern.compile(
			"졸업|전공학점|전공필수|전화|연락처|수업|학적|학번|학생|편입|복수전공|부전공|장학|휴학|복학");

	private final Map<String, String> canonicalByNormalizedName;
	private final List<String> namesByLength;

	public DepartmentDictionary(List<String> departments) {
		this(departments, Map.of());
	}

	/**
	 * @param aliasesByDepartment student abbreviations and former names for each canonical department,
	 *                            e.g. "컴퓨터공학부" to ["컴공", "컴퓨터공학과"]
	 */
	public DepartmentDictionary(List<String> departments, Map<String, List<String>> aliasesByDepartment) {
		Map<String, String> names = new LinkedHashMap<>();
		for (String department : departments) {
			String canonical = department.trim().replaceAll("\\s+", " ");
			names.putIfAbsent(normalize(canonical), canonical);
		}
		Map<String, String> canonicalNames = Map.copyOf(names);
		aliasesByDepartment.forEach((department, aliases) -> {
			String canonical = canonicalNames.get(normalize(department));
			if (canonical == null) {
				throw new IllegalArgumentException("Department alias target is not a known department: " + department);
			}
			for (String alias : aliases) {
				String previous = names.putIfAbsent(normalize(alias), canonical);
				if (previous != null && !previous.equals(canonical)) {
					throw new IllegalArgumentException(
							"Department alias '" + alias + "' already refers to " + previous + ".");
				}
			}
		});
		this.canonicalByNormalizedName = Map.copyOf(names);
		this.namesByLength = names.keySet().stream()
				.sorted(Comparator.comparingInt(String::length).reversed())
				.toList();
	}

	public String canonicalize(String department) {
		if (department == null || department.isBlank()) {
			return null;
		}
		String normalized = normalize(department);
		// The questions accept "IT경영학과" for "IT경영학"; explicit filters must agree with them.
		if (!canonicalByNormalizedName.containsKey(normalized) && normalized.endsWith("학과")) {
			String stem = normalized.substring(0, normalized.length() - 1);
			if (canonicalByNormalizedName.containsKey(stem)) return canonicalByNormalizedName.get(stem);
		}
		return canonicalByNormalizedName.getOrDefault(
				normalized,
				department.trim().replaceAll("\\s+", " "));
	}

	/** The canonical name and aliases of a canonical department, normalized as for matching. */
	public List<String> namesOf(String canonicalDepartment) {
		return canonicalByNormalizedName.entrySet().stream()
				.filter(entry -> entry.getValue().equals(canonicalDepartment))
				.map(Map.Entry::getKey)
				.sorted()
				.toList();
	}

	public List<String> findMentionedIn(String question) {
		QuestionText text = QuestionText.from(question);
		String normalizedQuestion = text.compact();
		List<Mention> selected = new ArrayList<>();
		for (String name : namesByLength) {
			int fromIndex = 0;
			while (fromIndex < normalizedQuestion.length()) {
				int start = normalizedQuestion.indexOf(name, fromIndex);
				if (start < 0) {
					break;
				}
				int end = start + name.length();
				boolean overlapsLongerMatch = selected.stream()
						.anyMatch(mention -> mention.start() < end && start < mention.end());
				if (!overlapsLongerMatch && hasLeftBoundary(text, start) && hasRightBoundary(text, end)) {
					selected.add(new Mention(start, end, canonicalByNormalizedName.get(name)));
				}
				fromIndex = start + 1;
			}
		}
		return selected.stream()
				.sorted(Comparator.comparingInt(Mention::start))
				.map(Mention::canonicalName)
				.distinct()
				.toList();
	}

	private boolean hasLeftBoundary(QuestionText text, int start) {
		if (start == 0 || text.spaceBefore(start)
				|| !Character.isLetterOrDigit(text.compact().charAt(start - 1))) return true;
		int tokenStart = start;
		while (tokenStart > 0 && !text.spaceBefore(tokenStart)
				&& Character.isLetterOrDigit(text.compact().charAt(tokenStart - 1))) tokenStart--;
		String prefix = text.compact().substring(tokenStart, start);
		return STUDENT_PREFIX.matcher(prefix).matches();
	}

	private boolean hasRightBoundary(QuestionText text, int end) {
		for (String suffix : DEPARTMENT_SUFFIXES) {
			for (String particle : PARTICLES) {
				String ending = suffix + particle;
				if (!text.compact().startsWith(ending, end)) continue;
				int after = end + ending.length();
				if (after == text.compact().length() || text.spaceBefore(after)
						|| !Character.isLetter(text.compact().charAt(after))
						|| QUESTION_TAIL.matcher(text.compact()).region(after, text.compact().length()).lookingAt()) {
					return true;
				}
			}
		}
		return false;
	}

	/** Keep word breaks while allowing spaces/separators inside a registered name. */
	private record QuestionText(String compact, List<Boolean> spaces) {
		static QuestionText from(String question) {
			String normalized = Normalizer.normalize(question, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
			StringBuilder compact = new StringBuilder();
			List<Boolean> spaces = new ArrayList<>();
			boolean space = false;
			for (int i = 0; i < normalized.length(); i++) {
				char character = normalized.charAt(i);
				if (Character.isWhitespace(character)) {
					space = true;
				} else if (SEPARATORS.indexOf(character) < 0) {
					compact.append(character);
					spaces.add(space);
					space = false;
				}
			}
			return new QuestionText(compact.toString(), spaces);
		}

		boolean spaceBefore(int position) {
			return position < spaces.size() && spaces.get(position);
		}
	}

	/** Ignores case, spaces and the separators students type between "AI" and "SW" (·, •, ., - …). */
	private static String normalize(String value) {
		return Normalizer.normalize(value, Normalizer.Form.NFKC)
				.toLowerCase(Locale.ROOT)
				.replaceAll("[\\s·ㆍ•∙⦁‧._-]+", "");
	}

	private record Mention(int start, int end, String canonicalName) {
	}
}
