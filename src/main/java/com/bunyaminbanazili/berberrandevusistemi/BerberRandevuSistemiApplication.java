package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.WhatsAppProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import com.bunyaminbanazili.berberrandevusistemi.billing.iyzico.IyzicoPlans;
import com.bunyaminbanazili.berberrandevusistemi.billing.iyzico.IyzicoProperties;
import com.bunyaminbanazili.berberrandevusistemi.social.SocialProperties;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableConfigurationProperties({AppProperties.class, SocialProperties.class, WhatsAppProperties.class, IyzicoProperties.class, IyzicoPlans.class})
@EnableScheduling
@EnableAsync
public class BerberRandevuSistemiApplication {

    public static void main(String[] args) {
        SpringApplication.run(BerberRandevuSistemiApplication.class, args);
    }
}
