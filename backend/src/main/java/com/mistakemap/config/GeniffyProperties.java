package com.mistakemap.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "geniffy")
public record GeniffyProperties(
        String baseUrl,
        String apiKey,
        int timeoutSeconds
) {
    public GeniffyProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "https://api.geniffy.com";
        }
        if (apiKey == null) {
            apiKey = "";
        }
        if (timeoutSeconds <= 0) {
            timeoutSeconds = 10;
        }
    }
}
