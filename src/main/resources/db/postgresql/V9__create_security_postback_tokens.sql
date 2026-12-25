CREATE TABLE security_postback_tokens (
    jti CHAR(36) NOT NULL,
    advertiser_id BIGINT NOT NULL,
    expires_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    PRIMARY KEY (jti)
);
