package com.karttracker.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "lane_settings", uniqueConstraints =
        @UniqueConstraint(name = "uk_lane_settings_owner_name", columnNames = {"account_id", "name"}))
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LaneSetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 40)
    private String name;

    @Column(nullable = false)
    private Integer sortOrder;

    @Column(name = "account_id")
    private String accountId;
}
