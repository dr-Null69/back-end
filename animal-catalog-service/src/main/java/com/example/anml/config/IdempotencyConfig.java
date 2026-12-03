package com.example.anml.config;

import com.example.anml.idempotency.IdempotencyFilter;
import com.example.anml.idempotency.IdempotencyStore;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

@Configuration
public class IdempotencyConfig {

    @Bean
    public IdempotencyStore idempotencyStore() {
        return new IdempotencyStore();
    }

    @Bean
    public FilterRegistrationBean<IdempotencyFilter> idempotencyFilterRegistration(IdempotencyStore store) {
        FilterRegistrationBean<IdempotencyFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new IdempotencyFilter(store));
        registration.addUrlPatterns("/api/animals");
        registration.setOrder(Ordered.LOWEST_PRECEDENCE);
        return registration;
    }
}
