package com.hanshin.hsu_guide.retrieval;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Organization and duty words of a phone-number question ("인권센터 전화번호 알려줘" → 인권센터). Phone
 * directory rows are near-identical tables to an embedding model, so search ranks rows whose
 * "소속 > 업무명" heading contains more of these words first. Each group lists alternative spellings of
 * one word; a department also matches its aliases ("사회복지학과" → 사회복지학, 사복).
 *
 * <p>Questions that do not ask whom to contact rank phone directory rows last: short rows naming majors
 * ("수업담당: 사복, 재활, …") are otherwise close to department questions such as "사복 23학번 졸업요건".
 */
record PhoneDirectoryQuery(boolean asksContact, List<List<String>> termGroups) {

	private static final Pattern ASKS_CONTACT = Pattern.compile("전화|연락처|번호|내선|직통|문의|담당|부서");
	private static final Pattern ASKS_PHONE = Pattern.compile("전화|연락처|번호|내선|직통");
	private static final Pattern NON_WORD = Pattern.compile("[^\\p{IsHangul}\\p{IsAlphabetic}\\p{IsDigit}·()]+");
	/** Words that ask for a number rather than name what to call, matched after particles are removed. */
	private static final Set<String> STOP_WORDS = Set.of(
			"전화", "전화번호", "번호", "연락처", "실번호", "내선", "내선번호", "직통", "직통번호",
			"알려줘", "알려주세요", "알려줄래", "알려", "줘", "주세요", "뭐야", "뭐예요", "뭐에요", "뭔가요", "무엇",
			"어디", "어디야", "어떻게", "되나요", "돼", "있어", "있나요", "몇", "좀", "해당", "문의", "문의처", "연결",
			"교내", "학교", "우리", "한신대", "한신대학교", "담당", "담당자", "부서", "담당부서", "곳");
	private static final List<String> PARTICLES = List.of(
			"에서", "으로", "이랑", "한테", "랑", "은", "는", "이", "가", "을", "를", "의", "도", "와", "로", "에");
	private static final int MIN_TERM_LENGTH = 2;

	static PhoneDirectoryQuery from(String question, DepartmentDictionary departments) {
		if (question == null || !ASKS_CONTACT.matcher(question).find()) {
			return new PhoneDirectoryQuery(false, List.of());
		}
		List<List<String>> groups = new ArrayList<>();
		for (String word : NON_WORD.split(question)) {
			String term = withoutParticle(normalize(word));
			if (term.length() < MIN_TERM_LENGTH || STOP_WORDS.contains(term) || ASKS_PHONE.matcher(term).find()) {
				continue;
			}
			Set<String> alternatives = new LinkedHashSet<>();
			alternatives.add(term);
			for (String department : departments == null ? List.<String>of() : departments.findMentionedIn(word)) {
				for (String name : departments.namesOf(department)) {
					alternatives.add(normalize(name));
					// Rows list majors by stem: "경영학" is written "경영" ("수업담당: 경영, 종교문화").
					if (name.endsWith("학") && name.length() > MIN_TERM_LENGTH) {
						alternatives.add(normalize(name.substring(0, name.length() - 1)));
					}
				}
			}
			for (String suffix : List.of("학과", "과")) {
				if (term.endsWith(suffix) && term.length() - suffix.length() >= MIN_TERM_LENGTH) {
					alternatives.add(term.substring(0, term.length() - suffix.length()));
				}
			}
			if (groups.stream().noneMatch(group -> group.containsAll(alternatives))) {
				groups.add(List.copyOf(alternatives));
			}
		}
		return new PhoneDirectoryQuery(true, List.copyOf(groups));
	}

	boolean isEmpty() {
		return termGroups.isEmpty();
	}

	/** Same normalization as the SQL applied to headings: case, spaces and separators are ignored. */
	static String normalize(String value) {
		return Normalizer.normalize(value, Normalizer.Form.NFKC)
				.toLowerCase(Locale.ROOT)
				.replaceAll("[\\s·ㆍ•∙⦁‧._-]+", "");
	}

	private static String withoutParticle(String word) {
		for (String particle : PARTICLES) {
			if (word.endsWith(particle) && word.length() - particle.length() >= MIN_TERM_LENGTH) {
				return word.substring(0, word.length() - particle.length());
			}
		}
		return word;
	}
}
