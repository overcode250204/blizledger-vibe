package com.overcode250204.reportingservice.bankfeed;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Provider port. A bank adapter must authenticate its source and enforce tenant account ownership. */
public interface BankFeedProvider {
    String providerCode();

    BankFeedPage fetch(UUID tenantId, OffsetDateTime fromInclusive, String cursor);
}
