/*
 *
 */
package com.projectt48.T7.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.records.deleteOutcome;
import com.projectt48.T7.records.deleteResult;
import com.projectt48.T7.records.resourceLocation;
import com.projectt48.T7.records.uploadOutcome;
import com.projectt48.T7.records.uploadResult;

import org.junit.Test;

import java.util.Random;

/**
 * The pure parts of the resource API: naming rule, addresses, path conventions, classification of an
 * upload answer. Nothing here touches the network.
 */
public class resourcesTest {

    private static final String BASE = "https://hif.example.com/";
    private static final String USER_PATH = "RessourceUser/u1/ressources_Group_g1/media_message_m1/IMG_0001.jpg";

    private final resources hif = new resources(BASE);

    // ---------------------------------------------------------------------------------------------
    // the segment rule
    // ---------------------------------------------------------------------------------------------

    @Test
    public void validSegmentsFollowTheServerRule() {
        for (String ok : new String[]{"a", "A", "0", "_", "-", "avatar.jpg", "IMG_0001.jpg", "a-b_c.d",
                "ressources_Group_AbCdE-fGhIj", "x".repeat(64), "console", "com10", "nullable.jpg", "a..b"}) {
            assertTrue(ok, resources.isValidSegment(ok));
        }
    }

    @Test
    public void invalidSegmentsAreRefused() {
        for (String bad : new String[]{null, "", " ", "IMG 0001.jpg", "a/b", "a\\b", ".hidden", ".", "..", "photo.",
                "x".repeat(65), "é.jpg", "a%20b", "a:b", "a\tb", "CON", "con", "NUL.jpg", "nul.tar.gz", "COM1",
                "com9.png", "LPT0", "prn", "AUX.txt"}) {
            assertFalse(String.valueOf(bad), resources.isValidSegment(bad));
        }
    }

    @Test
    public void sanitizeSegmentKeepsAValidSegment() {
        for (String ok : new String[]{"a", "avatar.jpg", "ressources_Profil", "x".repeat(64)}) {
            assertEquals(ok, resources.sanitizeSegment(ok));
        }
    }

    @Test
    public void sanitizeSegmentRepairsWhatItCan() {
        assertEquals("IMG_0001", resources.sanitizeSegment("IMG 0001"));
        assertEquals("a_b", resources.sanitizeSegment("a/b"));
        assertEquals("a_b", resources.sanitizeSegment("a\\b"));
        assertEquals("ete", resources.sanitizeSegment("été"));
        assertEquals("cafe_noir", resources.sanitizeSegment("café noir"));
        assertEquals("_hidden", resources.sanitizeSegment(".hidden"));
        assertEquals("name", resources.sanitizeSegment("name..."));
        assertEquals("a_b", resources.sanitizeSegment("  a b  "));
        // one underscore per character, including a character outside the basic plane
        assertEquals("x_y", resources.sanitizeSegment("x😀y"));
        assertEquals("_nul", resources.sanitizeSegment("nul"));
        assertEquals("_COM1", resources.sanitizeSegment("COM1"));
        assertEquals("x".repeat(64), resources.sanitizeSegment("x".repeat(80)));
    }

    @Test
    public void sanitizeSegmentGivesNothingWhenNothingIsLeft() {
        for (String empty : new String[]{null, "", "   ", ".", "..", "....", " . "}) {
            assertEquals(String.valueOf(empty), "", resources.sanitizeSegment(empty));
        }
    }

    @Test
    public void sanitizeFileNameKeepsTheExtension() {
        assertEquals("IMG_0001.jpg", resources.sanitizeFileName("IMG 0001.jpg"));
        assertEquals("photo_ete.JPG", resources.sanitizeFileName("photo été.JPG"));
        assertEquals("archive.tar.gz", resources.sanitizeFileName("archive.tar.gz"));
        assertEquals("a_b.mp4", resources.sanitizeFileName("a/b.mp4"));
        assertEquals("_nul.jpg", resources.sanitizeFileName("nul.jpg"));
        assertEquals("_con.tar.gz", resources.sanitizeFileName("con.tar.gz"));
        assertEquals("photo", resources.sanitizeFileName("photo."));
        assertEquals("_jpg", resources.sanitizeFileName(".jpg"));
        assertEquals("_.jpg", resources.sanitizeFileName("..jpg"));
        assertEquals("_hidden.png", resources.sanitizeFileName(".hidden.png"));
    }

    @Test
    public void sanitizeFileNameCutsTheBaseAndNotTheExtension() {
        final String result = resources.sanitizeFileName("a".repeat(100) + ".jpeg");
        assertEquals(64, result.length());
        assertTrue(result.endsWith(".jpeg"));
        assertEquals("a".repeat(59) + ".jpeg", result);

        // an "extension" too long to be one is treated as part of the name
        assertEquals("name." + "e".repeat(59), resources.sanitizeFileName("name." + "e".repeat(80)));
    }

    @Test
    public void sanitizeFileNameGivesNothingWhenNothingIsLeft() {
        for (String empty : new String[]{null, "", " ", ".", "...", " . "}) {
            assertEquals(String.valueOf(empty), "", resources.sanitizeFileName(empty));
        }
        // a slash is a character like another in a file name
        assertEquals("_", resources.sanitizeFileName("/"));
    }

    @Test
    public void sanitizingIsStableAndAlwaysValid() {
        final Random random = new Random(48);
        final String alphabet = "abcXYZ019 ._-/\\:%?#éèü中😀\t'\"nulcomCON";
        for (int i = 0; i < 5000; i++) {
            final StringBuilder text = new StringBuilder();
            final int length = random.nextInt(90);
            for (int j = 0; j < length; j++) text.append(alphabet.charAt(random.nextInt(alphabet.length())));
            final String raw = text.toString();

            final String segment = resources.sanitizeSegment(raw);
            assertTrue(raw, segment.isEmpty() || resources.isValidSegment(segment));
            assertEquals(raw, segment, resources.sanitizeSegment(segment));

            final String name = resources.sanitizeFileName(raw);
            assertTrue(raw, name.isEmpty() || resources.isValidSegment(name));
            assertEquals(raw, name, resources.sanitizeFileName(name));

            final String dir = resources.sanitizeDir(raw);
            assertTrue(raw, dir.isEmpty() || resources.isValidDir(dir));
            assertEquals(raw, dir, resources.sanitizeDir(dir));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // folders
    // ---------------------------------------------------------------------------------------------

    @Test
    public void validDirs() {
        assertTrue(resources.isValidDir("a"));
        assertTrue(resources.isValidDir("ressources_Profil"));
        assertTrue(resources.isValidDir("ressources_Group_g1/media_message_m1"));
        assertTrue(resources.isValidDir("a/b/c/d"));
        for (String bad : new String[]{null, "", "a/b/c/d/e", "/a", "a/", "a//b", "a b", "a/../b", "a/./b",
                "a\\b", "a/nul", "a/b.", "x".repeat(257)}) {
            assertFalse(String.valueOf(bad), resources.isValidDir(bad));
        }
    }

    @Test
    public void sanitizeDirKeepsAValidDir() {
        assertEquals("ressources_Group_g1/media_message_m1",
                resources.sanitizeDir("ressources_Group_g1/media_message_m1"));
    }

    @Test
    public void sanitizeDirRepairsEverySegment() {
        assertEquals("a_b/c_d", resources.sanitizeDir("a b/c d"));
        assertEquals("a/b", resources.sanitizeDir("/a//b/"));
        assertEquals("a/b", resources.sanitizeDir("a\\b"));
        // a climb is dropped, never followed
        assertEquals("x", resources.sanitizeDir("../x"));
        assertEquals("a/b", resources.sanitizeDir("a/./../b"));
        assertEquals("_nul/x", resources.sanitizeDir("nul/x"));
    }

    @Test
    public void sanitizeDirGivesNothingWhenItCannotBeSent() {
        assertEquals("", resources.sanitizeDir(null));
        assertEquals("", resources.sanitizeDir(""));
        assertEquals("", resources.sanitizeDir(".."));
        assertEquals("", resources.sanitizeDir("//"));
        // five folders: the server accepts four
        assertEquals("", resources.sanitizeDir("a/b/c/d/e"));
        // four folders of sixty-four characters: longer than the 256 the server reads
        final String segment = "s".repeat(64);
        assertEquals("", resources.sanitizeDir(String.join("/", segment, segment, segment, segment)));
    }

    // ---------------------------------------------------------------------------------------------
    // complete paths
    // ---------------------------------------------------------------------------------------------

    @Test
    public void validUserPaths() {
        assertTrue(resources.isValidUserPath(USER_PATH));
        assertTrue(resources.isValidUserPath("RessourceUser/u1/ressources_Profil/avatar.jpg"));
        // the owner, four folders and the file: the deepest the server stores
        assertTrue(resources.isValidUserPath("RessourceUser/u1/a/b/c/d/f.png"));
    }

    @Test
    public void invalidUserPaths() {
        for (String bad : new String[]{null, "", "RessourceUser", "RessourceUser/", "RessourceUser/u1",
                "RessourceUser/u1/", "/" + USER_PATH, USER_PATH + "/", "RessourceDefaultT8/media_image-404.png",
                "ressourceuser/u1/a.jpg", "RessourceUser/u1/a b.jpg", "RessourceUser/u1/../a.jpg",
                "RessourceUser//a.jpg", "RessourceUser/u1/a/b/c/d/e/f.png", "RessourceUser/u1/nul.jpg",
                "https://evil.example/RessourceUser/u1/a.jpg"}) {
            assertFalse(String.valueOf(bad), resources.isValidUserPath(bad));
        }
    }

    @Test
    public void pathLengthLimitIsTwoHundred() {
        final String head = "RessourceUser/u1/";
        // head (17) + 64 + 1 + 64 + 1 + ... : build exactly 200 and 201 characters from valid segments
        final String two = "a".repeat(64) + "/" + "b".repeat(64) + "/";
        final String exact = head + two + "c".repeat(200 - head.length() - two.length());
        assertEquals(200, exact.length());
        assertTrue(resources.isValidUserPath(exact));
        assertFalse(resources.isValidUserPath(exact + "c"));
    }

    @Test
    public void userFilePathIsWhatAnUploadWillSend() {
        assertEquals(USER_PATH, resources.userFilePath("u1",
                resources.messageMediaDir("g1", "m1"), "IMG_0001.jpg"));
        // the name and the folder are sanitised the way the upload does it
        assertEquals(USER_PATH, resources.userFilePath("u1",
                "ressources_Group_g1/media_message_m1", "IMG 0001.jpg"));
        assertEquals("RessourceUser/u1/ressources_Profil/avatar.jpg", resources.userFilePath("u1",
                resources.PROFILE_DIR, resources.PROFILE_PHOTO_NAME));
        assertEquals("RessourceUser/u1/ressources_Group_g1/background/background.jpg",
                resources.userFilePath("u1", resources.groupBackgroundDir("g1"), resources.GROUP_BACKGROUND_NAME));
    }

    @Test
    public void userFilePathIsNullWhenNothingCanBeStored() {
        assertNull(resources.userFilePath(null, "a", "f.jpg"));
        assertNull(resources.userFilePath("", "a", "f.jpg"));
        assertNull(resources.userFilePath("u 1", "a", "f.jpg"));
        assertNull(resources.userFilePath("u1", "", "f.jpg"));
        assertNull(resources.userFilePath("u1", "a/b/c/d/e", "f.jpg"));
        assertNull(resources.userFilePath("u1", "a", ""));
        assertNull(resources.userFilePath("u1", "a", "..."));
        // a path of 201 characters
        assertNull(resources.userFilePath("u".repeat(64), "d".repeat(64) + "/" + "e".repeat(64), "f".repeat(64)));
    }

    @Test
    public void folderHelpersDoNotDouble() {
        assertEquals("ressources_Group_g1/media_message_m1", resources.messageMediaDir("g1", "m1"));
        assertEquals("ressources_Group_g1/background", resources.groupBackgroundDir("g1"));
        assertEquals("", resources.messageMediaDir(null, "m1"));
        assertEquals("", resources.messageMediaDir("g1", " "));
        assertEquals("", resources.groupBackgroundDir(""));
        // an identifier cannot add a folder
        assertEquals("ressources_Group_a_b/background", resources.groupBackgroundDir("a/b"));
    }

    @Test
    public void theLimitIsFiftyMebibytes() {
        assertEquals(52_428_800L, resources.DEFAULT_MAX_FILE_BYTES);
        assertFalse(resources.isTooLarge(0));
        assertFalse(resources.isTooLarge(52_428_800L));
        assertTrue(resources.isTooLarge(52_428_801L));
    }

    // ---------------------------------------------------------------------------------------------
    // addresses
    // ---------------------------------------------------------------------------------------------

    @Test
    public void baseAddressIsNormalised() {
        assertEquals("https://hif.example.com/insertFileUser", new resources("https://hif.example.com").uploadUrl());
        assertEquals("https://hif.example.com/insertFileUser", new resources("https://hif.example.com/").uploadUrl());
        assertEquals("https://hif.example.com/insertFileUser", new resources("https://hif.example.com///").uploadUrl());
        assertEquals("https://hif.example.com/hif/insertFileUser", new resources("https://hif.example.com/hif/").uploadUrl());
    }

    @Test
    public void aBaseThatIsNotHttpsIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new resources("http://hif.example.com/"));
        assertThrows(IllegalArgumentException.class, () -> new resources(null));
        assertThrows(IllegalArgumentException.class, () -> new resources(""));
        assertThrows(IllegalArgumentException.class, () -> new resources("https://"));
        assertThrows(IllegalArgumentException.class, () -> new resources("https:///"));
    }

    @Test
    public void userFileUrlAcceptsEveryWayToWriteThePath() {
        final String expected = BASE + USER_PATH;
        assertEquals(expected, hif.userFileUrl(USER_PATH));
        assertEquals(expected, hif.userFileUrl("/" + USER_PATH));
        assertEquals(expected, hif.userFileUrl("///" + USER_PATH));
        assertEquals(expected, hif.userFileUrl(USER_PATH.replace('/', '\\')));
        assertEquals(expected, hif.userFileUrl(USER_PATH.replace("/", "//")));
        // the folder is added when missing, never twice when present
        assertEquals(expected, hif.userFileUrl(USER_PATH.substring("RessourceUser/".length())));
        assertEquals(BASE + "RessourceUser/u1/a.jpg", hif.userFileUrl("RessourceUser/u1/a.jpg"));
    }

    @Test
    public void userFileUrlEncodesEverySegment() {
        assertEquals(BASE + "RessourceUser/u1/a%20b/%C3%A9%23%3F%25%2B.png",
                hif.userFileUrl("RessourceUser/u1/a b/é#?%+.png"));
        assertEquals(BASE + "RessourceUser/A-z_0.9~/x", hif.userFileUrl("RessourceUser/A-z_0.9~/x"));
    }

    @Test
    public void userFileUrlNeverClimbsNorLeavesTheBase() {
        assertEquals(BASE + "RessourceUser/u1/b.jpg", hif.userFileUrl("RessourceUser/u1/../b.jpg"));
        assertEquals(BASE + "RessourceUser/u1/b.jpg", hif.userFileUrl("RessourceUser/./u1/./b.jpg"));
        final String foreign = hif.userFileUrl("https://evil.example/x.png");
        assertNotNull(foreign);
        assertTrue(foreign, foreign.startsWith(BASE + "RessourceUser/https%3A/evil.example/"));
        assertTrue(hif.userFileUrl("//evil.example/x.png").startsWith(BASE));
    }

    @Test
    public void userFileUrlIsNullWhenThereIsNoFile() {
        assertNull(hif.userFileUrl(null));
        assertNull(hif.userFileUrl(""));
        assertNull(hif.userFileUrl("/"));
        assertNull(hif.userFileUrl(".."));
        assertNull(hif.userFileUrl("RessourceUser"));
        assertNull(hif.userFileUrl("RessourceUser/"));
        // a default image is not a user file
        assertNull(hif.userFileUrl("RessourceDefaultT8/default_group_img.jpg"));
    }

    @Test
    public void defaultImageUrlAcceptsANameOrAPath() {
        final String expected = BASE + "RessourceDefaultT8/default_group_img.jpg";
        assertEquals(expected, hif.defaultImageUrl("default_group_img.jpg"));
        assertEquals(expected, hif.defaultImageUrl("/default_group_img.jpg"));
        assertEquals(expected, hif.defaultImageUrl("RessourceDefaultT8/default_group_img.jpg"));
        assertEquals(expected, hif.defaultImageUrl("/RessourceDefaultT8/default_group_img.jpg"));
        assertEquals(BASE + "RessourceDefaultT8/sub/a%20b.png", hif.defaultImageUrl("sub/a b.png"));
    }

    @Test
    public void defaultImageUrlFallsBackToTheMissingImage() {
        final String missing = BASE + "RessourceDefaultT8/media_image-404.png";
        assertEquals(missing, hif.defaultImageUrl(null));
        assertEquals(missing, hif.defaultImageUrl(""));
        assertEquals(missing, hif.defaultImageUrl("/"));
        assertEquals(missing, hif.defaultImageUrl("RessourceDefaultT8"));
        assertEquals(missing, hif.defaultImageUrl("/RessourceDefaultT8/"));
    }

    @Test
    public void aUserFileNeedsTheTokenAndADefaultImageDoesNot() {
        final resourceLocation user = hif.locate(USER_PATH);
        assertEquals(BASE + USER_PATH, user.url());
        assertTrue(user.needsToken());

        final resourceLocation defaultImage = hif.locate("/RessourceDefaultT8/default_group_img.jpg");
        assertEquals(BASE + "RessourceDefaultT8/default_group_img.jpg", defaultImage.url());
        assertFalse(defaultImage.needsToken());
    }

    @Test
    public void anUnusablePathShowsTheMissingImageWithoutToken() {
        for (String unusable : new String[]{null, "", " ", "/", "..", "RessourceUser", "RessourceDefaultT8"}) {
            final resourceLocation location = hif.locate(unusable);
            assertEquals(String.valueOf(unusable), BASE + "RessourceDefaultT8/media_image-404.png", location.url());
            assertFalse(String.valueOf(unusable), location.needsToken());
        }
    }

    @Test
    public void theTokenNeverGoesToAnotherHost() {
        for (String hostile : new String[]{"https://evil.example/a.png", "//evil.example/a.png",
                "RessourceUser/../../evil", "http://evil.example", "\\\\evil.example\\a.png",
                "RessourceDefaultT8/../RessourceUser/u1/a.jpg"}) {
            final resourceLocation location = hif.locate(hostile);
            assertTrue(hostile + " -> " + location.url(), location.url().startsWith(BASE));
            assertFalse(hostile, location.url().substring(BASE.length()).startsWith("/"));
        }
    }

    @Test
    public void theClientHasTheResourcesOnItsOwnBase() {
        final sessionStorage storage = new sessionStorage() {
            @Override
            public String sessionToken() {
                return null;
            }

            @Override
            public void sessionToken(String token) {
            }

            @Override
            public String deviceToken() {
                return null;
            }

            @Override
            public void deviceToken(String token) {
            }
        };
        final clientT7 client = new clientT7("https://hif.example.com/", storage,
                com.projectt48.T7.net.Network.create(com.projectt48.T7.host.Journal.SILENT));
        assertSame(client.resources(), client.resources());
        assertEquals("https://hif.example.com/insertFileUser", client.resources().uploadUrl());
    }

    @Test
    public void theTokenHeaderIsTheOneOfEveryOtherCall() {
        assertEquals("token", resources.TOKEN_HEADER);
    }

    // ---------------------------------------------------------------------------------------------
    // the answer of an upload
    // ---------------------------------------------------------------------------------------------

    private static uploadResult classify(int status) {
        return resources.classifyUpload(status, null, null);
    }

    @Test
    public void aCreatedOrReplacedFileIsOkWithItsPath() {
        final String body = "{\"path\":\"" + USER_PATH + "\",\"size\":48211}";
        for (int status : new int[]{200, 201}) {
            final uploadResult result = resources.classifyUpload(status, null, body);
            assertEquals(uploadOutcome.OK, result.outcome());
            assertTrue(result.successful());
            assertEquals(status, result.status());
            assertEquals(USER_PATH, result.path());
            assertEquals(48211L, result.size());
        }
    }

    @Test
    public void aSuccessWithoutAUsableBodyIsStillOk() {
        for (String body : new String[]{null, "", "  ", "not json", "[]", "\"x\"", "{}", "{\"path\":42}",
                "{\"path\":null}", "{\"size\":\"big\"}"}) {
            final uploadResult result = resources.classifyUpload(201, null, body);
            assertEquals(body, uploadOutcome.OK, result.outcome());
            assertNull(body, result.path());
        }
        assertEquals(-1, resources.classifyUpload(201, null, "{\"size\":\"big\"}").size());
        assertEquals(uploadOutcome.OK, classify(204).outcome());
    }

    @Test
    public void aPathThatIsNotAUserPathIsNotTrusted() {
        for (String path : new String[]{"../../etc/passwd", "RessourceUser/u1/../x.jpg", "/RessourceUser/u1/a.jpg",
                "https://evil.example/a.jpg", "RessourceUser/u1/a b.jpg", "RessourceUser/u1"}) {
            final uploadResult result = resources.classifyUpload(201, null, "{\"path\":\"" + path + "\",\"size\":1}");
            assertEquals(uploadOutcome.OK, result.outcome());
            assertNull(path, result.path());
            assertEquals(1, result.size());
        }
    }

    @Test
    public void unauthorizedMeansLoginAgain() {
        final uploadResult result = classify(401);
        assertEquals(uploadOutcome.LOGIN_AGAIN, result.outcome());
        assertFalse(result.successful());
        assertNull(result.path());
    }

    @Test
    public void tooManyRequestsMeansRetryAfterTheDelay() {
        assertEquals(uploadOutcome.RETRY_LATER, resources.classifyUpload(429, "30", null).outcome());
        assertEquals(30, resources.classifyUpload(429, "30", "{\"error\":\"too_many_requests\"}").retryAfterSeconds());
        assertEquals(7, resources.classifyUpload(429, " 7 ", null).retryAfterSeconds());
        assertEquals(0, resources.classifyUpload(429, "0", null).retryAfterSeconds());
        // no usable delay: the client applies its own back-off
        for (String header : new String[]{null, "", "abc", "-5", "1.5", "Wed, 21 Oct 2026 07:28:00 GMT", "9999999999"}) {
            final uploadResult result = resources.classifyUpload(429, header, null);
            assertEquals(header, uploadOutcome.RETRY_LATER, result.outcome());
            assertEquals(header, 0, result.retryAfterSeconds());
        }
        // and a delay is never taken for longer than an hour
        assertEquals(3600, resources.classifyUpload(429, "86400", null).retryAfterSeconds());
    }

    @Test
    public void everyFourHundredButTwoIsPermanent() {
        for (int status = 400; status < 500; status++) {
            if (status == 401 || status == 429) continue;
            final uploadResult result = classify(status);
            assertEquals(String.valueOf(status), uploadOutcome.FAIL, result.outcome());
            assertEquals(0, result.retryAfterSeconds());
        }
    }

    @Test
    public void theContractCodesMapAsDocumented() {
        assertEquals(uploadOutcome.FAIL, classify(400).outcome());
        assertEquals(uploadOutcome.FAIL, classify(403).outcome());
        assertEquals(uploadOutcome.FAIL, classify(405).outcome());
        assertEquals(uploadOutcome.FAIL, classify(413).outcome());
        assertEquals(uploadOutcome.FAIL, classify(415).outcome());
        assertEquals(uploadOutcome.FAIL, classify(507).outcome());
        assertEquals(uploadOutcome.RETRY_LATER, classify(500).outcome());
        assertEquals(uploadOutcome.RETRY_LATER, classify(502).outcome());
        assertEquals(uploadOutcome.RETRY_LATER, classify(503).outcome());
        assertEquals(uploadOutcome.RETRY_LATER, classify(504).outcome());
    }

    @Test
    public void everyFiveHundredButTheQuotaIsTransient() {
        for (int status = 500; status < 600; status++) {
            final uploadOutcome expected = status == 507 ? uploadOutcome.FAIL : uploadOutcome.RETRY_LATER;
            assertEquals(String.valueOf(status), expected, classify(status).outcome());
        }
        assertEquals(120, resources.classifyUpload(503, "120", null).retryAfterSeconds());
    }

    @Test
    public void noAnswerIsTransient() {
        for (int status : new int[]{0, -1}) {
            final uploadResult result = classify(status);
            assertEquals(uploadOutcome.RETRY_LATER, result.outcome());
            assertEquals(0, result.status());
        }
        assertEquals(uploadOutcome.RETRY_LATER, uploadResult.networkError().outcome());
    }

    @Test
    public void whatIsNotAnAnswerOfTheContractIsPermanent() {
        for (int status : new int[]{100, 301, 302, 304, 307, 308, 600, 999}) {
            assertEquals(String.valueOf(status), uploadOutcome.FAIL, classify(status).outcome());
        }
    }

    // ---------------------------------------------------------------------------------------------
    // deleting a file
    // ---------------------------------------------------------------------------------------------

    @Test
    public void aDeleteGoesToTheAddressOfTheFile() {
        assertEquals(hif.userFileUrl(USER_PATH), hif.deleteUrl(USER_PATH));
        assertEquals("https://hif.example.com/" + USER_PATH, hif.deleteUrl("/" + USER_PATH));
        assertNull(hif.deleteUrl(null));
        assertNull(hif.deleteUrl(""));
        // a default image is not a user file: nothing to delete
        assertNull(hif.deleteUrl("RessourceDefaultT8/media_image-404.png"));
        // never leaves the base, never climbs
        assertEquals("https://hif.example.com/RessourceUser/u1/b.jpg", hif.deleteUrl("RessourceUser/u1/../b.jpg"));
    }

    @Test
    public void deletedMeansGone() {
        for (int status : new int[]{200, 204}) {
            final deleteResult result = resources.classifyDelete(status, null);
            assertEquals(deleteOutcome.DELETED, result.outcome());
            assertTrue(result.gone());
        }
    }

    @Test
    public void notFoundIsGoneToo() {
        final deleteResult result = resources.classifyDelete(404, null);
        assertEquals(deleteOutcome.NOT_FOUND, result.outcome());
        assertEquals(404, result.status());
        assertTrue(result.gone());
    }

    @Test
    public void aDeleteWithoutASessionMeansLoginAgain() {
        final deleteResult result = resources.classifyDelete(401, null);
        assertEquals(deleteOutcome.LOGIN_AGAIN, result.outcome());
        assertFalse(result.gone());
    }

    @Test
    public void aDeleteIsRetriedOnTooManyRequestsServerErrorsAndSilence() {
        assertEquals(deleteOutcome.RETRY_LATER, resources.classifyDelete(429, "30").outcome());
        assertEquals(30, resources.classifyDelete(429, "30").retryAfterSeconds());
        assertEquals(3600, resources.classifyDelete(429, "999999").retryAfterSeconds());
        assertEquals(0, resources.classifyDelete(429, "Wed, 21 Oct 2026 07:28:00 GMT").retryAfterSeconds());
        for (int status : new int[]{500, 502, 503, 507, 0, -1}) {
            final deleteResult result = resources.classifyDelete(status, null);
            assertEquals(String.valueOf(status), deleteOutcome.RETRY_LATER, result.outcome());
            assertFalse(result.gone());
        }
        assertEquals(deleteOutcome.RETRY_LATER, deleteResult.networkError().outcome());
        assertEquals(0, deleteResult.networkError().status());
    }

    @Test
    public void aForbiddenOrUnknownDeleteAnswerIsPermanent() {
        for (int status : new int[]{400, 403, 405, 409, 413, 301, 304, 100, 600}) {
            final deleteResult result = resources.classifyDelete(status, "30");
            assertEquals(String.valueOf(status), deleteOutcome.FAIL, result.outcome());
            assertEquals(0, result.retryAfterSeconds());
            assertFalse(result.gone());
        }
    }
}
