package com.ghostchu.btn.sparkle.mapper;

import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.TagCategory;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.TagInfo;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface IpTagMapper {
    record Match(String address, String name, String color, String icon) {
        public Match(String address, String name, String color) {
            this(address, name, color, null);
        }
    }

    record Source(long id, String url) {}

    @Select("SELECT EXISTS (SELECT 1 FROM ip_tag_subscriptions WHERE tag_id = #{id})")
    boolean subscribed(@Param("id") long id);

    @Select("SELECT id, url FROM ip_tag_subscriptions WHERE tag_id = #{id} ORDER BY id")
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
            WHERE s.tag_id = #{id} GROUP BY s.id ORDER BY s.id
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

    default List<TagInfo> list(long offset) {
        return list(offset, null);
    }

    List<TagInfo> list(@Param("offset") long offset, @Param("categoryId") Long categoryId);

    long count(@Param("categoryId") Long categoryId);

    @Select("""
            SELECT t.id, t.name, t.color, t.revision,
                   EXISTS (SELECT 1 FROM ip_tag_subscriptions WHERE tag_id = t.id) AS subscribed,
                   t.rule_count AS "ruleCount", t.updated_at AS "updatedAt",
                   t.category_id AS "categoryId", c.name AS "categoryName",
                   t.icon, COALESCE(NULLIF(t.icon, ''), c.icon) AS "effectiveIcon"
            FROM ip_tags t
            LEFT JOIN ip_tag_categories c ON c.id = t.category_id
            WHERE t.id = #{id} FOR SHARE OF t
            """)
    TagInfo find(@Param("id") long id);

    @Select("SELECT text(subnet) FROM ip_tag_members WHERE tag_id = #{id} ORDER BY subnet LIMIT 50001")
    List<String> members(@Param("id") long id);

    @Select(value = "INSERT INTO ip_tags(name, color, category_id, icon) VALUES (#{name}, #{color}, #{categoryId}, #{icon}) RETURNING id", affectData = true)
    @Options(flushCache = Options.FlushCachePolicy.TRUE)
    long create(@Param("name") String name, @Param("color") String color, @Param("categoryId") Long categoryId, @Param("icon") String icon);

    @Update("UPDATE ip_tags SET name = #{name}, color = #{color}, category_id = #{categoryId}, icon = #{icon}, revision = revision + 1 WHERE id = #{id} AND revision = #{revision}")
    int replace(@Param("id") long id, @Param("name") String name, @Param("color") String color, @Param("categoryId") Long categoryId, @Param("icon") String icon, @Param("revision") long revision);

    @Update("UPDATE ip_tags SET revision = revision + 1 WHERE id = #{id}")
    int lockForAppend(@Param("id") long id);

    @Select("SELECT count(*) FROM ip_tag_members WHERE tag_id = #{id}")
    long size(@Param("id") long id);

    int append(@Param("id") long id, @Param("addresses") String addresses);

    @Delete("DELETE FROM ip_tag_members WHERE tag_id = #{id}")
    void clear(@Param("id") long id);

    @Delete("DELETE FROM ip_tags WHERE id = #{id} AND revision = #{revision}")
    int delete(@Param("id") long id, @Param("revision") long revision);

    int batchMove(@Param("ids") List<Long> ids, @Param("categoryId") Long categoryId);

    int batchDelete(@Param("ids") List<Long> ids);

    @Select("""
            SELECT c.id, c.name, c.icon, count(t.id) AS "tagCount"
            FROM ip_tag_categories c
            LEFT JOIN ip_tags t ON t.category_id = c.id
            GROUP BY c.id
            ORDER BY c.name
            """)
    List<TagCategory> listCategories();

    @Select("SELECT EXISTS (SELECT 1 FROM ip_tag_categories WHERE id = #{id})")
    boolean categoryExists(@Param("id") long id);

    @Select(value = "INSERT INTO ip_tag_categories(name, icon) VALUES (#{name}, #{icon}) RETURNING id", affectData = true)
    @Options(flushCache = Options.FlushCachePolicy.TRUE)
    long createCategory(@Param("name") String name, @Param("icon") String icon);

    @Update("UPDATE ip_tag_categories SET name = #{name}, icon = #{icon} WHERE id = #{id}")
    int updateCategory(@Param("id") long id, @Param("name") String name, @Param("icon") String icon);

    @Delete("DELETE FROM ip_tag_categories WHERE id = #{id}")
    int deleteCategory(@Param("id") long id);
}
