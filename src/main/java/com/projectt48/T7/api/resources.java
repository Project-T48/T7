/*
 *
 */
package com.projectt48.T7.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.deleteOutcome;
import com.projectt48.T7.records.deleteResult;
import com.projectt48.T7.records.resourceLocation;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.internal.net.httpCall;
import com.projectt48.T7.net.Transfer;
import com.projectt48.T7.records.uploadOutcome;
import com.projectt48.T7.records.uploadResult;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The files of HiF's resource server (profile photo, group background, message media, default
 * images): where they are, how they are named, what an upload answer means.
 *
 * <p>The contract is HiF's {@code RESOURCES.md}. This class is <strong>pure</strong> and does not
 * touch the network: the host chooses the HTTP client, and so can show upload progress, load images
 * with its own cache, or play a video with its own player. It gives the host what has to be the
 * same everywhere:
 * <ul>
 *   <li>the addresses: {@link #uploadUrl()}, {@link #userFileUrl}, {@link #defaultImageUrl},
 *       {@link #locate} (which also says whether the session token goes with the request);</li>
 *   <li>the naming rule of a path segment, for the folder and for the file name alike
 *       ({@link #isValidSegment}, {@link #sanitizeSegment}, {@link #sanitizeFileName},
 *       {@link #sanitizeDir}) and the path conventions of the application
 *       ({@link #messageMediaDir}, {@link #userFilePath}...). The server never renames: a name it
 *       dislikes is a 400. A client that announces a path to other users must announce the path it
 *       sent, which is what {@link #userFilePath} computes from the same sanitised parts;</li>
 *   <li>the meaning of an answer ({@link #classifyUpload}, {@link #classifyDelete}).</li>
 * </ul>
 *
 * <h2>Who can read what (HiF 0.x, owner's decision)</h2>
 * A read of a user file answers {@code 404} for a file that is missing <em>and</em> for a file the
 * reader may not see, so that a path does not reveal whether it exists. The profile folder
 * ({@value #PROFILE_DIR}) is readable by every signed-in user; the media of a message
 * ({@link #messageMediaDir}) and the background of a group ({@link #groupBackgroundDir}) only by the
 * accounts that can read the group (a public group: everyone; a protected or private one: its
 * members), and always by their author. <strong>So a 404 on message media can mean "not a member of
 * this group" and not "deleted"</strong>: show a placeholder, do not retry in a loop, and do not
 * conclude that the file is gone. A server error ({@code 5xx}) is a real failure to try again later.
 * A user can remove one of their own files with {@code DELETE} on {@link #deleteUrl}. To remove a
 * whole message or group, do not delete its files one by one: {@code messages.delete} and
 * {@code groups.delete} delete the record on the server and purge its files there (the media folder of
 * a message; the group folder of every member). A read of a purged file then answers 404, which is
 * not a failure to retry.
 *
 * <p>An upload is a {@code multipart/form-data} {@code POST} to {@link #uploadUrl()} with two parts,
 * {@code dir} (text) and {@code file} (the file, whose submitted name is the sanitised name), the
 * {@value #TOKEN_HEADER} header and {@code Accept: application/json}. T7 does not send it: the part
 * of the host that has a progress callback does.
 */
public final class resources {

    /** The header that carries the session token, on uploads and on reads of user files. */
    public static final String TOKEN_HEADER = transport.HEADER_TOKEN;

    /** First folder of every user file; the second is the owner's identifier. */
    public static final String USER_ROOT = "RessourceUser";

    /** Folder of the default images: public, read-only. */
    public static final String DEFAULT_ROOT = "RessourceDefaultT8";

    /** The route of uploads, relative to the base address. */
    public static final String UPLOAD_ROUTE = "insertFileUser";

    /** The default image shown when a file is missing or its address is unusable. */
    public static final String MISSING_IMAGE = "media_image-404.png";

    /** Folder of the profile photo, under {@code RessourceUser/<idUser>/}. */
    public static final String PROFILE_DIR = "ressources_Profil";

    /** File name of the profile photo: a new photo replaces the previous one. */
    public static final String PROFILE_PHOTO_NAME = "avatar.jpg";

    /** File name of the background of a group. */
    public static final String GROUP_BACKGROUND_NAME = "background.jpg";

    /**
     * The per-file limit to check before sending. It mirrors HiF's default
     * ({@code HIF_RESOURCE_MAX_FILE_BYTES}, 50 MiB). The real limit is a server setting that no route
     * publishes, so a server configured lower still answers 413. A body far above the limit may even
     * end as a dropped connection instead of a 413: check the size first.
     */
    public static final long DEFAULT_MAX_FILE_BYTES = 50L * 1024 * 1024;

    /** Longest segment (folder or file name), in characters. */
    public static final int MAX_SEGMENT_LENGTH = 64;

    /** Most folders in the {@code dir} part of an upload. */
    public static final int MAX_DIR_SEGMENTS = 4;

    /** Longest {@code dir} part, in characters. */
    public static final int MAX_DIR_LENGTH = 256;

    /** Longest complete path {@code RessourceUser/<idUser>/<dir>/<name>}, in characters. */
    public static final int MAX_PATH_LENGTH = 200;

    /** Most segments below the user folder: folders, then the file. */
    public static final int MAX_USER_DEPTH = MAX_DIR_SEGMENTS + 1;

    /** The longest delay a client is asked to honour after a 429, in seconds. */
    public static final long MAX_RETRY_AFTER_SECONDS = 3600;

    /** The rule of {@code IdUtil.SAFE_ID} in HiF: no separator, no leading dot, 64 characters at most. */
    private static final Pattern SEGMENT = Pattern.compile("[A-Za-z0-9_-][A-Za-z0-9._-]{0,63}");

    /** Names Windows opens as devices whatever their extension: {@code nul.jpg} is still {@code nul}. */
    private static final Pattern DEVICE_NAME = Pattern.compile("(?i)(con|prn|aux|nul|com[0-9]|lpt[0-9])(\\..*)?");

    private static final Pattern DELAY_SECONDS = Pattern.compile("[0-9]{1,9}");

    /** The longest extension kept when a name has to be shortened. */
    private static final int MAX_KEPT_EXTENSION = 16;

    /** The base address, always ending with a single slash. */
    private final String base;

    /** What sends the uploads: {@code null} for the resources built from an address alone. */
    private final @Nullable httpCall network;
    private final @Nullable sessionStorage session;
    private final @Nullable obsolete versions;
    private final @Nullable origin server;

    /**
     * @param baseUrl the HiF base address, HTTPS only (the token travels in a header): a trailing slash
     *                or none, and an optional path prefix
     * @throws IllegalArgumentException if the address is missing or not HTTPS
     */
    public resources(String baseUrl) {
        this(baseUrl, null, null, null, null);
    }

    /** The resources of a {@code clientT7}: the same addresses, and the uploads through its network. */
    resources(String baseUrl, @Nullable httpCall network, @Nullable sessionStorage session,
              @Nullable obsolete versions, @Nullable origin server) {
        this.network = network;
        this.session = session;
        this.versions = versions;
        this.server = server;
        final String scheme = "https://";
        if (baseUrl == null || !baseUrl.startsWith(scheme)) {
            throw new IllegalArgumentException("HTTPS base address required: " + baseUrl);
        }
        int end = baseUrl.length();
        while (end > scheme.length() && baseUrl.charAt(end - 1) == '/') end--;
        if (end == scheme.length()) throw new IllegalArgumentException("Host missing: " + baseUrl);
        this.base = baseUrl.substring(0, end) + "/";
    }

    // ---------------------------------------------------------------------------------------------
    // addresses
    // ---------------------------------------------------------------------------------------------

    /** The address uploads are posted to. */
    public String uploadUrl() {
        return base + UPLOAD_ROUTE;
    }

    /**
     * Sends {@code file} to the resource server under the account's folder {@code dir}, named {@code fileName}
     * (sanitised here, as the server stores it): the fields {@code dir} then {@code file}, with the session token,
     * the version of the client and the expected address of the Temple, as every call carries them. Nothing leaves
     * before {@link Transfer#result()}, which classifies the answer by {@link #classifyUpload}.
     *
     * <p>A name that cannot be kept, a missing file or one above {@link #DEFAULT_MAX_FILE_BYTES} is a {@code FAIL} without
     * sending; no session token is a {@code LOGIN_AGAIN} without sending.
     *
     * @param mediaType the type of the file ({@code image/jpeg}…), which the host knows better than T7
     * @param progress  told how far the sending went, or {@code null}
     * @throws IllegalStateException for resources built from an address alone, without a network
     */
    public Transfer upload(String dir, String fileName, File file, String mediaType,
                           Transfer.@Nullable Progress progress) {
        final httpCall wire = network;
        final sessionStorage stored = session;
        if (wire == null || stored == null) {
            throw new IllegalStateException("resources built without a network: use clientT7.resources()");
        }
        final String name = sanitizeFileName(fileName);
        if (name == null || name.isEmpty() || dir == null || dir.isBlank() || !file.isFile() || isTooLarge(file.length())) {
            return settled(new uploadResult(uploadOutcome.FAIL, 0, 0, null, 0));
        }
        final String token = stored.sessionToken();
        if (token == null || token.isBlank()) return settled(new uploadResult(uploadOutcome.LOGIN_AGAIN, 401, 0, null, 0));
        final Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "application/json");
        headers.put(TOKEN_HEADER, token);
        final obsolete version = versions;
        if (version != null && version.clientVersion() > 0) headers.put(obsolete.HEADER, Integer.toString(version.clientVersion()));
        final origin expected = server;
        if (expected != null && expected.expected() != null) headers.put(origin.HEADER, expected.expected());
        final Map<String, String> fields = new LinkedHashMap<>();
        fields.put("dir", dir);
        final httpCall.pendingUpload pending = wire.upload(uploadUrl(), headers, fields,
                new httpCall.filePart("file", name, file, mediaType), progress);
        return new Transfer() {
            @Override
            public uploadResult result() {
                final httpCall.httpResponse answer = pending.await();
                return classifyUpload(answer.code(), answer.retryAfter(), answer.body());
            }

            @Override
            public void cancel() {
                pending.cancel();
            }
        };
    }

    /** A transfer decided before anything is sent. */
    private static Transfer settled(uploadResult result) {
        return new Transfer() {
            @Override
            public uploadResult result() {
                return result;
            }

            @Override
            public void cancel() {
            }
        };
    }

    /** The route of the instance's logo (HiF beta-61): public, read without a token. */
    public static final String INSTANCE_LOGO_ROUTE = "instanceLogo";

    /**
     * The address of the logo of this HiF in {@code version} (its card gives it), a new address at each new logo;
     * {@code null} without a logo. The version is a digest in hexadecimal: anything else is not one.
     */
    public @Nullable String instanceLogoUrl(@Nullable String version) {
        if (version == null || version.isEmpty() || version.length() > 64 || !version.matches("[0-9a-fA-F]+")) {
            return null;
        }
        return base + INSTANCE_LOGO_ROUTE + "?v=" + version;
    }

    /**
     * The address of a stored user file.
     *
     * <p>{@code path} is the path as recorded, {@code RessourceUser/<idUser>/<dir>/<name>}, with or
     * without a leading slash; a path that lacks the {@code RessourceUser} folder gets it, one that
     * has it does not get it twice. Backslashes count as slashes; empty, {@code .} and {@code ..}
     * segments are dropped, so a recorded value cannot climb out of the folder; every segment is
     * percent-encoded, so the result is always an address on this base and never another host.
     *
     * @return the address, or {@code null} when the path names no file or names a default image
     */
    public @Nullable String userFileUrl(@Nullable String path) {
        final List<String> segments = segmentsOf(path);
        if (segments.isEmpty() || DEFAULT_ROOT.equals(segments.get(0))) return null;
        if (!USER_ROOT.equals(segments.get(0))) segments.add(0, USER_ROOT);
        if (segments.size() < 2) return null;
        return base + join(segments);
    }

    /**
     * The address of a default image, public.
     *
     * @param name the file name, or a path with the {@code RessourceDefaultT8} folder in front (with
     *             or without a leading slash); same normalisation as {@link #userFileUrl}
     * @return the address; the {@link #MISSING_IMAGE} one when the name is empty
     */
    public String defaultImageUrl(@Nullable String name) {
        final List<String> segments = segmentsOf(name);
        if (!segments.isEmpty() && DEFAULT_ROOT.equals(segments.get(0))) segments.remove(0);
        if (segments.isEmpty()) segments.add(MISSING_IMAGE);
        segments.add(0, DEFAULT_ROOT);
        return base + join(segments);
    }

    /**
     * Where to read what a recorded path designates, and whether the token goes with the request.
     * This is the single entry for displaying an image or playing a video: it never returns an
     * address outside the base, so the token never leaves HiF.
     *
     * <ul>
     *   <li>{@code RessourceDefaultT8/<name>}: a default image, no token;</li>
     *   <li>{@code RessourceUser/...}, or a relative path (the folder is added): a user file, token;</li>
     *   <li>nothing usable (null, empty, a bare folder): the {@link #MISSING_IMAGE} default image, no token.</li>
     * </ul>
     */
    public resourceLocation locate(@Nullable String path) {
        final List<String> segments = segmentsOf(path);
        if (!segments.isEmpty() && DEFAULT_ROOT.equals(segments.get(0))) {
            return new resourceLocation(defaultImageUrl(path), false);
        }
        final String user = userFileUrl(path);
        return user != null
                ? new resourceLocation(user, true)
                : new resourceLocation(defaultImageUrl(null), false);
    }

    /** The path split in clean segments: both slashes separate, empty, {@code .} and {@code ..} are dropped. */
    private static List<String> segmentsOf(@Nullable String path) {
        final List<String> segments = new ArrayList<>();
        if (path == null) return segments;
        for (String segment : path.replace('\\', '/').split("/")) {
            if (segment.trim().isEmpty() || segment.equals(".") || segment.equals("..")) continue;
            segments.add(segment);
        }
        return segments;
    }

    private static String join(List<String> segments) {
        final StringBuilder url = new StringBuilder();
        for (String segment : segments) {
            if (url.length() > 0) url.append('/');
            percentEncode(segment, url);
        }
        return url.toString();
    }

    /** UTF-8, byte by byte, keeping the unreserved characters of RFC 3986; a space is {@code %20}. */
    private static void percentEncode(String segment, StringBuilder out) {
        for (byte b : segment.getBytes(StandardCharsets.UTF_8)) {
            final int c = b & 0xFF;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '.' || c == '_' || c == '~') {
                out.append((char) c);
            } else {
                out.append('%').append(Character.toUpperCase(Character.forDigit(c >> 4, 16)))
                        .append(Character.toUpperCase(Character.forDigit(c & 0xF, 16)));
            }
        }
    }

    /**
     * The address a {@code DELETE} is sent to for one of the caller's own files: the same address as
     * {@link #userFileUrl}, with the {@value #TOKEN_HEADER} header. The server deletes one file at a
     * time (never a folder), only the caller's own, and removes the folders it leaves empty.
     *
     * @param path the recorded path {@code RessourceUser/<idUser>/<dir>/<name>}
     * @return the address, or {@code null} when the path names no user file
     */
    public @Nullable String deleteUrl(@Nullable String path) {
        return userFileUrl(path);
    }

    // ---------------------------------------------------------------------------------------------
    // naming rule
    // ---------------------------------------------------------------------------------------------

    /**
     * Does the server accept this as one folder name or one file name? Letters, digits, dot, hyphen
     * and underscore, 1 to {@value #MAX_SEGMENT_LENGTH} characters, not starting with a dot, not
     * ending with a dot (Windows drops it), not a Windows device name ({@code CON}, {@code NUL},
     * {@code COM1}... with or without an extension). The same rule as HiF's
     * {@code ResourceStore.isPortableSegment}.
     */
    public static boolean isValidSegment(@Nullable String segment) {
        return segment != null && SEGMENT.matcher(segment).matches()
                && !segment.endsWith(".") && !DEVICE_NAME.matcher(segment).matches();
    }

    /**
     * Turns any text into a valid segment, or into {@code ""} when nothing of it can be kept (empty,
     * only dots and blanks). A valid segment comes back unchanged and the result is stable:
     * {@code sanitizeSegment(sanitizeSegment(x))} equals {@code sanitizeSegment(x)}.
     *
     * <p>Accents are removed, every other character outside the rule becomes an underscore (one per
     * character), a leading dot becomes an underscore, trailing dots are dropped, a device name gets
     * an underscore in front, and the text is cut to {@value #MAX_SEGMENT_LENGTH} characters. Use
     * {@link #sanitizeFileName} for a file name: it keeps the extension when it cuts.
     */
    public static String sanitizeSegment(@Nullable String text) {
        if (isValidSegment(text)) return text;
        final String cleaned = clean(text);
        if (cleaned.isEmpty()) return "";
        return finish(cleaned, "");
    }

    /**
     * Turns a file name into a valid segment that keeps its extension, or {@code ""}. A camera name
     * such as {@code IMG 0001.jpg} becomes {@code IMG_0001.jpg}; a name longer than
     * {@value #MAX_SEGMENT_LENGTH} characters loses the end of its base, not its extension. A valid
     * name comes back unchanged and the result is stable.
     */
    public static String sanitizeFileName(@Nullable String name) {
        if (isValidSegment(name)) return name;
        final String cleaned = clean(name);
        if (cleaned.isEmpty()) return "";

        // the extension is what follows the last dot, if the name does not start with it
        final int dot = cleaned.lastIndexOf('.');
        final boolean keepExtension = dot > 0 && dot < cleaned.length() - 1
                && cleaned.length() - dot - 1 <= MAX_KEPT_EXTENSION;
        return keepExtension
                ? finish(cleaned.substring(0, dot), cleaned.substring(dot))
                : finish(cleaned, "");
    }

    /**
     * Characters mapped to the allowed set, trailing blanks and dots removed, and {@code ""} when
     * only dots are left ({@code .} and {@code ..} designate folders, not names).
     */
    private static String clean(@Nullable String text) {
        if (text == null) return "";
        final String decomposed = Normalizer.normalize(text.trim(), Normalizer.Form.NFD);
        final StringBuilder out = new StringBuilder(decomposed.length());
        for (int i = 0; i < decomposed.length(); ) {
            final int cp = decomposed.codePointAt(i);
            i += Character.charCount(cp);
            final int type = Character.getType(cp);
            // the accent of an « é » decomposed: dropped, the letter stays
            if (type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK) continue;
            if ((cp >= 'a' && cp <= 'z') || (cp >= 'A' && cp <= 'Z') || (cp >= '0' && cp <= '9')
                    || cp == '.' || cp == '-' || cp == '_') {
                out.append((char) cp);
            } else {
                out.append('_');
            }
        }
        int end = out.length();
        while (end > 0 && out.charAt(end - 1) == '.') end--;
        out.setLength(end);
        return out.toString();
    }

    /**
     * Applies the structural rules to a cleaned base and its extension (with the dot, or empty): no
     * leading dot, no device name, at most {@value #MAX_SEGMENT_LENGTH} characters in all.
     */
    private static String finish(String base, String extension) {
        final StringBuilder head = new StringBuilder(base);
        for (int i = 0; i < head.length() && head.charAt(i) == '.'; i++) head.setCharAt(i, '_');
        if (DEVICE_NAME.matcher(head + extension).matches()) head.insert(0, '_');

        final int room = MAX_SEGMENT_LENGTH - extension.length();
        if (head.length() > room) head.setLength(room);
        // a cut can leave a trailing dot on a name without extension
        while (extension.isEmpty() && head.length() > 0 && head.charAt(head.length() - 1) == '.') {
            head.setLength(head.length() - 1);
        }
        final String result = head + extension;
        // the last guard: whatever the input, only a valid segment leaves this class
        return isValidSegment(result) ? result : "";
    }

    /**
     * Is this a folder part the server accepts: 1 to {@value #MAX_DIR_SEGMENTS} valid segments
     * separated by single slashes, {@value #MAX_DIR_LENGTH} characters at most?
     */
    public static boolean isValidDir(@Nullable String dir) {
        if (dir == null || dir.isEmpty() || dir.length() > MAX_DIR_LENGTH) return false;
        final String[] parts = dir.split("/", -1);
        if (parts.length > MAX_DIR_SEGMENTS) return false;
        for (String part : parts) {
            if (!isValidSegment(part)) return false;
        }
        return true;
    }

    /**
     * Turns a folder part into one the server accepts: both slashes separate, each segment goes
     * through {@link #sanitizeSegment}, empty and dot-only segments are dropped (so {@code ..} cannot
     * climb). Returns {@code ""} when nothing is left or when the result still breaks the shape rule
     * (more than {@value #MAX_DIR_SEGMENTS} folders): such a value cannot be sent, so no path should be
     * announced for it. A valid folder part comes back unchanged and the result is stable.
     */
    public static String sanitizeDir(@Nullable String dir) {
        if (dir == null) return "";
        final StringBuilder clean = new StringBuilder();
        for (String part : dir.split("[/\\\\]")) {
            final String segment = sanitizeSegment(part);
            if (segment.isEmpty()) continue;
            if (clean.length() > 0) clean.append('/');
            clean.append(segment);
        }
        return isValidDir(clean.toString()) ? clean.toString() : "";
    }

    /**
     * Is this a complete recorded path of a user file: {@code RessourceUser/<idUser>/<dir...>/<name>},
     * no leading or trailing slash, every segment valid, at most {@value #MAX_USER_DEPTH} segments
     * below the user folder and {@value #MAX_PATH_LENGTH} characters in all? The same shape HiF
     * records and serves. It says nothing about the extension, which the server judges.
     */
    public static boolean isValidUserPath(@Nullable String path) {
        if (path == null || path.length() > MAX_PATH_LENGTH) return false;
        final String prefix = USER_ROOT + "/";
        if (!path.startsWith(prefix)) return false;
        final String[] segments = path.substring(prefix.length()).split("/", -1);
        // the owner, then at least the file
        if (segments.length < 2 || segments.length - 1 > MAX_USER_DEPTH) return false;
        for (String segment : segments) {
            if (!isValidSegment(segment)) return false;
        }
        return true;
    }

    // ---------------------------------------------------------------------------------------------
    // path conventions of the application
    // ---------------------------------------------------------------------------------------------

    /** The folder of the media of one message: {@code ressources_Group_<idGroup>/media_message_<idMessage>}. */
    public static String messageMediaDir(@Nullable String idGroup, @Nullable String idMessage) {
        if (isBlank(idGroup) || isBlank(idMessage)) return "";
        return sanitizeDir("ressources_Group_" + sanitizeSegment(idGroup)
                + "/media_message_" + sanitizeSegment(idMessage));
    }

    /** The folder of a group background: {@code ressources_Group_<idGroup>/background}. */
    public static String groupBackgroundDir(@Nullable String idGroup) {
        if (isBlank(idGroup)) return "";
        return sanitizeDir("ressources_Group_" + sanitizeSegment(idGroup) + "/background");
    }

    /**
     * The path a file is stored under when it is uploaded by {@code idUser} to {@code dir} with the
     * file name {@code fileName}: {@code RessourceUser/<idUser>/<dir>/<name>}. The folder and the name
     * go through {@link #sanitizeDir} and {@link #sanitizeFileName} first, exactly what an upload must
     * send, so this is the path the server answers and the one to announce to other users.
     *
     * @return the path, or {@code null} when it cannot be stored: no valid owner, nothing left of the
     * folder or of the name, or a path longer than {@value #MAX_PATH_LENGTH} characters
     */
    public static @Nullable String userFilePath(@Nullable String idUser, @Nullable String dir,
                                                @Nullable String fileName) {
        final String folder = sanitizeDir(dir);
        final String name = sanitizeFileName(fileName);
        if (!isValidSegment(idUser) || folder.isEmpty() || name.isEmpty()) return null;
        final String path = USER_ROOT + "/" + idUser + "/" + folder + "/" + name;
        return isValidUserPath(path) ? path : null;
    }

    /** Is this size within the {@link #DEFAULT_MAX_FILE_BYTES} limit the client checks before sending? */
    public static boolean isTooLarge(long bytes) {
        return bytes > DEFAULT_MAX_FILE_BYTES;
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.trim().isEmpty();
    }

    // ---------------------------------------------------------------------------------------------
    // answers
    // ---------------------------------------------------------------------------------------------

    /**
     * Classifies the answer of an upload.
     *
     * <ul>
     *   <li>2xx: {@link uploadOutcome#OK}, with the {@code path} and {@code size} of the JSON body when
     *       they are readable (the path only when it is a valid {@link #isValidUserPath user path});</li>
     *   <li>401: {@link uploadOutcome#LOGIN_AGAIN};</li>
     *   <li>429: {@link uploadOutcome#RETRY_LATER} with the delay of {@code Retry-After};</li>
     *   <li>500, 502, 503 and every other 5xx but 507, and {@code status <= 0} (no answer):
     *       {@link uploadOutcome#RETRY_LATER};</li>
     *   <li>every other 4xx, the 507 and anything else: {@link uploadOutcome#FAIL}.</li>
     * </ul>
     *
     * @param status     the HTTP status, {@code 0} (or less) when the request got no answer
     * @param retryAfter the value of the {@code Retry-After} header, or {@code null}
     * @param body       the response body, or {@code null}
     */
    public static uploadResult classifyUpload(int status, @Nullable String retryAfter, @Nullable String body) {
        if (status <= 0) return uploadResult.networkError();

        if (status >= 200 && status < 300) {
            String path = null;
            long size = -1;
            final JsonObject answer = parseObject(body);
            if (answer != null) {
                final String announced = text(answer, "path");
                if (isValidUserPath(announced)) path = announced;
                size = number(answer, "size");
            }
            return new uploadResult(uploadOutcome.OK, status, 0, path, size);
        }
        if (status == 401) return new uploadResult(uploadOutcome.LOGIN_AGAIN, status, 0, null, -1);
        if (status == 429 || (status >= 500 && status < 600 && status != 507)) {
            return new uploadResult(uploadOutcome.RETRY_LATER, status, delay(retryAfter), null, -1);
        }
        return new uploadResult(uploadOutcome.FAIL, status, 0, null, -1);
    }

    /**
     * Classifies the answer of a {@code DELETE} on {@link #deleteUrl}.
     *
     * <ul>
     *   <li>204 (or any other 2xx): {@link deleteOutcome#DELETED};</li>
     *   <li>404: {@link deleteOutcome#NOT_FOUND}: no such file for this user, a folder, a malformed
     *       path or another user's file (the server answers the same for all four);</li>
     *   <li>401: {@link deleteOutcome#LOGIN_AGAIN};</li>
     *   <li>429, and every 5xx, and {@code status <= 0} (no answer): {@link deleteOutcome#RETRY_LATER}
     *       (a delete is idempotent, so repeating it is safe);</li>
     *   <li>403 and every other answer: {@link deleteOutcome#FAIL}.</li>
     * </ul>
     *
     * @param status     the HTTP status, {@code 0} (or less) when the request got no answer
     * @param retryAfter the value of the {@code Retry-After} header, or {@code null}
     */
    public static deleteResult classifyDelete(int status, @Nullable String retryAfter) {
        if (status <= 0) return deleteResult.networkError();
        if (status >= 200 && status < 300) return new deleteResult(deleteOutcome.DELETED, status, 0);
        if (status == 404) return new deleteResult(deleteOutcome.NOT_FOUND, status, 0);
        if (status == 401) return new deleteResult(deleteOutcome.LOGIN_AGAIN, status, 0);
        if (status == 429 || (status >= 500 && status < 600)) {
            return new deleteResult(deleteOutcome.RETRY_LATER, status, delay(retryAfter));
        }
        return new deleteResult(deleteOutcome.FAIL, status, 0);
    }

    /** The delay of a {@code Retry-After} in seconds, {@code 0} when absent or not a number of seconds. */
    private static long delay(@Nullable String retryAfter) {
        if (retryAfter == null) return 0;
        final String trimmed = retryAfter.trim();
        if (!DELAY_SECONDS.matcher(trimmed).matches()) return 0;
        return Math.min(Long.parseLong(trimmed), MAX_RETRY_AFTER_SECONDS);
    }

    private static @Nullable JsonObject parseObject(@Nullable String body) {
        if (body == null || body.isBlank()) return null;
        try {
            final JsonElement root = JsonParser.parseString(body);
            return root.isJsonObject() ? root.getAsJsonObject() : null;
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    private static @Nullable String text(JsonObject object, String field) {
        final JsonElement value = object.get(field);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) return null;
        return value.getAsString();
    }

    private static long number(JsonObject object, String field) {
        final JsonElement value = object.get(field);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return -1;
        try {
            return value.getAsLong();
        } catch (RuntimeException unreadable) {
            return -1;
        }
    }
}
