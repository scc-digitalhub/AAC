CREATE TABLE
    IF NOT EXISTS oauth_approvals (
        clientId varchar(255) DEFAULT NULL,
        expiresAt datetime DEFAULT NULL,
        lastModifiedAt datetime DEFAULT NULL,
        scope varchar(255) DEFAULT NULL,
        status varchar(255) DEFAULT NULL,
        userId varchar(255) DEFAULT NULL
    );

CREATE TABLE
    IF NOT EXISTS oauth_code (
        code VARCHAR(256),
        client_id VARCHAR(256),
        expiresAt TIMESTAMP,
        authentication BLOB
    );

CREATE TABLE
    IF NOT EXISTS oauth_access_token (
        token_id VARCHAR(256),
        token BLOB,
        authentication_id VARCHAR(256),
        subject_id VARCHAR(256),
        client_id VARCHAR(256),
        issued_at datetime DEFAULT NULL,
        expires_at datetime DEFAULT NULL,        
        authentication BLOB,
        refresh_token VARCHAR(256)
    );

CREATE TABLE
    IF NOT EXISTS oauth_refresh_token (
        token_id VARCHAR(64) NOT NULL PRIMARY KEY,
        token BLOB NOT NULL,
        authentication_id VARCHAR(256),
        subject_id VARCHAR(256),
        client_id VARCHAR(256),
        issued_at datetime DEFAULT NULL,
        expires_at datetime DEFAULT NULL,
        authentication BLOB NOT NULL
    );