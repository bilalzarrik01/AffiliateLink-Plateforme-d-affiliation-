ALTER TABLE profile_profiles
    ADD COLUMN security_version BIGINT NOT NULL DEFAULT 0;

CREATE TABLE profile_admins (
    id BIGINT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_admin_profile FOREIGN KEY (id) REFERENCES profile_profiles(id)
);

CREATE TABLE security_credentials (
    profile_id BIGINT NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    PRIMARY KEY (profile_id),
    CONSTRAINT fk_credentials_profile FOREIGN KEY (profile_id) REFERENCES profile_profiles(id)
);
