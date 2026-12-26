package com.ghostchu.btn.sparkle.mapper;

import com.ghostchu.btn.sparkle.security.SocialIdentity;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ghostchu.btn.sparkle.entity.UserAccountDeletionRequest;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface UserAccountDeletionRequestMapper
        extends BaseMapper<UserAccountDeletionRequest> {
    @Select("""
            SELECT *
            FROM user_account_deletion_request
            WHERE user_id = #{userId}
            FOR UPDATE
            """)
    UserAccountDeletionRequest selectForUpdate(@Param("userId") long userId);

    @Select("""
            SELECT r.bind_user_id
            FROM user_rel r
            JOIN user_account_deletion_request d ON d.user_id = r.bind_user_id
            JOIN social_login_provider p ON p.instance_key = r.platform AND p.usable
            WHERE r.platform = #{identity.instance} AND r.platform_user_id = #{identity.subject}
              AND r.issuer IS NOT DISTINCT FROM #{identity.issuer}::text
              AND d.status = 'PENDING'
            LIMIT 1
            """)
    Long findPendingUserId(@Param("identity") SocialIdentity identity);

    @Select("""
            SELECT EXISTS (SELECT 1 FROM user_rel r JOIN social_login_provider p ON p.instance_key = r.platform
              WHERE r.bind_user_id = #{uid} AND r.platform = #{instance} AND p.usable AND r.platform_user_id <> '0')
            """)
    boolean hasActiveBinding(@Param("uid") long uid, @Param("instance") String instance);

    @Select("""
            SELECT r.bind_user_id FROM user_rel r JOIN social_login_provider p ON p.instance_key = r.platform
            WHERE r.platform = #{identity.instance} AND r.platform_user_id = #{identity.subject}
              AND r.issuer IS NOT DISTINCT FROM #{identity.issuer}::text AND p.usable FOR SHARE OF r,p
            """)
    Long lockIdentity(@Param("identity") SocialIdentity identity);
}
