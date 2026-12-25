package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.request.CardCheckoutRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.CardCheckoutResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.CardSubscriptionResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** İşletme sahibinin kart aboneliği uçları. */
@RestController
@RequestMapping("/api/owner/card-subscription")
public class CardSubscriptionController {

    private final CardSubscriptionService service;

    public CardSubscriptionController(CardSubscriptionService service) {
        this.service = service;
    }

    @GetMapping
    public CardSubscriptionResponse get(@AuthenticationPrincipal CustomUserDetails user) {
        return service.get(user);
    }

    @PostMapping("/checkout")
    public CardCheckoutResponse checkout(@AuthenticationPrincipal CustomUserDetails user,
                                         @Valid @RequestBody CardCheckoutRequest request) {
        return service.checkout(user, request);
    }

    @PostMapping("/card")
    public CardCheckoutResponse changeCard(@AuthenticationPrincipal CustomUserDetails user) {
        return service.changeCard(user);
    }

    @DeleteMapping
    public ResponseEntity<Void> cancel(@AuthenticationPrincipal CustomUserDetails user) {
        service.cancel(user);
        return ResponseEntity.noContent().build();
    }
}
