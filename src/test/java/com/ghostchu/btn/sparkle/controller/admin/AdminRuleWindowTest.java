package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.entity.Rule;
import com.ghostchu.btn.sparkle.service.IRuleService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminRuleWindowTest {
    private final IRuleService rules = mock(IRuleService.class);

    @Test
    void tagRulesRequireAnExistingTagId() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new AdminRuleController(rules)).build();
        String body = """
                {"type":"ip_tag","category":"Example","content":"%s"}
                """;
        for (String invalid : java.util.List.of("0", "192.0.2.1", "9999999999999999999", "42")) {
            mvc.perform(post("/api/admin/rules").contentType("application/json").content(body.formatted(invalid)))
                    .andExpect(status().isBadRequest());
        }
        verify(rules, never()).save(any());
        doAnswer(call -> {
            call.<java.util.List<Rule>>getArgument(0).getFirst().setTagName("Example");
            return null;
        }).when(rules).resolveTagNames(anyList());
        mvc.perform(post("/api/admin/rules").contentType("application/json").content(body.formatted("42")))
                .andExpect(status().isOk());
        verify(rules).save(argThat(rule -> "42".equals(rule.getContent())));
    }

    @Test
    void acceptsOpenBoundsAndClearsBothOnEdit() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new AdminRuleController(rules)).build();
        var existing = new Rule().setId(7L).setEndsAt(OffsetDateTime.now());
        when(rules.getById(7L)).thenReturn(existing);
        String base = """
                {"type":"port","category":"Example","content":"6881"
                """;
        mvc.perform(put("/api/admin/rules/7").contentType("application/json")
                .content(base + ",\"startsAt\":\"2026-12-21T10:00:00+08:00\"}")).andExpect(status().isOk());
        assertEquals(OffsetDateTime.parse("2026-12-21T02:00:00Z").toInstant(), existing.getStartsAt().toInstant());
        assertNull(existing.getEndsAt());
        mvc.perform(put("/api/admin/rules/7").contentType("application/json")
                .content(base + ",\"startsAt\":null,\"endsAt\":null}")).andExpect(status().isOk());
        assertNull(existing.getStartsAt());
        assertNull(existing.getEndsAt());
        verify(rules, times(2)).updateById(existing);
        mvc.perform(post("/api/admin/rules").contentType("application/json").content(base + """
                ,"startsAt":"2026-12-21T10:00:00+08:00","endsAt":"2026-12-21T02:00:00Z"}
                """)).andExpect(status().isBadRequest());
        verify(rules, never()).save(any());
    }
}
