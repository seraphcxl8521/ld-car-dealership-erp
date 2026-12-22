package com.ld.cardealer.hr.infrastructure;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface HrQueryMapper {

    @Select("""
            SELECT COUNT(*) FROM hr_attendance_daily
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Long countAttendance(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT COUNT(*) FROM hr_employee
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Long countEmployee(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT COUNT(*) FROM hr_perf_review
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Long countPerfReview(@Param("tenantId") long tenantId, @Param("id") long id);
}
