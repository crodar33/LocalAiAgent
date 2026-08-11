package com.crodar.localaiagent.settings;

import org.json.simple.JSONObject;

/**
 *
 * @author Danil
 */
public class AIModelLinck {

    private final JSONObject provider;
    private final String modelName;

    public AIModelLinck(JSONObject provider, String modelName) {
        this.provider = provider;
        this.modelName = modelName;

    }

    @Override
    public String toString() {
        return provider.get("name") + " " + modelName;
    }

    public String getModelName() {
        return modelName;
    }

    public JSONObject getProvider() {
        return provider;
    }

}
