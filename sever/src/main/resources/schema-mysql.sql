-- 入场登记系统数据库结构（MySQL 8.0+，可重复执行）
CREATE TABLE IF NOT EXISTS admin_user (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  username VARCHAR(64) NOT NULL COMMENT '登录账号',
  password_hash VARCHAR(255) NOT NULL COMMENT 'PBKDF2 密码哈希',
  display_name VARCHAR(64) NOT NULL COMMENT '显示名称',
  status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态 ACTIVE/DISABLED',
  token_version INT NOT NULL DEFAULT 0 COMMENT '令牌版本号，改密/登出/停用时递增使旧令牌失效',
  failed_attempts INT NOT NULL DEFAULT 0 COMMENT '连续登录失败次数',
  locked_until DATETIME(3) NULL COMMENT '锁定截止时间',
  last_login_at DATETIME(3) NULL COMMENT '最近登录时间',
  created_at DATETIME(3) NOT NULL,
  updated_at DATETIME(3) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_admin_user_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='管理员账号';

CREATE TABLE IF NOT EXISTS entry_reason (
  id BIGINT NOT NULL AUTO_INCREMENT,
  name VARCHAR(50) NOT NULL COMMENT '入场事由名称',
  description VARCHAR(200) NULL COMMENT '说明',
  sort_order INT NOT NULL DEFAULT 0 COMMENT '排序值，越小越靠前',
  enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否启用（同步给小程序）',
  created_by VARCHAR(64) NULL,
  updated_by VARCHAR(64) NULL,
  created_at DATETIME(3) NOT NULL,
  updated_at DATETIME(3) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_entry_reason_name (name),
  KEY idx_entry_reason_enabled (enabled, sort_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='入场事由字典';

CREATE TABLE IF NOT EXISTS entry_record (
  id BIGINT NOT NULL AUTO_INCREMENT,
  entry_id VARCHAR(32) NOT NULL COMMENT '业务单号 E+yyyyMMdd+4位序号',
  name VARCHAR(64) NOT NULL,
  id_card_cipher VARCHAR(512) NOT NULL COMMENT '身份证号 AES-GCM 密文',
  id_card_hash CHAR(64) NOT NULL COMMENT '身份证号 HMAC 盲索引（十六进制）',
  id_card_suffix CHAR(4) NOT NULL COMMENT '身份证号后 4 位，用于后缀检索',
  id_card_mask VARCHAR(32) NOT NULL COMMENT '脱敏展示值',
  reason_id BIGINT NULL COMMENT '入场事由 ID',
  reason_name VARCHAR(50) NOT NULL COMMENT '入场事由名称快照',
  entry_time DATETIME(3) NOT NULL COMMENT '入场时间（Asia/Shanghai）',
  entry_timestamp BIGINT NOT NULL COMMENT '入场毫秒时间戳',
  entry_time_iso VARCHAR(40) NOT NULL,
  source VARCHAR(64) NOT NULL,
  deleted BOOLEAN NOT NULL DEFAULT FALSE,
  deleted_at DATETIME(3) NULL,
  deleted_by VARCHAR(64) NULL,
  created_at DATETIME(3) NOT NULL,
  updated_at DATETIME(3) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_entry_record_entry_id (entry_id),
  KEY idx_entry_record_time (entry_time),
  KEY idx_entry_record_hash (id_card_hash),
  KEY idx_entry_record_suffix (id_card_suffix),
  KEY idx_entry_record_deleted_time (deleted, entry_time),
  KEY idx_entry_record_reason (reason_id),
  KEY idx_entry_record_reason_name (reason_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='入场登记记录';

CREATE TABLE IF NOT EXISTS entry_id_sequence (
  day_key CHAR(8) NOT NULL COMMENT 'yyyyMMdd',
  seq INT NOT NULL DEFAULT 0,
  PRIMARY KEY (day_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='单号日序列';

CREATE TABLE IF NOT EXISTS admin_audit_log (
  id BIGINT NOT NULL AUTO_INCREMENT,
  admin_id BIGINT NULL,
  admin_username VARCHAR(64) NULL,
  action VARCHAR(32) NOT NULL,
  target_type VARCHAR(32) NULL,
  target_id VARCHAR(64) NULL,
  detail VARCHAR(500) NULL,
  ip VARCHAR(64) NULL,
  created_at DATETIME(3) NOT NULL,
  PRIMARY KEY (id),
  KEY idx_audit_created (created_at),
  KEY idx_audit_admin (admin_username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='管理端操作日志';