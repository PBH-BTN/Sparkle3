package com.ghostchu.btn.sparkle.mq;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "sparkle.rocketmq")
@Data
public class RocketMqProperties {
    /**
     * Enable Apache RocketMQ transport. When false, producers/consumers transparently fall back
     * to local in-process async handling so tests and standalone deployments work out of the box.
     */
    private boolean enabled = false;

    /**
     * RocketMQ NameServer address(es), e.g. {@code rocketmq-namesrv:9876}.
     */
    private String namesrvAddr = "127.0.0.1:9876";

    /**
     * Shared producer group name.
     */
    private String producerGroup = "sparkle3_producer";

    /**
     * Prefix applied to all Sparkle3 and plugin RocketMQ topics/consumer groups.
     * Must contain only RocketMQ-legal characters {@code [a-zA-Z0-9_-]}.
     */
    private String topicPrefix = "sparkle3_";

    private int sendTimeoutMs = 3000;
    private int retryTimesWhenSendFailed = 2;
    private int defaultConsumeThreadsMin = 4;
    private int defaultConsumeThreadsMax = 16;
    private int maxReconsumeTimes = 5;
}
