-- 聯絡表單的備註：ContactUsRequest 允許 2000 字，但 V1 的欄位只有 VARCHAR(255)，
-- 超過 255 字的留言在 MySQL/TiDB 會寫入失敗 (Data too long → 409)。表單也開放給一般顧客寫退換貨原因，所以放寬欄位。
-- 只放寬長度，既有資料不受影響；MySQL 8、TiDB 與 H2 (MODE=MySQL) 都支援 MODIFY COLUMN。
ALTER TABLE contact_us MODIFY COLUMN remarks VARCHAR(2000) NULL;
