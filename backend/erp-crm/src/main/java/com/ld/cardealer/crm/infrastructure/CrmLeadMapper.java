package com.ld.cardealer.crm.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.crm.domain.CrmLead;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CrmLeadMapper extends BaseMapper<CrmLead> {
}
