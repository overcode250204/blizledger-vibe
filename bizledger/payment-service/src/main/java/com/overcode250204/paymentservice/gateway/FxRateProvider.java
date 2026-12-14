package com.overcode250204.paymentservice.gateway;

import com.overcode250204.paymentservice.dto.FxRateSnapshot;

import java.util.UUID;

/** Supplies normalized live FX quotes from a configured provider. */
public interface FxRateProvider {
    FxRateSnapshot getRates(UUID tenantId, String baseCurrency);
}
