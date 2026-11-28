package com.ghostchu.btn.sparkle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ghostchu.btn.sparkle.entity.UserApiToken;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.UUID;

public interface UserApiTokenMapper extends BaseMapper<UserApiToken> {
    @Select("""
            SELECT id, user_id, name, prefix, created_at, expires_at
            FROM user_api_tokens
            WHERE user_id = #{userId}
            ORDER BY created_at DESC, id
            """)
    List<UserApiToken> findForUser(@Param("userId") long userId);

    @Select("SELECT count(*) FROM user_api_tokens WHERE user_id = #{userId}")
    long countForUser(@Param("userId") long userId);

    @Delete("DELETE FROM user_api_tokens WHERE user_id = #{userId} AND id = #{id}")
    int revoke(@Param("userId") long userId, @Param("id") UUID id);

    @Delete("DELETE FROM user_api_tokens WHERE user_id = #{userId}")
    int revokeAll(@Param("userId") long userId);
}
