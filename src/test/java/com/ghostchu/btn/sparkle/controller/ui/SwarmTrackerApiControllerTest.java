package com.ghostchu.btn.sparkle.controller.ui;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ghostchu.btn.sparkle.entity.SwarmTracker;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.entity.Torrent;
import com.ghostchu.btn.sparkle.mapper.TorrentMapper;
import com.ghostchu.btn.sparkle.security.SwarmVisibility;
import com.ghostchu.btn.sparkle.service.IpTagService;
import com.ghostchu.btn.sparkle.service.TorrentDetailsService;
import com.ghostchu.btn.sparkle.controller.ui.swarmtracker.SwarmTrackerApiController;
import com.ghostchu.btn.sparkle.service.ISwarmTrackerService;
import com.ghostchu.btn.sparkle.service.ITorrentService;
import com.ghostchu.btn.sparkle.service.IUserappService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SwarmTrackerApiControllerTest {
    @Test
    void tagsFollowCurrentAccessEvenWhenTheSameTorrentIsRequestedAgain() {
        var torrents = mock(TorrentMapper.class);
        var access = mock(SwarmVisibility.class);
        when(access.currentViewer()).thenReturn(true, false);
        when(torrents.selectList(any())).thenReturn(List.of(new Torrent().setId(10L)));
        when(torrents.findTags(List.of(10L))).thenReturn(List.of(
                new TorrentMapper.TagRow(10L, "one"), new TorrentMapper.TagRow(10L, "two")));
        var service = new TorrentDetailsService(torrents, access);
        service.populate(List.of(10L), id -> id, (id, details) ->
                org.junit.jupiter.api.Assertions.assertEquals(List.of("one", "two"), details.tags()));
        service.populate(List.of(10L), id -> id, (id, details) ->
                org.junit.jupiter.api.Assertions.assertNull(details.tags()));
        org.mockito.Mockito.verify(torrents).findTags(any());
    }

    @Test
    void unknownInfoHashReturnsAnEmptyResultWithoutSearchingAllTorrents() throws Exception {
        var tracker = mock(ISwarmTrackerService.class);
        var controller = new SwarmTrackerApiController();
        ReflectionTestUtils.setField(controller, "ipTags", mock(IpTagService.class));
        ReflectionTestUtils.setField(controller, "swarmTrackerService", tracker);
        ReflectionTestUtils.setField(controller, "torrentService", mock(ITorrentService.class));

        MockMvcBuilders.standaloneSetup(controller).build()
                .perform(post("/api/swarmtracker/query").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"infoHash":"0123456789abcdef0123456789abcdef01234567","page":1,"size":100}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.records").isEmpty());

        verifyNoInteractions(tracker);
    }

    @Test
    void returnsUserappIdAndSuspendedStatus() throws Exception {
        var now = OffsetDateTime.now();
        var tracker = mock(ISwarmTrackerService.class);
        Page<SwarmTracker> page = new Page<>(1, 100);
        page.setRecords(List.of(
                new SwarmTracker().setId(1L).setUserappsId(201L).setTorrentId(10L),
                new SwarmTracker().setId(2L).setUserappsId(202L).setTorrentId(11L)
        ));
        when(tracker.querySwarmTracker(any(), any(), any())).thenReturn(page);

        var userappService = mock(IUserappService.class);
        when(userappService.list(any(QueryWrapper.class))).thenReturn(List.of(
                new Userapp().setId(201L).setBannedAt(now.minusHours(2)),
                new Userapp().setId(202L)
        ));

        var controller = new SwarmTrackerApiController();
        var torrents = mock(TorrentMapper.class);
        when(torrents.selectList(any())).thenReturn(List.of(new Torrent().setId(10L)
                .setTorrentIdentifier("anonymous-id").setSize(9007199254740993L)
                .setInfoHash("hidden").setTorrentName("hidden")));
        ReflectionTestUtils.setField(controller, "torrentDetails", new TorrentDetailsService(torrents, mock(SwarmVisibility.class)));
        ReflectionTestUtils.setField(controller, "ipTags", mock(IpTagService.class));
        ReflectionTestUtils.setField(controller, "swarmTrackerService", tracker);
        ReflectionTestUtils.setField(controller, "torrentService", mock(ITorrentService.class));
        ReflectionTestUtils.setField(controller, "userappService", userappService);

        MockMvcBuilders.standaloneSetup(controller).build()
                .perform(post("/api/swarmtracker/query").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"page\":1,\"size\":100}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.records[0].torrentDetails.identifier").value("anonymous-id"))
                .andExpect(jsonPath("$.records[0].torrentDetails.size").value("9007199254740993"))
                .andExpect(jsonPath("$.records[0].torrentDetails.tags").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.records[0].torrentDetails.infoHash").doesNotExist())
                .andExpect(jsonPath("$.records[0].torrentDetails.torrentName").doesNotExist())
                .andExpect(jsonPath("$.records[1].torrentDetails").doesNotExist())
                .andExpect(jsonPath("$.records[0].userappId").value(201))
                .andExpect(jsonPath("$.records[0].userappSuspended").value(true))
                .andExpect(jsonPath("$.records[1].userappId").value(202))
                .andExpect(jsonPath("$.records[1].userappSuspended").value(false));
        org.mockito.Mockito.verify(torrents).selectList(any());
    }
}
