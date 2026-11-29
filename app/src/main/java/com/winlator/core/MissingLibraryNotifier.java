package com.winlator.core;

import android.app.Activity;

import com.winlator.R;
import com.winlator.contentdialog.ContentDialog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MissingLibraryNotifier implements Callback<String> {
    private static final Pattern LIBRARY_NOT_FOUND = Pattern.compile("import_dll Library (\\S+) \\(which is needed by .*\\) not found");
    private static final Pattern IMPORTS_FAILED = Pattern.compile("Importing dlls for L\"(.*)\" failed");
    private final Activity activity;
    private final HashMap<String, String> winComponentsByDll = new HashMap<>();
    private final LinkedHashSet<String> missingLibraries = new LinkedHashSet<>();
    private final HashSet<String> notifiedPrograms = new HashSet<>();

    public MissingLibraryNotifier(Activity activity) {
        this.activity = activity;

        try {
            JSONObject wincomponentsJSONObject = new JSONObject(FileUtils.readString(activity, "wincomponents/wincomponents.json"));
            for (Iterator<String> it = wincomponentsJSONObject.keys(); it.hasNext(); ) {
                String identifier = it.next();
                JSONArray dlnames = wincomponentsJSONObject.getJSONObject(identifier).getJSONArray("dlnames");
                for (int i = 0; i < dlnames.length(); i++) winComponentsByDll.put(dlnames.getString(i), identifier);
            }
        }
        catch (JSONException e) {}
    }

    @Override
    public void call(String line) {
        Matcher matcher = LIBRARY_NOT_FOUND.matcher(line);
        if (matcher.find()) {
            missingLibraries.add(matcher.group(1));
            return;
        }

        matcher = IMPORTS_FAILED.matcher(line);
        if (!matcher.find() || missingLibraries.isEmpty()) return;

        String program = matcher.group(1);
        program = program.substring(program.lastIndexOf('\\') + 1);
        String libraries = String.join(", ", missingLibraries);

        LinkedHashSet<String> winComponents = new LinkedHashSet<>();
        for (String library : missingLibraries) {
            String name = library.toLowerCase(Locale.ENGLISH);
            String identifier = winComponentsByDll.get(FileUtils.getBasename(name));
            if (identifier == null) identifier = winComponentsByDll.get(name);
            if (identifier != null) winComponents.add(StringUtils.getString(activity, identifier));
        }
        missingLibraries.clear();
        if (!notifiedPrograms.add(program)) return;

        String message = activity.getString(R.string.missing_libraries_message, program, libraries);
        if (!winComponents.isEmpty()) {
            message += "\n\n"+activity.getString(R.string.set_wincomponents_native_message, String.join(", ", winComponents), activity.getString(R.string.native_windows));
        }

        final String finalMessage = message;
        activity.runOnUiThread(() -> ContentDialog.alert(activity, finalMessage, null));
    }
}
