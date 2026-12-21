package com.ld.cardealer.hr.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.hr.domain.HrExtSyncLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface HrExtSyncLogMapper extends BaseMapper<HrExtSyncLog> {
}
