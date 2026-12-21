package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.ClientFeatureModels.Rule;
import com.ghostchu.btn.sparkle.controller.admin.dto.ClientFeatureModels.Rules;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.ClientFeatureMapper;
import com.ghostchu.btn.sparkle.util.PeerIdParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClientFeatureServiceTest {
    @Test
    void migrationPreservesFormatsAndCase() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V107__client_features.sql"));
        var rules = new Rules(1, List.of(new ObjectMapper().readValue(
                sql.substring(sql.indexOf('['), sql.lastIndexOf(']') + 1).replace("''", "'"), Rule[].class)));
        ClientFeatureService.validate(rules);
        var parser = new PeerIdParser(rules.rules());
        assertEquals("KTorrent", parser.classify("-KT1234-", null, parser.parse("-KT1234-")));
        assertEquals("KTorrent", parser.classify("-KT1234x", null, parser.parse("-KT1234x")));
        assertEquals("qBittorrent", parser.classify("2D7142343532302D", null, parser.parse("2D7142343532302D")));
        assertNotEquals(parser.classify("-LT1234-", null, parser.parse("-LT1234-")), parser.classify("-lt1234-", null, parser.parse("-lt1234-")));
        assertEquals("BitTornado", parser.classify("T03---", null, parser.parse("T03---")));
        assertEquals("Mainline", parser.classify("M7-0-2--", null, parser.parse("M7-0-2--")));
        assertEquals("Tixati", parser.classify("xyzTIX", null, parser.parse("xyzTIX")));
        assertEquals("BitLord", parser.classify("exbc12LORD", null, parser.parse("exbc12LORD")));
        assertFalse(parser.suspicious("KTorrent", "-KT1234-", null));
    }

    @Test
    void missingAnySharedRequirementWarnsWithoutChangingType() {
        var parser = new PeerIdParser(List.of(new Rule("PREFIX", "-KT", "KTorrent", "-KT", "KTorrent", 0, false),
                new Rule("NAME", "ktorrent", "KTorrent", "-KT", "KTorrent", 0, false)));
        assertEquals("KTorrent", parser.classify("-KT1234-", null, null));
        assertEquals("KTorrent", parser.classify(null, "KTorrent 5", null));
        assertTrue(parser.suspicious("KTorrent", "-KT1234-", null));
        assertTrue(parser.suspicious("KTorrent", "-ZZ", "KTorrent"));
        assertFalse(parser.suspicious("KTorrent", "-KT1234-", "ktorrent 5"));
        assertFalse(parser.suspicious(null, null, null));
    }

    @Test
    void combinationsRequireEveryConditionAndGroupsAreAlternatives() throws Exception {
        var rules = List.of(
                new Rule("AZ", "KT", "Base", "", "", 0, false),
                new Rule("AZ", "KT", "Variant", "", "verified", 0, true),
                new Rule("NAME", "custom", "Variant", "", "verified", 0, true),
                new Rule("PREFIX", "-XX", "Variant", "", "verified", 1, true),
                new Rule("NAME", "other", "Variant", "", "verified", 1, true),
                new Rule("PREFIX", "-YY", "Variant", "", "verified", 2, false),
                new Rule("NAME", "alternative", "Variant", "", "verified", 2, false));
        ClientFeatureService.validate(new Rules(1, rules));
        var parser = new PeerIdParser(rules);
        var kt = parser.parse("-KT1234-");
        assertEquals("Base", parser.classify(kt.peerId(), "other", kt));
        assertEquals("Variant", parser.classify(kt.peerId(), "CUSTOM", kt));
        assertNull(parser.classify("-XX", "custom", null));
        assertEquals("Variant", parser.classify("-XX", "other", null));
        assertEquals("Variant", parser.classify("-YY", null, null));
        assertEquals("Variant", parser.classify(null, "alternative", null));
        assertTrue(parser.suspicious("Variant", kt.peerId(), "CUSTOM"));
    }

    @Test
    void combinationCanCheckTwoFragmentsOfTheSamePeerId() {
        var parser = new PeerIdParser(List.of(
                new Rule("SIMPLE", "token1", "Custom", "", "", 0, true),
                new Rule("SIMPLE", "token2", "Custom", "", "", 0, true)));
        assertNull(parser.classify("token1", null, parser.parse("token1")));
        assertEquals("Custom", parser.classify("token1", null, parser.parse("token1token2")));
    }

    @Test
    void rejectsDuplicatesAndStaleRevisionsAndReloadsOnChange() throws Exception {
        var mapper = mock(ClientFeatureMapper.class);
        var json = new ObjectMapper();
        var service = new ClientFeatureService(mapper, json);
        var rule = new Rule("AZ", "KT", "KTorrent", "", "", 0, false);
        var first = new Rules(1, List.of(rule));
        var second = new Rules(2, List.of());
        when(mapper.snapshot()).thenReturn(json.writeValueAsString(first), json.writeValueAsString(second));
        when(mapper.revision()).thenReturn(1, 2);
        assertSame(service.parser(), service.parser());
        assertNull(service.parser().classify("-KT1234-", null, service.parser().parse("-KT1234-")));
        assertThrows(BusinessException.class, () -> service.save(new Rules(1, List.of(rule, rule)), 1));
        assertThrows(BusinessException.class, () -> service.save(first, 1));
        when(mapper.replace(1, "[]")).thenReturn(1);
        assertEquals(second, service.save(new Rules(1, List.of()), 1));
    }
}
