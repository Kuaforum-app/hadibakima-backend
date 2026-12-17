package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.repository.CustomerMessageRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class CustomerMessageRepositoryTest {

    @Autowired
    private CustomerMessageRepository customerMessageRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void tabloBosBaslar() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM customer_messages", Integer.class);
        assertEquals(0, count);
    }

    @Test
    void olmayanKayitBulunmaz() {
        assertFalse(customerMessageRepository.existsByAppointmentIdAndType(999999L, "CONFIRMATION"));
        assertTrue(customerMessageRepository.findByWaMessageId("yok").isEmpty());
    }

    @Test
    void eskiKayitSilmeSifirDoner() {
        assertEquals(0, customerMessageRepository.deleteOlderThan(LocalDateTime.now()));
    }
}
