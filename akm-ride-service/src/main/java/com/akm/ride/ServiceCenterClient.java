package com.akm.ride;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.util.Map;

@Component
public class ServiceCenterClient {
    private final RestClient rest;

    ServiceCenterClient(@Value("${akm.service-center.url}") String baseUrl) {
        this.rest = RestClient.create(baseUrl);
    }

    @Cacheable("overdue")      // Lesson 7: CACHE_TYPE=redis hone pe hi asli cache hota hai
    public boolean isOverdue(String bikeNumber) {
        Map<?, ?> res = rest.get().uri("/api/service/{bike}/overdue", bikeNumber)
                .retrieve().body(Map.class);
        return Boolean.TRUE.equals(res.get("overdue"));
    }
}
