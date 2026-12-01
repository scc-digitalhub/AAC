CREATE TABLE
    IF NOT EXISTS oauth_approvals (
        clientId varchar(255) DEFAULT NULL,
        expiresAt datetime DEFAULT NULL,
        lastModifiedAt datetime DEFAULT NULL,
        scope varchar(255) DEFAULT NULL,
        status varchar(255) DEFAULT NULL,
        userId varchar(255) DEFAULT NULL
    ) ENGINE = InnoDB ROW_FORMAT = DYNAMIC;

CREATE TABLE
    IF NOT EXISTS oauth_code (
        code VARCHAR(256),
        client_id VARCHAR(256),
        expiresAt TIMESTAMP,
        authentication BLOB
    ) ENGINE = InnoDB ROW_FORMAT = DYNAMIC;

CREATE TABLE
    IF NOT EXISTS oauth_access_token (
        token_id VARCHAR(256),
        token BLOB,
        authentication_id VARCHAR(256),
        subject_id VARCHAR(256),
        client_id VARCHAR(256),
        issuet_at datetime DEFAULT NULL,
        expires_at datetime DEFAULT NULL,
        authentication BLOB,
        refresh_token VARCHAR(256)
    ) ENGINE = InnoDB ROW_FORMAT = DYNAMIC;

CREATE TABLE
    IF NOT EXISTS oauth_refresh_token (
        token_id VARCHAR(64) NOT NULL PRIMARY KEY,
        token BLOB NOT NULL,
        authentication_id VARCHAR(256),
        subject_id VARCHAR(256),
        client_id VARCHAR(256),
        issuet_at datetime DEFAULT NULL,
        expires_at datetime DEFAULT NULL,                
        authentication BLOB NOT NULL
    ) ENGINE = InnoDB ROW_FORMAT = DYNAMIC;

CREATE INDEX oauth_access_token_token_id_index ON oauth_access_token (token_id);
CREATE INDEX oauth_access_token_token_subject_index ON oauth_access_token (subject_id);
CREATE INDEX oauth_access_token_token_client_index ON oauth_access_token (client_id);
CREATE INDEX oauth_access_token_token_refresh_token_index ON oauth_access_token (refresh_token);

CREATE INDEX oauth_refresh_token_token_id_index ON oauth_refresh_token (token_id);
CREATE INDEX oauth_refresh_token_token_subject_index ON oauth_refresh_token (subject_id);
CREATE INDEX oauth_refresh_token_token_client_index ON oauth_refresh_token (client_id);