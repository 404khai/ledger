package com.payments.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payments.idempotency.IdempotencyFilter;
import com.payments.idempotency.IdempotencyStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FilterConfig {

    @Bean
    public FilterRegistrationBean<ApiKeyAuthFilter> apiKeyAuthFilterRegistration(
            ObjectMapper objectMapper, @Value("${api.key}") String expectedApiKey) {
        FilterRegistrationBean<ApiKeyAuthFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new ApiKeyAuthFilter(objectMapper, expectedApiKey));
        registration.addUrlPatterns("/*");
        registration.setOrder(1);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<IdempotencyFilter> idempotencyFilterRegistration(
            IdempotencyStore idempotencyStore, ObjectMapper objectMapper) {
        FilterRegistrationBean<IdempotencyFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new IdempotencyFilter(idempotencyStore, objectMapper));
        registration.addUrlPatterns("/*");
        registration.setOrder(2);
        return registration;
    }
}
