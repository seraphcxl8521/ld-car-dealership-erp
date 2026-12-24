package com.ld.cardealer.assistant.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.assistant.domain.AiAssistantSession;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AssistantSessionMapper extends BaseMapper<AiAssistantSession> {
}
