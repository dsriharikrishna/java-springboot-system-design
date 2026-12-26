CREATE TABLE notification_logs (
    id UUID PRIMARY KEY,
    event_id VARCHAR(128) NOT NULL UNIQUE,
    topic VARCHAR(64) NOT NULL,
    message_key VARCHAR(128),
    payload TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
