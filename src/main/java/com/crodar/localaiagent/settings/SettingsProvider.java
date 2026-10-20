package com.crodar.localaiagent.settings;

import com.crodar.localaiagent.UI.AgentControlTopComponent;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.json.simple.JSONAware;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.openide.util.NbPreferences;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;
import org.openide.util.Exceptions;
import org.openide.util.NbBundle;

/**
 *
 * @author Danil
 */
public final class SettingsProvider {

    public static final String SETTING_KEY_ALL = "LocalAIAgent_providers_settings";
    public static final String[] KNOWN_PROVIDERS = {"Llama.cpp", "OpenAi", "DeepSeek"};
    public static final String SETTING_LKEY = "LocalAIAgent_System_Message";
    public static final String SETTING_DEFAULT_MODEL = "LocalAIAgent_default_model";
    public static final String SETTING_DEFAULT_JSON = "[]";

    public static void saveProvidersSettings(JSONAware jsonSettings) {
        NbPreferences.forModule(SettingsProvider.class).put(SETTING_KEY_ALL, jsonSettings.toJSONString());
    }

    public static JSONAware getProvidersSettings() {
        try {
            JSONParser parser = new JSONParser();
            return (JSONAware) parser.parse(NbPreferences.forModule(SettingsProvider.class).get(SETTING_KEY_ALL, SETTING_DEFAULT_JSON));
        } catch (ParseException ex) {
            Exceptions.printStackTrace(ex);
        }
        return new JSONArray();
    }

    public static List<AIModelLinck> getFlatModelsList() {
        var resultList = new ArrayList<AIModelLinck>();
        try {
            var allProvidersSettings = (JSONArray) getProvidersSettings();
            for (Iterator providerIterator = allProvidersSettings.iterator(); providerIterator.hasNext();) {
                var settingRow = (JSONObject) providerIterator.next();
                var models = (JSONArray) settingRow.get("models");
                for (Iterator it = models.iterator(); it.hasNext();) {
                    JSONObject modelRow = (JSONObject) it.next();
                    resultList.add(new AIModelLinck(settingRow, (String) modelRow.get("name")));
                }
            }
        } catch (Exception e) {
            System.err.println("Can't parse system settings");
        }
        return resultList;
    }

    public static void saveSystemMessage(String promtText) {
        NbPreferences.forModule(SettingsProvider.class).put(SETTING_LKEY, promtText);
    }

    public static void saveDefaultModel(AIModelLinck model) {
        NbPreferences.forModule(SettingsProvider.class).put(SETTING_DEFAULT_MODEL, model.toString());
    }

    public static String getDefaultModelName() {
        return NbPreferences.forModule(SettingsProvider.class).get(SETTING_DEFAULT_MODEL, "");
    }

    public static String getSystemMessage() {
        var message = NbPreferences.forModule(SettingsProvider.class).get(SETTING_LKEY, "");
        return message.isEmpty() ? NbBundle.getMessage(SettingsProvider.class, SETTING_LKEY) : message;
    }
}
