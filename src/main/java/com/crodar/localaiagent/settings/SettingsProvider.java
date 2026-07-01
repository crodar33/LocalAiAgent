package com.crodar.localaiagent.settings;

import org.json.simple.JSONAware;
import org.json.simple.JSONArray;
import org.openide.util.NbPreferences;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;
import org.openide.util.Exceptions;

/**
 *
 * @author Danil
 */
public final class SettingsProvider {

    private static final String SETTING_KEY_ALL = "LocalAIAgent_settings";

    public static void saveSettings(JSONAware jsonSettings) {
        NbPreferences.forModule(SettingsProvider.class).put(SETTING_KEY_ALL, jsonSettings.toJSONString());
    }

    public static JSONAware getSettings() {
        try {
            JSONParser parser = new JSONParser();
            return (JSONAware) parser.parse(NbPreferences.forModule(SettingsProvider.class).get(SETTING_KEY_ALL, "[]"));
        } catch (ParseException ex) {
            Exceptions.printStackTrace(ex);
        }
        return new JSONArray();
    }
}
