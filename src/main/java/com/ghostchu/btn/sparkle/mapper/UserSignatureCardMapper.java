package com.ghostchu.btn.sparkle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ghostchu.btn.sparkle.entity.UserSignatureCardEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface UserSignatureCardMapper extends BaseMapper<UserSignatureCardEntity> {
    @Update("""
            UPDATE user_signature_cards
            SET view_count = view_count + #{viewDelta},
                click_count = click_count + #{clickDelta}
            WHERE id = #{id}
            """)
    int incrementStats(@Param("id") long id, @Param("viewDelta") long viewDelta, @Param("clickDelta") long clickDelta);

    @Select("""
            SELECT COALESCE(SUM(view_count), 0) AS views,
                   COALESCE(SUM(click_count), 0) AS clicks
            FROM user_signature_cards
            WHERE user_id = #{userId}
            """)
    UserCardStatsRow sumStatsByUserId(@Param("userId") long userId);

    @Select("SELECT COUNT(*) FROM user_signature_cards WHERE template_id = #{templateId}")
    long countByTemplateId(@Param("templateId") long templateId);

    record UserCardStatsRow(long views, long clicks) {
    }
}
