package com.karttracker.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "timing_messages")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TimingMessage {

    @Id
    private String id;

    @Column(nullable = false)
    private String sessionId;

    @Column(length = 8)
    private String providerTime;

    @Column(length = 32)
    private String flag;

    @Column(length = 40)
    private String kartNumber;

    @Column(name = "message_text", nullable = false, length = 2000)
    private String text;

    @Enumerated(EnumType.STRING)
    @Column(name = "message_type", nullable = false, length = 16)
    private MessageType type;

    @Column(nullable = false)
    private int lapPenaltyCount;

    @Column(nullable = false)
    private int timePenaltySeconds;

    @Column(nullable = false)
    private boolean dismissed;

    @Column(nullable = false)
    private boolean timePenaltyServed;

    @Column(nullable = false)
    private Instant createdAt;

    public enum MessageType {
        INFO,
        PENALTY
    }
}
