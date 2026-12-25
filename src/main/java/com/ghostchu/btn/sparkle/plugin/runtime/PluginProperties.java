package com.ghostchu.btn.sparkle.plugin.runtime;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

@Component
@ConfigurationProperties(prefix = "sparkle.plugins")
@Data
public class PluginProperties {
    private boolean enabled = true;
    private String directory = "data/plugins";

    public Path resolvedDirectory() {
        String dir = (directory == null || directory.isBlank()) ? "data/plugins" : directory.trim();
        return Path.of(dir).toAbsolutePath().normalize();
    }
}
