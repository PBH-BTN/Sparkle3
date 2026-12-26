package com.ghostchu.btn.sparkle.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.ghostchu.btn.sparkle.constants.UserPrivacyLevel;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.UserRel;
import com.ghostchu.btn.sparkle.mapper.UserMapper;
import com.ghostchu.btn.sparkle.mapper.UserRelMapper;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.UserPrivacyService;
import com.ghostchu.btn.sparkle.service.audit.OperationAuditTrail;
import com.ghostchu.btn.sparkle.service.moderation.UserProfileChangedEvent;
import com.ghostchu.btn.sparkle.service.moderation.ContentModerationService;
import org.apache.ibatis.cursor.Cursor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.InetAddress;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author Ghost_chu
 * @since 2025-11-29
 */
@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {
    @Autowired
    private UserRelMapper userRelMapper;
    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate loginJdbc;
    @Autowired
    private UserPrivacyService userPrivacyService;
    @Autowired
    private ApplicationEventPublisher eventPublisher;
    @Autowired
    private ContentModerationService contentModeration;
    @Autowired
    private OperationAuditTrail audit;

    @Override
    public @Nullable UserRel getUserRelByBindUserId(long btnUserId) {
        return userRelMapper.selectOne(new QueryWrapper<UserRel>()
                .eq("bind_user_id", btnUserId)
                .eq("platform", "github"));
    }

    @Override
    public boolean isGithubAccountRegistered(long githubUid) {
        return userRelMapper.findUserRelByPlatformUserId(
                "github",
                String.valueOf(githubUid)
        ) != null;
    }

    /**
     * 用户使用 Github 登录，自动注册或更新用户信息
     *
     * @return 用户实体
     */
    @Transactional
    @Override
    public User userGithubOAuthLogin(@NotNull Authentication authentication, @NotNull InetAddress loginIp, @NotNull Long githubUid,
                                     @NotNull String githubLogin, @NotNull String githubAvatarUrl, @NotNull String githubName, @NotNull String githubEmail) {
        if (!Boolean.TRUE.equals(loginJdbc.queryForObject(
                "SELECT usable FROM social_login_provider WHERE instance_key = 'github' FOR SHARE", Boolean.class))) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN);
        }
        boolean nicknameRejected = contentModeration.snapshot().matches(githubName);
        UserRel userRel = userRelMapper.findUserRelByPlatformUserId("github", String.valueOf(githubUid));
        if (userRel != null) {
            User user = baseMapper.selectForUpdate(userRel.getBindUserId());
            if (user == null) {
                throw new IllegalStateException("User relation exists but the bound user does not exist, inconsistent database state.");
            }
            boolean nicknameChanged = !Objects.equals(user.getNickname(), githubName);
            boolean avatarChanged = !Objects.equals(user.getAvatar(), githubAvatarUrl);
            long nicknameGeneration = value(user.getNicknameReviewGeneration());
            long avatarGeneration = value(user.getAvatarReviewGeneration());
            boolean rejectExistingNickname = nicknameRejected && !"REJECTED".equals(user.getNicknameModerationStatus());
            if (nicknameChanged || rejectExistingNickname) {
                nicknameGeneration++;
                user.setNickname(githubName)
                        .setNicknameModerationStatus(nicknameRejected ? "REJECTED" : "PENDING")
                        .setNicknameModerationReason(nicknameRejected ? ContentModerationService.CONTENT_REJECTED : null)
                        .setNicknameReviewGeneration(nicknameGeneration);
            }
            if (avatarChanged) {
                avatarGeneration++;
                user.setAvatar(githubAvatarUrl)
                        .setAvatarModerationStatus("PENDING")
                        .setAvatarModerationReason(null)
                        .setAvatarReviewGeneration(avatarGeneration);
            }
            user.setEmail(githubEmail);
            user.setLastLoginAt(OffsetDateTime.now());
            baseMapper.updateById(user);
            audit.recordAccountChange(user, Operation.UPDATE, "githubLogin");
            if ((nicknameChanged && !nicknameRejected) || avatarChanged) {
                eventPublisher.publishEvent(new UserProfileChangedEvent(
                        user.getId(),
                        nicknameGeneration,
                        avatarGeneration,
                        nicknameChanged && !nicknameRejected,
                        avatarChanged,
                        githubName,
                        githubAvatarUrl
                ));
            }
            return user;
        }
        return registerIdentity(new com.ghostchu.btn.sparkle.security.SocialIdentity("github", null,
                githubUid.toString()), githubLogin, githubAvatarUrl, githubName, githubEmail);
    }

    @Override
    @Transactional
    public User registerIdentity(com.ghostchu.btn.sparkle.security.SocialIdentity identity,
                                 String githubLogin, String githubAvatarUrl, String githubName, String githubEmail) {
        boolean nicknameRejected = contentModeration.snapshot().matches(githubName);
        User newUser = new User()
                .setEmail(githubEmail)
                .setNickname(githubName)
                .setAvatar(githubAvatarUrl)
                .setRegisterAt(OffsetDateTime.now())
                .setLastLoginAt(OffsetDateTime.now())
                .setNicknameModerationStatus(nicknameRejected ? "REJECTED" : "APPROVED")
                .setNicknameModerationReason(nicknameRejected ? ContentModerationService.CONTENT_REJECTED : null)
                .setAvatarModerationStatus("PENDING")
                .setNicknameReviewGeneration(0L)
                .setAvatarReviewGeneration(1L)
                .setPrivacyLevel(UserPrivacyLevel.MEDIUM);
        boolean success = baseMapper.insert(newUser) != 0;
        if (!success) {
            throw new IllegalStateException("Failed to create new user, the changed records count is 0.");
        }
        userPrivacyService.ensure(newUser.getId());
        UserRel newUserRel = new UserRel()
                .setPlatform(identity.instance())
                .setIssuer(identity.issuer())
                .setBindUserId(newUser.getId())
                .setBindAt(OffsetDateTime.now())
                .setPlatformUserId(identity.subject())
                .setPlatformUserLogin(githubLogin)
                .setPlatformUserEmail(githubEmail);
        success = userRelMapper.insert(newUserRel) != 0;
        if (!success) {
            throw new IllegalStateException("Failed to create new user relation, the changed records count is 0.");
        }
        eventPublisher.publishEvent(new UserProfileChangedEvent(
                newUser.getId(),
                newUser.getNicknameReviewGeneration(),
                newUser.getAvatarReviewGeneration(),
                false,
                true,
                githubName,
                githubAvatarUrl
        ));
        return newUser;
    }

    @Override
    public @NotNull List<Long> getSystemUids() {
        return baseMapper.selectList(new QueryWrapper<User>().like("email", "%@sparkle.system")).stream().map(User::getId).toList();
    }

    @Override
    public @NotNull List<Long> fetchAllUserIds() {
        return baseMapper.fetchAllUserIds();
    }

    @Override
    public @NotNull Cursor<User> fetchAllUsers() {
        return baseMapper.fetchAllUsers();
    }

    private long value(Long value) {
        return value == null ? 0 : value;
    }
}
