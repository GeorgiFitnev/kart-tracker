CREATE DATABASE IF NOT EXISTS karttracker
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE karttracker;

CREATE TABLE IF NOT EXISTS entitlements (
    user_id VARCHAR(255) NOT NULL,
    plan VARCHAR(255),
    status VARCHAR(255),
    valid_from DATETIME(6),
    valid_until DATETIME(6),
    session_limit INT,
    sessions_used INT,
    source VARCHAR(16),
    note VARCHAR(500),
    PRIMARY KEY (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS race_sessions (
    id VARCHAR(255) NOT NULL,
    owner_id VARCHAR(255),
    name VARCHAR(255) NOT NULL,
    kart_number VARCHAR(255) NOT NULL,
    status VARCHAR(255) NOT NULL,
    timing_source VARCHAR(255) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    timing_url VARCHAR(500),
    timing_origin VARCHAR(255),
    started_at DATETIME(6),
    official_start_time TIME,
    finished_at DATETIME(6),
    PRIMARY KEY (id)
    ,INDEX idx_race_sessions_owner_status (owner_id, status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS timing_messages (
    id VARCHAR(64) NOT NULL,
    session_id VARCHAR(255) NOT NULL,
    provider_time VARCHAR(8),
    flag VARCHAR(32),
    kart_number VARCHAR(40),
    message_text VARCHAR(2000) NOT NULL,
    message_type VARCHAR(16) NOT NULL,
    lap_penalty_count INT NOT NULL,
    time_penalty_seconds INT NOT NULL,
    dismissed BOOLEAN NOT NULL,
    time_penalty_served BOOLEAN NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_timing_messages_session_created (session_id, created_at),
    CONSTRAINT fk_timing_messages_session FOREIGN KEY (session_id)
        REFERENCES race_sessions(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS laps (
    id BIGINT NOT NULL AUTO_INCREMENT,
    kart_number VARCHAR(255) NOT NULL,
    lap_number INT NOT NULL,
    lap_time_ms BIGINT NOT NULL,
    timestamp DATETIME(6) NOT NULL,
    source VARCHAR(255) NOT NULL,
    category_color VARCHAR(64),
    pit_lap BOOLEAN NOT NULL,
    pit_lap_auto_detected BOOLEAN NOT NULL DEFAULT FALSE,
    pit_lap_manually_set BOOLEAN NOT NULL DEFAULT FALSE,
    pit_lap_source VARCHAR(16),
    session_id VARCHAR(255) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_laps_session_kart_lap (session_id, kart_number, lap_number),
    CONSTRAINT uk_laps_session_kart_lap UNIQUE (session_id, kart_number, lap_number)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS pit_stops (
    id BIGINT NOT NULL AUTO_INCREMENT,
    kart_number VARCHAR(255) NOT NULL,
    session_id VARCHAR(255) NOT NULL,
    entry_lap_number INT NOT NULL,
    exit_lap_number INT,
    entry_time DATETIME(6) NOT NULL,
    exit_time DATETIME(6),
    notes VARCHAR(500),
    pre_pit_avg_ms BIGINT,
    post_pit_avg_ms BIGINT,
    pre_pit_lap_count INT,
    post_pit_lap_count INT,
    lane_name VARCHAR(40),
    stint_avg_lap_ms BIGINT,
    stint_lap_count INT,
    PRIMARY KEY (id),
    INDEX idx_pit_stops_session_kart_entry (session_id, kart_number, entry_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lane_settings (
    id BIGINT NOT NULL AUTO_INCREMENT,
    account_id VARCHAR(255),
    name VARCHAR(40) NOT NULL,
    sort_order INT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_lane_settings_owner_name UNIQUE (account_id, name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS accounts (
    id VARCHAR(255) NOT NULL,
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100),
    created_at DATETIME(6) NOT NULL,
    role VARCHAR(16) NOT NULL DEFAULT 'USER',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    last_login_at DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_accounts_email UNIQUE (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS auth_sessions (
    id VARCHAR(255) NOT NULL,
    account_id VARCHAR(255) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_auth_sessions_token UNIQUE (token_hash),
    INDEX idx_auth_sessions_expiry (expires_at),
    CONSTRAINT fk_auth_sessions_account FOREIGN KEY (account_id) REFERENCES accounts(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lane_karts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    kart_number VARCHAR(40) NOT NULL,
    session_id VARCHAR(255),
    account_id VARCHAR(255),
    lane_name VARCHAR(40) NOT NULL,
    last_team_name VARCHAR(120),
    last_transponder_number VARCHAR(40),
    available BOOLEAN NOT NULL,
    in_box BOOLEAN NOT NULL,
    queued_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_lane_karts_session_lane (session_id, lane_name),
    INDEX idx_lane_karts_tracking (session_id, kart_number),
    INDEX idx_lane_karts_account_queue (account_id, session_id, available, in_box)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lane_shares (
    session_id VARCHAR(255) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (session_id),
    CONSTRAINT uk_lane_shares_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_lane_shares_session FOREIGN KEY (session_id)
        REFERENCES race_sessions(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS race_setups (
    session_id VARCHAR(255) NOT NULL,
    duration_hours INT NOT NULL,
    blueprint_id VARCHAR(255) NOT NULL,
    category_overrides_json LONGTEXT NOT NULL,
    track_id VARCHAR(255),
    PRIMARY KEY (session_id),
    CONSTRAINT fk_race_setup_session FOREIGN KEY (session_id)
        REFERENCES race_sessions(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS adjusted_standings_settings (
    session_id VARCHAR(255) NOT NULL,
    pit_cost_mode VARCHAR(20) NOT NULL DEFAULT 'minimum',
    pit_cost_override_seconds INT,
    reference_lap_mode VARCHAR(20) NOT NULL DEFAULT 'field',
    manual_reference_lap_ms BIGINT,
    PRIMARY KEY (session_id),
    CONSTRAINT fk_adjusted_standings_settings_session FOREIGN KEY (session_id)
        REFERENCES race_sessions(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS race_setup_cleanup_outbox (
    id VARCHAR(36) NOT NULL,
    session_id VARCHAR(255) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    processed_at DATETIME(6),
    attempt_count INT NOT NULL DEFAULT 0,
    last_error VARCHAR(1000),
    PRIMARY KEY (id),
    INDEX idx_race_setup_cleanup_pending (processed_at, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
