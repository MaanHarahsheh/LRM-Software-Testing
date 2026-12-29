CREATE DATABASE IF NOT EXISTS laboratories;
USE laboratories;
-- Registration and administrator management share these lists.
CREATE TABLE IF NOT EXISTS faculties (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(150) NOT NULL UNIQUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS departments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    faculty_id BIGINT NOT NULL,
    name VARCHAR(150) NOT NULL,
    UNIQUE (faculty_id, name),

    FOREIGN KEY (faculty_id) REFERENCES faculties(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- A user's department determines their faculty. Unique keys protect concurrent registrations.
CREATE TABLE IF NOT EXISTS users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    full_name VARCHAR(150) NOT NULL,
    email VARCHAR(254) NOT NULL UNIQUE,
    university_id VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    department_id BIGINT NOT NULL,
    role VARCHAR(32) NOT NULL DEFAULT 'Student',
    requested_role VARCHAR(32) DEFAULT NULL,
    approval_status ENUM('PENDING','APPROVED','DECLINED') NOT NULL DEFAULT 'APPROVED',
    blocked BOOLEAN NOT NULL DEFAULT FALSE,
    -- Blocking or changing a role increments this value to revoke existing sessions.
    session_version BIGINT NOT NULL DEFAULT 0,
    FOREIGN KEY (department_id) REFERENCES departments(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Resources and maintenance
CREATE TABLE IF NOT EXISTS resource_categories (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL UNIQUE,
    CHECK (CHAR_LENGTH(TRIM(name)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Only a system administrator grants these permissions. Profile edits cannot grant access.
CREATE TABLE IF NOT EXISTS resource_admins (
    user_id BIGINT NOT NULL,
    department_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, department_id),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (department_id) REFERENCES departments(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS resources (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    department_id BIGINT NOT NULL,
    category_id BIGINT NOT NULL,
    name VARCHAR(150) NOT NULL,
    description TEXT NOT NULL,
    location VARCHAR(150) NOT NULL,
    type VARCHAR(40) NOT NULL,
    capacity INT,
    opens_at TIME NOT NULL,
    closes_at TIME NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'Available',
    image MEDIUMBLOB,
    image_type VARCHAR(20),
    lab_number VARCHAR(150), supervisor VARCHAR(150), workstations INT, activities TEXT,
    specifications TEXT, software TEXT, operating_system VARCHAR(150),
    equipment_model VARCHAR(150), serial_number VARCHAR(150) UNIQUE, instructions TEXT, training TEXT,
    room_number VARCHAR(150), facilities TEXT,
    FOREIGN KEY (department_id) REFERENCES departments(id),
    FOREIGN KEY (category_id) REFERENCES resource_categories(id),
    INDEX resource_lookup (department_id, status, type),
    INDEX resource_name (name),
    INDEX resource_type (type, capacity),
    CHECK (opens_at >= '00:00' AND opens_at < closes_at AND closes_at < '24:00'),
    CHECK (capacity IS NULL OR capacity > 0),
    CHECK (status IN ('Available', 'Unavailable', 'Inactive')),
    CHECK (OCTET_LENGTH(image) <= 5242880),
    CHECK ((image IS NULL AND image_type IS NULL) OR
           (image IS NOT NULL AND image_type IS NOT NULL AND image_type IN ('image/png','image/jpeg'))),
    CHECK (CASE type
        WHEN 'Laboratory' THEN lab_number IS NOT NULL AND supervisor IS NOT NULL
            AND workstations IS NOT NULL AND workstations >= 0 AND activities IS NOT NULL
        WHEN 'Computer workstation' THEN specifications IS NOT NULL AND software IS NOT NULL
            AND operating_system IS NOT NULL
        WHEN 'Scientific equipment' THEN equipment_model IS NOT NULL AND serial_number IS NOT NULL
            AND instructions IS NOT NULL AND training IS NOT NULL
        WHEN 'Meeting room' THEN room_number IS NOT NULL AND capacity IS NOT NULL AND facilities IS NOT NULL
        ELSE FALSE END = 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- S4 can write scheduled periods here. Never overwrite this table on a status change.
CREATE TABLE IF NOT EXISTS resource_maintenance (
    resource_id BIGINT NOT NULL,
    starts_at DATETIME NOT NULL,
    ends_at DATETIME NOT NULL,
    PRIMARY KEY (resource_id, starts_at),
    FOREIGN KEY (resource_id) REFERENCES resources(id),
    CHECK (starts_at < ends_at)
) ENGINE=InnoDB;

CREATE OR REPLACE VIEW resource_catalog AS
SELECT r.*,
    CASE WHEN EXISTS (SELECT 1 FROM resource_maintenance m
                      WHERE m.resource_id = r.id AND m.starts_at <= NOW() AND NOW() < m.ends_at)
         THEN 'Under Maintenance' ELSE r.status END AS effective_status
FROM resources r;

-- Reservations and approval history
CREATE TABLE IF NOT EXISTS reservations (
    reservation_id INT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    resource_id BIGINT NOT NULL,
    reservation_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    purpose ENUM('RESEARCH', 'TEACHING', 'ACADEMIC') NULL,
    notes VARCHAR(500) NULL,
    status ENUM('PENDING_APPROVAL', 'APPROVED', 'REJECTED', 'CANCELLED', 'COMPLETED')
        NOT NULL DEFAULT 'PENDING_APPROVAL',
    rejection_reason VARCHAR(500) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    INDEX idx_reservations_resource_time (resource_id, reservation_date, start_time, end_time, status),
    INDEX idx_reservations_user_status (user_id, status, reservation_date),
    CONSTRAINT fk_res_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_res_resource FOREIGN KEY (resource_id)
        REFERENCES resources(id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT chk_res_time_range CHECK (end_time > start_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS reservation_approval_history (
    history_id INT AUTO_INCREMENT PRIMARY KEY,
    reservation_id INT NOT NULL,
    action_by BIGINT NOT NULL,
    old_status ENUM('PENDING_APPROVAL', 'APPROVED', 'REJECTED', 'CANCELLED', 'COMPLETED') NULL,
    new_status ENUM('PENDING_APPROVAL', 'APPROVED', 'REJECTED', 'CANCELLED', 'COMPLETED') NOT NULL,
    comment VARCHAR(500) NULL,
    action_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    INDEX idx_approval_history_res (reservation_id, action_at),
    CONSTRAINT fk_hist_reservation FOREIGN KEY (reservation_id)
        REFERENCES reservations(reservation_id) ON DELETE CASCADE,
    CONSTRAINT fk_hist_user FOREIGN KEY (action_by)
        REFERENCES users(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Sample registration options. Unique keys skip existing names on repeat runs.
INSERT IGNORE INTO faculties (name) VALUES ('Engineering'), ('Information Technology');

SET @engineering = (SELECT id FROM faculties WHERE name = 'Engineering');
SET @it = (SELECT id FROM faculties WHERE name = 'Information Technology');

INSERT IGNORE INTO departments (faculty_id, name) VALUES
    (@engineering, 'Computer Engineering'),
    (@engineering, 'Civil Engineering'),
    (@engineering, 'Electrical Engineering'),
    (@it, 'Computer Science'),
    (@it, 'Software Engineering'),
    (@it, 'Cybersecurity');


-- testing\
show tables;
select * from departments;
select * from faculties;
select * from users;

UPDATE users SET role = '', session_version = session_version + 1 WHERE email = '';

USE laboratories;