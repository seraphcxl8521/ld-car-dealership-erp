ALTER TABLE fin_invoice_record ADD COLUMN invoice_direction VARCHAR(16) NOT NULL DEFAULT 'OUTPUT' COMMENT '发票方向（OUTPUT-销项/INPUT-进项）';
ALTER TABLE fin_invoice_record ADD COLUMN original_invoice_id BIGINT COMMENT '原发票记录ID（重开时关联）';
ALTER TABLE fin_invoice_record ADD COLUMN provider VARCHAR(64) COMMENT '税控服务商编码';
ALTER TABLE fin_invoice_record ADD COLUMN external_invoice_no VARCHAR(128) COMMENT '外部税控发票号';
ALTER TABLE fin_invoice_record ADD COLUMN archive_ref VARCHAR(512) COMMENT '票面归档引用';
ALTER TABLE fin_invoice_record ADD COLUMN red_flush_reason VARCHAR(512) COMMENT '红冲原因';
ALTER TABLE fin_invoice_record ADD COLUMN action_reason VARCHAR(512) COMMENT '作废或重开原因';
ALTER TABLE fin_invoice_record ADD COLUMN action_period VARCHAR(7) COMMENT '红冲或作废动作账期（YYYY-MM）';
ALTER TABLE fin_invoice_record ADD COLUMN external_action_no VARCHAR(128) COMMENT '外部红字或作废凭证号';
ALTER TABLE fin_invoice_record ADD COLUMN updated_at TIMESTAMP COMMENT '更新时间';

CREATE UNIQUE INDEX uk_fin_invoice_external_no ON fin_invoice_record (tenant_id, external_invoice_no);

CREATE INDEX idx_fin_invoice_biz_status ON fin_invoice_record (tenant_id, biz_type, biz_id, status);

CREATE INDEX idx_fin_invoice_original ON fin_invoice_record (tenant_id, original_invoice_id);
