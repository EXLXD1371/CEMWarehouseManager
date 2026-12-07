CREATE TABLE employee (
    id VARCHAR(32) COLLATE utf8mb4_bin PRIMARY KEY,
    name VARCHAR(80) NOT NULL,
    phone VARCHAR(32) UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    role VARCHAR(16) NOT NULL,
    can_operate BOOLEAN NOT NULL DEFAULT FALSE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    avatar VARCHAR(100),
    CONSTRAINT chk_role CHECK (role IN ('SUPER_ADMIN', 'ADMIN', 'USER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE warehouse (
    id VARCHAR(2) PRIMARY KEY,
    name VARCHAR(80) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE category (
    id VARCHAR(4) PRIMARY KEY,
    warehouse_id VARCHAR(2) NOT NULL,
    name VARCHAR(80) NOT NULL,
    hint VARCHAR(1000) NOT NULL,
    FOREIGN KEY (warehouse_id) REFERENCES warehouse(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE equipment (
    id VARCHAR(8) COLLATE utf8mb4_bin PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    category_id VARCHAR(4) NOT NULL,
    purchased_on DATE,
    remark VARCHAR(2000),
    archived BOOLEAN NOT NULL DEFAULT FALSE,
    FOREIGN KEY (category_id) REFERENCES category(id),
    CONSTRAINT chk_equipment_id CHECK (REGEXP_LIKE(id, '^[0-9]{8}$') AND LEFT(id, 4) = category_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE department (name VARCHAR(120) PRIMARY KEY) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT INTO department VALUES ('化工学院团委组织部'), ('化工学院团委宣传部'), ('化工学院团委科创部'),
    ('化工学院团委实践部'), ('个人借用'), ('化工学院传媒中心'), ('大煜书院');

CREATE TABLE borrower (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    student_id VARCHAR(32) NOT NULL UNIQUE,
    name VARCHAR(80) NOT NULL,
    phone VARCHAR(32) NOT NULL,
    department VARCHAR(120) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE loan_order (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    borrower_name VARCHAR(80) NOT NULL,
    borrower_student_id VARCHAR(32) NOT NULL,
    borrower_phone VARCHAR(32) NOT NULL,
    borrower_department VARCHAR(120) NOT NULL,
    borrowed_at DATETIME NOT NULL,
    expected_on DATE,
    created_at DATETIME NOT NULL,
    created_by VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    FOREIGN KEY (created_by) REFERENCES employee(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE loan_item (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    equipment_id VARCHAR(8) COLLATE utf8mb4_bin NOT NULL,
    checked_out_at DATETIME,
    checked_out_by VARCHAR(32) COLLATE utf8mb4_bin,
    returned_at DATETIME,
    returned_by VARCHAR(32) COLLATE utf8mb4_bin,
    active_equipment VARCHAR(8) COLLATE utf8mb4_bin GENERATED ALWAYS AS
        (CASE WHEN checked_out_at IS NOT NULL AND returned_at IS NULL THEN equipment_id ELSE NULL END) STORED,
    UNIQUE KEY uq_active_equipment (active_equipment),
    UNIQUE KEY uq_order_equipment (order_id, equipment_id),
    FOREIGN KEY (order_id) REFERENCES loan_order(id),
    FOREIGN KEY (equipment_id) REFERENCES equipment(id),
    FOREIGN KEY (checked_out_by) REFERENCES employee(id),
    FOREIGN KEY (returned_by) REFERENCES employee(id),
    CONSTRAINT chk_return CHECK (returned_at IS NULL OR checked_out_at IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Historical records intentionally have no equipment/employee FK: missing references must survive.
CREATE TABLE legacy_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    source VARCHAR(120) NOT NULL,
    source_id VARCHAR(64) NOT NULL,
    batch_id VARCHAR(36) NOT NULL,
    raw_json LONGTEXT NOT NULL,
    equipment_original VARCHAR(64),
    equipment_mapped VARCHAR(8),
    employee_original VARCHAR(64),
    employee_mapped VARCHAR(32),
    quantity DECIMAL(20,4),
    operation_time VARCHAR(80),
    borrower_name VARCHAR(80),
    borrower_phone VARCHAR(32),
    remark TEXT,
    UNIQUE KEY uq_legacy_source (source, source_id),
    KEY idx_legacy_batch (batch_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
