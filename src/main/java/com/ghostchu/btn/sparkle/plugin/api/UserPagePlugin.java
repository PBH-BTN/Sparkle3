package com.ghostchu.btn.sparkle.plugin.api;

import java.util.Map;

/** Opt-in authenticated UI. All packaged UI assets become readable by signed-in users. */
public interface UserPagePlugin extends SparklePlugin {
    record Viewer(long uid, boolean staff, boolean admin) {}
    PluginMenuItem navigation();
    Object execute(Viewer viewer, String action, Map<String, Object> input);
}
