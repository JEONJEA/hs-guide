package com.hanshin.hsu_guide.link.infrastructure;

import com.hanshin.hsu_guide.link.domain.OfficialLink;
import com.hanshin.hsu_guide.link.domain.OfficialLinkRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Arrays;
import java.util.List;

@Repository
public class JdbcOfficialLinkRepository implements OfficialLinkRepository {
    private final JdbcTemplate jdbc;

    public JdbcOfficialLinkRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<OfficialLink> findActive() {
        return jdbc.query("""
                SELECT id, title, canonical_url, link_type, aliases, description, category
                FROM official_links WHERE is_active = TRUE ORDER BY title, id
                """, (rs, row) -> {
            var aliases = rs.getArray("aliases");
            try {
                return new OfficialLink(rs.getLong("id"), rs.getString("title"), rs.getString("canonical_url"),
                        rs.getString("link_type"), Arrays.asList((String[]) aliases.getArray()),
                        rs.getString("description"), rs.getString("category"));
            } finally {
                aliases.free();
            }
        });
    }
}
