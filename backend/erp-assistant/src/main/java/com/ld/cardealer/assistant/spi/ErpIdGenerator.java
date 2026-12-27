package com.ld.cardealer.assistant.spi;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.cxl.ai.copilot.core.support.IdGenerator;

/**
 * 桥接 ERP 现有 MyBatis-Plus 雪花主键生成策略，保证 AI 会话/消息与业务表主键同源。
 */
public class ErpIdGenerator implements IdGenerator {

    @Override
    public long nextId() {
        return IdWorker.getId();
    }
}
