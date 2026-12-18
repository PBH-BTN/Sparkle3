package com.ghostchu.btn.sparkle.controller.ui;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ghostchu.btn.sparkle.controller.handler.GlobalExceptionHandler;
import com.ghostchu.btn.sparkle.controller.ui.banhistory.BanHistoryApiController;
import com.ghostchu.btn.sparkle.controller.ui.clientdiscovery.ClientDiscoveryApiController;
import com.ghostchu.btn.sparkle.controller.ui.swarmtracker.SwarmTrackerApiController;
import com.ghostchu.btn.sparkle.mapper.BanHistoryMapper;
import com.ghostchu.btn.sparkle.mapper.ClientDiscoveryMapper;
import com.ghostchu.btn.sparkle.mapper.SwarmTrackerMapper;
import com.ghostchu.btn.sparkle.service.impl.BanHistoryServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.ClientDiscoveryServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.SwarmTrackerServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PeerRecordFilterTest {
    private MockMvc mvc;
    private QueryWrapper<?> query;
    private Page<?> page;

    @BeforeEach
    void setUp() {
        var bans = new BanHistoryApiController();
        var swarm = new SwarmTrackerApiController();
        var clients = new ClientDiscoveryApiController();
        wire(bans, "banHistoryService", new BanHistoryServiceImpl(), mock(BanHistoryMapper.class));
        wire(swarm, "swarmTrackerService", new SwarmTrackerServiceImpl(), mock(SwarmTrackerMapper.class));
        wire(clients, "clientDiscoveryService", new ClientDiscoveryServiceImpl(), mock(ClientDiscoveryMapper.class));
        mvc = MockMvcBuilders.standaloneSetup(bans, swarm, clients)
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    private <T> void wire(Object controller, String field, Object service, BaseMapper<T> mapper) {
        doAnswer(invocation -> {
            page = invocation.getArgument(0);
            query = invocation.getArgument(1);
            return page;
        }).when(mapper).selectPage(any(), any());
        if (mapper instanceof SwarmTrackerMapper swarmMapper) {
            doAnswer(invocation -> {
                query = invocation.getArgument(0);
                return 1L;
            }).when(swarmMapper).countByFilter(any());
            doAnswer(invocation -> {
                query = invocation.getArgument(0);
                return java.util.List.of();
            }).when(swarmMapper).selectPageByDeferredIds(any(), any(), anyLong(), anyLong());
        }
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(controller, field, service);
    }

    private ResultActions search(String dataset, String json) throws Exception {
        return mvc.perform(post("/api/" + dataset + "/query").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @ParameterizedTest
    @ValueSource(strings = {"banhistory", "swarmtracker", "clientdiscovery"})
    void supportsIndependentLiteralModesAndMissingNames(String dataset) throws Exception {
        search(dataset, """
                {"peerId":"qB", "peerIdMatchMode":"CONTAINS", "peerClientName":"N/A", "peerClientNameMatchMode":"PREFIX"}
                """).andExpect(status().isOk());
        assertThat(query.getSqlSegment()).contains("peer_id LIKE", "peer_client_name ILIKE",
                "peer_client_name IS NULL", "peer_client_name =");
        assertThat(query.getParamNameValuePairs().values()).contains("%qB%", "N/A%", "");

        search(dataset, """
                {"peerId":"-qB", "peerIdMatchMode":"PREFIX", "peerClientName":"_100%", "peerClientNameMatchMode":"CONTAINS"}
                """).andExpect(status().isOk());
        if (dataset.equals("swarmtracker")) {
            assertThat(query.getSqlSegment()).contains("peer_id ~>=~", "peer_id ~<~", "peer_client_name ILIKE");
            assertThat(query.getParamNameValuePairs().values()).contains("-qB", "-qC").doesNotContain("%_100%%");
        } else {
            assertThat(query.getSqlSegment()).contains("peer_id LIKE", "peer_client_name ILIKE");
            assertThat(query.getParamNameValuePairs().values()).contains("-qB%").doesNotContain("%_100%%");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"banhistory", "swarmtracker", "clientdiscovery"})
    void keepsLegacyDefaultsAndRejectsUnknownModes(String dataset) throws Exception {
        search(dataset, """
                {"peerId":"qB","peerClientName":"client"}
                """).andExpect(status().isOk());
        assertThat(query.getSqlSegment()).contains("peer_id LIKE", "peer_client_name LIKE");
        String prefix = dataset.equals("banhistory") ? "" : "%";
        assertThat(query.getParamNameValuePairs().values()).contains(prefix + "qB%", prefix + "client%");
        search(dataset, """
                {"peerId":"abc", "peerIdMatchMode":"invalid"}
                """).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("peer_filter_invalid"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"banhistory", "swarmtracker"})
    void validatesGeoIpAndCountsOnlyEffectiveFilters(String dataset) throws Exception {
        search(dataset, """
                {"geoIp":{"countryIso":" ","isp":""}}
                """).andExpect(status().isOk());
        assertThat(page.searchCount()).isFalse();
        search(dataset, """
                {"geoIp":{"countryIso":"cn","cityIso":"4105","asNumber":"AS64512","isp":"te_le%","netType":"宽带"}}
                """).andExpect(status().isOk());
        assertThat(page.searchCount()).isTrue();
        assertThat(query.getSqlSegment()).contains("peer_geoip @>", "string_to_array", "network,isp", "network,netType");
        assertThat(query.getParamNameValuePairs().values()).contains("%te!_le!%%", "%宽带%");
        search(dataset, """
                {"geoIp":{"unsupported":"value"}}
                """).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("peer_filter_invalid"));
        for (var invalid : new String[]{"\"countryIso\":\"CHN\"", "\"asNumber\":\"4294967296\"",
                "\"cityIso\":\"0\"", "\"cityIso\":\"abc\""}) {
            search(dataset, "{\"geoIp\":{" + invalid + "}}").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("peer_filter_geo_invalid"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"banhistory", "swarmtracker"})
    void checksAddressesAndSkipsCountingWhenOnlyModesAreSet(String dataset) throws Exception {
        search(dataset, """
                {"peerIdMatchMode":"PREFIX","peerClientNameMatchMode":"CONTAINS"}
                """).andExpect(status().isOk());
        assertThat(page.searchCount()).isFalse();
        for (var invalid : new String[]{"192.0.2.1/33", "2001:db8::/129", "example.org", "192.0.2.1:1234"}) {
            search(dataset, "{\"peerIp\":\"" + invalid + "\"}").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("peer_filter_ip_invalid"));
        }
        search(dataset, "{\"peerPort\":65536}").andExpect(status().isBadRequest());
    }

    @Test
    void validatesSwarmBoundsAndAcceptsLargeByteCounters() throws Exception {
        search("swarmtracker", """
                {"torrentId":"91","peerProgressMin":0.1235,"peerProgressMax":0.1235,"userProgressMin":0,
                 "fromPeerTraffic":"9007199254740993","toPeerTraffic":"0","lastTimeSeenBefore":"2026-12-12T00:00:00Z"}
                """).andExpect(status().isOk());
        assertThat(query.getSqlSegment()).contains("torrent_id =", "peer_progress >=", "peer_progress <",
                "user_progress >=", "last_time_seen <=", "from_peer_traffic >=", "to_peer_traffic >=");
        assertThat(query.getParamNameValuePairs().values()).contains(91L, 9007199254740993L, 0L);
        assertThat(page.searchCount()).isTrue();
        for (var invalid : new String[]{"\"firstTimeSeenAfter\":\"yesterday\"", "\"peerProgressMin\":1.5",
                "\"userProgressMin\":0.9,\"userProgressMax\":0.4", "\"toPeerTraffic\":-1",
                "\"lastTimeSeenAfter\":\"2026-12-12T00:00:00Z\",\"lastTimeSeenBefore\":\"2026-12-11T00:00:00Z\""}) {
            search("swarmtracker", "{" + invalid + "}").andExpect(status().isBadRequest());
        }
    }
}
