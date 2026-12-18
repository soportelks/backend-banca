package com.lksbaas.mx.v2.infrastructure.db;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "db.reconnect.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
