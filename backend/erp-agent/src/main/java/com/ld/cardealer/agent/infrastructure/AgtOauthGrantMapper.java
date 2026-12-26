package com.ld.cardealer.agent.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.agent.domain.AgtOauthGrant;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AgtOauthGrantMapper extends BaseMapper<AgtOauthGrant> {
}
