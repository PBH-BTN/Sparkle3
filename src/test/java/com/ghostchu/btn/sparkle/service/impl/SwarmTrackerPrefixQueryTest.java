package com.ghostchu.btn.sparkle.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ghostchu.btn.sparkle.controller.ui.dto.TextMatchMode;
import com.ghostchu.btn.sparkle.controller.ui.swarmtracker.dto.SwarmTrackerQueryDto;
import com.ghostchu.btn.sparkle.entity.SwarmTracker;
import com.ghostchu.btn.sparkle.mapper.SwarmTrackerMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SwarmTrackerPrefixQueryTest {
    private SwarmTrackerMapper mapper;
    private SwarmTrackerServiceImpl service;

    @BeforeEach
    void setUp() {
        mapper = mock(SwarmTrackerMapper.class);
        service = new SwarmTrackerServiceImpl();
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
    }

    @Test
    void computesExactUtf8UpperBoundsForPrefixRanges() {
        assertThat(PeerRecordFilters.nextPrefix("-XL0020-")).isEqualTo("-XL0020.");
        assertThat(PeerRecordFilters.nextPrefix("A%B_")).isEqualTo("A%B`");
        assertThat(PeerRecordFilters.nextPrefix("foo\\")).isEqualTo("foo]");
        assertThat(PeerRecordFilters.nextPrefix("foo!")).isEqualTo("foo\"");
        assertThat(PeerRecordFilters.nextPrefix("a\uD7FF")).isEqualTo("a\uE000");
        assertThat(PeerRecordFilters.nextPrefix("a\uFFFF")).isEqualTo("a\uD800\uDC00");
        assertThat(PeerRecordFilters.nextPrefix("a\uDBFF\uDFFF")).isEqualTo("b");
        assertThat(PeerRecordFilters.nextPrefix("\uDBFF\uDFFF")).isNull();
        assertThat(PeerRecordFilters.isValidUnicodeScalarString("valid-\uD83D\uDE00")).isTrue();
        assertThat(PeerRecordFilters.isValidUnicodeScalarString("bad-\uD800-tail")).isFalse();
    }

    @Test
    void rejectsNonWhitelistedSortColumnsAndBuildsGuardedOrderClauses() {
        var guarded = new SwarmTrackerMapper.SqlSortOrder("last_time_seen", true, true);
        assertThat(guarded.getInnerOrderBy()).isEqualTo("last_time_seen + INTERVAL '0 seconds' DESC, id DESC");
        assertThat(guarded.getOuterOrderBy()).isEqualTo("s.last_time_seen DESC, s.id DESC");

        var unguarded = new SwarmTrackerMapper.SqlSortOrder("last_time_seen", false, false);
        assertThat(unguarded.getInnerOrderBy()).isEqualTo("last_time_seen ASC, id ASC");
        assertThat(unguarded.getOuterOrderBy()).isEqualTo("s.last_time_seen ASC, s.id ASC");

        var traffic = new SwarmTrackerMapper.SqlSortOrder("from_peer_traffic", true, true);
        assertThat(traffic.getInnerOrderBy()).isEqualTo("from_peer_traffic DESC, id DESC");
        assertThat(traffic.getOuterOrderBy()).isEqualTo("s.from_peer_traffic DESC, s.id DESC");

        assertThatThrownBy(() -> new SwarmTrackerMapper.SqlSortOrder("last_time_seen; DROP TABLE swarm_tracker", true, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void peerIdPrefixQueryUsesPatternRangeAndGuardedDeferredPagination() {
        var row = new SwarmTracker().setId(42L).setPeerId("-XL0020-abcdef123456");
        when(mapper.countByFilter(any())).thenReturn(250L);
        when(mapper.selectPageByDeferredIds(any(), any(), anyLong(), anyLong())).thenReturn(List.of(row));

        var dto = new SwarmTrackerQueryDto();
        dto.setPeerId("  -XL0020-  ");
        dto.setPeerIdMatchMode(TextMatchMode.PREFIX);
        dto.setSortBy("last_time_seen");
        dto.setSortOrder("desc");

        var page = service.querySwarmTracker(dto, null, new Page<>(2, 100));

        assertThat(page.getTotal()).isEqualTo(250L);
        assertThat(page.getPages()).isEqualTo(3L);
        assertThat(page.getRecords()).containsExactly(row);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<QueryWrapper<SwarmTracker>> wrapperCaptor = ArgumentCaptor.forClass(QueryWrapper.class);
        ArgumentCaptor<SwarmTrackerMapper.SqlSortOrder> sortCaptor =
                ArgumentCaptor.forClass(SwarmTrackerMapper.SqlSortOrder.class);
        verify(mapper).countByFilter(wrapperCaptor.capture());
        verify(mapper).selectPageByDeferredIds(any(), sortCaptor.capture(), eq(100L), eq(100L));
        verify(mapper, never()).selectPage(any(), any());

        QueryWrapper<SwarmTracker> filter = wrapperCaptor.getValue();
        assertThat(filter.getSqlSegment())
                .contains("private_torrent IS TRUE")
                .contains("peer_id ~>=~ #{ew.paramNameValuePairs.MPGENVAL1}")
                .contains("peer_id ~<~ #{ew.paramNameValuePairs.MPGENVAL2}")
                .doesNotContain("ORDER BY");
        assertThat(filter.getParamNameValuePairs())
                .containsEntry("MPGENVAL1", "-XL0020-")
                .containsEntry("MPGENVAL2", "-XL0020.");
        assertThat(sortCaptor.getValue().guardTimestampIndex()).isTrue();
        assertThat(sortCaptor.getValue().getInnerOrderBy())
                .isEqualTo("last_time_seen + INTERVAL '0 seconds' DESC, id DESC");
    }

    @Test
    void skipsDeferredFetchWhenCountIsZeroOrOffsetPastEnd() {
        var dto = new SwarmTrackerQueryDto();
        dto.setPeerId("-XL0020-");
        dto.setPeerIdMatchMode(TextMatchMode.PREFIX);

        when(mapper.countByFilter(any())).thenReturn(0L);
        var empty = service.querySwarmTracker(dto, null, new Page<>(1, 100));
        assertThat(empty.getTotal()).isZero();
        assertThat(empty.getRecords()).isEmpty();

        when(mapper.countByFilter(any())).thenReturn(50L);
        var pastEnd = service.querySwarmTracker(dto, null, new Page<>(2, 100));
        assertThat(pastEnd.getTotal()).isEqualTo(50L);
        assertThat(pastEnd.getRecords()).isEmpty();

        verify(mapper, never()).selectPageByDeferredIds(any(), any(), anyLong(), anyLong());
    }

    @Test
    void relaxesTimestampIndexGuardOnlyForHugeLowOffsetResultSets() {
        var dto = new SwarmTrackerQueryDto();
        dto.setPeerId("-");
        dto.setPeerIdMatchMode(TextMatchMode.PREFIX);

        when(mapper.countByFilter(any())).thenReturn(3_000_000L);
        when(mapper.selectPageByDeferredIds(any(), any(), anyLong(), anyLong())).thenReturn(List.of());

        service.querySwarmTracker(dto, null, new Page<>(1, 100));
        service.querySwarmTracker(dto, null, new Page<>(12, 100));

        ArgumentCaptor<SwarmTrackerMapper.SqlSortOrder> sortCaptor =
                ArgumentCaptor.forClass(SwarmTrackerMapper.SqlSortOrder.class);
        verify(mapper).selectPageByDeferredIds(any(), sortCaptor.capture(), eq(100L), eq(0L));
        assertThat(sortCaptor.getValue().guardTimestampIndex()).isFalse();

        ArgumentCaptor<SwarmTrackerMapper.SqlSortOrder> deepSortCaptor =
                ArgumentCaptor.forClass(SwarmTrackerMapper.SqlSortOrder.class);
        verify(mapper).selectPageByDeferredIds(any(), deepSortCaptor.capture(), eq(100L), eq(1100L));
        assertThat(deepSortCaptor.getValue().guardTimestampIndex()).isTrue();
    }

    @Test
    void naPrefixSearchStillIncludesNullAndEmptyPeerIds() {
        var dto = new SwarmTrackerQueryDto();
        dto.setPeerId("N/A");
        dto.setPeerIdMatchMode(TextMatchMode.PREFIX);

        when(mapper.countByFilter(any())).thenReturn(0L);
        service.querySwarmTracker(dto, null, new Page<>(1, 100));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<QueryWrapper<SwarmTracker>> wrapperCaptor = ArgumentCaptor.forClass(QueryWrapper.class);
        verify(mapper).countByFilter(wrapperCaptor.capture());
        assertThat(wrapperCaptor.getValue().getSqlSegment())
                .contains("peer_id ~>=~", "peer_id ~<~", "peer_id IS NULL", "peer_id =");
        assertThat(wrapperCaptor.getValue().getParamNameValuePairs().values()).contains("N/A", "N/B", "");
    }
}
