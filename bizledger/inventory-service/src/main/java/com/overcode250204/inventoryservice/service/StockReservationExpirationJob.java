package com.overcode250204.inventoryservice.service;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StockReservationExpirationJob {

    private final IInventoryService inventoryService;

    @Scheduled(fixedDelayString = "${bizledger.inventory.reservation-expiration-poll-interval-ms:15000}")
    public void expireDueReservations() {
        inventoryService.expireReservations();
    }
}
