package com.ghostchu.btn.sparkle.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.jetbrains.annotations.Nullable;

import java.util.List;

@Mapper
public interface SocialLoginMapper {
    record ProviderStateRow(String instanceKey, String displayName, boolean usable, String providerType) {
    }

    record ProviderButtonRow(
            String instanceKey,
            String displayName,
            @Nullable String iconUrl,
            @Nullable String backgroundColor,
            @Nullable String textColor,
            String providerType
    ) {
    }

    record ManagedBindingOptionRow(String instanceKey, String displayName, String providerType, boolean bound) {
    }

    record CatalogVersionRow(
            String instanceKey,
            String providerType,
            String displayName,
            String callbackPath,
            int version,
            boolean active,
            boolean verified,
            boolean configured,
            String settingsJson
    ) {
    }

    record SecretRow(@Nullable String clientSecret, byte @Nullable [] encryptedCredentials) {
    }

    record ImpactRow(long bound, long stranded) {
    }

    @Nullable Boolean canRegister(@Param("instanceKey") String instanceKey, @Param("version") int version);

    @Nullable Boolean isProviderUsableForShare(@Param("instanceKey") String instanceKey);

    List<ProviderStateRow> listProviderStates();

    boolean existsUsableProvider(@Param("instanceKey") String instanceKey);

    @Nullable Boolean lockPolicyForUpdate();

    List<String> listAlternativeUsableBoundProviders(@Param("excludeKey") String excludeKey, @Param("uid") long uid);

    int setProtectedProvider(@Param("instanceKey") String instanceKey);

    int updateProviderEnabled(@Param("instanceKey") String instanceKey, @Param("enabled") boolean enabled);

    List<String> listUsableBindingDisplayNames(@Param("instanceKey") String instanceKey);

    boolean existsProviderByKey(@Param("instanceKey") String instanceKey);

    boolean existsUserBinding(@Param("uid") long uid, @Param("platform") String platform);

    List<ManagedBindingOptionRow> listManagedBindingOptions(@Param("uid") long uid);

    int insertDeploymentProvider(
            @Param("instanceKey") String instanceKey,
            @Param("providerType") String providerType,
            @Param("displayName") String displayName,
            @Param("callbackPath") String callbackPath
    );

    int insertDeploymentProviderConfig(
            @Param("instanceKey") String instanceKey,
            @Param("clientId") String clientId,
            @Param("authorizationUri") String authorizationUri,
            @Param("subjectField") @Nullable String subjectField
    );

    int activateDeploymentProvider(@Param("instanceKey") String instanceKey);

    boolean existsUsableDeploymentConfig(
            @Param("instanceKey") String instanceKey,
            @Param("allowLoginOnly") boolean allowLoginOnly,
            @Param("clientId") String clientId,
            @Param("authorizationUri") String authorizationUri,
            @Param("subjectField") @Nullable String subjectField
    );

    @Nullable Boolean isManagedProviderAllowed(
            @Param("instanceKey") String instanceKey,
            @Param("version") int version,
            @Param("allowLoginOnly") boolean allowLoginOnly
    );

    int insertUserBindingIfAbsent(
            @Param("platform") String platform,
            @Param("platformUserId") String platformUserId,
            @Param("issuer") @Nullable String issuer,
            @Param("bindUserId") long bindUserId
    );

    @Nullable Long selectBoundUserId(
            @Param("platform") String platform,
            @Param("platformUserId") String platformUserId,
            @Param("issuer") @Nullable String issuer
    );

    int touchUserLastLogin(@Param("uid") long uid);

    boolean needsRegistration(@Param("instanceKey") String instanceKey, @Param("subject") String subject);

    boolean existsUsableBoundProvider(
            @Param("uid") long uid,
            @Param("platform") String platform
    );

    int deleteUserBinding(@Param("uid") long uid, @Param("platform") String platform);

    @Nullable String selectCallbackOrigin();

    int updateCallbackOrigin(@Param("origin") String origin);

    @Nullable SecretRow selectProviderSecret(@Param("instanceKey") String instanceKey, @Param("version") int version);

    List<CatalogVersionRow> listCatalogVersions(@Param("instanceKey") @Nullable String instanceKey);

    ImpactRow selectProviderImpact(@Param("instanceKey") String instanceKey);

    boolean existsProviderOrPlatformConflict(
            @Param("instanceKey") String instanceKey,
            @Param("callbackPath") String callbackPath
    );

    int insertManagedProvider(
            @Param("instanceKey") String instanceKey,
            @Param("providerType") String providerType,
            @Param("displayName") String displayName,
            @Param("callbackPath") String callbackPath
    );

    int insertManagedProviderConfig(
            @Param("instanceKey") String instanceKey,
            @Param("version") int version,
            @Param("settingsJson") String settingsJson,
            @Param("clientSecret") @Nullable String clientSecret
    );

    int markConfigVerified(@Param("instanceKey") String instanceKey, @Param("version") int version);

    int publishProviderVersion(
            @Param("instanceKey") String instanceKey,
            @Param("version") int version,
            @Param("allowRegistration") boolean allowRegistration
    );

    int archiveProvider(@Param("instanceKey") String instanceKey);

    List<ProviderButtonRow> listUsableButtons();

    int updateProviderButton(
            @Param("sortOrder") int sortOrder,
            @Param("displayName") String displayName,
            @Param("iconUrl") @Nullable String iconUrl,
            @Param("backgroundColor") @Nullable String backgroundColor,
            @Param("textColor") @Nullable String textColor,
            @Param("instanceKey") String instanceKey
    );
}
