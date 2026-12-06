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
 * La lecture des réponses du serveur.
 *
 * <p>HiF répond toujours la même forme : un objet dont chaque clé porte un tableau —
 * {@code MessageGroup}, {@code User}, {@code Cercle}, {@code Code_Return}. Les éléments y sont
 * parfois des objets, parfois des chaînes contenant elles-mêmes du JSON, selon la servlet. Cette
 * classe absorbe cette irrégularité pour que les appels métier n'aient pas à la connaître.
 */
public final class reader {

    private static final Gson GSON = new Gson();

    private reader() {
    }

    /**
     * Lit un tableau de la réponse et le convertit en liste de modèles.
     *
     * @return la liste, vide si la clé est absente — un tableau vide et une clé manquante disent la
     *         même chose du point de vue de l'appelant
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
     * Le premier élément d'un tableau, converti — pour les réponses qui n'en portent qu'un.
     */
    public static <T> @Nullable T first(@Nullable String data, String key, Class<T> type) {
        final JsonArray array = array(data, key);
        if (array == null || array.isEmpty()) return null;
        return convert(array.get(0), type);
    }

    /**
     * Un champ texte du premier élément d'un tableau.
     */
    public static @Nullable String text(@Nullable String data, String key, String field) {
        final JsonObject object = firstObject(data, key);
        if (object == null || !object.has(field) || object.get(field).isJsonNull()) return null;
        try {
            return object.get(field).getAsString();
        } catch (RuntimeException e) {
            // un tableau ou un objet là où l'on attend un texte : illisible, donc absent
            return null;
        }
    }

    /**
     * Un champ booléen du premier élément, {@code false} par défaut.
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
     * Un champ entier du premier élément, {@code defaut} si absent.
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
     * Un champ décimal du premier élément, {@code fallback} si absent ou illisible.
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
     * Les tableaux portés par un objet intermédiaire, dont chaque clé est un identifiant préfixé —
     * la forme que prend { selectMessageMultipleGroup}, qui range les messages par groupe.
     *
     * @param prefix le préfixe à retirer des clés pour retrouver l'identifiant
     * @return une entrée par clé, dans l'ordre de la réponse
     */
    public static <T> Map<String, List<T>> grouped(@Nullable String data, String key, String prefix,
                                                   Class<T> type) {
        final Map<String, List<T>> result = new LinkedHashMap<>();
        if (data == null || data.isBlank()) return result;

        // deux formes cohabitent : l'objet directement sous la clé, ou enveloppé dans un tableau
        // d'un seul élément — selon la servlet qui répond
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
     * Convertit un élément, qu'il soit un objet ou une chaîne contenant du JSON — les deux formes
     * cohabitent selon la servlet qui répond.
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
