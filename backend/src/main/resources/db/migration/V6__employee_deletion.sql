-- Keep employee rows and identifiers so loan history retains its original operators.
ALTER TABLE employee ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT FALSE;
