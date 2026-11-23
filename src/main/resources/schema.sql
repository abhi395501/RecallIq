CREATE TABLE IF NOT EXISTS recalliq_workspace (
    id UUID PRIMARY KEY,
    role VARCHAR(16) NOT NULL CHECK (role IN ('ADMIN', 'PUBLIC')),
    last_activity TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO recalliq_workspace (id, role, last_activity)
VALUES (
    '00000000-0000-0000-0000-000000000001',
    'ADMIN',
    CURRENT_TIMESTAMP
)
ON CONFLICT (id) DO UPDATE SET role = 'ADMIN';

CREATE TABLE IF NOT EXISTS recalliq_workspace_session (
    token_hash VARCHAR(64) PRIMARY KEY,
    workspace_id UUID NOT NULL
        REFERENCES recalliq_workspace(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS recalliq_rate_limit_bucket (
    bucket_key VARCHAR(128) PRIMARY KEY,
    window_started_at TIMESTAMPTZ NOT NULL,
    request_count INTEGER NOT NULL CHECK (request_count > 0)
);

CREATE INDEX IF NOT EXISTS recalliq_rate_limit_window_idx
    ON recalliq_rate_limit_bucket (window_started_at);

CREATE TABLE IF NOT EXISTS knowledge_document (
    id UUID PRIMARY KEY,
    filename VARCHAR(255) NOT NULL,
    content_type VARCHAR(100),
    size_bytes BIGINT NOT NULL,
    chunk_count INTEGER NOT NULL,
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    workspace_id UUID NOT NULL DEFAULT
        '00000000-0000-0000-0000-000000000001'
        REFERENCES recalliq_workspace(id)
);

ALTER TABLE knowledge_document
    ADD COLUMN IF NOT EXISTS workspace_id UUID NOT NULL DEFAULT
    '00000000-0000-0000-0000-000000000001';

ALTER TABLE knowledge_document
    ALTER COLUMN workspace_id SET DEFAULT
    '00000000-0000-0000-0000-000000000001';

UPDATE knowledge_document
SET workspace_id = '00000000-0000-0000-0000-000000000001'
WHERE workspace_id IS NULL;

ALTER TABLE knowledge_document
    ALTER COLUMN workspace_id SET NOT NULL;

CREATE INDEX IF NOT EXISTS knowledge_document_workspace_uploaded_idx
    ON knowledge_document (workspace_id, uploaded_at DESC);

CREATE INDEX IF NOT EXISTS recalliq_workspace_activity_idx
    ON recalliq_workspace (role, last_activity);
