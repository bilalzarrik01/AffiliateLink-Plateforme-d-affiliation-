CREATE TABLE affiliate_clicks (
    id UUID NOT NULL,
    participation_id BIGINT NOT NULL,
    ip_hash VARCHAR(64) NOT NULL,
    clicked_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    billable BOOLEAN NOT NULL,

    PRIMARY KEY (id),
    CONSTRAINT fk_affiliate_click_participation
        FOREIGN KEY (participation_id) REFERENCES affiliate_participations (id)
);

CREATE INDEX idx_affiliate_click_billable ON affiliate_clicks (participation_id, ip_hash, billable, clicked_at);
