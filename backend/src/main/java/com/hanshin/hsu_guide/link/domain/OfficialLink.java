package com.hanshin.hsu_guide.link.domain;

import java.util.List;

public record OfficialLink(long id, String title, String url, String linkType, List<String> aliases,
        String description, String category) {
    public OfficialLink {
        aliases = List.copyOf(aliases);
    }
}
