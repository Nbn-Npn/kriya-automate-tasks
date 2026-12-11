package com.automatetasks.app.plugin;

interface IReactivePluginService {
    String getPluginId();
    String executeActionJson(String actionKey, String payloadJson);
    String pollStreamSnapshotJson(String streamKey);
}
