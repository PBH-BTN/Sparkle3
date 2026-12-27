package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.mapper.BtExtensionMapper;
import com.ghostchu.btn.sparkle.mapper.BtExtensionMapper.Metadata;
import com.ghostchu.btn.sparkle.mq.SparkleMqService;
import com.ghostchu.btn.sparkle.mq.SparkleMqTopics;
import com.ghostchu.btn.sparkle.plugin.api.mq.MqMessage;
import com.ghostchu.btn.sparkle.service.tasks.TaskDefinition;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskKind;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import com.ghostchu.btn.sparkle.util.InfoHashUtil;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.concurrent.Semaphore;

@Service
public class BtCatalogConsumer implements SmartInitializingSingleton {
    static final String TASK = "mq-btn-catalog-import";
    private final SparkleMqService mq;
    private final BtExtensionService settings;
    private final BtClassifierService classifier;
    private final BtExtensionMapper mapper;
    private final RedisTemplate<String, String> redis;
    private final TaskStatusService tasks;
    private final TorrentNameCryptoService crypto;
    // The local MQ transport dispatches on unbounded virtual threads.
    private final Semaphore slots = new Semaphore(2, true);

    public BtCatalogConsumer(SparkleMqService mq, BtExtensionService settings, BtClassifierService classifier,
                             BtExtensionMapper mapper, @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redis,
                             TaskStatusService tasks) {
        this(mq, settings, classifier, mapper, redis, tasks, null);
    }

    @Autowired
    public BtCatalogConsumer(SparkleMqService mq, BtExtensionService settings, BtClassifierService classifier,
                             BtExtensionMapper mapper, @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redis,
                             TaskStatusService tasks, TorrentNameCryptoService crypto) {
        this.mq = mq;
        this.settings = settings;
        this.classifier = classifier;
        this.mapper = mapper;
        this.redis = redis;
        this.tasks = tasks;
        this.crypto = crypto;
        tasks.ensure(new TaskDefinition(TASK, TaskGroup.SYNC, TaskKind.ASYNC,
                "admin.tasks.items.mq-btn-catalog-import.name", "admin.tasks.items.mq-btn-catalog-import.description",
                TaskScheduleType.EVENT, "", 0L, 0L, null, true));
    }

    @Override
    public void afterSingletonsInstantiated() {
        String topic = SparkleMqTopics.BTN_CATALOG_IMPORT;
        mq.subscribe(mq.topic(topic), mq.consumerGroup(topic), "*", 1, 2, this::consume);
    }

    void consume(MqMessage message) throws InterruptedException {
        slots.acquire();
        try {
            var run = tasks.begin(TASK, "EVENT");
            try {
                var options = settings.read();
                if (!options.catalog()) {
                    run.skipped("Catalog import disabled");
                    return;
                }
                var batch = mq.deserializeJson(message, BtCatalogImporter.Batch.class);
                var entries = batch.entries();
                if (entries == null || entries.isEmpty() || entries.size() > 500) {
                    run.skipped("Invalid catalog batch");
                    return;
                }
                var policy = classifier.forImport();
                var updates = new ArrayList<Metadata>(entries.size());
                int discarded = 0;
                for (var row : entries) {
                    if (row == null || row.hash() == null || !row.hash().matches("[0-9a-f]{40}")
                            || row.size() <= 0 || row.name() == null || row.name().isBlank()
                            || row.name().length() > 1024 || row.name().indexOf(0) >= 0) continue;
                    var classification = policy.classifyForImport(row.name(), row.size());
                    if (classification.discarded()) {
                        discarded++;
                        continue;
                    }
                    String storedName = options.fillName()
                            ? (crypto != null ? crypto.encrypt(row.name()) : row.name())
                            : null;
                    updates.add(new Metadata(InfoHashUtil.getHashedIdentifier(row.hash()), row.hash(),
                            storedName, row.size(), classification.tagsJson()));
                }
                if (updates.isEmpty()) {
                    run.skipped(discarded > 0 ? "All entries discarded (" + discarded + ")" : "No valid entries");
                    return;
                }
                var changed = mapper.enrich(updates);
                if (!changed.isEmpty()) {
                    String prefix = RedisKeyConstant.TORRENT_META_PREFIX.getKey();
                    redis.delete(changed.stream().map(id -> prefix + id).toList());
                }
                run.success(discarded > 0
                        ? "Processed " + updates.size() + " catalog entries (" + discarded + " discarded)"
                        : "Processed " + updates.size() + " catalog entries");
            } catch (RuntimeException e) {
                // MQ logs the exception message. Never include a raw payload or SQL parameters.
                var failure = new IllegalStateException("Catalog batch failed (" + e.getClass().getSimpleName() + ")", e);
                run.failure(failure);
                throw failure;
            }
        } finally {
            slots.release();
        }
    }
}
