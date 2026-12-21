package com.bsoft.cdcconfig.largescreen.stats.config;

import com.bsoft.cdcconfig.largescreen.stats.kafka.consumer.KafkaStatsConsumerEngine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class StatsConfig {

    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }

    @Bean
    public KafkaStatsConsumerEngine.MonotonicClock monotonicClock() {
        return System::nanoTime;
    }
}
