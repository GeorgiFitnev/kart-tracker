package com.karttracker.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "lane_shares", uniqueConstraints =
        @UniqueConstraint(name = "uk_lane_shares_token_hash", columnNames = "token_hash"))
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LaneShare {

    @Id
    @Column(name = "session_id", nullable = false)
    private String sessionId;

    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
