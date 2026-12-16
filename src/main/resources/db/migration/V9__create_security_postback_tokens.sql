CREATE TABLE security_postback_tokens (
    jti CHAR(36) NOT NULL,
    advertiser_id BIGINT NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    PRIMARY KEY (jti)
);
