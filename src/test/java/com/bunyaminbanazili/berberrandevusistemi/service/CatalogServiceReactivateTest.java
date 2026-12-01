package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceAlreadyExistsException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CatalogServiceReactivateTest {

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
    void create_whenInactiveServiceExists_reactivatesAndDoesNotSaveNew() {
        SaloonService inactiveService = new SaloonService();
        inactiveService.setId(5L);
        inactiveService.setBusiness(business);
        inactiveService.setName("Saç Kesimi");
        inactiveService.setActive(false);
        inactiveService.setPrice(new BigDecimal("100.00"));
        inactiveService.setDurationMinutes(30);
        inactiveService.setSortOrder(0);

        when(businessRepository.findById(10L)).thenReturn(Optional.of(business));
        when(serviceRepository.findByBusinessIdAndNameIgnoreCase(10L, "Saç Kesimi")).thenReturn(Optional.of(inactiveService));
        when(staffRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(10L)).thenReturn(List.of(activeStaff));
        when(mapper.toService(any(SaloonService.class))).thenAnswer(inv -> {
            SaloonService s = inv.getArgument(0);
            ServiceResponse resp = new ServiceResponse(s.getId(), s.getName(), s.getDescription(), s.getPrice(), s.getDurationMinutes(), s.isActive(), s.getSortOrder(), List.of(), s.getImageUrl());
            return resp;
        });

        ServiceRequest request = new ServiceRequest("Saç Kesimi", "Yeni açıklama", new BigDecimal("150.00"), 45, 1, null, null, null);
        ServiceResponse response = catalogService.create(user, request);

        verify(serviceRepository, never()).save(any(SaloonService.class));
        assertThat(inactiveService.isActive()).isTrue();
        assertThat(inactiveService.getPrice()).isEqualByComparingTo("150.00");
        assertThat(inactiveService.getDurationMinutes()).isEqualTo(45);
        assertThat(inactiveService.getDescription()).isEqualTo("Yeni açıklama");
        assertThat(inactiveService.getSortOrder()).isEqualTo(1);
        assertThat(activeStaff.getServices()).contains(inactiveService);
        assertThat(response.name()).isEqualTo("Saç Kesimi");
    }

    @Test
    void create_whenActiveServiceExists_throwsResourceAlreadyExistsException() {
        SaloonService activeService = new SaloonService();
        activeService.setId(5L);
        activeService.setBusiness(business);
        activeService.setName("Saç Kesimi");
        activeService.setActive(true);

        when(businessRepository.findById(10L)).thenReturn(Optional.of(business));
        when(serviceRepository.findByBusinessIdAndNameIgnoreCase(10L, "Saç Kesimi")).thenReturn(Optional.of(activeService));

        ServiceRequest request = new ServiceRequest("Saç Kesimi", "Açıklama", new BigDecimal("100.00"), 30, 0, null, null, null);

        assertThatThrownBy(() -> catalogService.create(user, request))
                .isInstanceOf(ResourceAlreadyExistsException.class);

        verify(serviceRepository, never()).save(any(SaloonService.class));
    }

    @Test
    void create_whenNoExistingService_savesNewService() {
        SaloonService newService = new SaloonService();
        newService.setId(7L);
        newService.setBusiness(business);
        newService.setName("Yeni Hizmet");
        newService.setActive(true);
        newService.setPrice(new BigDecimal("200.00"));
        newService.setDurationMinutes(60);
        newService.setSortOrder(2);

        when(businessRepository.findById(10L)).thenReturn(Optional.of(business));
        when(serviceRepository.findByBusinessIdAndNameIgnoreCase(10L, "Yeni Hizmet")).thenReturn(Optional.empty());
        when(serviceRepository.save(any(SaloonService.class))).thenReturn(newService);
        when(staffRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(10L)).thenReturn(List.of(activeStaff));
        when(mapper.toService(any(SaloonService.class))).thenAnswer(inv -> {
            SaloonService s = inv.getArgument(0);
            return new ServiceResponse(s.getId(), s.getName(), s.getDescription(), s.getPrice(), s.getDurationMinutes(), s.isActive(), s.getSortOrder(), List.of(), s.getImageUrl());
        });

        ServiceRequest request = new ServiceRequest("Yeni Hizmet", "Açıklama", new BigDecimal("200.00"), 60, 2, null, null, null);
        ServiceResponse response = catalogService.create(user, request);

        ArgumentCaptor<SaloonService> captor = ArgumentCaptor.forClass(SaloonService.class);
        verify(serviceRepository).save(captor.capture());
        SaloonService saved = captor.getValue();
        assertThat(saved.getName()).isEqualTo("Yeni Hizmet");
        assertThat(saved.getPrice()).isEqualByComparingTo("200.00");
        assertThat(saved.getDurationMinutes()).isEqualTo(60);
        assertThat(saved.isActive()).isTrue();
        assertThat(activeStaff.getServices()).contains(newService);
        assertThat(response.name()).isEqualTo("Yeni Hizmet");
    }
}
