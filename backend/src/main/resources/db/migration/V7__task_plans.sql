CREATE TABLE task_plan (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    starts_at DATETIME NOT NULL,
    location VARCHAR(200) NOT NULL,
    leader VARCHAR(80) NOT NULL,
    kinds VARCHAR(32) NOT NULL,
    asset_count INT NOT NULL,
    details LONGTEXT NOT NULL,
    created_at DATETIME NOT NULL,
    created_by VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    revision BIGINT NOT NULL,
    FOREIGN KEY (created_by) REFERENCES employee(id),
    CONSTRAINT chk_task_details CHECK (JSON_VALID(details))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
