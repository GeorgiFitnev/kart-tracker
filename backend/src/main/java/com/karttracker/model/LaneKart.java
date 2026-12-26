package com.karttracker.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "lane_karts")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LaneKart {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "kart_number", nullable = false, length = 40)
    private String trackingKey;

    @Column(name = "session_id")
    private String sessionId;

    @Column(name = "account_id")
    private String accountId;

    @Column(nullable = false, length = 40)
    private String laneName;

    @Column(length = 120)
    private String lastTeamName;

    @Column(length = 40)
    private String lastTransponderNumber;

    @Column(nullable = false)
    private boolean available;

    @Column(nullable = false)
    private boolean inBox;

    @Column(nullable = false)
    private Instant queuedAt;
}
