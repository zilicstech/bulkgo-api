package com.bulkorder.api.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "tenant_rate", schema = "public")
@IdClass(TenantRateEntity.Key.class)
public class TenantRateEntity {
    @Id
    private String tenantId;
    @Id
    private String marketplace;
    private BigDecimal pricePerOrder;

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getMarketplace() { return marketplace; }
    public void setMarketplace(String marketplace) { this.marketplace = marketplace; }
    public BigDecimal getPricePerOrder() { return pricePerOrder; }
    public void setPricePerOrder(BigDecimal pricePerOrder) { this.pricePerOrder = pricePerOrder; }

    public static class Key implements Serializable {
        private String tenantId;
        private String marketplace;

        public Key() {
        }

        public Key(String tenantId, String marketplace) {
            this.tenantId = tenantId;
            this.marketplace = marketplace;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Key key)) return false;
            return Objects.equals(tenantId, key.tenantId) && Objects.equals(marketplace, key.marketplace);
        }

        @Override
        public int hashCode() {
            return Objects.hash(tenantId, marketplace);
        }
    }
}
