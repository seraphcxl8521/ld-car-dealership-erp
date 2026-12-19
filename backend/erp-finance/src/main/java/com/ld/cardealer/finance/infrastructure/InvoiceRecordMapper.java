package com.ld.cardealer.finance.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.finance.domain.InvoiceRecord;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface InvoiceRecordMapper extends BaseMapper<InvoiceRecord> {
}
