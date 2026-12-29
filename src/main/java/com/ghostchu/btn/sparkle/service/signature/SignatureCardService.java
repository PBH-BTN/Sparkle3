package com.ghostchu.btn.sparkle.service.signature;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.controller.ui.dto.SignatureModels.EmbedCodesView;
import com.ghostchu.btn.sparkle.controller.ui.dto.SignatureModels.SignatureCardView;
import com.ghostchu.btn.sparkle.controller.ui.dto.SignatureModels.SignatureTemplateSummary;
import com.ghostchu.btn.sparkle.entity.SignatureTemplateEntity;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.UserSignatureCardEntity;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.SignatureTemplateMapper;
import com.ghostchu.btn.sparkle.mapper.UserSignatureCardMapper;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.UserPrivacyService;
import com.ghostchu.btn.sparkle.service.UserPrivacySettings;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SignatureCardService {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserSignatureCardMapper cardMapper;
    private final SignatureTemplateMapper templateMapper;
    private final SignatureSlotValidator slotValidator;
    private final SignatureVariableRegistry registry;
    private final SignatureSettingsService settingsService;
    private final SignatureStatsService statsService;
    private final SignatureRefreshMqService refreshMqService;
    private final IUserService userService;
    private final UserPrivacyService privacyService;

    public List<SignatureTemplateSummary> listEnabledTemplates() {
        return templateMapper.selectList(
                new QueryWrapper<SignatureTemplateEntity>()
                        .eq("enabled", true)
                        .orderByAsc("sort_order", "id"))
                .stream()
                .map(this::toTemplateSummary)
                .toList();
    }

    public List<UserSignatureCardEntity> listUserCards(long userId) {
        return cardMapper.selectList(
                new QueryWrapper<UserSignatureCardEntity>()
                        .eq("user_id", userId)
                        .orderByDesc("created_at", "id"));
    }

    public UserSignatureCardEntity requireOwnedCard(long userId, long cardId) throws BusinessException {
        UserSignatureCardEntity card = cardMapper.selectById(cardId);
        if (card == null || !card.getUserId().equals(userId)) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Signature card not found");
        }
        return card;
    }

    public UserSignatureCardEntity findByPublicToken(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        return cardMapper.selectOne(
                new QueryWrapper<UserSignatureCardEntity>()
                        .eq("public_token", token.trim())
                        .last("LIMIT 1"));
    }

    public SignatureCardView toCardView(
            UserSignatureCardEntity card,
            List<UserSignatureCardEntity> allUserCards,
            Map<Long, SignatureTemplateEntity> templateMap,
            User user,
            UserPrivacySettings privacy
    ) {
        SignatureTemplateEntity tpl = templateMap.get(card.getTemplateId());
        Map<String, String> bindings = slotValidator.parseBindings(card.getSlotBindings());
        var stats = statsService.getCardStats(card, allUserCards);
        var warnings = slotValidator.detectPrivacyWarnings(bindings, user, privacy);
        return new SignatureCardView(
                Long.toString(card.getId()),
                card.getPublicToken(),
                Long.toString(card.getTemplateId()),
                tpl == null ? "" : tpl.getCode(),
                tpl == null ? "" : tpl.getName(),
                card.getTitle(),
                bindings,
                Boolean.TRUE.equals(card.getEnabled()),
                Long.toString(stats.cardViews()),
                Long.toString(stats.cardClicks()),
                registry.usesVisitorVariables(bindings.values()),
                warnings,
                card.getCreatedAt(),
                card.getUpdatedAt()
        );
    }

    public Map<Long, SignatureTemplateEntity> loadTemplateMap(List<UserSignatureCardEntity> cards) {
        List<Long> ids = cards.stream().map(UserSignatureCardEntity::getTemplateId).distinct().toList();
        if (ids.isEmpty()) return Map.of();
        return templateMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(SignatureTemplateEntity::getId, Function.identity()));
    }

    @Transactional
    public UserSignatureCardEntity create(
            long userId,
            long templateId,
            String title,
            Map<String, String> slotBindings,
            boolean enabled
    ) throws BusinessException {
        int maxCards = settingsService.get().maxCardsPerUser();
        Long currentCount = cardMapper.selectCount(
                new QueryWrapper<UserSignatureCardEntity>().eq("user_id", userId));
        if (currentCount != null && currentCount >= maxCards) {
            throw new BusinessException(HttpStatus.CONFLICT,
                    "Maximum number of signature cards reached (" + maxCards + ")");
        }
        SignatureTemplateEntity template = requireEnabledTemplate(templateId);
        List<SignatureSlotSchema> slots = slotValidator.parseSlotsSchema(template.getSlotsSchema());
        Map<String, String> normalizedBindings = slotValidator.validateAndNormalizeBindings(slots, slotBindings);
        String safeTitle = requireTitle(title);

        OffsetDateTime now = OffsetDateTime.now();
        UserSignatureCardEntity entity = new UserSignatureCardEntity()
                .setPublicToken(generatePublicToken())
                .setUserId(userId)
                .setTemplateId(templateId)
                .setTitle(safeTitle)
                .setSlotBindings(slotValidator.writeJson(normalizedBindings))
                .setCustomOptions("{}")
                .setEnabled(enabled)
                .setViewCount(0L)
                .setClickCount(0L)
                .setConfigVersion(1)
                .setCreatedAt(now)
                .setUpdatedAt(now);
        cardMapper.insert(entity);
        enqueueWarmIfNonVisitor(entity.getId(), normalizedBindings);
        return entity;
    }

    @Transactional
    public UserSignatureCardEntity update(
            long userId,
            long cardId,
            long templateId,
            String title,
            Map<String, String> slotBindings,
            boolean enabled
    ) throws BusinessException {
        UserSignatureCardEntity entity = requireOwnedCard(userId, cardId);
        SignatureTemplateEntity template = requireEnabledTemplate(templateId);
        List<SignatureSlotSchema> slots = slotValidator.parseSlotsSchema(template.getSlotsSchema());
        Map<String, String> normalizedBindings = slotValidator.validateAndNormalizeBindings(slots, slotBindings);
        String safeTitle = requireTitle(title);

        entity.setTemplateId(templateId)
                .setTitle(safeTitle)
                .setSlotBindings(slotValidator.writeJson(normalizedBindings))
                .setEnabled(enabled)
                .setConfigVersion((entity.getConfigVersion() == null ? 1 : entity.getConfigVersion()) + 1)
                .setUpdatedAt(OffsetDateTime.now());
        cardMapper.updateById(entity);
        enqueueWarmIfNonVisitor(entity.getId(), normalizedBindings);
        return entity;
    }

    @Transactional
    public UserSignatureCardEntity resetToken(long userId, long cardId) throws BusinessException {
        UserSignatureCardEntity entity = requireOwnedCard(userId, cardId);
        entity.setPublicToken(generatePublicToken())
                .setConfigVersion((entity.getConfigVersion() == null ? 1 : entity.getConfigVersion()) + 1)
                .setUpdatedAt(OffsetDateTime.now());
        cardMapper.updateById(entity);
        enqueueWarmIfNonVisitor(entity.getId(), slotValidator.parseBindings(entity.getSlotBindings()));
        return entity;
    }

    @Transactional
    public void delete(long userId, long cardId) throws BusinessException {
        UserSignatureCardEntity entity = requireOwnedCard(userId, cardId);
        cardMapper.deleteById(entity.getId());
    }

    public EmbedCodesView buildEmbedCodes(UserSignatureCardEntity card, String publicOrigin) {
        String origin = publicOrigin == null ? "" : publicOrigin.trim();
        while (origin.endsWith("/")) {
            origin = origin.substring(0, origin.length() - 1);
        }
        String imageUrl = origin + "/sig/" + card.getPublicToken() + ".webp";
        String clickUrl = origin + "/sig/" + card.getPublicToken() + "/click";
        String alt = card.getTitle() == null || card.getTitle().isBlank() ? "Sparkle Signature" : card.getTitle();
        String escapedAlt = escapeHtml(alt);
        String bbcode = "[url=" + clickUrl + "][img]" + imageUrl + "[/img][/url]";
        String html = "<a href=\"" + clickUrl + "\" target=\"_blank\" rel=\"noopener noreferrer\">"
                + "<img src=\"" + imageUrl + "\" alt=\"" + escapedAlt + "\" /></a>";
        String markdown = "[![" + alt.replace("[", "").replace("]", "") + "](" + imageUrl + ")](" + clickUrl + ")";
        return new EmbedCodesView(imageUrl, clickUrl, bbcode, html, markdown, imageUrl);
    }

    public SignatureTemplateEntity requireEnabledTemplate(long templateId) throws BusinessException {
        SignatureTemplateEntity tpl = templateMapper.selectById(templateId);
        if (tpl == null || !Boolean.TRUE.equals(tpl.getEnabled())) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Signature template not found or disabled");
        }
        return tpl;
    }

    public SignatureTemplateSummary toTemplateSummary(SignatureTemplateEntity entity) {
        return new SignatureTemplateSummary(
                Long.toString(entity.getId()),
                entity.getCode(),
                entity.getName(),
                entity.getDescription(),
                entity.getWidth(),
                entity.getHeight(),
                entity.getScaleFactor() == null ? 1.0 : entity.getScaleFactor().doubleValue(),
                entity.getOutputFormat(),
                slotValidator.parseSlotsSchema(entity.getSlotsSchema())
        );
    }

    public User requireUser(long userId) throws BusinessException {
        User user = userService.getById(userId);
        if (user == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "User not found");
        }
        return user;
    }

    public UserPrivacySettings privacyOf(long userId) {
        return privacyService.get(userId);
    }

    private static String requireTitle(String title) throws BusinessException {
        String safe = title == null ? "" : title.trim();
        if (safe.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Signature card title is required");
        }
        if (safe.length() > 128) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Signature card title is too long");
        }
        return safe;
    }

    private static String generatePublicToken() {
        byte[] bytes = new byte[18];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private void enqueueWarmIfNonVisitor(long cardId, Map<String, String> bindings) {
        if (registry.usesVisitorVariables(bindings.values())) {
            return;
        }
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            refreshMqService.enqueueCardRefresh(cardId);
                        }
                    });
        } else {
            refreshMqService.enqueueCardRefresh(cardId);
        }
    }

    private static String escapeHtml(String value) {
        return value.replace("&", "&amp;")
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
