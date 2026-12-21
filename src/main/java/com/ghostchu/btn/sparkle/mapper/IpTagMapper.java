package com.ghostchu.btn.sparkle.mapper;

import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.TagInfo;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface IpTagMapper {
    record Match(String address, String name, String color) {}

    record Source(long id, String url) {}

    @Select("SELECT EXISTS (SELECT 1 FROM ip_tag_subscriptions WHERE tag_id = #{id})")
    boolean subscribed(@Param("id") long id);

    @Select("SELECT id, url FROM ip_tag_subscriptions WHERE tag_id = #{id} ORDER BY id LIMIT 21")
    List<Source> sources(@Param("id") long id);

    @Select("SELECT id, url FROM ip_tag_subscriptions WHERE id > #{cursor} ORDER BY id LIMIT 100")
    List<Source> nextSources(@Param("cursor") long cursor);

    @Insert("INSERT INTO ip_tag_subscriptions(tag_id, url) VALUES (#{id}, #{url}) ON CONFLICT DO NOTHING")
    void subscribe(@Param("id") long id, @Param("url") String url);

    @Delete("DELETE FROM ip_tag_subscriptions WHERE id = #{id} AND tag_id = #{tagId}")
    void unsubscribe(@Param("tagId") long tagId, @Param("id") long id);

    record SourceSummary(long id, String url, long total) {}

    @Select("""
            SELECT s.id, s.url, count(m.subscription_id) AS total
            FROM ip_tag_subscriptions s
            LEFT JOIN ip_tag_subscription_members m ON m.subscription_id = s.id
            WHERE s.tag_id = #{id} GROUP BY s.id ORDER BY s.id LIMIT 20
            """)
    List<SourceSummary> summaries(@Param("id") long id);

    @Select("""
            SELECT t.id FROM ip_tags t JOIN ip_tag_subscriptions s ON t.id = s.tag_id
            WHERE s.id = #{id} FOR UPDATE OF t
            """)
    Long lockSourceTag(@Param("id") long id);

    void updateStats(@Param("id") long id, @Param("touch") boolean touch);

    @Select("SELECT id FROM ip_tag_subscriptions WHERE id = #{id} FOR UPDATE")
    Long lockSource(@Param("id") long id);

    @Delete("DELETE FROM ip_tag_subscription_members WHERE subscription_id = #{id}")
    void clearSource(@Param("id") long id);

    int importMembers(@Param("id") long id, @Param("addresses") String addresses);

    List<Match> lookup(@Param("addresses") String addresses);

    @Select("""
            SELECT id, name, color, revision,
                   EXISTS (SELECT 1 FROM ip_tag_subscriptions WHERE tag_id = ip_tags.id) AS subscribed,
                   rule_count AS "ruleCount", updated_at AS "updatedAt"
            FROM ip_tags ORDER BY name LIMIT 100 OFFSET #{offset}
            """)
    List<TagInfo> list(@Param("offset") long offset);

    @Select("SELECT count(*) FROM ip_tags")
    long count();

    @Select("""
            SELECT id, name, color, revision,
                   EXISTS (SELECT 1 FROM ip_tag_subscriptions WHERE tag_id = ip_tags.id) AS subscribed,
                   rule_count AS "ruleCount", updated_at AS "updatedAt"
            FROM ip_tags WHERE id = #{id} FOR SHARE
            """)
    TagInfo find(@Param("id") long id);

    @Select("SELECT text(subnet) FROM ip_tag_members WHERE tag_id = #{id} ORDER BY subnet LIMIT 50001")
    List<String> members(@Param("id") long id);

    @Select(value = "INSERT INTO ip_tags(name, color) VALUES (#{name}, #{color}) RETURNING id", affectData = true)
    @Options(flushCache = Options.FlushCachePolicy.TRUE)
    long create(@Param("name") String name, @Param("color") String color);

    @Update("UPDATE ip_tags SET name = #{name}, color = #{color}, revision = revision + 1 WHERE id = #{id} AND revision = #{revision}")
    int replace(@Param("id") long id, @Param("name") String name, @Param("color") String color, @Param("revision") long revision);

    @Update("UPDATE ip_tags SET revision = revision + 1 WHERE id = #{id}")
    int lockForAppend(@Param("id") long id);

    @Select("SELECT count(*) FROM ip_tag_members WHERE tag_id = #{id}")
    long size(@Param("id") long id);

    int append(@Param("id") long id, @Param("addresses") String addresses);

    @Delete("DELETE FROM ip_tag_members WHERE tag_id = #{id}")
    void clear(@Param("id") long id);

    @Delete("DELETE FROM ip_tags WHERE id = #{id} AND revision = #{revision}")
    int delete(@Param("id") long id, @Param("revision") long revision);
}
