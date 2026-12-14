package com.overcode250204.orderservice.service.impl;

import com.overcode250204.orderservice.config.approval.OrderApprovalProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

@Component
@RequiredArgsConstructor
public class OrderApprovalPolicy {
    private final OrderApprovalProperties properties;

    @PostConstruct
    void validateConfiguration() {
        List<String> hierarchy = normalizedHierarchy();
        if (hierarchy.isEmpty() || hierarchy.stream().distinct().count() != hierarchy.size()) {
            throw new IllegalStateException("order.approval.role-hierarchy must contain unique role names");
        }
        List<OrderApprovalProperties.Tier> tiers = properties.getTiers();
        if (tiers == null || tiers.isEmpty()) {
            throw new IllegalStateException("At least one order.approval.tiers entry is required");
        }
        BigDecimal previousMaximum = null;
        for (int index = 0; index < tiers.size(); index++) {
            OrderApprovalProperties.Tier tier = tiers.get(index);
            if (tier.getRequiredRoles() == null || tier.getRequiredRoles().isEmpty()) {
                throw new IllegalStateException("Each approval tier must require at least one approval role");
            }
            for (String role : tier.getRequiredRoles()) {
                if (!hierarchy.contains(normalize(role))) {
                    throw new IllegalStateException("Approval role is missing from order.approval.role-hierarchy: " + role);
                }
            }
            BigDecimal maximum = tier.getMaximumAmount();
            if (maximum == null) {
                if (index != tiers.size() - 1) {
                    throw new IllegalStateException("The unlimited order approval tier must be last");
                }
            } else {
                if (maximum.signum() <= 0 || (previousMaximum != null && maximum.compareTo(previousMaximum) <= 0)) {
                    throw new IllegalStateException("Approval tier maximum amounts must be positive and strictly increasing");
                }
                previousMaximum = maximum;
            }
        }
        if (tiers.get(tiers.size() - 1).getMaximumAmount() != null) {
            throw new IllegalStateException("The final order approval tier must have no maximum amount");
        }
    }

    public List<String> requiredRoles(BigDecimal amount) {
        return properties.getTiers().stream()
                .filter(tier -> tier.getMaximumAmount() == null || amount.compareTo(tier.getMaximumAmount()) <= 0)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No approval policy matches the order total"))
                .getRequiredRoles().stream().map(OrderApprovalPolicy::normalize).toList();
    }

    public String authorizeApproval(Collection<? extends GrantedAuthority> authorities, String requiredRole) {
        List<String> hierarchy = normalizedHierarchy();
        int requiredRank = hierarchy.indexOf(normalize(requiredRole));
        if (requiredRank < 0) throw new IllegalStateException("Stored order approval role is not configured");

        return authorities.stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority != null && authority.startsWith("ROLE_"))
                .map(authority -> normalize(authority.substring("ROLE_".length())))
                .filter(hierarchy::contains)
                .filter(role -> hierarchy.indexOf(role) >= requiredRank)
                .max((left, right) -> Integer.compare(hierarchy.indexOf(left), hierarchy.indexOf(right)))
                .orElseThrow(() -> new AccessDeniedException("The authenticated role cannot approve this order"));
    }

    private List<String> normalizedHierarchy() {
        return properties.getRoleHierarchy().stream().map(OrderApprovalPolicy::normalize).toList();
    }

    private static String normalize(String value) {
        if (value == null || !value.matches("[A-Za-z][A-Za-z0-9_:-]{0,63}")) {
            throw new IllegalStateException("Approval roles must be valid role identifiers");
        }
        return value.toUpperCase(Locale.ROOT);
    }
}
