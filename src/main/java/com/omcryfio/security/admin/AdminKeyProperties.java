package com.omcryfio.security.admin;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.*;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "omcryfio.admin")
public class AdminKeyProperties {
    private Map<String, KeyConfig> keys = new LinkedHashMap<>();

    @Getter
    @Setter
    public static class KeyConfig {
        private List<String> hashes = new ArrayList<>();
        private Set<AdminScope> scopes = EnumSet.noneOf(AdminScope.class);
    }
}
