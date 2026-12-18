# Esquema TimescaleDB para DTI Twin 3D (ALK-6800 + HDT-2500)
CREATE EXTENSION IF NOT EXISTS timescaledb;

CREATE TABLE IF NOT EXISTS equipments (
    unit TEXT NOT NULL,
    tag_dti TEXT NOT NULL,
    alias TEXT,
    type TEXT NOT NULL,
    lamina TEXT,
    zone TEXT NOT NULL,
    function TEXT,
    pos_x REAL DEFAULT 0,
    pos_y REAL DEFAULT 0,
    pos_z REAL DEFAULT 0,
    mqtt_topic TEXT,
    instruments TEXT,
    PRIMARY KEY (unit, tag_dti)
);

CREATE TABLE IF NOT EXISTS telemetry (
    tag TEXT NOT NULL,
    ts TIMESTAMPTZ NOT NULL,
    val DOUBLE PRECISION NOT NULL,
    unit TEXT NOT NULL,
    quality TEXT NOT NULL DEFAULT 'good',
    alarm BOOLEAN NOT NULL DEFAULT FALSE
);

SELECT create_hypertable('telemetry', 'ts', if_not_exists => TRUE);
CREATE INDEX IF NOT EXISTS idx_telemetry_tag_ts ON telemetry (tag, ts DESC);

-- Política de compresión a 7 días y retención a 30 días
ALTER TABLE telemetry SET (
    timescaledb.compress,
    timescaledb.compress_segmentby = 'tag'
);
SELECT add_compression_policy('telemetry', INTERVAL '7 days', if_not_exists => TRUE);
SELECT add_retention_policy('telemetry', INTERVAL '30 days', if_not_exists => TRUE);

CREATE TABLE IF NOT EXISTS alarms_log (
    id BIGSERIAL PRIMARY KEY,
    tag TEXT NOT NULL,
    equipment TEXT NOT NULL,
    priority TEXT NOT NULL DEFAULT 'MEDIA',
    activated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    rtn_at TIMESTAMPTZ,
    ack_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_alarms_active ON alarms_log (activated_at DESC) WHERE rtn_at IS NULL;
