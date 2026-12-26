package com.ghostchu.btn.sparkle.mapper;

import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.TagCategory;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.TagInfo;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.UserTagOption;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.UserTagSubmission;
import org.apache.ibatis.annotations.*;

import java.time.OffsetDateTime;
import java.util.List;

@Mapper
public interface IpTagMapper {
    record Match(String address, String name, String color, String icon) {
        public Match(String address, String name, String color) {
            this(address, name, color, null);
        }
    }

    record OverlapMatch(String address, String name, String color, String icon, boolean partial) {}

    record Source(long id, long tagId, String tagName, String url) {}

    @Select("SELECT EXISTS (SELECT 1 FROM ip_tag_subscriptions WHERE tag_id = #{id})")
    boolean subscribed(@Param("id") long id);

    @Select("""
            SELECT s.id, s.tag_id AS "tagId", t.name AS "tagName", s.url
            FROM ip_tag_subscriptions s
            JOIN ip_tags t ON t.id = s.tag_id
            WHERE s.tag_id = #{id}
            ORDER BY s.id
            """)
    List<Source> sources(@Param("id") long id);

    @Select("""
            SELECT s.id, s.tag_id AS "tagId", t.name AS "tagName", s.url
            FROM ip_tag_subscriptions s
            JOIN ip_tags t ON t.id = s.tag_id
            WHERE s.id > #{cursor}
            ORDER BY s.id
            LIMIT 100
            """)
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

    List<OverlapMatch> lookupOverlapping(@Param("addresses") String addresses);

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

    @Select("SELECT text(subnet) FROM ip_tag_members WHERE tag_id = #{id} AND (expires_at IS NULL OR expires_at > clock_timestamp()) ORDER BY subnet")
    List<String> activeManualMembers(@Param("id") long id);

    @Select("""
            SELECT text(subnet) FROM (
                SELECT DISTINCT m.subnet
                FROM ip_tag_subscription_members m
                JOIN ip_tag_subscriptions s ON s.id = m.subscription_id
                WHERE s.tag_id = #{id}
                ORDER BY m.subnet
            ) sub
            """)
    List<String> subscribedMembers(@Param("id") long id);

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

    record TagRef(long id, boolean approved) {}

    record SubmissionRow(long id, long tagId, String subnet, String status, OffsetDateTime expiresAt, boolean tagApproved) {}

    @Select("""
            SELECT t.id, t.name, t.color, t.category_id AS "categoryId", c.name AS "categoryName",
                   COALESCE(NULLIF(t.icon, ''), c.icon) AS "effectiveIcon"
            FROM ip_tags t
            LEFT JOIN ip_tag_categories c ON c.id = t.category_id
            WHERE t.approved = true
            ORDER BY c.name NULLS LAST, t.name
            """)
    List<UserTagOption> listApprovedOptions();

    @Select("SELECT id, approved FROM ip_tags WHERE id = #{id}")
    TagRef findTagRef(@Param("id") long id);

    TagRef findByCategoryAndName(@Param("categoryId") Long categoryId, @Param("name") String name);

    @Select(value = "INSERT INTO ip_tags(name, color, category_id, icon, approved) VALUES (#{name}, #{color}, #{categoryId}, #{icon}, false) RETURNING id", affectData = true)
    @Options(flushCache = Options.FlushCachePolicy.TRUE)
    long createUnapproved(@Param("name") String name, @Param("color") String color, @Param("categoryId") Long categoryId, @Param("icon") String icon);

    @Update("UPDATE ip_tags SET approved = true, revision = revision + 1 WHERE id = #{id} AND approved = false")
    int approveTag(@Param("id") long id);

    @Insert("""
            INSERT INTO ip_tag_user_submissions(tag_id, subnet, user_id, status, created_at, expires_at)
            VALUES (#{tagId}, network(#{subnet}::inet)::inet, #{userId}, 'PENDING', clock_timestamp(), #{expiresAt})
            ON CONFLICT (tag_id, subnet, user_id) DO NOTHING
            """)
    int insertUserSubmission(@Param("tagId") long tagId, @Param("subnet") String subnet, @Param("userId") long userId, @Param("expiresAt") OffsetDateTime expiresAt);

    @Select("""
            SELECT count(DISTINCT user_id) FROM ip_tag_user_submissions
            WHERE tag_id = #{tagId} AND subnet = network(#{subnet}::inet)::inet
              AND status <> 'REJECTED'
              AND (expires_at IS NULL OR expires_at > clock_timestamp())
            """)
    long countActiveSupporters(@Param("tagId") long tagId, @Param("subnet") String subnet);

    void appendMemberWithExpiry(@Param("tagId") long tagId, @Param("subnet") String subnet, @Param("expiresAt") OffsetDateTime expiresAt);

    @Update("""
            UPDATE ip_tag_user_submissions
            SET status = 'APPROVED', reviewed_by = #{reviewerId}, reviewed_at = clock_timestamp()
            WHERE tag_id = #{tagId} AND subnet = network(#{subnet}::inet)::inet AND status = 'PENDING'
            """)
    int approveSubmissionsForPair(@Param("tagId") long tagId, @Param("subnet") String subnet, @Param("reviewerId") Long reviewerId);

    List<UserTagSubmission> listSubmissions(@Param("status") String status, @Param("offset") long offset);

    long countSubmissions(@Param("status") String status);

    List<SubmissionRow> findSubmissionsByIds(@Param("ids") List<Long> ids);

    int rejectSubmissions(@Param("ids") List<Long> ids, @Param("reviewerId") Long reviewerId);
}
