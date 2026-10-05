package com.hanshin.hsu_guide.link.application;

import com.hanshin.hsu_guide.chat.application.ChatStatus;
import com.hanshin.hsu_guide.chat.application.FollowUp;
import com.hanshin.hsu_guide.link.domain.OfficialLink;
import com.hanshin.hsu_guide.retrieval.QueryFilters;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OfficialLinkServiceTest {
    private final OfficialLink sw = new OfficialLink(1, "SW중심대학사업단 홈페이지", "https://swuniv.hs.ac.kr/",
            "HOMEPAGE", List.of("SW중심대학사업단", "SW중심사업단", "SW중심대학", "SW사업단"), null, "사업단");
    private final OfficialLink ipp = new OfficialLink(2, "한신대학교 IPP사업단 홈페이지", "https://ipp.hs.ac.kr/index.do",
            "HOMEPAGE", List.of("IPP사업단", "IPP", "한신대학교 IPP사업단", "한신대 IPP"), null, "사업단");
    private final OfficialLinkService service = service(List.of(sw, ipp));

    @Test
    void recognizesCaseSpacingAndParticlesWithoutInventingUrls() {
        for (String question : List.of("sW중심대학 홈페이지 어디야?", "SW 중심 사업단 사이트 알려줘",
                "SW사업단은 홈페이지가 뭐야?", "SW사업단홈페이지주소알려줘")) {
            var result = service.tryAnswer(question, null);
            assertThat(result).as(question).isNotNull();
            assertThat(result.status()).as(question).isEqualTo(ChatStatus.ANSWERED);
            assertThat(result.links()).singleElement().satisfies(link -> assertThat(link.url()).isEqualTo(sw.url()));
            assertThat(result.sources()).isEmpty();
            assertThat(result.retrieval().topK()).isZero();
        }
        assertThat(service.tryAnswer("한신대 IPP 사업단 링크 줘", null).links().getFirst().url()).isEqualTo(ipp.url());
    }

    @Test
    void asksForTargetAndContinuesWithANameFromFreshDatabaseData() {
        var first = service.tryAnswer("사업단 홈페이지 어디야?", null);
        assertThat(first.status()).isEqualTo(ChatStatus.NEEDS_CLARIFICATION);
        assertThat(first.clarification().choices()).hasSize(2);
        var followUp = new FollowUp(first.clarification().originalQuestion(), QueryFilters.empty(), List.of("linkTarget"));
        assertThat(service.tryAnswer("IPP사업단이요", followUp).links().getFirst().url()).isEqualTo(ipp.url());
        assertThat(service.tryAnswer("휴학은 몇 학기까지 돼?", followUp)).isNull();
        assertThat(service.tryAnswer("21학번", followUp)).isNull();
        assertThat(service(List.of(sw)).tryAnswer("IPP", followUp).status()).isEqualTo(ChatStatus.INSUFFICIENT_EVIDENCE);
    }

    @Test
    void doesNotRoutePhysicalLocationsAndContentRequestsToALinkOnlyResponse() {
        for (String question : List.of("IPP사업단 위치가 어디야?", "SW사업단 방문 주소 알려줘",
                "SW사업단 홈페이지에서 신청 마감일 언제야?", "SW사업단 하는 일과 사이트 링크 알려줘",
                "SW사업단 홈페이지에 있는 졸업학점 알려줘")) {
            assertThat(service.tryAnswer(question, null)).as(question).isNull();
        }
        assertThat(service.relatedLinks("SW사업단 모집 마감일과 홈페이지 링크 알려줘"))
                .singleElement().satisfies(link -> assertThat(link.url()).isEqualTo(sw.url()));
    }

    @Test
    void doesNotResolveAliasesInsideAnotherEntityOrAnUntrustedUrl() {
        assertThat(service.tryAnswer("가짜SW사업단 홈페이지 알려줘", null).status())
                .isEqualTo(ChatStatus.INSUFFICIENT_EVIDENCE);
        assertThat(service.tryAnswer("IPPA 홈페이지 알려줘", null).status()).isEqualTo(ChatStatus.INSUFFICIENT_EVIDENCE);
        var malicious = new OfficialLink(3, "가짜 홈페이지", "https://swuniv.hs.ac.kr.evil.example/", "HOMEPAGE",
                List.of("가짜"), null, "사업단");
        assertThat(service(List.of(malicious)).tryAnswer("가짜 홈페이지 알려줘", null).links()).isEmpty();
    }

    @Test
    void doesNotPickOneOfTwoEquallyMatchingRegisteredLinks() {
        var other = new OfficialLink(3, "다른 SW사업단 홈페이지", "https://swuniv.hs.ac.kr/other", "HOMEPAGE",
                List.of("SW사업단"), null, "사업단");
        assertThat(service(List.of(sw, other)).tryAnswer("SW사업단 홈페이지 알려줘", null).status())
                .isEqualTo(ChatStatus.NEEDS_CLARIFICATION);
    }

    private OfficialLinkService service(List<OfficialLink> links) {
        return new OfficialLinkService(() -> links, new OfficialLinkQueryParser(), List.of("swuniv.hs.ac.kr", "ipp.hs.ac.kr"));
    }
}
