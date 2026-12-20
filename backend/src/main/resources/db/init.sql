CREATE DATABASE IF NOT EXISTS karttracker
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE karttracker;

CREATE TABLE IF NOT EXISTS race_sessions (
    id VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    kart_number VARCHAR(255) NOT NULL,
    status VARCHAR(255) NOT NULL,
    timing_source VARCHAR(255) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    timing_url VARCHAR(500),
    timing_origin VARCHAR(255),
    started_at DATETIME(6),
    finished_at DATETIME(6),
    PRIMARY KEY (id)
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
    session_id VARCHAR(255) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_laps_session_kart_lap (session_id, kart_number, lap_number)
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
    name VARCHAR(40) NOT NULL,
    sort_order INT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_lane_settings_name UNIQUE (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
