package tr.evrota.engine;

import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.Test;

/** Koddaki her L("...") ve I18n.t("...") kalibinin en.tsv'de Ingilizcesi olmali (yeni metin eklenince unutulmasin). */
public class I18nCoverageTest {

    private static Path root() {
        for (Path p : new Path[]{Paths.get(".."), Paths.get(".")}) if (Files.isDirectory(p.resolve("app/src/main/java"))) return p;
        return null;
    }

    @Test public void everyPatternHasEnglish() throws IOException {
        Path r = root();
        if (r == null) return; // kaynaklar yoksa (ayri paket) atla
        List<Path> files;
        try (Stream<Path> s = Stream.concat(Files.walk(r.resolve("app/src/main/java")), Files.walk(r.resolve("engine/src/main/java")))) {
            files = s.filter(p -> p.toString().endsWith(".kt") || p.toString().endsWith(".java")).collect(Collectors.toList());
        }
        List<String> missing = new ArrayList<>();
        for (Path f : files) {
            String src = new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
            for (String start : new String[]{"L(\"", "I18n.t(\""}) {
                int i = 0;
                while ((i = src.indexOf(start, i)) >= 0) {
                    if (start.equals("L(\"") && i > 0 && Character.isJavaIdentifierPart(src.charAt(i - 1))) { i += 3; continue; }
                    int k = i + start.length();
                    StringBuilder b = new StringBuilder();
                    while (k < src.length() && src.charAt(k) != '"') {
                        char c = src.charAt(k);
                        if (c == '\\' && k + 1 < src.length()) {
                            char d = src.charAt(k + 1);
                            b.append(d == 'n' ? '\n' : d == 't' ? '\t' : d);
                            k += 2; continue;
                        }
                        b.append(c); k++;
                    }
                    String pat = b.toString();
                    if (!I18n.has(pat)) missing.add(f.getFileName() + ": " + pat);
                    i = k;
                }
            }
        }
        assertTrue("Ingilizcesi olmayan metinler (en.tsv'ye ekle):\n" + String.join("\n", missing), missing.isEmpty());
    }
}
