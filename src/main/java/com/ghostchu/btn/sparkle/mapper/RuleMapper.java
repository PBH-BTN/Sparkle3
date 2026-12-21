package com.ghostchu.btn.sparkle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ghostchu.btn.sparkle.entity.Rule;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * <p>
 * Mapper 接口
 * </p>
 *
 * @author Ghost_chu
 * @since 2025-11-29
 */
public interface RuleMapper extends BaseMapper<Rule> {
    record TagHit(String address, String name, String ruleType) {}
    record TagName(String id, String name) {}

    @Select("SELECT id::text, name FROM ip_tags WHERE id = ANY(string_to_array(#{ids}, ',')::bigint[])")
    List<TagName> tagNames(@Param("ids") String ids);

    List<Rule> activeTagRules(@Param("type") String type);

    List<TagHit> matchTagRules(@Param("addresses") String addresses);

}
