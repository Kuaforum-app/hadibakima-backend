package com.bunyaminbanazili.berberrandevusistemi.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * Tüm "şu an" hesapları bu saat üzerinden yapılır; sunucu hangi ülkede olursa olsun
 * müsait saatler Türkiye saatine göre hesaplanır.
 */
@Configuration
public class TimeConfig {

    @Bean
    public Clock clock(AppProperties props) {
        return Clock.system(ZoneId.of(props.timezone()));
    }
}
