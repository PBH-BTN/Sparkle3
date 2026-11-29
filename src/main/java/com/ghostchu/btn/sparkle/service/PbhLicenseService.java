package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ghostchu.btn.sparkle.constants.MemberPlatform;
import com.ghostchu.btn.sparkle.controller.admin.dto.MemberPlatformAdminModels.LicenseAdminView;
import com.ghostchu.btn.sparkle.controller.admin.dto.MemberPlatformAdminModels.LicensePage;
import com.ghostchu.btn.sparkle.controller.ui.dto.AfdianPublicModels.LicenseAvailabilityView;
import com.ghostchu.btn.sparkle.controller.ui.dto.AfdianPublicModels.LicenseView;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.MemberPlatformBinding;
import com.ghostchu.btn.sparkle.entity.MemberTransaction;
import com.ghostchu.btn.sparkle.entity.PbhLicense;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.MemberPlatformBindingMapper;
import com.ghostchu.btn.sparkle.mapper.MemberTransactionMapper;
import com.ghostchu.btn.sparkle.mapper.PbhLicenseMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Cipher;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PbhLicenseService {
    private static final String VERIFY_MAGIC = "PeerBanHelper";
    private static final int LICENSE_VERSION = 2;
    private static final String LICENSE_SOURCE = "PBH-BTN ALIS";
    private static final String LICENSE_DESCRIPTION = "PBH Plus 许可证";
    private static final int RSA_BLOCK_SIZE = 117;

    private final MemberPlatformBindingMapper bindingMapper;
    private final MemberTransactionMapper transactionMapper;
    private final PbhLicenseMapper licenseMapper;
    private final IUserService userService;
    private final AfdianSettingsService settingsService;
    private final ExchangeRateService exchangeRateService;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .setSerializationInclusion(JsonInclude.Include.NON_NULL);

    public LicenseAvailabilityView availability(long btnUserId) {
        if (bindings(btnUserId).isEmpty()) {
            return new LicenseAvailabilityView(
                    settingsService.licensePrivateKeyConfigured(),
                    0,
                    0,
                    0,
                    settingsService.donationLicenseAmount().toPlainString(),
                    exchangeRateService.baseCurrency(),
                    settingsService.licenseValidYears(),
                    List.of(),
                    false
            );
        }
        Availability availability = calculateAvailability(btnUserId);
        return new LicenseAvailabilityView(
                settingsService.licensePrivateKeyConfigured(),
                availability.productSlots(),
                availability.donationSlots(),
                availability.totalSlots(),
                settingsService.donationLicenseAmount().toPlainString(),
                exchangeRateService.baseCurrency(),
                settingsService.licenseValidYears(),
                licenses(btnUserId),
                licenseMapper.countUnmatchedImports(btnUserId) > 0
        );
    }

    @Transactional(rollbackFor = Exception.class)
    public LicenseView generate(long btnUserId) throws BusinessException {
        if (!settingsService.licensePrivateKeyConfigured()) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE,
                    "PBHLicense private key is not configured");
        }
        licenseMapper.lockKey("sparkle:pbh-import");
        licenseMapper.lockKey("sparkle:pbh-license:" + btnUserId);
        List<MemberPlatformBinding> bindings = bindings(btnUserId);
        if (bindings.isEmpty()) {
            throw new BusinessException(HttpStatus.CONFLICT,
                    "Link a membership platform account before generating a license");
        }
        Availability availability = calculateAvailability(btnUserId);
        if (availability.totalSlots() <= 0) {
            throw new BusinessException(HttpStatus.CONFLICT,
                    "No PBHLicense slots are available");
        }

        User user = userService.getById(btnUserId);
        if (user == null || user.isSuspended()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Account is unavailable");
        }
        MemberTransaction product = transactionMapper.lockNextAvailableProduct(btnUserId);
        MemberPlatformBinding licenseAccount = product == null
                ? bindings.getFirst()
                : bindings.stream()
                .filter(binding -> binding.getProvider().equals(product.getProvider())
                        && binding.getExternalUserId().equals(product.getExternalUserId()))
                .findFirst()
                .orElse(bindings.getFirst());
        UUID licenseId = UUID.randomUUID();
        String sourceType;
        String sourceOrderNo;
        String planId;
        BigDecimal consumedAmount;
        String consumedCurrency;
        if (product != null) {
            int updated = transactionMapper.consumeLicenseSlot(product.getId());
            if (updated == 0) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "The selected product order has already been consumed");
            }
            sourceType = "PRODUCT";
            sourceOrderNo = product.getExternalTransactionId();
            planId = product.getSku();
            consumedAmount = product.getAmountBase() == null
                    ? BigDecimal.ZERO : product.getAmountBase();
            consumedCurrency = product.getBaseCurrency();
        } else {
            sourceType = "DONATION";
            sourceOrderNo = null;
            planId = null;
            consumedAmount = settingsService.donationLicenseAmount();
            consumedCurrency = exchangeRateService.baseCurrency();
        }

        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime expireAt = now.plusYears(settingsService.licenseValidYears());
        V2LicensePayload payload = new V2LicensePayload(
                VERIFY_MAGIC,
                LICENSE_VERSION,
                licenseAccount.getProvider().toLowerCase(java.util.Locale.ROOT),
                LICENSE_SOURCE,
                licenseAccount.getExternalUserName() == null
                        || licenseAccount.getExternalUserName().isBlank()
                        ? user.getNickname()
                        : licenseAccount.getExternalUserName(),
                "SPARKLE-" + licenseId,
                licenseAccount.getProvider().toLowerCase(java.util.Locale.ROOT),
                sourceOrderNo,
                user.getEmail(),
                planId == null ? "DONATION" : planId,
                product == null
                        ? consumedAmount
                        : amount(product.getAmountBase()),
                now.toInstant().toEpochMilli(),
                now.toInstant().toEpochMilli(),
                expireAt.toInstant().toEpochMilli(),
                LICENSE_DESCRIPTION,
                UUID.randomUUID().toString(),
                List.of("basic") // basic features
        );
        String key;
        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(payload);
            key = encryptByPrivateKey(
                    payloadJson.getBytes(StandardCharsets.UTF_8),
                    settingsService.licensePrivateKey()
            );
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to generate PBHLicense: " + exception.getMessage());
        }
        licenseMapper.insertWithPayload(new PbhLicense()
                .setLicenseId(licenseId)
                .setBtnUserId(btnUserId)
                .setProvider(licenseAccount.getProvider())
                .setExternalUserId(licenseAccount.getExternalUserId())
                .setSourceType(sourceType)
                .setSourceOrderNo(sourceOrderNo)
                .setPlanId(planId)
                .setConsumedAmount(consumedAmount)
                .setConsumedCurrency(consumedCurrency)
                .setLicenseKey(key)
                .setLicensePayload(payloadJson)
                .setStartAt(now)
                .setExpireAt(expireAt));
        return licenseByPublicId(licenseId);
    }

    public List<com.ghostchu.btn.sparkle.controller.admin.dto.AfdianModels.LicenseView>
    recentLicenses(int limit) {
        int safeLimit = Math.min(500, Math.max(1, limit));
        List<PbhLicense> licenses = licenseMapper.selectList(
                new QueryWrapper<PbhLicense>()
                        .isNull("deleted_at")
                        .orderByDesc("issued_at")
                        .last("LIMIT " + safeLimit)
        );
        if (licenses.isEmpty()) return List.of();
        resolveImportedOwners(licenses);
        var userIds = licenses.stream().map(PbhLicense::getBtnUserId)
                .filter(Objects::nonNull).distinct().toList();
        Map<Long, User> users = userIds.isEmpty() ? Map.of() : userService.listByIds(userIds)
                .stream().collect(java.util.stream.Collectors.toMap(User::getId, value -> value));
        return licenses.stream().map(license -> {
            User user = license.getBtnUserId() == null ? null : users.get(license.getBtnUserId());
            return new com.ghostchu.btn.sparkle.controller.admin.dto.AfdianModels.LicenseView(
                    license.getLicenseId().toString(),
                    license.getBtnUserId(),
                    user == null ? null : user.getNickname(),
                    "AFDIAN".equals(license.getProvider()) ? license.getExternalUserId() : null,
                    license.getSourceType(),
                    license.getSourceOrderNo(),
                    license.getPlanId(),
                    license.getConsumedAmount().toPlainString(),
                    license.getIssuedAt(),
                    license.getExpireAt(),
                    license.getRevokedAt(),
                    license.getRevokedReason()
            );
        }).toList();
    }

    public LicensePage adminLicenses(
            String keyword,
            Long btnUserId,
            String provider,
            String sourceType,
            String status,
            int requestedPage,
            int requestedSize
    ) throws BusinessException {
        int page = Math.max(1, requestedPage);
        int size = Math.min(100, Math.max(1, requestedSize));
        QueryWrapper<PbhLicense> query = new QueryWrapper<PbhLicense>().isNull("deleted_at");
        if (btnUserId != null) {
            if (btnUserId <= 0) throw new BusinessException(HttpStatus.BAD_REQUEST, "Provide a valid user ID");
            query.and(owner -> owner.eq("btn_user_id", btnUserId).or().apply(
                    "btn_user_id IS NULL AND import_fingerprint IS NOT NULL AND EXISTS "
                            + "(SELECT 1 FROM member_platform_bindings b WHERE b.provider = pbh_licenses.provider "
                            + "AND b.external_user_id = pbh_licenses.userid AND b.btn_user_id = {0})", btnUserId));
        }
        String term = keyword == null ? "" : keyword.trim();
        if (!term.isBlank()) {
            Long userId = parseNumericId(term);
            query.and(nested -> {
                nested.apply("license_id::text LIKE {0}", "%" + term + "%")
                        .or().like("source_order_no", term)
                        .or().like("userid", term)
                        .or().like("plan_id", term);
                if (userId != null) {
                    nested.or().eq("btn_user_id", userId);
                    nested.or().apply("btn_user_id IS NULL AND provider = 'AFDIAN' AND EXISTS "
                            + "(SELECT 1 FROM member_platform_bindings b WHERE b.provider = pbh_licenses.provider "
                            + "AND b.external_user_id = pbh_licenses.userid AND b.btn_user_id = {0})", userId);
                }
            });
        }
        if (provider != null && !provider.isBlank()) {
            query.eq("provider", normalizeProvider(provider));
        }
        if (sourceType != null && !sourceType.isBlank()) {
            String normalizedType = sourceType.trim().toUpperCase(Locale.ROOT);
            if (!List.of("PRODUCT", "DONATION").contains(normalizedType)) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "Unsupported license source type"
                );
            }
            query.eq("source_type", normalizedType);
        }
        OffsetDateTime now = OffsetDateTime.now();
        String normalizedStatus = status == null
                ? ""
                : status.trim().toUpperCase(Locale.ROOT);
        switch (normalizedStatus) {
            case "", "ALL" -> {
            }
            case "ACTIVE" -> query.isNull("revoked_at").gt("expire_at", now);
            case "EXPIRED" -> query.isNull("revoked_at").le("expire_at", now);
            case "REVOKED" -> query.isNotNull("revoked_at");
            default -> throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "Unsupported license status"
            );
        }
        query.orderByDesc("issued_at").orderByDesc("id");
        Page<PbhLicense> result = licenseMapper.selectPage(
                new Page<>(page, size),
                query
        );
        resolveImportedOwners(result.getRecords());
        Map<Long, User> users = new HashMap<>();
        List<Long> userIds = result.getRecords().stream()
                .map(PbhLicense::getBtnUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (!userIds.isEmpty()) {
            userService.listByIds(userIds)
                    .forEach(user -> users.put(user.getId(), user));
        }
        List<LicenseAdminView> items = result.getRecords().stream()
                .map(license -> {
                    User user = users.get(license.getBtnUserId());
                    return new LicenseAdminView(
                            license.getLicenseId().toString(),
                            license.getBtnUserId() == null
                                    ? null
                                    : license.getBtnUserId().toString(),
                            user == null ? null : user.getNickname(),
                            license.getProvider(),
                            license.getSourceType(),
                            license.getSourceOrderNo(),
                            license.getPlanId(),
                            license.getConsumedAmount() == null
                                    ? "0"
                                    : license.getConsumedAmount().toPlainString(),
                            license.getConsumedCurrency(),
                            licenseStatus(license, now),
                            license.getIssuedAt(),
                            license.getStartAt(),
                            license.getExpireAt(),
                            license.getRevokedAt(),
                            license.getRevokedReason(),
                            license.isSlotReturned()
                    );
                })
                .toList();
        return new LicensePage(
                items,
                result.getTotal(),
                result.getCurrent(),
                result.getSize(),
                exchangeRateService.baseCurrency()
        );
    }

    private void resolveImportedOwners(List<PbhLicense> licenses) {
        List<String> accounts = licenses.stream()
                .filter(license -> license.getBtnUserId() == null && "AFDIAN".equals(license.getProvider()))
                .map(PbhLicense::getExternalUserId).filter(Objects::nonNull).distinct().toList();
        if (accounts.isEmpty()) return;
        Map<String, Long> owners = new HashMap<>();
        bindingMapper.selectList(new QueryWrapper<MemberPlatformBinding>()
                        .eq("provider", "AFDIAN").in("external_user_id", accounts))
                .forEach(binding -> owners.put(binding.getExternalUserId(), binding.getBtnUserId()));
        for (PbhLicense license : licenses) {
            if (license.getBtnUserId() == null && "AFDIAN".equals(license.getProvider())) {
                license.setBtnUserId(owners.get(license.getExternalUserId()));
            }
        }
    }

    private Availability calculateAvailability(long btnUserId) {
        // Unresolved historical issuance must not permit duplicate issuance.
        if (licenseMapper.countUnmatchedImports(btnUserId) > 0) return new Availability(0, 0, 0);
        BigDecimal totalDonation =
                transactionMapper.sumCompletedDonationBase(btnUserId);
        int productSlots =
                transactionMapper.countAvailableProductSlots(btnUserId);
        BigDecimal price = settingsService.donationLicenseAmount();
        long donationEligible = totalDonation == null || price.signum() <= 0
                ? 0
                : totalDonation.divide(price, 0, RoundingMode.FLOOR).longValue();
        int donationUsed = licenseMapper.countDonationLicenses(btnUserId);
        long donationSlots = Math.max(
                0,
                donationEligible - donationUsed
        );
        int safeDonationSlots = donationSlots > Integer.MAX_VALUE
                ? Integer.MAX_VALUE
                : (int) donationSlots;
        return new Availability(
                productSlots,
                safeDonationSlots,
                productSlots + safeDonationSlots
        );
    }

    private List<MemberPlatformBinding> bindings(long btnUserId) {
        return bindingMapper.selectList(
                new QueryWrapper<MemberPlatformBinding>()
                        .eq("btn_user_id", btnUserId)
        );
    }

    private List<LicenseView> licenses(long btnUserId) {
        return licenseMapper.selectList(
                new QueryWrapper<PbhLicense>()
                        .isNull("deleted_at")
                        .and(query -> query.eq("btn_user_id", btnUserId).or().apply(
                                "import_fingerprint IS NOT NULL AND EXISTS (SELECT 1 FROM member_platform_bindings b "
                                        + "WHERE b.btn_user_id = {0} AND b.provider = pbh_licenses.provider "
                                        + "AND b.external_user_id = pbh_licenses.userid)", btnUserId))
                        .orderByDesc("issued_at")
        ).stream().map(this::mapPublicLicense).toList();
    }

    private LicenseView licenseByPublicId(UUID licenseId) {
        PbhLicense license = licenseMapper.selectOne(
                new QueryWrapper<PbhLicense>().eq("license_id", licenseId)
        );
        if (license == null) {
            throw new IllegalStateException("Generated PBHLicense was not found");
        }
        return mapPublicLicense(license);
    }

    private LicenseView mapPublicLicense(PbhLicense license) {
        return new LicenseView(
                license.getLicenseId().toString(),
                license.getSourceType(),
                license.getSourceOrderNo(),
                license.getPlanId(),
                license.getConsumedAmount().toPlainString(),
                license.getLicenseKey(),
                license.getIssuedAt(),
                license.getStartAt(),
                license.getExpireAt(),
                license.getRevokedAt(),
                license.getRevokedReason()
        );
    }

    private BigDecimal amount(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private String licenseStatus(PbhLicense license, OffsetDateTime now) {
        if (license.getRevokedAt() != null) {
            return "REVOKED";
        }
        if (license.getExpireAt() == null || !license.getExpireAt().isAfter(now)) {
            return "EXPIRED";
        }
        return "ACTIVE";
    }

    private String normalizeProvider(String provider) throws BusinessException {
        return MemberPlatform.parse(provider)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "Unsupported member platform"
                ))
                .name();
    }

    private Long parseNumericId(String value) {
        if (value.isEmpty() || value.length() > 18) {
            return null;
        }
        for (int index = 0; index < value.length(); index++) {
            if (!Character.isDigit(value.charAt(index))) {
                return null;
            }
        }
        try {
            long id = Long.parseLong(value);
            return id > 0 ? id : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private String encryptByPrivateKey(byte[] data, String pemOrBase64)
            throws BusinessException {
        try {
            String base64 = pemOrBase64
                    .replace("-----BEGIN PRIVATE KEY-----", "")
                    .replace("-----END PRIVATE KEY-----", "")
                    .replace("-----BEGIN RSA PRIVATE KEY-----", "")
                    .replace("-----END RSA PRIVATE KEY-----", "")
                    .replaceAll("\\s+", "");
            byte[] encoded = Base64.getDecoder().decode(base64);
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            RSAPrivateKey privateKey = (RSAPrivateKey) keyFactory.generatePrivate(
                    new PKCS8EncodedKeySpec(encoded)
            );
            if (privateKey.getModulus().bitLength() != 1024) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "PBHLicense requires a 1024-bit RSA private key");
            }
            Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
            cipher.init(Cipher.ENCRYPT_MODE, privateKey);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            for (int offset = 0; offset < data.length; offset += RSA_BLOCK_SIZE) {
                output.write(cipher.doFinal(
                        data,
                        offset,
                        Math.min(RSA_BLOCK_SIZE, data.length - offset)
                ));
            }
            return Base64.getEncoder().encodeToString(output.toByteArray());
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(HttpStatus.CONFLICT,
                    "Invalid PBHLicense RSA private key: " + exception.getMessage());
        }
    }

    private record Availability(
            int productSlots,
            int donationSlots,
            int totalSlots
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record V2LicensePayload(
            String verifyMagic,
            int licenseVersion,
            String type,
            String source,
            String licenseTo,
            String orderId,
            String paymentGateway,
            String paymentOrderId,
            String email,
            String sku,
            BigDecimal paid,
            long createAt,
            long startAt,
            long expireAt,
            String description,
            String hidden,
            List<String> features
    ) {
    }
}
