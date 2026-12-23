package com.ghostchu.btn.sparkle.service.impl;

import com.ghostchu.btn.sparkle.controller.admin.dto.GithubSyncModels.RunResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.GithubSyncModels.TargetView;
import com.ghostchu.btn.sparkle.service.github.GithubRuleSourceCatalog;
import com.ghostchu.btn.sparkle.service.github.GithubSyncSettingsService;
import com.ghostchu.btn.sparkle.service.github.GithubSyncTargetService;
import org.junit.jupiter.api.Test;
import org.kohsuke.github.GHCommit;
import org.kohsuke.github.GHCommitBuilder;
import org.kohsuke.github.GHContent;
import org.kohsuke.github.GHFileNotFoundException;
import org.kohsuke.github.GHRef;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.GHTree;
import org.kohsuke.github.GHTreeBuilder;
import org.kohsuke.github.GitHub;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GithubSyncServiceImplTest {

    @Test
    void mergesAllChangedFilesForSameRepoAndBranchIntoSingleCommit() throws Exception {
        GithubSyncSettingsService settingsService = mock(GithubSyncSettingsService.class);
        GithubSyncTargetService targetService = mock(GithubSyncTargetService.class);
        GithubRuleSourceCatalog sourceCatalog = mock(GithubRuleSourceCatalog.class);
        GitHub github = mock(GitHub.class);

        TargetView targetA = target(1L, "A", "org", "rules", "main", "a.txt", List.of("src-a"));
        TargetView targetB = target(2L, "B", "org", "rules", "main", "b.txt", List.of("src-b"));
        TargetView targetC = target(3L, "C", "org", "rules", "main", "c.txt", List.of("src-c"));
        when(targetService.enabledTargets()).thenReturn(List.of(targetA, targetB, targetC));
        when(sourceCatalog.combineContent(List.of("src-a"))).thenReturn("1.1.1.1\n");
        when(sourceCatalog.combineContent(List.of("src-b"))).thenReturn("2.2.2.2\n");
        when(sourceCatalog.combineContent(List.of("src-c"))).thenReturn("3.3.3.3\n");

        GHRepository repo = mock(GHRepository.class);
        GHRef ref = mock(GHRef.class);
        GHRef.GHObject refObject = mock(GHRef.GHObject.class);
        GHCommit headCommit = mock(GHCommit.class);
        GHTree baseTree = mock(GHTree.class);
        GHTreeBuilder treeBuilder = mock(GHTreeBuilder.class);
        GHTree newTree = mock(GHTree.class);
        GHCommitBuilder commitBuilder = mock(GHCommitBuilder.class);
        GHCommit newCommit = mock(GHCommit.class);

        when(github.getRepository("org/rules")).thenReturn(repo);
        when(repo.getRef("heads/main")).thenReturn(ref);
        when(ref.getObject()).thenReturn(refObject);
        when(refObject.getSha()).thenReturn("head-sha");
        when(repo.getCommit("head-sha")).thenReturn(headCommit);
        when(headCommit.getTree()).thenReturn(baseTree);
        when(baseTree.getSha()).thenReturn("base-tree-sha");

        GHContent existingA = mock(GHContent.class);
        when(existingA.read()).thenReturn(new ByteArrayInputStream("old-a\n".getBytes(StandardCharsets.UTF_8)));
        when(repo.getFileContent("a.txt", "main")).thenReturn(existingA);

        when(repo.getFileContent("b.txt", "main")).thenThrow(new GHFileNotFoundException("missing"));

        GHContent existingC = mock(GHContent.class);
        when(existingC.read()).thenReturn(new ByteArrayInputStream("3.3.3.3\n".getBytes(StandardCharsets.UTF_8)));
        when(repo.getFileContent("c.txt", "main")).thenReturn(existingC);

        when(repo.createTree()).thenReturn(treeBuilder);
        when(treeBuilder.baseTree("base-tree-sha")).thenReturn(treeBuilder);
        when(treeBuilder.add(anyString(), any(byte[].class), anyBoolean())).thenReturn(treeBuilder);
        when(treeBuilder.create()).thenReturn(newTree);
        when(newTree.getSha()).thenReturn("new-tree-sha");

        when(repo.createCommit()).thenReturn(commitBuilder);
        when(commitBuilder.tree("new-tree-sha")).thenReturn(commitBuilder);
        when(commitBuilder.parent("head-sha")).thenReturn(commitBuilder);
        when(commitBuilder.message(anyString())).thenReturn(commitBuilder);
        when(commitBuilder.create()).thenReturn(newCommit);
        when(newCommit.getSHA1()).thenReturn("new-commit-sha");

        GithubSyncServiceImpl service = new GithubSyncServiceImpl(settingsService, targetService, sourceCatalog) {
            @Override
            protected GitHub buildClient() {
                return github;
            }
        };

        RunResult result = service.scheduleSync();

        assertEquals(3, result.total());
        assertEquals(3, result.succeeded());
        assertEquals(0, result.failed());
        assertEquals("Updated", result.results().get(0).message());
        assertEquals("new-commit-sha", result.results().get(0).commitSha());
        assertEquals("Updated", result.results().get(1).message());
        assertEquals("new-commit-sha", result.results().get(1).commitSha());
        assertEquals("Already up to date", result.results().get(2).message());
        assertEquals("head-sha", result.results().get(2).commitSha());

        verify(treeBuilder).add(eq("a.txt"), eq("1.1.1.1\n".getBytes(StandardCharsets.UTF_8)), eq(false));
        verify(treeBuilder).add(eq("b.txt"), eq("2.2.2.2\n".getBytes(StandardCharsets.UTF_8)), eq(false));
        verify(treeBuilder, never()).add(eq("c.txt"), any(byte[].class), anyBoolean());
        verify(repo, times(1)).createCommit();
        verify(ref, times(1)).updateTo("new-commit-sha");
        verify(targetService).markSuccess(1L, "new-commit-sha");
        verify(targetService).markSuccess(2L, "new-commit-sha");
        verify(targetService).markSuccess(3L, "head-sha");
    }

    @Test
    void skipsCommitWhenAllFilesInGroupAreUnchanged() throws Exception {
        GithubSyncSettingsService settingsService = mock(GithubSyncSettingsService.class);
        GithubSyncTargetService targetService = mock(GithubSyncTargetService.class);
        GithubRuleSourceCatalog sourceCatalog = mock(GithubRuleSourceCatalog.class);
        GitHub github = mock(GitHub.class);

        TargetView targetA = target(1L, "A", "org", "rules", "main", "a.txt", List.of("src-a"));
        when(targetService.enabledTargets()).thenReturn(List.of(targetA));
        when(sourceCatalog.combineContent(List.of("src-a"))).thenReturn("1.1.1.1\n");

        GHRepository repo = mock(GHRepository.class);
        GHRef ref = mock(GHRef.class);
        GHRef.GHObject refObject = mock(GHRef.GHObject.class);
        GHCommit headCommit = mock(GHCommit.class);
        GHTree baseTree = mock(GHTree.class);
        GHContent existingA = mock(GHContent.class);

        when(github.getRepository("org/rules")).thenReturn(repo);
        when(repo.getRef("heads/main")).thenReturn(ref);
        when(ref.getObject()).thenReturn(refObject);
        when(refObject.getSha()).thenReturn("head-sha");
        when(repo.getCommit("head-sha")).thenReturn(headCommit);
        when(headCommit.getTree()).thenReturn(baseTree);
        when(baseTree.getSha()).thenReturn("base-tree-sha");
        when(existingA.read()).thenReturn(new ByteArrayInputStream("1.1.1.1\n".getBytes(StandardCharsets.UTF_8)));
        when(repo.getFileContent("a.txt", "main")).thenReturn(existingA);

        GithubSyncServiceImpl service = new GithubSyncServiceImpl(settingsService, targetService, sourceCatalog) {
            @Override
            protected GitHub buildClient() {
                return github;
            }
        };

        RunResult result = service.scheduleSync();

        assertEquals(1, result.total());
        assertEquals(1, result.succeeded());
        assertEquals("Already up to date", result.results().getFirst().message());
        verify(repo, never()).createTree();
        verify(repo, never()).createCommit();
        verify(ref, never()).updateTo(anyString());
    }

    private static TargetView target(
            long id,
            String name,
            String owner,
            String repo,
            String branch,
            String path,
            List<String> sourceIds
    ) {
        return new TargetView(
                id, name, owner, repo, branch, path, true, sourceIds,
                null, null, null, null, null, null
        );
    }
}
