package com.agendai.business;

import com.agendai.business.BusinessEnums.Category;
import com.agendai.business.BusinessEnums.Status;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "businesses")
public class Business {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, columnDefinition = "citext")
    private String slug;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 2000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Category category;

    @Column(length = 20)
    private String phone;

    @Column(name = "address_street", length = 160)
    private String addressStreet;

    @Column(name = "address_number", length = 20)
    private String addressNumber;

    @Column(name = "address_extra", length = 80)
    private String addressExtra;

    @Column(length = 80)
    private String district;

    @Column(length = 80)
    private String city;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 2)
    private String state;

    @Column(name = "postal_code", length = 9)
    private String postalCode;

    @Column(nullable = false, length = 64)
    private String timezone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected Business() {}

    public Business(String slug, BusinessData data, Instant now) {
        this.slug = slug;
        this.status = Status.ACTIVE;
        this.createdAt = now;
        apply(data, now);
    }

    /** Dados editáveis pelo administrador (allowlist explícita de campos). */
    public record BusinessData(String name, String description, Category category, String phone,
                               String addressStreet, String addressNumber, String addressExtra, String district,
                               String city, String state, String postalCode, String timezone) {}

    public void apply(BusinessData d, Instant now) {
        this.name = d.name();
        this.description = d.description();
        this.category = d.category();
        this.phone = d.phone();
        this.addressStreet = d.addressStreet();
        this.addressNumber = d.addressNumber();
        this.addressExtra = d.addressExtra();
        this.district = d.district();
        this.city = d.city();
        this.state = d.state();
        this.postalCode = d.postalCode();
        this.timezone = d.timezone();
        this.updatedAt = now;
    }

    public void changeSlug(String slug, Instant now) {
        this.slug = slug;
        this.updatedAt = now;
    }

    public void changeStatus(Status status, Instant now) {
        this.status = status;
        this.updatedAt = now;
    }

    public ZoneId zoneId() {
        return ZoneId.of(timezone);
    }

    public UUID getId() { return id; }
    public String getSlug() { return slug; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public Category getCategory() { return category; }
    public String getPhone() { return phone; }
    public String getAddressStreet() { return addressStreet; }
    public String getAddressNumber() { return addressNumber; }
    public String getAddressExtra() { return addressExtra; }
    public String getDistrict() { return district; }
    public String getCity() { return city; }
    public String getState() { return state; }
    public String getPostalCode() { return postalCode; }
    public String getTimezone() { return timezone; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public long getVersion() { return version; }
}
