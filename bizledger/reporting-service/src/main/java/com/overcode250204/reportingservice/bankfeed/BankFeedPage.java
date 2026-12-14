package com.overcode250204.reportingservice.bankfeed;

import java.util.List;

public record BankFeedPage(List<BankFeedTransaction> transactions, String nextCursor) {
    public BankFeedPage {
        transactions = transactions == null ? List.of() : List.copyOf(transactions);
    }
}
