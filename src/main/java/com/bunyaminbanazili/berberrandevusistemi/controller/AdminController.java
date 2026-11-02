package com.bunyaminbanazili.berberrandevusistemi.controller;

import com.bunyaminbanazili.berberrandevusistemi.request.CreateBusinessRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateSubscriptionRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.AdminBusinessResponse;
import com.bunyaminbanazili.berberrandevusistemi.service.AdminService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Platform yöneticisi: abonelik satılan işletmeleri açar, yeniler, durdurur. */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/businesses")
    public List<AdminBusinessResponse> businesses() {
        return adminService.list();
    }

    @PostMapping("/businesses")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminBusinessResponse create(@Valid @RequestBody CreateBusinessRequest request) {
        return adminService.create(request);
    }

    @PatchMapping("/businesses/{id}")
    public AdminBusinessResponse update(@PathVariable Long id, @Valid @RequestBody UpdateSubscriptionRequest request) {
        return adminService.update(id, request);
    }
}
