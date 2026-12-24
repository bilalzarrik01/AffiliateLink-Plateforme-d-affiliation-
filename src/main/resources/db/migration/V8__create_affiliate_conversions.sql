CREATE TABLE affiliate_conversions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    click_id BINARY(16) NOT NULL,
    advertiser_id BIGINT NOT NULL,
    order_id VARCHAR(255) NOT NULL,
    type ENUM('REGISTRATION', 'SALE') NOT NULL,
    sale_amount DECIMAL(15,2),
    converted_at DATETIME(6) NOT NULL,

    PRIMARY KEY (id),
    CONSTRAINT fk_affiliate_conversion_click
        FOREIGN KEY (click_id) REFERENCES affiliate_clicks (id),
    CONSTRAINT uk_affiliate_conversion_advertiser_order
        UNIQUE (advertiser_id, order_id)
);
