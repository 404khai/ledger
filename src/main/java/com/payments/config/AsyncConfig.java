package com.payments.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class AsyncConfig {
    // Scheduling is enabled here for idempotency-key cleanup and later async work.
}
