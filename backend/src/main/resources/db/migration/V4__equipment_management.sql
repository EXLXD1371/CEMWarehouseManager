ALTER TABLE equipment
    ADD COLUMN state VARCHAR(16) NOT NULL DEFAULT 'AVAILABLE',
    ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT chk_equipment_state CHECK (state IN ('AVAILABLE', 'DAMAGED', 'INTERNAL', 'BORROWED'));

-- Handover snapshots survive asset recoding, renaming and deletion.
ALTER TABLE loan_item
    ADD COLUMN equipment_code_snapshot VARCHAR(8) COLLATE utf8mb4_bin,
    ADD COLUMN equipment_name_snapshot VARCHAR(200);
UPDATE loan_item i JOIN equipment e ON e.id = i.equipment_id
SET i.equipment_code_snapshot = e.id, i.equipment_name_snapshot = e.name;
