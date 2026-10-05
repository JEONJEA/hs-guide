package com.hanshin.hsu_guide.link.application;

import com.hanshin.hsu_guide.chat.application.AnswerLink;
import com.hanshin.hsu_guide.chat.application.ChatOutcome;
import com.hanshin.hsu_guide.chat.application.ChatStatus;
import com.hanshin.hsu_guide.chat.application.ClarificationState;
import com.hanshin.hsu_guide.chat.application.FollowUp;
import com.hanshin.hsu_guide.chat.application.RetrievalSummary;
import com.hanshin.hsu_guide.link.domain.OfficialLink;
import com.hanshin.hsu_guide.link.domain.OfficialLinkRepository;
import com.hanshin.hsu_guide.retrieval.QueryFilters;

import java.net.URI;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.regex.Pattern;

public final class OfficialLinkService {
    public static final String LINK_TARGET = "linkTarget";
    private final OfficialLinkRepository repository;
    private final OfficialLinkQueryParser parser;
    private final Set<String> allowedHosts;

    public OfficialLinkService(OfficialLinkRepository repository, OfficialLinkQueryParser parser,
            Collection<String> allowedHosts) {
        this.repository = repository;
        this.parser = parser;
        this.allowedHosts = allowedHosts.stream().map(host -> host.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Returns null when the request belongs to the content/attendance flow. */
    public ChatOutcome tryAnswer(String question, FollowUp followUp) {
        boolean continuing = followUp != null && followUp.missingFields().contains(LINK_TARGET)
                && parser.intent(followUp.originalQuestion()) == OfficialLinkQueryParser.Intent.LINK_ONLY
                && parser.intent(question) == OfficialLinkQueryParser.Intent.NONE && parser.targetReply(question);
        if (!continuing && parser.intent(question) != OfficialLinkQueryParser.Intent.LINK_ONLY) return null;
        String original = continuing ? followUp.originalQuestion() : question;
        var lookup = lookup(question, continuing ? parser.requestedType(original) : parser.requestedType(question));
        return switch (lookup.state()) {
            case MATCHED -> new ChatOutcome(lookup.candidates().getFirst().title() + "입니다. 아래 바로가기를 눌러 주세요.",
                    ChatStatus.ANSWERED, List.of(), new RetrievalSummary(0, 0))
                    .withLinks(toLinks(lookup.candidates()));
            case NOT_FOUND -> new ChatOutcome("요청하신 홈페이지나 페이지를 등록된 공식 링크에서 찾지 못했습니다.",
                    ChatStatus.INSUFFICIENT_EVIDENCE, List.of(), new RetrievalSummary(0, 0));
            case AMBIGUOUS, MISSING_TARGET -> new ChatOutcome("어느 기관이나 페이지의 링크를 찾으시나요? 이름을 알려 주세요.",
                    ChatStatus.NEEDS_CLARIFICATION, List.of(), new RetrievalSummary(0, 0),
                    new ClarificationState(original, List.of(LINK_TARGET), QueryFilters.empty(),
                            lookup.candidates().stream().filter(link -> link.title().length() <= 100).limit(8)
                                    .map(link -> new ClarificationState.Choice(link.title(), link.title())).toList()));
        };
    }

    public List<AnswerLink> relatedLinks(String question) {
        if (parser.intent(question) != OfficialLinkQueryParser.Intent.CONTENT_WITH_LINK) return List.of();
        var result = lookup(question, parser.requestedType(question));
        // An uncertain target is never attached to an otherwise grounded content answer.
        return result.state() == OfficialLinkLookupResult.State.MATCHED ? toLinks(result.candidates()) : List.of();
    }

    private OfficialLinkLookupResult lookup(String question, String type) {
        List<OfficialLink> links = repository.findActive().stream().filter(this::safeUrl)
                .filter(link -> type == null || type.equals(link.linkType())).toList();
        List<OfficialLink> matches = links.stream().filter(link -> matches(question, link)).toList();
        if (matches.size() == 1) return new OfficialLinkLookupResult(OfficialLinkLookupResult.State.MATCHED, matches);
        if (matches.size() > 1) return new OfficialLinkLookupResult(OfficialLinkLookupResult.State.AMBIGUOUS, matches);
        if (parser.unspecifiedTarget(question)) {
            List<OfficialLink> choices = OfficialLinkQueryParser.compact(question).contains("사업단")
                    ? links.stream().filter(link -> "사업단".equals(link.category())).toList() : links;
            return new OfficialLinkLookupResult(OfficialLinkLookupResult.State.MISSING_TARGET, choices);
        }
        return new OfficialLinkLookupResult(OfficialLinkLookupResult.State.NOT_FOUND, List.of());
    }

    private static boolean matches(String question, OfficialLink link) {
        String text = OfficialLinkQueryParser.normalized(question).replaceAll("https?://\\S+", " ");
        return Stream.concat(Stream.of(link.title()), link.aliases().stream()).filter(alias -> !alias.isBlank())
                .anyMatch(alias -> {
                    String compact = OfficialLinkQueryParser.compact(alias);
                    String spaced = compact.codePoints().mapToObj(cp -> Pattern.quote(new String(Character.toChars(cp))))
                            .collect(Collectors.joining("\\s*"));
                    // Prevent matching a short alias inside another organization's or domain's name.
                    String right = "(?=$|[^\\p{L}\\p{N}]|(?:홈페이지|사이트|링크|url|주소|접속|바로가기)|"
                            + "(?:이요|이에요|예요|요|은|는|이|가|을|를|의|도|에|이랑|랑)(?=$|[^\\p{L}\\p{N}]|홈페이지|사이트|링크))";
                    return Pattern.compile("(?<![\\p{L}\\p{N}])" + spaced + right).matcher(text).find();
                });
    }

    private boolean safeUrl(OfficialLink link) {
        try {
            URI uri = URI.create(link.url());
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && allowedHosts.contains(uri.getHost().toLowerCase(Locale.ROOT))
                    && uri.getUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static List<AnswerLink> toLinks(List<OfficialLink> links) {
        return links.stream().map(link -> new AnswerLink(link.id(), link.title(), link.url())).toList();
    }
}
