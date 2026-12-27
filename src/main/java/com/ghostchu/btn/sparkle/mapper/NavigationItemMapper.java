package com.ghostchu.btn.sparkle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ghostchu.btn.sparkle.entity.NavigationItem;
import org.apache.ibatis.annotations.Insert;

public interface NavigationItemMapper extends BaseMapper<NavigationItem> {
    @Insert("""
            INSERT INTO navigation_items (id, built_in, label_zh, label_en, href, icon, sort_order)
            VALUES (#{id}, true, #{labelZh}, #{labelEn}, #{href}, #{icon}, #{sortOrder})
            ON CONFLICT (id) DO NOTHING
            """)
    int insertPluginDefault(NavigationItem item);
}
