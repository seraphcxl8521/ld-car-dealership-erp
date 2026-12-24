package com.ld.cardealer.assistant.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.assistant.domain.AiAssistantMessage;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AssistantMessageMapper extends BaseMapper<AiAssistantMessage> {
}
