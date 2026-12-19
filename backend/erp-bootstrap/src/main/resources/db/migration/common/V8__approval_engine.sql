ALTER TABLE apr_instance ADD COLUMN updated_at TIMESTAMP COMMENT '更新时间';

ALTER TABLE apr_instance ADD COLUMN cancel_reason VARCHAR(512) COMMENT '撤回/取消/驳回原因';

ALTER TABLE apr_instance ADD COLUMN cancelled_by BIGINT COMMENT '撤回/取消/驳回操作人ID';

ALTER TABLE apr_task ADD COLUMN updated_at TIMESTAMP COMMENT '更新时间';
