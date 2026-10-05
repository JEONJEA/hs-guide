package com.hanshin.hsu_guide.link.application;

import com.hanshin.hsu_guide.link.domain.OfficialLink;
import java.util.List;

public record OfficialLinkLookupResult(State state, List<OfficialLink> candidates) {
    public enum State { MATCHED, AMBIGUOUS, MISSING_TARGET, NOT_FOUND }
    public OfficialLinkLookupResult {
        candidates = List.copyOf(candidates);
    }
}
