package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.TagEdit;
import com.ghostchu.btn.sparkle.mapper.IpTagMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class IpTagServiceTest {
    private final IpTagMapper mapper = mock(IpTagMapper.class);
    private final IpTagService service = new IpTagService(mapper);

    @Test
    void queriesDistinctPageAddressesTogether() {
        service.lookup(List.of());
        String both = "192.0.2.1,2001:db8::/56";
        when(mapper.lookup(both)).thenReturn(List.of(new IpTagMapper.Match("192.0.2.1", "A", "#123abc")));
        var tags = service.lookup(List.of("192.0.2.1", "2001:db8::/56", "192.0.2.1"));
        assertEquals("A", tags.get("192.0.2.1").getFirst().name());
        verify(mapper).lookup(both);
        verifyNoMoreInteractions(mapper);
    }

    @ParameterizedTest
    @ValueSource(strings = {"example.org", "1.2.3.4/33", "2001:db8::/129", "fe80::1%en0", "::/-1", "::/0/0", "1.2.3.4,::1"})
    void rejectsInvalidMembersBeforeWriting(String input) {
        assertThrows(ResponseStatusException.class, () -> service.append(1, List.of("::1", input)));
        verifyNoInteractions(mapper);
    }

    @Test
    void acceptsHostsAndPrefixesAndSplitsLargeWrites() {
        when(mapper.lockForAppend(1)).thenReturn(1);
        service.append(1, List.of("192.0.2.1", "192.0.2.1", "::", "::/0", "0.0.0.0/0", "2001:db8::1/128"));
        verify(mapper).append(1, "192.0.2.1,::,::/0,0.0.0.0/0,2001:db8::1/128");
        service.append(1, IntStream.rangeClosed(1, 501).mapToObj(i -> "::" + i).toList());
        verify(mapper).append(1, "::501");
    }

    @Test
    void staleEditorCannotOverwriteQuickAdditions() {
        var error = assertThrows(ResponseStatusException.class,
                () -> service.save(1L, new TagEdit("A", "#123456", List.of(), 2L)));
        assertEquals(409, error.getStatusCode().value());
        verify(mapper, never()).clear(anyLong());
    }
}
