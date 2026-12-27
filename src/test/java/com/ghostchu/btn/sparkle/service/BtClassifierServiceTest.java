package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.AdminBtExtensionController;
import com.ghostchu.btn.sparkle.controller.admin.dto.BtClassifierModels.Preview;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.BtExtensionMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class BtClassifierServiceTest {
    private static final String RULES = """
            {"enabled":true,"tags":["Video","HD","Other"],"rules":[
              {"enabled":true,"any":["1080p","2160p"],"all":["series"],"exclude":["trailer"],
               "extensions":["mkv"],"minMiB":1,"maxMiB":2,"tags":["Video","HD"],"stop":false},
              {"enabled":true,"any":[],"all":[],"exclude":[],"extensions":["mkv"],"tags":["Video"],"stop":true},
              {"enabled":true,"any":["series"],"all":[],"exclude":[],"extensions":[],"tags":["Other"],"stop":false}
            ]}
            """;
    private final DatabaseConfigService config = mock(DatabaseConfigService.class);
    private final BtExtensionMapper mapper = mock(BtExtensionMapper.class);
    private final BtClassifierService service = new BtClassifierService(config, mapper);

    @Test
    void previewUsesTheImportRulesWithoutWriting() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new AdminBtExtensionController(mock(BtExtensionService.class), service)).build();
        var response = mvc.perform(post("/api/admin/bt-extensions/classifier/preview")
                .contentType("application/json").content("""
                        {"classifier":%s,"name":"Series.1080p.mkv","sizeMiB":2}
                        """.formatted(RULES))).andReturn().getResponse();
        assertEquals(200, response.getStatus());
        assertEquals("[\"Video\",\"HD\"]", response.getContentAsString());
        verifyNoInteractions(config, mapper);
    }

    @Test
    void orderedConditionsDeduplicateTagsAndRespectByteBoundaries() throws Exception {
        var policy = new BtClassifierService.Policy(BtClassifierService.parse(RULES));
        String name = "Series.1080P.MKV";
        assertEquals(List.of("Video", "HD"), policy.match(name, 1 << 20));
        assertEquals(List.of("Video", "HD"), policy.match(name, 2 << 20));
        assertEquals(List.of("Video"), policy.match(name, (2 << 20) + 1));
        assertEquals(List.of("Video"), policy.match(name, (1 << 20) - 1));
        assertEquals(List.of("Video"), policy.match("Trailer." + name, 1 << 20));
        assertEquals(List.of("Video"), policy.match("1080p.mkv", 1 << 20));
        assertEquals(List.of("Other"), policy.match(name + ".bak", 1 << 20));
        assertEquals("[]", policy.tagsForImport("unmatched", 1));
    }

    @Test
    void disabledImportsPreserveAssignmentsWhilePreviewTestsDrafts() throws Exception {
        var disabled = BtClassifierService.parse(RULES.replaceFirst("true", "false"));
        assertNull(new BtClassifierService.Policy(disabled).tagsForImport("Series.2160p.mkv", 1 << 20));
        assertEquals(List.of("Video", "HD"), service.preview(new Preview(disabled, "Series.2160p.mkv", 1)));
        verifyNoInteractions(config, mapper);
    }

    @Test
    void validatesReferencesAndReloadsOnNextCatalog() throws Exception {
        assertThrows(BusinessException.class, () -> BtClassifierService.parse(RULES.replaceFirst("HD", "SD")));
        assertThrows(BusinessException.class, () -> BtClassifierService.parse(RULES.replace("minMiB\":1", "minMiB\":3")));
        assertThrows(BusinessException.class, () -> BtClassifierService.parse(RULES.replace("[\"series\"]", "[]")));
        when(config.getRawValues(any())).thenReturn(Map.of()).thenReturn(Map.of(BtClassifierService.KEY, RULES));
        assertNull(service.forImport().tagsForImport("video.mkv", 123));
        assertEquals("[\"Video\"]", service.forImport().tagsForImport("video.mkv", 123));
        when(mapper.classifiedTags(1)).thenReturn("[\"Video\",\"HD\"]");
        assertEquals(List.of("Video", "HD"), service.lookup(1));
        assertTrue(service.lookup(2).isEmpty());
    }

    @Test
    void hardcodedDiscardedTagIsAllowedWithoutListingAndCancelsImport() throws Exception {
        String configWithDiscarded = """
                {"enabled":true,"tags":[],"rules":[
                  {"enabled":true,"any":["forbidden"],"all":[],"exclude":[],"extensions":[],
                   "tags":["*DISCARDED*"],"stop":true}
                ]}
                """;
        var parsed = BtClassifierService.parse(configWithDiscarded);
        var policy = new BtClassifierService.Policy(parsed);
        assertEquals(List.of(BtClassifierService.DISCARDED_TAG), policy.match("Forbidden.Content.mkv", 1024));
        assertTrue(policy.classifyForImport("Forbidden.Content.mkv", 1024).discarded());
        assertFalse(policy.classifyForImport("Normal.Content.mkv", 1024).discarded());
        assertEquals("[]", policy.classifyForImport("Normal.Content.mkv", 1024).tagsJson());
    }
}
