package com.ghostchu.btn.sparkle.plugin.api;

import java.util.Map;

/** Opt-in authenticated UI. All packaged UI assets become readable by signed-in users. */
public interface UserPagePlugin extends SparklePlugin {
    record Viewer(long uid, boolean staff, boolean admin) {}
    PluginMenuItem navigation();

    /** Optional staff page inside the user UI. Actions still require live role checks. */
    default String moderatorPage() { return ""; }

    Object execute(Viewer viewer, String action, Map<String, Object> input);
}
