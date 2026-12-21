package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.RuntimeConfigView;
import com.ghostchu.btn.sparkle.entity.NavigationItem;
import com.ghostchu.btn.sparkle.mapper.NavigationItemMapper;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NavigationServiceTest {
    @Test
    void banLadderIsIndependentOfSwarmRankingAndRespectsSavedVisibility() {
        var mapper = mock(NavigationItemMapper.class);
        var config = mock(AdminConfigService.class);
        when(config.get()).thenReturn(mock(RuntimeConfigView.class));
        var items = new LinkedHashMap<String, NavigationItem>();
        when(mapper.selectById(anyString())).thenAnswer(call -> items.get(call.getArgument(0)));
        when(mapper.insert(any(NavigationItem.class))).thenAnswer(call -> {
            NavigationItem item = call.getArgument(0);
            assertNull(items.put(item.getId(), item));
            return 1;
        });
        when(mapper.selectList(any())).thenAnswer(call -> List.copyOf(items.values()));
        var service = new NavigationService(mapper, config);
        var ladder = service.listAdmin().stream().filter(row -> row.id().equals("builtin-ban-ladder")).findFirst().orElseThrow();
        assertTrue(ladder.builtIn());
        assertEquals("封禁天梯", ladder.labelZh());
        assertTrue(service.listPublic().stream().anyMatch(row -> row.href().equals("/ban-ladder")));
        items.get(ladder.id()).setEnabled(false);
        assertFalse(new NavigationService(mapper, config).listPublic().stream().anyMatch(row -> row.id().equals(ladder.id())));
    }
}
