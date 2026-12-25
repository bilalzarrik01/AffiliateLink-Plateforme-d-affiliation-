CREATE TABLE affiliate_commissions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    campaign_id BIGINT NOT NULL,
    click_id BINARY(16),
    conversion_id BIGINT,
    amount DECIMAL(15,2) NOT NULL,
    status ENUM('EN_ATTENTE', 'VALIDEE', 'REFUSEE') NOT NULL,
    refusal_reason VARCHAR(255),
    PRIMARY KEY (id),
    FOREIGN KEY (campaign_id) REFERENCES offer_campaigns (id),
    FOREIGN KEY (click_id) REFERENCES affiliate_clicks (id),
    FOREIGN KEY (conversion_id) REFERENCES affiliate_conversions (id),
    UNIQUE (click_id),
    UNIQUE (conversion_id),
    CHECK ((click_id IS NULL) <> (conversion_id IS NULL)),
    CHECK (amount >= 0),
    INDEX idx_commission_campaign_status (campaign_id, status)
);

