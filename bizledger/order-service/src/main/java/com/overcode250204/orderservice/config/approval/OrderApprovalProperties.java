package com.overcode250204.orderservice.config.approval;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Component
@ConfigurationProperties(prefix = "order.approval")
public class OrderApprovalProperties {
    private List<String> roleHierarchy = new ArrayList<>(List.of("STAFF", "MANAGER", "DIRECTOR", "OWNER"));
    private List<Tier> tiers = new ArrayList<>(List.of(new Tier(null, List.of("MANAGER"))));

    public List<String> getRoleHierarchy() { return roleHierarchy; }
    public void setRoleHierarchy(List<String> roleHierarchy) { this.roleHierarchy = roleHierarchy; }
    public List<Tier> getTiers() { return tiers; }
    public void setTiers(List<Tier> tiers) { this.tiers = tiers; }

    public static class Tier {
        private BigDecimal maximumAmount;
        private List<String> requiredRoles = new ArrayList<>();

        public Tier() { }
        public Tier(BigDecimal maximumAmount, List<String> requiredRoles) {
            this.maximumAmount = maximumAmount;
            this.requiredRoles = new ArrayList<>(requiredRoles);
        }
        public BigDecimal getMaximumAmount() { return maximumAmount; }
        public void setMaximumAmount(BigDecimal maximumAmount) { this.maximumAmount = maximumAmount; }
        public List<String> getRequiredRoles() { return requiredRoles; }
        public void setRequiredRoles(List<String> requiredRoles) { this.requiredRoles = requiredRoles; }
    }
}
