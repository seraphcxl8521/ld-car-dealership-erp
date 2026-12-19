package com.ld.cardealer.finance.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.finance.domain.RefundOrder;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface RefundOrderMapper extends BaseMapper<RefundOrder> {
}
