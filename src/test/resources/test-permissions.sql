-- api_permissions for the tests that start the whole gateway, as in a real environment.
CREATE TABLE api_permissions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    permission_name VARCHAR(100) NOT NULL,
    http_method VARCHAR(10) NOT NULL,
    uri_pattern VARCHAR(255) NOT NULL,
    description VARCHAR(255),
    resource_category VARCHAR(100),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
INSERT INTO api_permissions (permission_name, http_method, uri_pattern) VALUES ('USER_READ', 'GET', '/api/users/**');
