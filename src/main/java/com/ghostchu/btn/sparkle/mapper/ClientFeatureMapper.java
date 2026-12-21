package com.ghostchu.btn.sparkle.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

public interface ClientFeatureMapper {
    @Select("SELECT revision FROM client_features WHERE singleton")
    int revision();

    @Select("SELECT jsonb_build_object('revision', revision, 'rules', rules)::text FROM client_features WHERE singleton")
    String snapshot();

    @Update("""
            UPDATE client_features SET rules = CAST(#{rules} AS jsonb), revision = revision + 1
            WHERE singleton AND revision = #{revision}
            """)
    int replace(@Param("revision") int revision, @Param("rules") String rules);
}
