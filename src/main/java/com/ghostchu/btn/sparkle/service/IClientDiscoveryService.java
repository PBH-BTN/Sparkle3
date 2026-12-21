package com.ghostchu.btn.sparkle.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.ghostchu.btn.sparkle.controller.ui.clientdiscovery.dto.ClientDiscoveryQueryDto;
import com.ghostchu.btn.sparkle.entity.ClientDiscovery;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * <p>
 * 服务类
 * </p>
 *
 * @author Ghost_chu
 * @since 2025-11-29
 */
public interface IClientDiscoveryService extends IService<ClientDiscovery> {

    int deleteUnknown(long operatorId);

    void handleClientDiscovery(long userAppId, List<Pair<String, String>> data);

    @NotNull
    IPage<ClientDiscovery> queryClientDiscovery(@NotNull ClientDiscoveryQueryDto query,
                                                @NotNull Page<ClientDiscovery> page);

    /**
     * 获取所有不同的客户端类型列表
     *
     * @return 客户端类型列表
     */
    @NotNull
    List<String> getAllClientTypes();
}
