package com.overcode250204.catalogservice.exception;

import com.overcode250204.common.exception.DuplicateResourceException;

public class PricingTierAlreadyExistsException extends DuplicateResourceException {
    public PricingTierAlreadyExistsException(int minQuantity) {
        super(CatalogErrorCode.PRICING_TIER_ALREADY_EXISTS,
                "A pricing tier already exists for minimum quantity " + minQuantity);
    }
}
