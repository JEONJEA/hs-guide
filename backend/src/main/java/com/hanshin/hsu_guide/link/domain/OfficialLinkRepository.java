package com.hanshin.hsu_guide.link.domain;

import java.util.List;

public interface OfficialLinkRepository {
    List<OfficialLink> findActive();
}
