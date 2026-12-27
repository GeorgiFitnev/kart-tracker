package com.karttracker.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "entitlements")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Entitlement {
    @Id
    @Column(name = "user_id")
    private String userId;
    private String plan;
    private String status;
    private Instant validFrom;
    private Instant validUntil;
    private Integer sessionLimit;
    private Integer sessionsUsed;
    @Enumerated(EnumType.STRING)
    private Source source;
    @Column(length = 500)
    private String note;
    public enum Source { MANUAL, PROVIDER }
}
