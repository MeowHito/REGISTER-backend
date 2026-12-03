-- Organizer tax and payout details on `user`: taxpayer type (INDIVIDUAL / JURISTIC), 13-digit tax
-- id, branch ("00000" = head office, juristic only) and bank account. All optional; organizers fill
-- them at sign-up or in /setting, and admins export them with /api/file/exportOrganizerTaxExcel.
-- The tax address reuses the existing address/province/amphoe/district/zipcode columns.
--
-- Run once against an existing production database (JPA_DDL_AUTO=none there);
-- local dev gets the columns from ddl-auto: create. Safe to re-run.

SET @addColumn = (
  SELECT IF(
    COUNT(*) = 0,
    'ALTER TABLE `user` ADD COLUMN `taxpayerType` varchar(16) DEFAULT NULL',
    'SELECT "user.taxpayerType already exists"'
  )
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user' AND COLUMN_NAME = 'taxpayerType'
);
PREPARE stmt FROM @addColumn;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @addColumn = (
  SELECT IF(
    COUNT(*) = 0,
    'ALTER TABLE `user` ADD COLUMN `taxId` varchar(13) DEFAULT NULL',
    'SELECT "user.taxId already exists"'
  )
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user' AND COLUMN_NAME = 'taxId'
);
PREPARE stmt FROM @addColumn;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @addColumn = (
  SELECT IF(
    COUNT(*) = 0,
    'ALTER TABLE `user` ADD COLUMN `branchCode` varchar(5) DEFAULT NULL',
    'SELECT "user.branchCode already exists"'
  )
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user' AND COLUMN_NAME = 'branchCode'
);
PREPARE stmt FROM @addColumn;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @addColumn = (
  SELECT IF(
    COUNT(*) = 0,
    'ALTER TABLE `user` ADD COLUMN `bankName` varchar(100) DEFAULT NULL',
    'SELECT "user.bankName already exists"'
  )
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user' AND COLUMN_NAME = 'bankName'
);
PREPARE stmt FROM @addColumn;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @addColumn = (
  SELECT IF(
    COUNT(*) = 0,
    'ALTER TABLE `user` ADD COLUMN `bankAccountName` varchar(150) DEFAULT NULL',
    'SELECT "user.bankAccountName already exists"'
  )
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user' AND COLUMN_NAME = 'bankAccountName'
);
PREPARE stmt FROM @addColumn;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @addColumn = (
  SELECT IF(
    COUNT(*) = 0,
    'ALTER TABLE `user` ADD COLUMN `bankAccountNo` varchar(20) DEFAULT NULL',
    'SELECT "user.bankAccountNo already exists"'
  )
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user' AND COLUMN_NAME = 'bankAccountNo'
);
PREPARE stmt FROM @addColumn;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
