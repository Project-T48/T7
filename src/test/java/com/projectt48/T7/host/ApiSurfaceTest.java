package com.projectt48.T7.host;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * T7 must look like an API (owner, 2026-11-26: « un minimum de fonctions exposées et toujours des alias, jamais la
 * fonction elle-même »): the exported packages show interfaces, records and aliases; the implementations live in
 * {@code com.projectt48.T7.internal…}, which is never exported and never appears in an exported signature.
 */
public class ApiSurfaceTest {

    /**
     * The packages exported today. {@code part} is an implementation package exported before the rule: since phase 1
     * of HiF T8-VERS-T7.md it keeps only the Vigil, which leave it in phase 9.
     */
    private static final Set<String> EXPORTED = Set.of(
            "com.projectt48.T7.api",
            "com.projectt48.T7.interfaces",
            "com.projectt48.T7.records",
            "com.projectt48.T7.part",
            "com.projectt48.T7.host",
            "com.projectt48.T7.net",
            "com.projectt48.T7.chat",
            "com.projectt48.T7.herald",
            "com.projectt48.T7.identity",
            "com.projectt48.T7.temple",
            "com.projectt48.T7.account",
            "com.projectt48.T7.startup",
            "com.projectt48.T7.vigil",
            "com.projectt48.T7.map");

    /** What is left in {@code part} until phase 9: the Vigil. */
    private static final Set<String> PART_UNTIL_PHASE_9 = Set.of("meshNetwork", "meshDocument");

    private static final Pattern EXPORTS = Pattern.compile("^\\s*exports\\s+([\\w.]+)\\s*;", Pattern.MULTILINE);

    @Test
    public void theModuleExportsOnlyTheApiPackagesAndNeverAnInternalOne() throws IOException {
        final String source = new String(Files.readAllBytes(Paths.get("src", "main", "java", "module-info.java")),
                StandardCharsets.UTF_8);
        final Set<String> exported = new TreeSet<>();
        final Matcher matcher = EXPORTS.matcher(source);
        while (matcher.find()) exported.add(matcher.group(1));
        assertEquals(new TreeSet<>(EXPORTED), exported);
        for (String name : exported) assertFalse(name + " is internal", name.contains(".internal"));
        final Module module = Store.class.getModule();
        if (module.isNamed()) {
            assertFalse(module.isExported("com.projectt48.T7.internal.host"));
            assertFalse(module.isExported("com.projectt48.T7.internal.net"));
            assertFalse(module.isExported("com.projectt48.T7.internal.chat"));
            assertFalse(module.isExported("com.projectt48.T7.internal.herald"));
            assertFalse(module.isExported("com.projectt48.T7.internal.identity"));
            assertFalse(module.isExported("com.projectt48.T7.internal.temple"));
            assertFalse(module.isExported("com.projectt48.T7.internal.account"));
            assertFalse(module.isExported("com.projectt48.T7.internal.startup"));
            assertFalse(module.isExported("com.projectt48.T7.internal.map"));
        }
    }

    @Test
    public void theNewPackagesHoldOnlyInterfacesRecordsAndEnums() throws Exception {
        for (String name : List.of("com.projectt48.T7.host", "com.projectt48.T7.net", "com.projectt48.T7.chat",
                "com.projectt48.T7.herald", "com.projectt48.T7.identity", "com.projectt48.T7.temple",
                "com.projectt48.T7.account", "com.projectt48.T7.startup", "com.projectt48.T7.vigil",
                "com.projectt48.T7.map")) {
            for (Class<?> type : classesOf(name)) {
                if (type.getName().endsWith("Test") || type.isAnonymousClass() || type.isSynthetic()) continue;
                assertTrue(type.getName() + " is an implementation: it belongs in com.projectt48.T7.internal",
                        type.isInterface() || type.isRecord() || type.isEnum());
            }
        }
    }

    @Test
    public void thePartPackageKeepsOnlyTheVigil() throws Exception {
        for (Class<?> type : classesOf("com.projectt48.T7.part")) {
            if (type.getName().endsWith("Test") || type.getName().endsWith("Guard")) continue;
            final String top = type.getName().substring("com.projectt48.T7.part.".length()).split("[$]")[0];
            assertTrue(type.getName() + " is an implementation: it belongs in com.projectt48.T7.internal",
                    PART_UNTIL_PHASE_9.contains(top));
        }
    }

    /**
     * The engine shows in one place only: the client lent by {@link com.projectt48.T7.net.Network#client()} to the
     * display libraries (owner's decision M6, 2026-11-26).
     */
    @Test
    public void theEngineShowsOnlyInTheLentClient() throws Exception {
        final List<String> shown = new ArrayList<>();
        for (String name : EXPORTED) {
            for (Class<?> type : classesOf(name)) {
                if (!Modifier.isPublic(type.getModifiers()) || type.getName().endsWith("Test")) continue;
                for (Method method : type.getDeclaredMethods()) {
                    if (!Modifier.isPublic(method.getModifiers())) continue;
                    engine(shown, type, method.getName(), method.getReturnType());
                    for (Class<?> parameter : method.getParameterTypes()) engine(shown, type, method.getName(), parameter);
                }
                for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                    if (!Modifier.isPublic(constructor.getModifiers())) continue;
                    for (Class<?> parameter : constructor.getParameterTypes()) engine(shown, type, "<init>", parameter);
                }
            }
        }
        assertEquals(List.of("Network.client → okhttp3.OkHttpClient"), shown);
    }

    private static void engine(List<String> shown, Class<?> owner, String member, Class<?> type) {
        while (type.isArray()) type = type.getComponentType();
        if (type.getName().startsWith("okhttp3.") || type.getName().startsWith("okio.")) {
            shown.add(owner.getSimpleName() + "." + member + " → " + type.getName());
        }
    }

    @Test
    public void noExportedSignatureShowsAnInternalType() throws Exception {
        final List<String> leaks = new ArrayList<>();
        for (String name : EXPORTED) {
            for (Class<?> type : classesOf(name)) {
                if (!Modifier.isPublic(type.getModifiers()) || type.getName().endsWith("Test")) continue;
                for (Method method : type.getDeclaredMethods()) {
                    if (!Modifier.isPublic(method.getModifiers())) continue;
                    check(leaks, type, method.getName(), method.getReturnType());
                    for (Class<?> parameter : method.getParameterTypes()) check(leaks, type, method.getName(), parameter);
                }
                for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                    if (!Modifier.isPublic(constructor.getModifiers())) continue;
                    for (Class<?> parameter : constructor.getParameterTypes()) check(leaks, type, "<init>", parameter);
                }
                for (Field field : type.getDeclaredFields()) {
                    if (Modifier.isPublic(field.getModifiers())) check(leaks, type, field.getName(), field.getType());
                }
            }
        }
        assertTrue("internal types in exported signatures: " + leaks, leaks.isEmpty());
    }

    @Test
    public void theAliasesOfTheHostHandOutHiddenImplementations() throws IOException {
        final File vigils = Files.createTempDirectory("vigils").toFile();
        assertTrue(Store.inMemory().getClass().getName().startsWith("com.projectt48.T7.internal."));
        assertTrue(Clock.system(Journal.SILENT).getClass().getName().startsWith("com.projectt48.T7.internal."));
        assertTrue(com.projectt48.T7.net.Network.create(Journal.SILENT).getClass().getName()
                .startsWith("com.projectt48.T7.internal."));
        assertTrue(com.projectt48.T7.net.Reconnection.of(() -> {
        }, com.projectt48.T7.net.Reconnection.NetworkWatch.NONE).getClass().getName()
                .startsWith("com.projectt48.T7.internal."));
        // the chat state of phase 2
        final com.projectt48.T7.chat.MurmurBoard board = com.projectt48.T7.chat.MurmurBoard.create();
        final com.projectt48.T7.chat.Drafts drafts = com.projectt48.T7.chat.Drafts.create(() -> true,
                Clock.system(Journal.SILENT), Runnable::run);
        for (Object made : List.of(board, drafts, com.projectt48.T7.chat.Murmur.create(() -> "m"),
                com.projectt48.T7.chat.MurmurFrames.create(board, drafts, Clock.system(Journal.SILENT), Journal.SILENT),
                com.projectt48.T7.herald.HeraldInbox.create(Store.inMemory(), Journal.SILENT, Runnable::run,
                        Runnable::run),
                com.projectt48.T7.chat.MessageExpiry.create(id -> new com.projectt48.T7.chat.MessageExpiry.Limit(1, true),
                        Clock.system(Journal.SILENT)),
                com.projectt48.T7.chat.GroupRegistry.create(),
                com.projectt48.T7.chat.UndergroundRegistry.create(Clock.system(Journal.SILENT)),
                com.projectt48.T7.chat.UserDirectory.create(new com.projectt48.T7.chat.UserDirectory.Requester() {
                    @Override
                    public boolean canRequest() {
                        return false;
                    }

                    @Override
                    public void send(List<String> idUsers) {
                    }
                }, () -> true),
                com.projectt48.T7.chat.GroupRows.create(),
                // the identity of phase 2
                com.projectt48.T7.identity.ArkKeeper.create(Store.inMemory(), Journal.SILENT),
                com.projectt48.T7.identity.NarthexBook.create(Store.inMemory(), Journal.SILENT, address -> address),
                com.projectt48.T7.identity.ExodusFlow.create(null, address -> null, Store.inMemory(), Journal.SILENT),
                com.projectt48.T7.identity.CrossingFlow.create(null, address -> null, address -> address),
                com.projectt48.T7.identity.EmergencyExodusFlow.create(null, address -> null),
                com.projectt48.T7.identity.RuinFlow.create(null, address -> null),
                // the stream of a Temple (phase 3)
                com.projectt48.T7.temple.TempleSession.create(() -> null, null,
                        new com.projectt48.T7.temple.TempleListener() {
                        }, Runnable::run, Clock.system(Journal.SILENT), Journal.SILENT,
                        com.projectt48.T7.net.Reconnection.NetworkWatch.NONE),
                // the Shrines' streams (phase 4)
                com.projectt48.T7.temple.Temples.create(null, server -> new com.projectt48.T7.temple.TempleListener() {
                }, Runnable::run, Runnable::run, Clock.system(Journal.SILENT), Journal.SILENT),
                // the account (phase 5)
                com.projectt48.T7.account.AccountState.create(Store.inMemory(), () -> null, Journal.SILENT, () -> {
                }),
                com.projectt48.T7.account.CircleRule.of(null, null, null),
                // the startup (phase 7)
                com.projectt48.T7.startup.Startup.create(null, null, Journal.SILENT),
                // the Vigils (phase 9)
                com.projectt48.T7.vigil.Vigils.create(null, null, Runnable::run, Runnable::run, () -> {
                }, Journal.SILENT),
                com.projectt48.T7.vigil.VigilFiles.create(vigils, "ada",
                        null, Clock.system(Journal.SILENT), Journal.SILENT))) {
            assertTrue(made.getClass().getName(), made.getClass().getName().startsWith("com.projectt48.T7.internal."));
        }
        com.projectt48.T7.vigil.VigilFiles.eraseAll(vigils, Journal.SILENT);
        assertTrue(vigils.delete());
    }

    private static void check(List<String> leaks, Class<?> owner, String member, Class<?> type) {
        while (type.isArray()) type = type.getComponentType();
        if (type.getName().startsWith("com.projectt48.T7.internal.")) {
            leaks.add(owner.getSimpleName() + "." + member + " → " + type.getName());
        }
    }

    /** The compiled classes of a package of the library, loaded without being initialised. */
    private static List<Class<?>> classesOf(String packageName) throws URISyntaxException, ClassNotFoundException {
        final File root = new File(Store.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        final File directory = new File(root, packageName.replace('.', File.separatorChar));
        final List<Class<?>> classes = new ArrayList<>();
        final File[] files = directory.listFiles((dir, file) -> file.endsWith(".class"));
        if (files == null) return classes;
        for (File file : files) {
            final String name = packageName + "." + file.getName().substring(0, file.getName().length() - ".class".length());
            classes.add(Class.forName(name, false, Store.class.getClassLoader()));
        }
        return classes;
    }
}
