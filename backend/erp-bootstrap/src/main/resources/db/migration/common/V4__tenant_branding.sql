ALTER TABLE plt_tenant ADD COLUMN logo_url VARCHAR(512) COMMENT '集团标志URL（站内路径或外链，可空）';

ALTER TABLE plt_tenant ADD COLUMN theme_color VARCHAR(16) COMMENT '集团主题主色（#RRGGBB，可空）';
