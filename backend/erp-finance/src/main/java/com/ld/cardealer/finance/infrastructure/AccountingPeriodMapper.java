package com.ld.cardealer.finance.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.finance.domain.AccountingPeriod;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AccountingPeriodMapper extends BaseMapper<AccountingPeriod> {
}
