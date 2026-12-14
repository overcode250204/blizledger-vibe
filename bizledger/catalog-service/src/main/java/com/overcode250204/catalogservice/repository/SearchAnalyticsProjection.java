package com.overcode250204.catalogservice.repository;

public interface SearchAnalyticsProjection {
    String getQuery();
    Long getHits();
    Long getResults();
    Long getZeroResultHits();
}
