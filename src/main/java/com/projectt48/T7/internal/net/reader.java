/*
 *
 */
package com.projectt48.T7.internal.net;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reading the server's answers.
 *
 * <p>HiF always answers in the same form: an object of which each key carries an array — {@code MessageGroup}, {@code
 * User}, {@code Cercle}, {@code Code_Return}. The elements there are sometimes objects, sometimes strings themselves
 * containing JSON, depending on the servlet. This class absorbs that irregularity so that the business calls do not
 * have to know it.
 */
public final class reader {

    private static final Gson GSON = new Gson();

    private reader() {
    }

    /**
     * Reads an array of the answer and converts it into a list of models.
     *
     * @return the list, empty if the key is missing — an empty array and a missing key say the same thing from the
     *         caller's point of view
     */
    public static <T> List<T> list(@Nullable String data, String key, Class<T> type) {
        final JsonArray array = array(data, key);
        final List<T> result = new ArrayList<>();
        if (array == null) return result;

        for (JsonElement element : array) {
            final T model = convert(element, type);
            if (model != null) result.add(model);
        }
        return result;
    }

    /**
     * The first element of an array, converted — for answers that only carry one.
     */
    public static <T> @Nullable T first(@Nullable String data, String key, Class<T> type) {
        final JsonArray array = array(data, key);
        if (array == null || array.isEmpty()) return null;
        return convert(array.get(0), type);
    }

    /**
     * A text field of the first element of an array.
     */
    public static @Nullable String text(@Nullable String data, String key, String field) {
        final JsonObject object = firstObject(data, key);
        if (object == null || !object.has(field) || object.get(field).isJsonNull()) return null;
        try {
            return object.get(field).getAsString();
        } catch (RuntimeException e) {
            // an array or an object where a text is expected: unreadable, hence missing
            return null;
        }
    }

    /**
     * A boolean field of the first element, {@code false} by default.
     */
    public static boolean bool(@Nullable String data, String key, String field) {
        final JsonObject object = firstObject(data, key);
        if (object == null || !object.has(field) || object.get(field).isJsonNull()) return false;
        try {
            return object.get(field).getAsBoolean();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * A boolean at the top of the answer ({@code "HasMore": true}); {@code false} when absent or not a boolean.
     */
    public static boolean flag(@Nullable String data, String key) {
        if (data == null || data.isBlank()) return false;
        try {
            final JsonElement held = JsonParser.parseString(data).getAsJsonObject().get(key);
            return held != null && held.isJsonPrimitive() && held.getAsJsonPrimitive().isBoolean() && held.getAsBoolean();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * The texts of an array at the top of the answer ({@code "HasMore": ["g1"]}); empty when absent, and an element
     * that is no text is skipped.
     */
    public static List<String> texts(@Nullable String data, String key) {
        final List<String> texts = new ArrayList<>();
        final JsonArray array = array(data, key);
        if (array == null) return texts;
        for (JsonElement element : array) {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) texts.add(element.getAsString());
        }
        return texts;
    }

    /**
     * An integer field of the first element, {@code defaut} if missing.
     */
    public static int integer(@Nullable String data, String key, String field, int fallback) {
        final JsonObject object = firstObject(data, key);
        if (object == null || !object.has(field) || object.get(field).isJsonNull()) return fallback;
        try {
            return object.get(field).getAsInt();
        } catch (Exception e) {
            return fallback;
        }
    }

    /**
     * A decimal field of the first element, {@code fallback} if missing or unreadable.
     */
    public static double decimal(@Nullable String data, String key, String field, double fallback) {
        final JsonObject object = firstObject(data, key);
        if (object == null || !object.has(field) || object.get(field).isJsonNull()) return fallback;
        try {
            return object.get(field).getAsDouble();
        } catch (Exception e) {
            return fallback;
        }
    }

    /**
     * The arrays carried by an intermediate object, of which each key is a prefixed identifier — the form taken by {
     * selectMessageMultipleGroup}, which files the messages by group.
     *
     * @param prefix the prefix to remove from the keys to find the identifier
     * @return one entry per key, in the answer's order
     */
    public static <T> Map<String, List<T>> grouped(@Nullable String data, String key, String prefix,
                                                   Class<T> type) {
        final Map<String, List<T>> result = new LinkedHashMap<>();
        if (data == null || data.isBlank()) return result;

        // two forms coexist: the object directly under the key, or wrapped in an array of a single element —
        // depending on the servlet that answers
        JsonObject container = null;
        try {
            final JsonElement held = JsonParser.parseString(data).getAsJsonObject().get(key);
            if (held != null && held.isJsonObject()) container = held.getAsJsonObject();
            else if (held != null && held.isJsonArray() && !held.getAsJsonArray().isEmpty())
                container = held.getAsJsonArray().get(0).getAsJsonObject();
        } catch (Exception e) {
            return result;
        }
        if (container == null) return result;

        for (String name : container.keySet()) {
            final List<T> models = new ArrayList<>();
            try {
                for (JsonElement element : container.getAsJsonArray(name)) {
                    final T model = convert(element, type);
                    if (model != null) models.add(model);
                }
            } catch (Exception e) {
                continue;
            }
            result.put(name.startsWith(prefix) ? name.substring(prefix.length()) : name, models);
        }
        return result;
    }

    public static @Nullable JsonObject firstObject(@Nullable String data, String key) {
        final JsonArray array = array(data, key);
        if (array == null || array.isEmpty()) return null;
        try {
            return array.get(0).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }

    private static @Nullable JsonArray array(@Nullable String data, String key) {
        if (data == null || data.isBlank()) return null;
        try {
            return JsonParser.parseString(data).getAsJsonObject().getAsJsonArray(key);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Converts an element, whether it is an object or a string containing JSON — both forms coexist depending on the
     * servlet that answers.
     */
    private static <T> @Nullable T convert(JsonElement element, Class<T> type) {
        try {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                return GSON.fromJson(element.getAsString(), type);
            }
            return GSON.fromJson(element, type);
        } catch (Exception e) {
            return null;
        }
    }
}
