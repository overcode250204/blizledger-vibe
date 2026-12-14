package com.overcode250204.paymentservice.exception;

import com.overcode250204.common.exception.ResourceNotFoundException;

import java.util.UUID;

public class SubscriptionNotFoundException extends ResourceNotFoundException {
    public SubscriptionNotFoundException(UUID subscriptionId) {
        super(PaymentErrorCode.SUBSCRIPTION_NOT_FOUND, "Subscription not found: " + subscriptionId);
    }
}
