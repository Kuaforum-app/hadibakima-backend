package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.SaloonServiceRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.ServiceRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.ServiceResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.service.MediaCleanupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ComboServiceTest {

    @Mock
    private SaloonServiceRepository serviceRepository;
    @Mock
    private BusinessRepository businessRepository;
    @Mock
    private StaffRepository staffRepository;
    @Mock
    private DtoMapper mapper;
    @Mock
    private MediaCleanupService mediaCleanup;

    private CatalogService catalogService;
    private CustomUserDetails user;
    private Business business;
    private Staff activeStaff;

    @BeforeEach
    void setUp() {
        catalogService = new CatalogService(serviceRepository, businessRepository, staffRepository, mapper, mediaCleanup);
        user = new CustomUserDetails(1L, 10L, "owner@test.com", "pass", CustomUserDetails.OWNER, true);
        business = new Business();
        business.setId(10L);
        activeStaff = new Staff();
        activeStaff.setId(100L);
        activeStaff.setActive(true);
        activeStaff.setServices(new java.util.HashSet<>());
    }

    @Test
    void update_setsIncludedIds() {
        SaloonService service = new SaloonService();
        service.setId(7L);
        service.setBusiness(business);
        service.setName("Kombo");
        service.setActive(true);
        service.setPrice(new BigDecimal("200.00"));
        service.setDurationMinutes(60);
        service.setSortOrder(0);
        service.setIncludedServiceIds(new java.util.HashSet<>());

        when(serviceRepository.findByIdAndBusinessId(7L, 10L)).thenReturn(Optional.of(service));
        when(serviceRepository.findByBusinessIdAndIdIn(eq(10L), any())).thenReturn(List.of(
                createService(1L), createService(2L)
        ));
        when(mapper.toService(any(SaloonService.class))).thenAnswer(inv -> {
            SaloonService s = inv.getArgument(0);
            return new ServiceResponse(s.getId(), s.getName(), s.getDescription(), s.getPrice(), s.getDurationMinutes(), s.isActive(), s.getSortOrder(), List.copyOf(s.getIncludedServiceIds()), s.getImageUrl());
        });

        ServiceRequest request = new ServiceRequest("Kombo", "Açıklama", new BigDecimal("200.00"), 60, 0, true, List.of(1L, 2L), null);
        ServiceResponse response = catalogService.update(user, 7L, request);

        assertThat(service.getIncludedServiceIds()).containsExactlyInAnyOrder(1L, 2L);
        assertThat(response.includesServiceIds()).containsExactlyInAnyOrder(1L, 2L);
    }

    @Test
    void update_rejectsSelf() {
        SaloonService service = new SaloonService();
        service.setId(7L);
        service.setBusiness(business);
        service.setName("Kombo");
        service.setActive(true);
        service.setPrice(new BigDecimal("200.00"));
        service.setDurationMinutes(60);
        service.setSortOrder(0);
        service.setIncludedServiceIds(new java.util.HashSet<>());

        when(serviceRepository.findByIdAndBusinessId(7L, 10L)).thenReturn(Optional.of(service));

        ServiceRequest request = new ServiceRequest("Kombo", "Açıklama", new BigDecimal("200.00"), 60, 0, true, List.of(7L), null);

        assertThatThrownBy(() -> catalogService.update(user, 7L, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Hizmet kendini içeremez");
    }

    @Test
    void update_rejectsForeignService() {
        SaloonService service = new SaloonService();
        service.setId(7L);
        service.setBusiness(business);
        service.setName("Kombo");
        service.setActive(true);
        service.setPrice(new BigDecimal("200.00"));
        service.setDurationMinutes(60);
        service.setSortOrder(0);
        service.setIncludedServiceIds(new java.util.HashSet<>());

        when(serviceRepository.findByIdAndBusinessId(7L, 10L)).thenReturn(Optional.of(service));
        when(serviceRepository.findByBusinessIdAndIdIn(eq(10L), any())).thenReturn(List.of(createService(1L)));

        ServiceRequest request = new ServiceRequest("Kombo", "Açıklama", new BigDecimal("200.00"), 60, 0, true, List.of(1L, 99L), null);

        assertThatThrownBy(() -> catalogService.update(user, 7L, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("İçerilen hizmetlerden biri bulunamadı");
    }

    private SaloonService createService(Long id) {
        SaloonService s = new SaloonService();
        s.setId(id);
        s.setBusiness(business);
        s.setName("Hizmet " + id);
        s.setActive(true);
        s.setPrice(new BigDecimal("100.00"));
        s.setDurationMinutes(30);
        s.setSortOrder(0);
        return s;
    }
}
