package com.projectt48.T7.part;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Garde-fou permanent : le bytecode de la bibliothèque ne doit référencer aucune méthode ni classe
 * du JDK qu'Android n'a pas à l'API 29.
 *
 * <h2>Pourquoi un test</h2>
 * Sur un appareil plus ancien, un appel à une méthode absente lève un {@code NoSuchMethodError}
 * — une {@code Error}, que les {@code catch (Exception)} n'attrapent pas — et une classe absente un
 * {@code NoClassDefFoundError}. Compilée avec {@code --release 21}, la bibliothèque ne voit
 * aucune de ces absences : le compilateur ne connaît que le JDK 21. Une suite verte sur une JVM
 * ne prouve donc rien sur ce point (voir la campagne de portabilité Android).
 *
 * <h2>Ce que ce test voit, et ne voit pas</h2>
 * Il lit le pool de constantes des {@code .class} compilés — sans bibliothèque d'analyse, sans
 * {@code android.jar} — et compare chaque référence à une <b>liste noire</b> de ce qui a déjà
 * posé problème. Il garantit donc que ces défauts-là ne reviennent pas ; il ne découvre pas un
 * nouvel appel hors API 29 qui ne figurerait pas dans la liste. Pour cela, compiler le module et
 * le passer à D8 avec {@code android.jar} de l'API 29 reste la mesure complète.
 *
 * <p>Les appels que D8 réécrit seul ({@code List.of}, {@code String.isBlank}, les records…) n'y
 * figurent volontairement pas.
 */
public class api29GuardTest {

    /** Classe de référence : on en déduit où se trouvent les classes compilées de la bibliothèque. */
    private static final Class<?> ANCHOR = com.projectt48.T7.api.stream.class;

    /** Une méthode interdite. {@code null} pour owner ou name : n'importe lequel. */
    private record Rule(String owner, String name, String descriptorPart, String why) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule("java/nio/file/Path", "of", "", "Path.of : API 34, utiliser Paths.get"),
            new Rule(null, "transferTo", "(Ljava/io/OutputStream;)J", "InputStream.transferTo : API 33"),
            new Rule(null, "readNBytes", "(I)", "InputStream.readNBytes(int) : API 33"),
            new Rule(null, "readAllBytes", "()[B", "InputStream.readAllBytes : API 33"),
            new Rule("java/io/InputStream", "nullInputStream", "", "InputStream.nullInputStream : API 33"),
            new Rule("java/io/OutputStream", "nullOutputStream", "", "OutputStream.nullOutputStream : API 33"),
            new Rule("java/io/ByteArrayOutputStream", "writeBytes", "", "ByteArrayOutputStream.writeBytes : API 33"),
            new Rule("java/util/Arrays", "compareUnsigned", "", "Arrays.compareUnsigned : API 33"),
            new Rule("java/util/Arrays", "mismatch", "", "Arrays.mismatch : API 33"),
            new Rule("java/util/Arrays", "equals", "([BII[BII)Z", "Arrays.equals par plage : API 33"),
            new Rule("java/time/Duration", "toSeconds", "", "Duration.toSeconds : API 31, utiliser getSeconds"),
            new Rule("java/lang/Class", "getPackageName", "", "Class.getPackageName : API 31"),
            new Rule("java/lang/Class", "isRecord", "", "Class.isRecord : API 34, passer par la réflexion"),
            new Rule("java/lang/Class", "getRecordComponents", "", "Class.getRecordComponents : API 34"),
            new Rule("java/lang/StringBuilder", "isEmpty", "()Z", "StringBuilder.isEmpty : API 35, utiliser length() == 0"),
            new Rule("java/lang/StringBuffer", "isEmpty", "()Z", "StringBuffer.isEmpty : API 35, utiliser length() == 0"),
            new Rule("java/lang/CharSequence", "isEmpty", "()Z", "CharSequence.isEmpty : API 35, utiliser length() == 0"),
            new Rule("java/util/List", "getFirst", "", "List.getFirst : API 35, utiliser get(0)"),
            new Rule("java/util/List", "getLast", "", "List.getLast : API 35"),
            new Rule("java/util/List", "reversed", "", "List.reversed : API 35"),
            new Rule("java/util/stream/Stream", "toList", "", "Stream.toList : API 34"),
            new Rule("java/util/zip/Inflater", null, "Ljava/nio/ByteBuffer;", "Inflater avec ByteBuffer : API 35"),
            new Rule("java/util/zip/Deflater", null, "Ljava/nio/ByteBuffer;", "Deflater avec ByteBuffer : API 35"),
            new Rule("java/net/URLEncoder", "encode", "Ljava/nio/charset/Charset;", "URLEncoder.encode(String, Charset) : API 33"),
            new Rule("java/net/URLDecoder", "decode", "Ljava/nio/charset/Charset;", "URLDecoder.decode(String, Charset) : API 33"),
            new Rule("java/lang/Thread", "ofVirtual", "", "fils virtuels : absents d'Android"),
            new Rule("java/lang/Thread", "ofPlatform", "", "Thread.ofPlatform : API 35"),
            new Rule("java/lang/Thread", "startVirtualThread", "", "fils virtuels : absents d'Android"),
            new Rule("java/util/concurrent/Executors", "newVirtualThreadPerTaskExecutor", "",
                    "fils virtuels : absents d'Android"));

    /** Noms de méthodes dont le type de retour est devenu covariant dans les tampons NIO (Java 9). */
    private static final Set<String> COVARIANT_BUFFER_METHODS =
            Set.of("flip", "clear", "rewind", "mark", "reset", "limit", "position");

    /** Classes (ou paquetages, avec une barre finale) à ne référencer nulle part. */
    private static final List<String> FORBIDDEN_CLASSES = List.of(
            "java/util/HexFormat",
            "java/lang/StackWalker",
            "java/lang/ClassValue",
            "java/lang/reflect/RecordComponent",
            "java/security/interfaces/EdECKey",
            "java/security/spec/NamedParameterSpec",
            "java/lang/Thread$Builder",
            "java/net/http/");

    /** Cette classe a-t-elle le droit de référencer {@code java.net.http} ? */
    private static boolean httpAllowed(String className) {
        return className.contains("Jdk");
    }

    @Test
    public void aucuneReferenceAuDelaDeLApi29() throws Exception {
        List<String> violations = new ArrayList<>();
        int scanned = 0;
        for (Entry entry : compiledClasses()) {
            scanned++;
            violations.addAll(inspect(entry.name(), entry.bytes()));
        }
        if (scanned == 0) {
            throw new AssertionError("aucune classe compilée trouvée près de " + ANCHOR.getName());
        }
        if (!violations.isEmpty()) {
            throw new AssertionError(violations.size() + " référence(s) au-delà de l'API 29 Android :\n  "
                    + String.join("\n  ", violations));
        }
    }

    /**
     * La liste noire sait voir : une classe qui commet chacun des défauts doit être dénoncée. Sans
     * cela, un lecteur de pool de constantes cassé rendrait le test précédent vert pour de mauvaises
     * raisons.
     */
    @Test
    public void laListeNoireDenonceUnVraiDefaut() throws Exception {
        byte[] bytes;
        String binaryName = Defect.class.getName();
        String resource = binaryName.substring(binaryName.lastIndexOf('.') + 1) + ".class";
        try (InputStream in = Defect.class.getResourceAsStream(resource)) {
            bytes = in.readAllBytes();
        }
        String report = String.join("\n", inspect("Defect", bytes));
        for (String expected : List.of("Path.of", "HexFormat", "ByteBuffer.flip", "Stream.toList",
                "List.getFirst", "Duration.toSeconds", "InputStream.transferTo")) {
            if (!report.contains(expected)) {
                throw new AssertionError("défaut non détecté : " + expected + "\nrapport :\n" + report);
            }
        }
    }

    /** Une classe fautive, uniquement là pour être lue par {@link #laListeNoireDenonceUnVraiDefaut}. */
    static final class Defect {
        static Object appels(ByteBuffer buffer, InputStream in, java.io.OutputStream out, List<String> list,
                             java.time.Duration duration) throws IOException {
            Path path = Path.of("x");
            String hex = java.util.HexFormat.of().formatHex(new byte[1]);
            buffer.flip();
            List<String> copy = Stream.of("a").toList();
            String first = list.getFirst();
            long seconds = duration.toSeconds();
            in.transferTo(out);
            return List.of(path, hex, copy, first, seconds);
        }
    }

    // ---- lecture du pool de constantes -----------------------------------------------------

    private record Entry(String name, byte[] bytes) {
    }

    private static List<Entry> compiledClasses() throws Exception {
        URI location = ANCHOR.getProtectionDomain().getCodeSource().getLocation().toURI();
        Path root = Path.of(location);
        List<Entry> found = new ArrayList<>();
        if (Files.isDirectory(root)) {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : files.filter(p -> p.toString().endsWith(".class")).toList()) {
                    String name = root.relativize(file).toString().replace('\\', '/');
                    if (!name.equals("module-info.class")) {
                        found.add(new Entry(name, Files.readAllBytes(file)));
                    }
                }
            }
        } else {
            try (ZipFile zip = new ZipFile(root.toFile())) {
                for (ZipEntry zipEntry : Collections.list(zip.entries())) {
                    String name = zipEntry.getName();
                    if (name.endsWith(".class") && !name.startsWith("META-INF/") && !name.equals("module-info.class")) {
                        try (InputStream in = zip.getInputStream(zipEntry)) {
                            found.add(new Entry(name, in.readAllBytes()));
                        }
                    }
                }
            }
        }
        return found;
    }

    private static List<String> inspect(String fileName, byte[] classBytes) throws IOException {
        String className = fileName.endsWith(".class") ? fileName.substring(0, fileName.length() - 6) : fileName;
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(classBytes));
        in.readInt();
        in.readUnsignedShort();
        in.readUnsignedShort();
        int count = in.readUnsignedShort();
        String[] utf8 = new String[count];
        int[] tag = new int[count];
        int[] first = new int[count];
        int[] second = new int[count];
        for (int i = 1; i < count; i++) {
            int t = in.readUnsignedByte();
            tag[i] = t;
            switch (t) {
                case 1 -> utf8[i] = in.readUTF();
                case 3, 4 -> in.readInt();
                case 5, 6 -> {
                    in.readLong();
                    i++;
                }
                case 7, 8, 16, 19, 20 -> first[i] = in.readUnsignedShort();
                case 9, 10, 11, 12, 17, 18 -> {
                    first[i] = in.readUnsignedShort();
                    second[i] = in.readUnsignedShort();
                }
                case 15 -> {
                    in.readUnsignedByte();
                    in.readUnsignedShort();
                }
                default -> throw new IOException("étiquette inconnue " + t + " dans " + fileName);
            }
        }

        Set<String> violations = new TreeSet<>();
        for (int i = 1; i < count; i++) {
            if (tag[i] == 7) {
                String name = utf8[first[i]];
                for (String forbidden : FORBIDDEN_CLASSES) {
                    boolean packagePrefix = forbidden.endsWith("/");
                    boolean hit = packagePrefix ? name.startsWith(forbidden) : (name.equals(forbidden) || name.startsWith(forbidden + "$"));
                    if (hit && !(forbidden.equals("java/net/http/") && httpAllowed(className))) {
                        violations.add(className + " : classe " + name.replace('/', '.'));
                    }
                }
            } else if (tag[i] == 10 || tag[i] == 11) {
                String owner = utf8[first[first[i]]];
                int nameAndType = second[i];
                String name = utf8[first[nameAndType]];
                String descriptor = utf8[second[nameAndType]];
                for (Rule rule : RULES) {
                    if ((rule.owner() == null || rule.owner().equals(owner))
                            && (rule.name() == null || rule.name().equals(name))
                            && descriptor.contains(rule.descriptorPart())) {
                        violations.add(className + " : " + rule.why() + " (" + owner.replace('/', '.') + "." + name + ")");
                    }
                }
                if (owner.startsWith("java/nio/") && !owner.equals("java/nio/Buffer") && COVARIANT_BUFFER_METHODS.contains(name)
                        && descriptor.endsWith(")L" + owner + ";")) {
                    violations.add(className + " : " + owner.replace('/', '.') + "." + name
                            + " : type de retour covariant, API 33 — passer par un cast en java.nio.Buffer");
                }
            }
        }
        return new ArrayList<>(violations);
    }
}
