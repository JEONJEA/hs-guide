package com.hanshin.hsu_guide.link.application;

import com.hanshin.hsu_guide.link.domain.OfficialLinkRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration(proxyBeanMethods = false)
public class OfficialLinkConfiguration {
    @Bean
    OfficialLinkService officialLinkService(OfficialLinkRepository repository,
            @Value("${hsu.links.allowed-hosts}") List<String> allowedHosts) {
        return new OfficialLinkService(repository, new OfficialLinkQueryParser(), allowedHosts);
    }
}
