package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.TagEdit;
import com.ghostchu.btn.sparkle.mapper.IpTagMapper;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService.TaskExecution;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class IpTagServiceTest {
    private final IpTagMapper mapper = mock(IpTagMapper.class);
    private final IpTagCache cache = mock(IpTagCache.class);
    private final org.springframework.context.ApplicationEventPublisher events = mock(org.springframework.context.ApplicationEventPublisher.class);
    private final DatabaseConfigService config = mock(DatabaseConfigService.class);
    private final IpTagService service = new IpTagService(mapper, cache, events, config);

    @Test
    void onlyQueriesCacheMisses() {
        when(cache.currentGeneration()).thenReturn("3");
        when(cache.read(anyList(), eq("3"))).thenReturn(java.util.Map.of("::1", List.of()));
        service.lookup(List.of("::1", "192.0.2.1"));
        verify(mapper).lookup("192.0.2.1");
        verify(cache).write(List.of("192.0.2.1"), java.util.Map.of(), "3");
    }

    @Test
    void refreshesOnlyTheRequestedTagAndPublishesOnEdit() throws IOException {
        when(mapper.replace(5, "Test", "#123abc", null, null, 1)).thenReturn(1);
        when(mapper.subscribed(5)).thenReturn(true);
        service.save(5L, new TagEdit("Test", "#123abc", List.of(), 1L, null, null));
        verify(events).publishEvent(new IpTagService.RefreshRequested(5));
        when(mapper.sources(5)).thenReturn(List.of(new IpTagMapper.Source(7, 5, "Test", "example")));
        var task = spy(new IpTagSubscriptions(mapper, service));
        doReturn(List.of("192.0.2.1")).when(task).download("example");
        task.refreshTag(5);
        verify(task).download("example");
        verify(mapper, never()).nextSources(anyLong());
        assertThrows(ResponseStatusException.class, () -> service.refresh(6));
    }

    @Test
    void saveDuringRefreshRunsAgainWithoutOverlapping() throws InterruptedException {
        var task = mock(IpTagSubscriptions.class);
        var listener = new IpTagRefreshListener(task);
        var event = new IpTagService.RefreshRequested(1);
        var started = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        doAnswer(invocation -> {
            started.countDown();
            release.await(5, java.util.concurrent.TimeUnit.SECONDS);
            return null;
        }).when(task).refreshTag(1);
        listener.afterCommit(event);
        try {
            assertTrue(started.await(3, java.util.concurrent.TimeUnit.SECONDS));
            listener.afterCommit(event);
            listener.afterCommit(event);
            assertTrue(listener.activeIds().contains(1L));
            verify(task).refreshTag(1);
        } finally {
            release.countDown();
        }
        verify(task, timeout(3000).times(2)).refreshTag(1);
    }

    @Test
    void skipsWhenNoSubscriptionsExist() {
        var execution = mock(TaskExecution.class);
        try (var outcome = new MonitoredTaskOutcome()) {
            new IpTagSubscriptions(mapper, service).refresh();
            outcome.finish(execution);
        }
        verify(execution).skipped(anyString());
        verifyNoMoreInteractions(execution);
    }

    private Response response(int status, String body) {
        return new Response.Builder().request(new Request.Builder().url("https://example.org/").build())
                .protocol(Protocol.HTTP_1_1).code(status).message("").body(ResponseBody.create(body, null)).build();
    }

    @ParameterizedTest
    @ValueSource(ints = {201, 204, 206, 301, 304, 404, 500})
    void requiresExactly200(int status) {
        assertThrows(IOException.class, () -> IpTagSubscriptions.read(response(status, "192.0.2.1")));
    }

    @Test
    void normalizesAndParsesAsnSubscriptions() throws IOException {
        assertEquals("asn://AS13335", IpTagSubscriptions.normalizeAsn("13335"));
        assertEquals("asn://AS13335", IpTagSubscriptions.normalizeAsn(" as13335 "));
        assertTrue(IpTagSubscriptions.isAsnSource("asn://AS13335"));
        assertEquals("AS13335", IpTagSubscriptions.displayHost("asn://AS13335"));
        assertThrows(ResponseStatusException.class, () -> IpTagSubscriptions.normalizeAsn("AS0"));
        assertThrows(ResponseStatusException.class, () -> IpTagSubscriptions.normalizeAsn("not-an-asn"));

        String json = """
                {
                  "status": "ok",
                  "data": {
                    "prefixes": [
                      { "prefix": "1.1.1.0/24" },
                      { "prefix": "2606:4700::/32" }
                    ]
                  }
                }
                """;
        var parsed = IpTagSubscriptions.readAsnPrefixes(response(200, json));
        assertEquals(List.of("1.1.1.0/24", "2606:4700::/32"), parsed);
    }

    @Test
    void parsesIpFilterDatAndPeerGuardianP2pIncludingIpv6() throws IOException {
        String body = """
                # comment
                // double slash comment
                016.000.000.000 , 016.000.000.255 , 000 , eMule comma format
                017.000.000.000 , 017.000.000.255 , 128 , Ignored high level
                018.000.000.000 - 018.000.000.255 , 100 , eMule dash format
                Some Org, Inc.:192.0.2.0-192.0.2.3
                Org:With:Colons:2001:db8::0-2001:db8::3
                198.51.100.1 # inline comment
                2001:db8:1::/48 // inline slash comment
                """;
        var parsed = IpTagSubscriptions.read(response(200, body));
        assertEquals(List.of(
                "16.0.0.0/24",
                "18.0.0.0/24",
                "192.0.2.0/30",
                "2001:db8::/126",
                "198.51.100.1",
                "2001:db8:1::/48"
        ), parsed);
    }

    @Test
    void rejectsEmptyAndInvalidListsBeforeClearing() {
        assertThrows(IOException.class, () -> IpTagSubscriptions.read(response(200, "")));
        for (String body : List.of(" # empty", "192.0.2.1\nbad")) {
            assertThrows(ResponseStatusException.class, () -> service.replaceSource(1,
                    IpTagSubscriptions.read(response(200, body))));
        }
        verifyNoInteractions(mapper);
    }

    @ParameterizedTest
    @ValueSource(strings = {"file:///tmp/test", "http://127.0.0.1", "https://[::1]", "http://169.254.169.254", "https://user@example.org"})
    void rejectsUnsafeUrls(String url) {
        assertThrows(ResponseStatusException.class, () -> IpTagSubscriptions.normalize(url));
    }

    @Test
    void failedSourceDoesNotBlockAnotherOrClearManualEntries() throws IOException {
        var task = spy(new IpTagSubscriptions(mapper, service));
        when(mapper.nextSources(0)).thenReturn(List.of(
                new IpTagMapper.Source(1, 4, "BrokenTag", "https://broken.example.org/list.txt"),
                new IpTagMapper.Source(2, 5, "GoodTag", "https://good.example.org/list.txt")
        ));
        when(mapper.lockSourceTag(2)).thenReturn(5L);
        when(mapper.lockSource(2)).thenReturn(2L);
        doThrow(new IOException("Unexpected HTTP status: 503")).when(task).download("https://broken.example.org/list.txt");
        doReturn(IpTagSubscriptions.read(response(200, "# header\r\n192.0.2.1\n2001:db8::/48")))
                .when(task).download("https://good.example.org/list.txt");
        var execution = mock(TaskExecution.class);
        try (var outcome = new MonitoredTaskOutcome()) {
            task.refresh();
            outcome.finish(execution);
        }
        var failureCaptor = org.mockito.ArgumentCaptor.forClass(Throwable.class);
        verify(execution).failure(failureCaptor.capture());
        assertEquals(
                "Failed IP tag subscriptions (1):\n- BrokenTag (broken.example.org): Unexpected HTTP status: 503",
                failureCaptor.getValue().getMessage()
        );
        verifyNoMoreInteractions(execution);
        verify(mapper, never()).clearSource(1);
        verify(mapper, never()).clear(anyLong());
        verify(mapper).clearSource(2);
        verify(mapper).importMembers(2, "192.0.2.1,2001:db8::/48");
    }

    @Test
    void aggregatesFailureDetailsAcrossBatchesWithReasons() throws IOException {
        var task = spy(new IpTagSubscriptions(mapper, service));
        when(mapper.nextSources(0)).thenReturn(List.of(
                new IpTagMapper.Source(1, 10, "Cloudflare", "asn://AS13335")
        ));
        when(mapper.nextSources(1)).thenReturn(List.of(
                new IpTagMapper.Source(2, 11, "EmptyList", "https://empty.example.org/ips.txt")
        ));
        when(mapper.nextSources(2)).thenReturn(List.of());
        doThrow(new java.net.SocketTimeoutException("timeout")).when(task).download("asn://AS13335");
        doReturn(List.of()).when(task).download("https://empty.example.org/ips.txt");
        var execution = mock(TaskExecution.class);
        try (var outcome = new MonitoredTaskOutcome()) {
            task.refresh();
            outcome.finish(execution);
        }
        var failureCaptor = org.mockito.ArgumentCaptor.forClass(Throwable.class);
        verify(execution).failure(failureCaptor.capture());
        assertEquals(
                "Failed IP tag subscriptions (2):\n"
                        + "- Cloudflare (AS13335): SocketTimeoutException: timeout\n"
                        + "- EmptyList (empty.example.org): Empty valid address list",
                failureCaptor.getValue().getMessage()
        );
    }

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
                () -> service.save(1L, new TagEdit("A", "#123456", List.of(), 2L, null, null)));
        assertEquals(409, error.getStatusCode().value());
        verify(mapper, never()).clear(anyLong());
    }

    @Test
    void createsAndUpdatesCategoryWithIconValidation() {
        when(mapper.createCategory("ISP", "icon-cloud")).thenReturn(10L);
        var created = service.createCategory(new com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.TagCategoryEdit(" ISP ", " icon-cloud "));
        assertEquals(10L, created.id());
        assertEquals("ISP", created.name());
        assertEquals("icon-cloud", created.icon());

        assertThrows(ResponseStatusException.class,
                () -> service.createCategory(new com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.TagCategoryEdit("Bad", "invalid icon!")));
    }

    @Test
    void batchMoveAndBatchDeleteValidateIdsAndCategory() {
        when(mapper.categoryExists(3L)).thenReturn(true);
        service.batchMove(new com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.BatchMove(List.of(1L, 2L, 1L), 3L));
        verify(mapper).batchMove(List.of(1L, 2L), 3L);

        service.batchMove(new com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.BatchMove(List.of(1L), 0L));
        verify(mapper).batchMove(List.of(1L), null);

        service.batchDelete(new com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.BatchDelete(List.of(4L, 5L)));
        verify(mapper).batchDelete(List.of(4L, 5L));

        assertThrows(ResponseStatusException.class,
                () -> service.batchDelete(new com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.BatchDelete(List.of())));
    }

    @Test
    void userSubmissionReusesPendingTagAndAutoApprovesWhenThresholdMet() {
        when(config.getRawValues(anyList())).thenReturn(java.util.Map.of(
                IpTagService.AUTO_APPROVE_THRESHOLD_KEY, "2",
                IpTagService.USER_TAG_EXPIRE_MS_KEY, "0"
        ));
        when(mapper.findTagRef(7L)).thenReturn(new IpTagMapper.TagRef(7L, true));
        when(mapper.countActiveSupporters(7L, "192.0.2.1")).thenReturn(2L);

        var res = service.submitUserTag(100L, new com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.UserTagSubmit(
                7L, null, null, null, null, List.of("192.0.2.1")));
        assertEquals(7L, res.tagId());
        assertTrue(res.tagApproved());
        assertEquals(1, res.autoApproved());
        verify(mapper).appendMemberWithExpiry(eq(7L), eq("192.0.2.1"), isNull());
        verify(mapper).approveSubmissionsForPair(7L, "192.0.2.1", null);
        verify(mapper).updateStats(7L, true);
    }

    @Test
    void userNewTagRequestCreatesUnapprovedAndReusesExistingPending() {
        when(config.getRawValues(anyList())).thenReturn(java.util.Map.of(
                IpTagService.AUTO_APPROVE_THRESHOLD_KEY, "3",
                IpTagService.USER_TAG_EXPIRE_MS_KEY, "60000"
        ));
        when(mapper.categoryExists(2L)).thenReturn(true);
        when(mapper.findByCategoryAndName(2L, "Botnet"))
                .thenReturn(null)
                .thenReturn(new IpTagMapper.TagRef(99L, false));
        when(mapper.createUnapproved("Botnet", "#165DFF", 2L, null)).thenReturn(99L);

        var first = service.submitUserTag(101L, new com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.UserTagSubmit(
                null, "Botnet", null, 2L, null, List.of("198.51.100.1")));
        assertEquals(99L, first.tagId());
        assertFalse(first.tagApproved());
        assertEquals(0, first.autoApproved());

        var second = service.submitUserTag(102L, new com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.UserTagSubmit(
                null, "Botnet", null, 2L, null, List.of("198.51.100.2")));
        assertEquals(99L, second.tagId());
        assertFalse(second.tagApproved());
        verify(mapper, times(1)).createUnapproved("Botnet", "#165DFF", 2L, null);
    }

    @Test
    void approvingSubmissionAlsoApprovesPendingTag() {
        when(mapper.findSubmissionsByIds(List.of(10L))).thenReturn(List.of(
                new IpTagMapper.SubmissionRow(10L, 99L, "198.51.100.1", "PENDING", null, false)));
        service.approveSubmissions(List.of(10L), 1L);
        verify(mapper).approveTag(99L);
        verify(mapper).appendMemberWithExpiry(99L, "198.51.100.1", null);
        verify(mapper).approveSubmissionsForPair(99L, "198.51.100.1", 1L);
        verify(mapper).updateStats(99L, true);
        verify(cache).evictAll();
    }

    @Test
    void quickTagAppendAndMutationsEvictTagCacheAfterCommit() {
        when(mapper.lockForAppend(1L)).thenReturn(1);
        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        try {
            service.append(1L, List.of("192.0.2.0/24"));
            verify(cache, never()).evictAll();
            for (var sync : org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            verify(cache, times(1)).evictAll();
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
        }

        when(mapper.updateCategory(2L, "ISP", "icon-cloud")).thenReturn(1);
        service.updateCategory(2L, new com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.TagCategoryEdit("ISP", "icon-cloud"));
        when(mapper.deleteCategory(2L)).thenReturn(1);
        service.deleteCategory(2L);
        when(mapper.delete(1L, 1L)).thenReturn(1);
        service.delete(1L, 1L);
        verify(cache, times(4)).evictAll();
    }

    @Test
    @SuppressWarnings("unchecked")
    void ipTagCacheNamespacesKeysByGenerationAndIncrementsOnEvict() {
        var redis = mock(org.springframework.data.redis.core.RedisTemplate.class);
        var values = mock(org.springframework.data.redis.core.ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(com.ghostchu.btn.sparkle.constants.RedisKeyConstant.IP_TAGS_GENERATION.getKey()))
                .thenReturn(null, "1");
        when(values.multiGet(List.of(com.ghostchu.btn.sparkle.constants.RedisKeyConstant.IP_TAGS.getKey() + "0:192.0.2.0/24")))
                .thenReturn(List.of("[]"));
        when(values.multiGet(List.of(com.ghostchu.btn.sparkle.constants.RedisKeyConstant.IP_TAGS.getKey() + "1:192.0.2.0/24")))
                .thenReturn(java.util.Collections.singletonList(null));

        var realCache = new IpTagCache(redis);
        String gen0 = realCache.currentGeneration();
        assertEquals("0", gen0);
        assertTrue(realCache.read(List.of("192.0.2.0/24"), gen0).containsKey("192.0.2.0/24"));

        realCache.evictAll();
        verify(values).increment(com.ghostchu.btn.sparkle.constants.RedisKeyConstant.IP_TAGS_GENERATION.getKey());

        String gen1 = realCache.currentGeneration();
        assertEquals("1", gen1);
        assertTrue(realCache.read(List.of("192.0.2.0/24"), gen1).isEmpty());
    }
}
