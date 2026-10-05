package com.hanshin.hsu_guide.link.application;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Conservative local routing: unclear content questions continue to the existing RAG flow. */
public final class OfficialLinkQueryParser {
    public enum Intent { NONE, LINK_ONLY, CONTENT_WITH_LINK }

    private static final Pattern LINK = Pattern.compile(
            "홈페이지|웹사이트|웹페이지|사이트|웹주소|url|링크|신청페이지|접수페이지|안내페이지|바로가기|접속|어디(?:서|로)들어가");
    private static final Pattern CONTENT = Pattern.compile(
            "마감|기한|기간|일정|자격|조건|졸업요건|졸업학점|몇(?:학점|번|회|학기|점)|얼마|언제|가능|할수|"
            + "신청|모집|방법|어떻게|절차|준비서류|필요서류|제출서류|지원대상|모집대상|혜택|규정|"
            + "설명|내용|무슨일|어떤(?:일|프로그램|지원)|뭐하는|하는일|뭐야|뭔가|무엇|"
            + "위치|건물|방문|전화번호|연락처|로그인(?:오류|실패|안)");
    private static final Pattern TYPE_APPLICATION = Pattern.compile("신청(?:링크|페이지|사이트)|접수(?:링크|페이지|사이트)");
    private static final Pattern FILLER = Pattern.compile(
            "공식|홈페이지|웹사이트|웹페이지|사이트|웹주소|url|링크|바로가기|접속|주소|"
            + "알려(?:주세요|줘|줄래|주시겠어요)|찾아(?:주세요|줘)|보여(?:주세요|줘)|"
            + "어디서들어가|어디로들어가|어디인가요|어디예요|어디야|어디|어떻게|"
            + "주세요|해줘|좀|줘|요|인가|가|를|은|는|의|이|도|[\\p{Punct}\\s]");

    public Intent intent(String question) {
        String text = compact(question);
        if (!LINK.matcher(text).find()) return Intent.NONE;
        // Asking what the homepage URL is remains a link request even with "뭐야".
        String contentText = navigationText(text)
                .replaceAll("(?:신청|접수)(?:링크|페이지|사이트)", "")
                .replaceAll("어떻게(?:들어가|접속)", "");
        return CONTENT.matcher(contentText).find() ? Intent.CONTENT_WITH_LINK : Intent.LINK_ONLY;
    }

    public String requestedType(String question) {
        String text = compact(question);
        if (TYPE_APPLICATION.matcher(text).find()) return "APPLICATION";
        return text.contains("홈페이지") ? "HOMEPAGE" : null;
    }

    public boolean unspecifiedTarget(String question) {
        String target = FILLER.matcher(navigationText(compact(question))).replaceAll("");
        return target.isEmpty() || target.equals("사업단");
    }

    public boolean targetReply(String question) {
        String text = compact(question);
        return text.length() <= 100 && !CONTENT.matcher(text).find()
                && !text.matches(".*(?:알려|언제|어떻게|왜|몇|학번|학점|결석|휴학|복학).*");
    }

    public static String compact(String text) {
        return normalized(text).replaceAll("\\s+", "");
    }

    public static String normalized(String text) {
        return Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }

    private static String navigationText(String text) {
        return text.replaceAll("(?:홈페이지|웹사이트|사이트|링크|url|웹주소)(?:주소)?(?:가|는|은|이)?(?:뭐야|뭔가|무엇)", "");
    }
}
