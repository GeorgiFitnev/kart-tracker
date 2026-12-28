CREATE TABLE IF NOT EXISTS karttracker_race_setup.race_setups (
    session_id VARCHAR(255) NOT NULL,
    duration_hours INT NOT NULL,
    blueprint_id VARCHAR(255) NOT NULL,
    category_overrides_json LONGTEXT NOT NULL,
    track_id VARCHAR(255),
    PRIMARY KEY (session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS karttracker_race_setup.schema_migrations (
    version VARCHAR(100) NOT NULL,
    applied_at DATETIME(6) NOT NULL,
    PRIMARY KEY (version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT IGNORE INTO karttracker_race_setup.race_setups (
    session_id, duration_hours, blueprint_id, category_overrides_json, track_id
)
SELECT legacy.session_id, legacy.duration_hours, legacy.blueprint_id,
       legacy.category_overrides_json, legacy.track_id
FROM karttracker.race_setups legacy
WHERE NOT EXISTS (
    SELECT 1
    FROM karttracker_race_setup.schema_migrations
    WHERE version = 'legacy-race-setups-v1'
);

INSERT IGNORE INTO karttracker_race_setup.schema_migrations (version, applied_at)
VALUES ('legacy-race-setups-v1', UTC_TIMESTAMP(6));
