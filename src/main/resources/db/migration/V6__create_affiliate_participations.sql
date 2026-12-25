CREATE TABLE affiliate_participations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    publisher_id BIGINT NOT NULL,
    campaign_id BIGINT NOT NULL,
    tracking_code VARCHAR(255) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,

    PRIMARY KEY (id),
    CONSTRAINT uk_participation_publisher_campaign UNIQUE (publisher_id, campaign_id),
    CONSTRAINT uk_participation_tracking_code UNIQUE (tracking_code)
);
