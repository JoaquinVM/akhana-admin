package com.akhana.akhana_admin.controller;

import com.akhana.akhana_admin.dto.CustomerReturnRequest;
import com.akhana.akhana_admin.dto.CustomerReturnResponse;
import com.akhana.akhana_admin.dto.VoidFinancialTransactionRequest;
import com.akhana.akhana_admin.model.User;
import com.akhana.akhana_admin.service.CustomerReturnService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** INV-13: customer returns, from the POS screen and with its permission (P-33). */
@RestController
@PreAuthorize("hasAuthority('POS')")
@RequestMapping("/api/customer-returns")
@RequiredArgsConstructor
public class CustomerReturnController {

    private final CustomerReturnService customerReturnService;

    @PostMapping
    public ResponseEntity<CustomerReturnResponse> registerReturn(@Valid @RequestBody CustomerReturnRequest request,
                                                                 Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(customerReturnService.registerReturn(request, extractUsername(authentication)));
    }

    @GetMapping("/session/{sessionId}")
    public ResponseEntity<List<CustomerReturnResponse>> getSessionReturns(@PathVariable UUID sessionId) {
        return ResponseEntity.ok(customerReturnService.getSessionReturns(sessionId));
    }

    @PostMapping("/{id}/void")
    public ResponseEntity<CustomerReturnResponse> voidReturn(@PathVariable UUID id,
                                                             @Valid @RequestBody VoidFinancialTransactionRequest request,
                                                             Authentication authentication) {
        return ResponseEntity.ok(customerReturnService.voidReturn(id, request, extractUsername(authentication)));
    }

    private String extractUsername(Authentication authentication) {
        if (authentication == null) {
            return "admin";
        }
        if (authentication.getPrincipal() instanceof User user) {
            return user.getUsername();
        }
        return authentication.getName();
    }
}
