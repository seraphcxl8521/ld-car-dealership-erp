package com.ld.cardealer.finance.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.finance.domain.Receivable;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ReceivableMapper extends BaseMapper<Receivable> {
}
