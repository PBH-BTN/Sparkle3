package com.ghostchu.btn.sparkle.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.ghostchu.btn.sparkle.entity.Torrent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Map;

/**
 * <p>
 * 服务类
 * </p>
 *
 * @author Ghost_chu
 * @since 2025-11-29
 */
public interface ITorrentService extends IService<Torrent> {

    record TorrentSpec(
            @NotNull String identifier,
            @Nullable Long size,
            @Nullable Boolean isPrivate,
            @Nullable String infoHash,
            @Nullable String torrentName
    ) {
    }

    @Nullable Torrent getTorrentByTorrentIdentifier(@NotNull String torrentIdentifier);

    @NotNull TorrentRegistration getOrCreateTorrent(
            @NotNull String identifier,
            @Nullable Long size,
            @Nullable Boolean isPrivate,
            @Nullable String infoHash,
            @Nullable String torrentName
    );

    @NotNull Map<String, TorrentRegistration> getOrCreateTorrents(@NotNull Collection<TorrentSpec> specs);
}
