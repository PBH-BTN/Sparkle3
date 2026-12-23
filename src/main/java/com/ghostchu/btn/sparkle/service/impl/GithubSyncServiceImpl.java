package com.ghostchu.btn.sparkle.service.impl;

import com.ghostchu.btn.sparkle.controller.admin.dto.GithubSyncModels.RunResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.GithubSyncModels.TargetRunResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.GithubSyncModels.TargetView;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.github.GithubRuleSourceCatalog;
import com.ghostchu.btn.sparkle.service.github.GithubSyncSettingsService;
import com.ghostchu.btn.sparkle.service.github.GithubSyncTargetService;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import lombok.Cleanup;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.kohsuke.github.GHCommit;
import org.kohsuke.github.GHContent;
import org.kohsuke.github.GHFileNotFoundException;
import org.kohsuke.github.GHRef;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.GHTree;
import org.kohsuke.github.GHTreeBuilder;
import org.kohsuke.github.GitHub;
import org.kohsuke.github.GitHubBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class GithubSyncServiceImpl {
    private final GithubSyncSettingsService settingsService;
    private final GithubSyncTargetService targetService;
    private final GithubRuleSourceCatalog sourceCatalog;

    @MonitoredScheduledTask(
            id = "github-rule-sync",
            group = TaskGroup.SYNC,
            nameKey = "admin.tasks.items.github-rule-sync.name",
            descriptionKey = "admin.tasks.items.github-rule-sync.description"
    )
    public RunResult scheduleSync() {
        try {
            targetService.seedLegacyTargetIfNeeded(settingsService);
        } catch (BusinessException exception) {
            throw new IllegalStateException("Unable to initialize GitHub sync targets", exception);
        }
        List<TargetView> targets = targetService.enabledTargets();
        if (targets.isEmpty()) {
            return new RunResult(0, 0, 0, List.of());
        }
        GitHub github;
        try {
            github = buildClient();
        } catch (IOException exception) {
            List<TargetRunResult> failures = targets.stream()
                    .map(target -> {
                        String message = "Unable to initialize GitHub client: "
                                + exception.getMessage();
                        targetService.markAttempt(target.id());
                        targetService.markFailure(target.id(), message);
                        return new TargetRunResult(
                                target.id(),
                                target.name(),
                                false,
                                message,
                                null
                        );
                    })
                    .toList();
            return new RunResult(targets.size(), 0, targets.size(), failures);
        }

        Map<RepoBranchKey, List<TargetView>> grouped = new LinkedHashMap<>();
        for (TargetView target : targets) {
            RepoBranchKey key = new RepoBranchKey(
                    target.repositoryOwner(),
                    target.repositoryName(),
                    target.branchName()
            );
            grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(target);
        }

        List<TargetRunResult> results = new ArrayList<>(targets.size());
        for (Map.Entry<RepoBranchKey, List<TargetView>> entry : grouped.entrySet()) {
            results.addAll(syncGroup(entry.getKey(), entry.getValue(), github));
        }
        int succeeded = (int) results.stream().filter(TargetRunResult::success).count();
        return new RunResult(results.size(), succeeded, results.size() - succeeded, results);
    }

    public TargetRunResult syncTarget(long id) throws BusinessException {
        targetService.seedLegacyTargetIfNeeded(settingsService);
        TargetView target = targetService.find(id);
        if (target == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "GitHub sync target not found");
        }
        if (!target.enabled()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "GitHub sync target is disabled");
        }
        try {
            RepoBranchKey key = new RepoBranchKey(
                    target.repositoryOwner(),
                    target.repositoryName(),
                    target.branchName()
            );
            return syncGroup(key, List.of(target), buildClient()).getFirst();
        } catch (IOException exception) {
            targetService.markAttempt(id);
            targetService.markFailure(id, exception.getMessage());
            return new TargetRunResult(
                    target.id(),
                    target.name(),
                    false,
                    "Unable to initialize GitHub client: " + exception.getMessage(),
                    null
            );
        }
    }

    protected GitHub buildClient() throws IOException {
        String token = settingsService.accessToken();
        GitHubBuilder builder = new GitHubBuilder();
        if (!token.isBlank()) {
            builder.withOAuthToken(token);
        }
        return builder.build();
    }

    private List<TargetRunResult> syncGroup(
            RepoBranchKey key,
            List<TargetView> targets,
            GitHub github
    ) {
        for (TargetView target : targets) {
            targetService.markAttempt(target.id());
        }
        try {
            GHRepository repository = github.getRepository(key.fullName());
            GHRef branchRef = repository.getRef("heads/" + key.branchName());
            String headSha = branchRef.getObject().getSha();
            GHCommit headCommit = repository.getCommit(headSha);
            String baseTreeSha = headCommit.getTree().getSha();

            List<PendingUpdate> changed = new ArrayList<>();
            List<TargetView> unchanged = new ArrayList<>();

            for (TargetView target : targets) {
                byte[] content = sourceCatalog.combineContent(target.sourceIds())
                        .getBytes(StandardCharsets.UTF_8);
                if (isContentUnchanged(repository, key.branchName(), target.filePath(), content)) {
                    log.info("{}: content unchanged, skipping", target.filePath());
                    unchanged.add(target);
                } else {
                    changed.add(new PendingUpdate(target, content));
                }
            }

            if (changed.isEmpty()) {
                List<TargetRunResult> results = new ArrayList<>(targets.size());
                for (TargetView target : unchanged) {
                    targetService.markSuccess(target.id(), headSha);
                    results.add(new TargetRunResult(
                            target.id(),
                            target.name(),
                            true,
                            "Already up to date",
                            headSha
                    ));
                }
                return results;
            }

            GHTreeBuilder treeBuilder = repository.createTree().baseTree(baseTreeSha);
            for (PendingUpdate update : changed) {
                treeBuilder.add(update.target().filePath(), update.content(), false);
            }
            GHTree newTree = treeBuilder.create();
            GHCommit newCommit = repository.createCommit()
                    .tree(newTree.getSha())
                    .parent(headSha)
                    .message(buildCommitMessage(changed))
                    .create();
            String commitSha = newCommit.getSHA1();
            branchRef.updateTo(commitSha);

            log.info("Updated {} GitHub file(s) on {}@{}: {}",
                    changed.size(),
                    key.fullName(),
                    key.branchName(),
                    commitSha);

            Map<Long, TargetRunResult> byId = new LinkedHashMap<>();
            for (PendingUpdate update : changed) {
                TargetView target = update.target();
                targetService.markSuccess(target.id(), commitSha);
                byId.put(target.id(), new TargetRunResult(
                        target.id(),
                        target.name(),
                        true,
                        "Updated",
                        commitSha
                ));
            }
            for (TargetView target : unchanged) {
                targetService.markSuccess(target.id(), headSha);
                byId.put(target.id(), new TargetRunResult(
                        target.id(),
                        target.name(),
                        true,
                        "Already up to date",
                        headSha
                ));
            }
            return targets.stream().map(target -> byId.get(target.id())).toList();
        } catch (Throwable throwable) {
            String message = throwable.getMessage() == null
                    ? throwable.getClass().getSimpleName()
                    : throwable.getMessage();
            log.error("Unable to sync GitHub target group {}@{}",
                    key.fullName(), key.branchName(), throwable);
            List<TargetRunResult> failures = new ArrayList<>(targets.size());
            for (TargetView target : targets) {
                targetService.markFailure(target.id(), message);
                failures.add(new TargetRunResult(
                        target.id(),
                        target.name(),
                        false,
                        message,
                        null
                ));
            }
            return failures;
        }
    }

    private boolean isContentUnchanged(
            GHRepository repository,
            String branch,
            String filePath,
            byte[] content
    ) {
        try {
            GHContent oldFile = repository.getFileContent(filePath, branch);
            if (oldFile == null) {
                return false;
            }
            @Cleanup
            var input = oldFile.read();
            return Arrays.equals(content, input.readAllBytes());
        } catch (GHFileNotFoundException ignored) {
            return false;
        } catch (Exception exception) {
            log.warn(
                    "Unable to read existing GitHub content for {}, overwriting: {}",
                    filePath,
                    exception.getMessage()
            );
            return false;
        }
    }

    private static String buildCommitMessage(List<PendingUpdate> changed) {
        if (changed.size() == 1) {
            return "[Sparkle3] Auto update " + changed.getFirst().target().filePath();
        }
        String fileList = changed.stream()
                .map(update -> "- " + update.target().filePath())
                .collect(Collectors.joining("\n"));
        return "[Sparkle3] Auto update " + changed.size() + " files\n\n" + fileList;
    }

    private record RepoBranchKey(String owner, String repository, String branchName) {
        private String fullName() {
            return owner + "/" + repository;
        }
    }

    private record PendingUpdate(TargetView target, byte[] content) {
    }
}
