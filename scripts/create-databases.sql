-- Run manually with a database administrator against the intended server.
-- This file never modifies the old database. Use distinct app/test users and strong local passwords.
CREATE DATABASE IF NOT EXISTS warehouse_manager_v2 CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS warehouse_manager_test CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
-- Example grants (replace password placeholders locally; do not commit secrets):
-- CREATE USER 'warehouse_app'@'localhost' IDENTIFIED BY '<local-password>';
-- GRANT ALL ON warehouse_manager_v2.* TO 'warehouse_app'@'localhost';
-- CREATE USER 'warehouse_test'@'localhost' IDENTIFIED BY '<different-local-password>';
-- GRANT ALL ON warehouse_manager_test.* TO 'warehouse_test'@'localhost';
