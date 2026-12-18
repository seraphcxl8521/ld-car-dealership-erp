package com.ld.cardealer.vehicle.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.vehicle.domain.PurchaseOrderItem;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PurchaseItemMapper extends BaseMapper<PurchaseOrderItem> {
}
