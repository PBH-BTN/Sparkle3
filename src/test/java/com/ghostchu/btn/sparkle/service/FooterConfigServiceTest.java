package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterAudience;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterConfigView;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterRightSidebarBlock;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterRightSidebarBlockType;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterRightSidebarIconItem;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterSupportButton;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class FooterConfigServiceTest {
    private final FooterConfigService service = new FooterConfigService(
            mock(DatabaseConfigService.class), new ObjectMapper());

    private FooterConfigView config(List<FooterSupportButton> buttons) {
        return new FooterConfigView("", "", null, "", null, List.of(), null, null, null, null, List.of(), buttons, null);
    }

    private FooterConfigView configWithBlocks(List<FooterSupportButton> buttons,
                                              List<FooterRightSidebarBlock> blocks) {
        return new FooterConfigView("", "", null, "", null, List.of(), null, null, null, null, List.of(), buttons, blocks);
    }

    @Test
    void buildInfoAudienceDefaultsToModeratorAndPersistsConfiguredValue() throws Exception {
        assertEquals(FooterAudience.MODERATOR, service.update(config(List.of()), 1L).buildInfoAudience());
        assertEquals(FooterAudience.AUTHENTICATED, service.update(new FooterConfigView(
                "", "", null, "", null, List.of(), null, null, null, FooterAudience.AUTHENTICATED, List.of(), List.of(), List.of()
        ), 1L).buildInfoAudience());
        assertEquals(FooterAudience.MODERATOR, service.update(new FooterConfigView(
                "", "", null, "", null, List.of(), null, null, null, FooterAudience.MODERATOR, List.of(), List.of(), List.of()
        ), 1L).buildInfoAudience());
        assertEquals(FooterAudience.ADMIN, service.update(new FooterConfigView(
                "", "", null, "", null, List.of(), null, null, null, FooterAudience.ADMIN, List.of(), List.of(), List.of()
        ), 1L).buildInfoAudience());
    }

    @Test
    void preservesOrderAndAllowsRemovingAllButtons() throws Exception {
        var buttons = List.of(new FooterSupportButton("支持", "Support", "https://example.com/a", "/images/a.svg"),
                new FooterSupportButton("咖啡", "Coffee", "/support", "https://example.com/icon.svg"));
        assertEquals(buttons, service.update(config(buttons), 1L).supportButtons());
        assertTrue(service.update(config(List.of()), 1L).supportButtons().isEmpty());
    }

    @Test
    void oldConfigurationRetainsDefaultAfdianButton() throws Exception {
        var buttons = service.update(config(null), 1L).supportButtons();
        assertEquals("https://ifdian.net/a/Ghost_chu", buttons.getFirst().href());
        assertEquals("/img/afdian-support.svg", buttons.getFirst().iconUrl());
    }

    @Test
    void rejectsUnsafeLinksIconsAndExcessiveButtons() {
        for (String url : List.of("", "javascript:alert(1)", "//example.com", "/\\example.com", "https:no-host", "data:image/svg+xml,test")) {
            assertThrows(BusinessException.class, () -> service.update(config(List.of(
                    new FooterSupportButton("支持", "Support", url, "/images/a.svg"))), 1L));
            assertThrows(BusinessException.class, () -> service.update(config(List.of(
                    new FooterSupportButton("支持", "Support", "/support", url))), 1L));
        }
        assertThrows(BusinessException.class, () -> service.update(config(Collections.nCopies(13,
                new FooterSupportButton("支持", "Support", "/support", "/img/a.svg"))), 1L));
        assertThrows(BusinessException.class, () -> service.update(config(List.of(
                new FooterSupportButton("", "", "/support", "/img/a.svg"))), 1L));
    }

    @Test
    void savesAndNormalizesAllRightSidebarBlockTypes() throws Exception {
        var blocks = List.of(
                new FooterRightSidebarBlock(FooterRightSidebarBlockType.BADGE, "kofi-blue", "https://ignored.example/x.png",
                        "Ko-fi 支持", "Support on Ko-fi", "https://ko-fi.com/pbhbtn", List.of()),
                new FooterRightSidebarBlock(FooterRightSidebarBlockType.BADGE, "custom", "/img/custom.svg",
                        "自定义", "Custom", "https://example.com", List.of()),
                new FooterRightSidebarBlock(FooterRightSidebarBlockType.ICON_ROW, "", "", "", "", "",
                        List.of(
                                new FooterRightSidebarIconItem("github", "https://ignored.example/i.svg",
                                        "GitHub", "GitHub", "https://github.com/PBH-BTN"),
                                new FooterRightSidebarIconItem("email", "",
                                        "联系邮箱", "Email", "mailto:ops@example.com"),
                                new FooterRightSidebarIconItem("custom", "/img/mini.svg",
                                        "站外", "External", "https://example.com/ext")
                        )),
                new FooterRightSidebarBlock(FooterRightSidebarBlockType.TEXT, "", "",
                        "纯文本提示", "Plain text note", "", List.of()),
                new FooterRightSidebarBlock(FooterRightSidebarBlockType.TEXT, "", "",
                        "查看文档", "View docs", "https://docs.example.com", List.of())
        );

        var saved = service.update(configWithBlocks(List.of(), blocks), 1L).rightSidebarBlocks();
        assertEquals(5, saved.size());
        assertEquals("kofi-blue", saved.get(0).badgePreset());
        assertEquals("", saved.get(0).iconUrl());
        assertEquals("custom", saved.get(1).badgePreset());
        assertEquals("/img/custom.svg", saved.get(1).iconUrl());
        assertEquals("", saved.get(2).items().get(0).iconUrl());
        assertEquals("mailto:ops@example.com", saved.get(2).items().get(1).href());
        assertEquals("/img/mini.svg", saved.get(2).items().get(2).iconUrl());
        assertEquals("", saved.get(3).href());
        assertEquals("https://docs.example.com", saved.get(4).href());
    }

    @Test
    void allowsClearingRightSidebarBlocksWithoutRestoringDefaultAfdian() throws Exception {
        var result = service.update(configWithBlocks(null, List.of()), 1L);
        assertTrue(result.rightSidebarBlocks().isEmpty());
        assertTrue(result.supportButtons().isEmpty());
    }

    @Test
    void synthesizesRightSidebarBlocksFromLegacySupportButtons() throws Exception {
        var legacy = List.of(
                new FooterSupportButton("爱发电", "Afdian", "https://ifdian.net/a/Ghost_chu", "/img/afdian-support.svg"),
                new FooterSupportButton("自定义", "Custom", "https://example.com", "https://example.com/badge.png")
        );
        var blocks = service.update(config(legacy), 1L).rightSidebarBlocks();
        assertEquals(2, blocks.size());
        assertEquals(FooterRightSidebarBlockType.BADGE, blocks.get(0).type());
        assertEquals("afdian", blocks.get(0).badgePreset());
        assertEquals("", blocks.get(0).iconUrl());
        assertEquals("custom", blocks.get(1).badgePreset());
        assertEquals("https://example.com/badge.png", blocks.get(1).iconUrl());
    }

    @Test
    void rejectsInvalidRightSidebarBlocks() {
        assertThrows(BusinessException.class, () -> service.update(configWithBlocks(List.of(),
                List.of(new FooterRightSidebarBlock(FooterRightSidebarBlockType.BADGE, "unknown-preset", "",
                        "支持", "Support", "https://example.com", List.of()))), 1L));
        assertThrows(BusinessException.class, () -> service.update(configWithBlocks(List.of(),
                List.of(new FooterRightSidebarBlock(FooterRightSidebarBlockType.BADGE, "custom", "",
                        "支持", "Support", "https://example.com", List.of()))), 1L));
        assertThrows(BusinessException.class, () -> service.update(configWithBlocks(List.of(),
                List.of(new FooterRightSidebarBlock(FooterRightSidebarBlockType.ICON_ROW, "", "", "", "", "",
                        List.of()))), 1L));
        assertThrows(BusinessException.class, () -> service.update(configWithBlocks(List.of(),
                Collections.nCopies(21, new FooterRightSidebarBlock(FooterRightSidebarBlockType.TEXT, "", "",
                        "文", "Text", "", List.of()))), 1L));
        assertThrows(BusinessException.class, () -> service.update(configWithBlocks(List.of(),
                List.of(new FooterRightSidebarBlock(FooterRightSidebarBlockType.ICON_ROW, "", "", "", "", "",
                        Collections.nCopies(17, new FooterRightSidebarIconItem("github", "",
                                "GitHub", "GitHub", "https://github.com"))))), 1L));
        for (String unsafe : List.of("javascript:alert(1)", "data:image/svg+xml,test", "//evil.com", "mailto:not-an-email")) {
            assertThrows(BusinessException.class, () -> service.update(configWithBlocks(List.of(),
                    List.of(new FooterRightSidebarBlock(FooterRightSidebarBlockType.TEXT, "", "",
                            "链接", "Link", unsafe, List.of()))), 1L));
        }
        assertThrows(BusinessException.class, () -> service.update(configWithBlocks(List.of(),
                List.of(new FooterRightSidebarBlock(FooterRightSidebarBlockType.TEXT, "", "",
                        "", "", "", List.of()))), 1L));
        assertThrows(BusinessException.class, () -> service.update(configWithBlocks(List.of(),
                List.of(new FooterRightSidebarBlock(FooterRightSidebarBlockType.ICON_ROW, "", "", "", "", "",
                        List.of(new FooterRightSidebarIconItem("custom", "data:image/svg+xml,x",
                                "图标", "Icon", "https://example.com"))))), 1L));
    }
}
