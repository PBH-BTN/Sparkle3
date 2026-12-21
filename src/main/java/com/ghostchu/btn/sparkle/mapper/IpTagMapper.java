package com.ghostchu.btn.sparkle.mapper;

import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.TagInfo;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface IpTagMapper {
    record Match(String address, String name, String color) {}

    List<Match> lookup(@Param("addresses") String addresses);

    @Select("SELECT id, name, color, revision FROM ip_tags ORDER BY name LIMIT 100 OFFSET #{offset}")
    List<TagInfo> list(@Param("offset") long offset);

    @Select("SELECT count(*) FROM ip_tags")
    long count();

    @Select("SELECT id, name, color, revision FROM ip_tags WHERE id = #{id} FOR SHARE")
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
