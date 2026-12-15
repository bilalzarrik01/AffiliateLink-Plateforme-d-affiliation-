CREATE TABLE affiliate_clicks (
    id BINARY(16) NOT NULL,
    participation_id BIGINT NOT NULL,
    ip_hash VARCHAR(64) NOT NULL,
    clicked_at DATETIME(6) NOT NULL,
    billable BOOLEAN NOT NULL,

    PRIMARY KEY (id),
    CONSTRAINT fk_affiliate_click_participation
        FOREIGN KEY (participation_id) REFERENCES affiliate_participations (id),
    INDEX idx_affiliate_click_billable (participation_id, ip_hash, billable, clicked_at)
);
