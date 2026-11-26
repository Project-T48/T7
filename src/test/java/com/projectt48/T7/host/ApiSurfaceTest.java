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
     * The packages exported today. {@code part} is an implementation package exported before the rule: it leaves the
     * exports when the network is rewritten (phase 1 of HiF T8-VERS-T7.md).
     */
    private static final Set<String> EXPORTED = Set.of(
            "com.projectt48.T7.api",
            "com.projectt48.T7.interfaces",
            "com.projectt48.T7.records",
            "com.projectt48.T7.part",
            "com.projectt48.T7.host");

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
        if (module.isNamed()) assertFalse(module.isExported("com.projectt48.T7.internal.host"));
    }

    @Test
    public void theHostPackageHoldsOnlyInterfacesRecordsAndEnums() throws Exception {
        for (Class<?> type : classesOf("com.projectt48.T7.host")) {
            if (type.getName().endsWith("Test") || type.isAnonymousClass() || type.isSynthetic()) continue;
            assertTrue(type.getName() + " is an implementation: it belongs in com.projectt48.T7.internal",
                    type.isInterface() || type.isRecord() || type.isEnum());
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
    public void theAliasesOfTheHostHandOutHiddenImplementations() {
        assertTrue(Store.inMemory().getClass().getName().startsWith("com.projectt48.T7.internal."));
        assertTrue(Clock.system(Journal.SILENT).getClass().getName().startsWith("com.projectt48.T7.internal."));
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
