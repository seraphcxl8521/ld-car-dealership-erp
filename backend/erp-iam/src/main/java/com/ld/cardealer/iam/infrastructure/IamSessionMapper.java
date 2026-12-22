package com.ld.cardealer.iam.infrastructure;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface IamSessionMapper {

    @Insert("""
            INSERT INTO sys_user_session
            (token, tenant_id, user_id, current_store_id, expires_at, created_at,
             jti, refresh_jti, refresh_token_hash, refresh_expires_at, revoked_at, last_used_at)
            VALUES (#{sid}, #{tenantId}, #{userId}, #{storeId}, #{refreshExpiresAt}, #{now},
                    #{accessJti}, #{refreshJti}, #{refreshTokenHash}, #{refreshExpiresAt}, NULL, #{now})
            """)
    int insert(@Param("sid") String sid,
               @Param("tenantId") long tenantId,
               @Param("userId") long userId,
               @Param("storeId") long storeId,
               @Param("refreshExpiresAt") LocalDateTime refreshExpiresAt,
               @Param("now") LocalDateTime now,
               @Param("accessJti") String accessJti,
               @Param("refreshJti") String refreshJti,
               @Param("refreshTokenHash") String refreshTokenHash);

    @Select("""
            SELECT token, tenant_id, user_id, current_store_id, expires_at, revoked_at,
                   refresh_jti, refresh_token_hash, refresh_expires_at
            FROM sys_user_session
            WHERE token = #{sid} AND tenant_id = #{tenantId} AND user_id = #{userId}
            """)
    List<Map<String, Object>> findForRefresh(@Param("sid") String sid,
                                             @Param("tenantId") long tenantId,
                                             @Param("userId") long userId);

    @Update("""
            UPDATE sys_user_session
            SET jti = #{newAccessJti}, refresh_jti = #{newRefreshJti},
                refresh_token_hash = #{refreshTokenHash}, refresh_expires_at = #{refreshExpiresAt},
                expires_at = #{refreshExpiresAt}, last_used_at = #{now}
            WHERE tenant_id = #{tenantId} AND token = #{sid}
              AND revoked_at IS NULL AND refresh_jti = #{oldRefreshJti}
            """)
    int rotateRefresh(@Param("newAccessJti") String newAccessJti,
                      @Param("newRefreshJti") String newRefreshJti,
                      @Param("refreshTokenHash") String refreshTokenHash,
                      @Param("refreshExpiresAt") LocalDateTime refreshExpiresAt,
                      @Param("now") LocalDateTime now,
                      @Param("tenantId") long tenantId,
                      @Param("sid") String sid,
                      @Param("oldRefreshJti") String oldRefreshJti);

    @Select("""
            SELECT refresh_jti, refresh_expires_at
            FROM sys_user_session
            WHERE token = #{sid} AND tenant_id = #{tenantId} AND user_id = #{userId}
            """)
    List<Map<String, Object>> findForLogout(@Param("sid") String sid,
                                            @Param("tenantId") long tenantId,
                                            @Param("userId") long userId);

    @Update("""
            UPDATE sys_user_session SET revoked_at = COALESCE(revoked_at, #{now})
            WHERE token = #{sid} AND tenant_id = #{tenantId} AND user_id = #{userId}
            """)
    int revokeSession(@Param("now") LocalDateTime now,
                      @Param("sid") String sid,
                      @Param("tenantId") long tenantId,
                      @Param("userId") long userId);

    @Update("""
            UPDATE sys_user_session SET revoked_at = #{now}
            WHERE tenant_id = #{tenantId} AND user_id = #{userId} AND revoked_at IS NULL
            """)
    int revokeAllForUser(@Param("now") LocalDateTime now,
                         @Param("tenantId") long tenantId,
                         @Param("userId") long userId);

    @Select("""
            SELECT current_store_id, revoked_at
            FROM sys_user_session
            WHERE token = #{sid} AND tenant_id = #{tenantId} AND user_id = #{userId}
            """)
    List<Map<String, Object>> findForAuthenticate(@Param("sid") String sid,
                                                  @Param("tenantId") long tenantId,
                                                  @Param("userId") long userId);

    @Update("""
            UPDATE sys_user_session SET last_used_at = #{now}
            WHERE token = #{sid} AND tenant_id = #{tenantId} AND user_id = #{userId}
            """)
    int touchLastUsed(@Param("now") LocalDateTime now,
                      @Param("sid") String sid,
                      @Param("tenantId") long tenantId,
                      @Param("userId") long userId);

    @Update("""
            UPDATE sys_user_session SET current_store_id = #{storeId}
            WHERE token = #{sid} AND tenant_id = #{tenantId} AND user_id = #{userId}
              AND revoked_at IS NULL
            """)
    int updateCurrentStore(@Param("storeId") long storeId,
                           @Param("sid") String sid,
                           @Param("tenantId") long tenantId,
                           @Param("userId") long userId);
}
