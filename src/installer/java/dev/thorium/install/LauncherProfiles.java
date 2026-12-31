package dev.thorium.install;

/** Adds or replaces one entry in the Minecraft launcher's list, leaving every other character as it was. */
final class LauncherProfiles {
    private static final String KEY = "\"thorium-client\"";

    private LauncherProfiles() {
    }

    static String with(String json, String entry) {
        int open = find(json, "\"profiles\"", 0, 1);
        open = open < 0 ? -1 : json.indexOf('{', open);
        if (open < 0) {
            throw new IllegalArgumentException("no list of profiles in the launcher's file");
        }
        int close = end(json, open);
        int old = find(json, KEY, open, 1);
        if (old >= 0 && old < close) {
            int from = json.indexOf('{', old);
            return json.substring(0, from) + entry + json.substring(end(json, from) + 1);
        }
        boolean empty = json.substring(open + 1, close).trim().isEmpty();
        return json.substring(0, open + 1) + "\n    " + KEY + ": " + entry + (empty ? "\n  " : ",") + json.substring(open + 1);
    }

    /** Where this quoted key starts, counting braces from {@code from}; only at the given depth. */
    private static int find(String json, String key, int from, int depth) {
        int level = 0;
        for (int i = from; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '"') {
                int next = stringEnd(json, i);
                if (level == depth && json.startsWith(key, i) && json.substring(next + 1).trim().startsWith(":")) {
                    return i;
                }
                i = next;
            } else if (c == '{' || c == '[') {
                level++;
            } else if (c == '}' || c == ']') {
                level--;
            }
        }
        return -1;
    }

    /** The brace that closes the one at {@code open}. */
    private static int end(String json, int open) {
        int level = 0;
        for (int i = open; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '"') {
                i = stringEnd(json, i);
            } else if (c == '{') {
                level++;
            } else if (c == '}' && --level == 0) {
                return i;
            }
        }
        throw new IllegalArgumentException("the launcher's file is cut off");
    }

    private static int stringEnd(String json, int open) {
        for (int i = open + 1; i < json.length(); i++) {
            if (json.charAt(i) == '\\') {
                i++;
            } else if (json.charAt(i) == '"') {
                return i;
            }
        }
        throw new IllegalArgumentException("the launcher's file is cut off");
    }
}
