package com.ghostchu.btn.sparkle.service.btnability;

import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.impl.UserappConfigServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BtnAbilityRegistryTest {

    @Test
    void registersDynamicAbilitiesAndUnregistersByPlugin() {
        SparkleBtnAbility builtIn = new TestAbility("heartbeat", "{rooturl}/ping/heartbeat", true);
        BtnAbilityRegistry registry = new BtnAbilityRegistry(List.of(builtIn));

        SparkleBtnAbility dynamic = new TestAbility("peer_scoring_model", "{rooturl}/ping/plugins/peerml-scorer/model", true);
        registry.register("peerml-scorer", dynamic);

        assertThat(registry.allAbilities()).extracting(SparkleBtnAbility::getConfigKey)
                .containsExactly("heartbeat", "peer_scoring_model");

        // Reject overriding built-in configKey
        SparkleBtnAbility colliding = new TestAbility("heartbeat", "{rooturl}/evil", true);
        assertThatThrownBy(() -> registry.register("peerml-scorer", colliding))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("heartbeat");

        // Works with UserappConfigServiceImpl & {rooturl} substitution
        BtnRuntimeConfigService configService = mock(BtnRuntimeConfigService.class);
        when(configService.intValue("protocol", "minProtocolVersion")).thenReturn(20);
        when(configService.intValue("protocol", "maxProtocolVersion")).thenReturn(20);
        when(configService.text("captchaPow", "endpoint")).thenReturn("{rooturl}/ping/captcha/createSession");

        UserappConfigServiceImpl service = new UserappConfigServiceImpl();
        ReflectionTestUtils.setField(service, "btnAbilityRegistry", registry);
        ReflectionTestUtils.setField(service, "configService", configService);

        var config = service.configLoggedInUserapp(new Userapp());
        assertThat(config.getAbility()).containsKeys("heartbeat", "peer_scoring_model");

        String json = new ObjectMapper().writeValueAsString(config).replace("{rooturl}", "https://sparkle.example");
        assertThat(json).contains("https://sparkle.example/ping/plugins/peerml-scorer/model");

        // Disabled dynamic ability is excluded
        SparkleBtnAbility disabled = new TestAbility("peer_scoring_model", "{rooturl}/ping/plugins/peerml-scorer/model", false);
        registry.register("peerml-scorer", disabled);
        var updated = service.configLoggedInUserapp(new Userapp());
        assertThat(updated.getAbility()).containsKey("heartbeat").doesNotContainKey("peer_scoring_model");

        // Unregister removes plugin's dynamic abilities cleanly
        registry.unregisterPlugin("peerml-scorer");
        assertThat(registry.allAbilities()).extracting(SparkleBtnAbility::getConfigKey)
                .containsExactly("heartbeat");
        assertThat(registry.dynamicAbilities()).isEmpty();
    }

    private record TestAbility(String configKey, String endpoint, boolean enabled) implements SparkleBtnAbility {
        @Override
        public String getConfigKey() {
            return configKey;
        }

        public String getEndpoint() {
            return endpoint;
        }

        @Override
        public boolean isEnabled() {
            return enabled;
        }
    }
}
