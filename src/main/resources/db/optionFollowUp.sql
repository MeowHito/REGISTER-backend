-- Follow-up per answer of an extra question ("เคยมางานนี้ไหม → เคย → แนบหลักฐาน").
-- eventSelectionOption.followUp: JSON {type FILE|TEXT|CHOICE, required, label, labelEn, maxFiles,
-- accept, choices}. Null = picking that answer asks nothing more.
--
-- Run once against an existing production database (JPA_DDL_AUTO=none there); local dev gets the
-- column from ddl-auto: create. Safe to re-run: guarded via information_schema.

SET @addOptionFollowUp := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `eventSelectionOption` ADD COLUMN `followUp` text DEFAULT NULL',
    'SELECT "eventSelectionOption.followUp already exists"')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'eventSelectionOption' AND COLUMN_NAME = 'followUp');
PREPARE stmt FROM @addOptionFollowUp; EXECUTE stmt; DEALLOCATE PREPARE stmt;
