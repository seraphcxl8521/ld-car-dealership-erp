package com.ld.cardealer.master.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.master.domain.CustomerVehicle;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CustomerVehicleMapper extends BaseMapper<CustomerVehicle> {
}
