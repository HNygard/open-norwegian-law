package no.law.amendment;

import no.law.text.LawPage;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Prints a law with its changes put in, from the pages in https://github.com/HNygard/norsk-lovtidend:
 * <pre>Consolidate norsk-lovtidend/cache LOV-2001-01-05-1 [2008-12-31]</pre>
 */
public class Consolidate {
    private static final Pattern PAGE = Pattern.compile("(\\d{4}-\\d{2}-\\d{2}(?:-\\w+)?)\\.html");

    public static void main(String[] args) throws IOException {
        System.exit(run(args, new PrintStream(System.out, true, "UTF-8")));
    }

    static int run(String[] args, PrintStream out) throws IOException {
        if (args.length < 2 || args.length > 3) {
            out.println("Usage: Consolidate <folder with announcements> <law, as LOV-2001-01-05-1> [<up to this day, as 2008-12-31>]");
            return 1;
        }
        String lawId = args[1];
        Map<String, Path> pages = pages(Paths.get(args[0]));
        if (!pages.containsKey(lawId)) {
            out.println(lawId + " is not in " + args[0]);
            return 1;
        }
        out.println(Consolidator.consolidate(LawPage.read(content(pages.get(lawId))).law(lawId),
                announcements(pages, lawId), args.length == 3 ? args[2] : null));
        return 0;
    }

    /** By law id. The whole page where there is also a short one. */
    private static Map<String, Path> pages(Path folder) throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(folder)) {
            files = walk.filter(Files::isRegularFile)
                    .filter(p -> p.getParent().endsWith("LTI-lov") || p.getParent().endsWith("LTI-lov-full"))
                    .sorted(Comparator.comparing((Path p) -> p.getParent().getFileName().toString())).collect(Collectors.toList());
        }
        Map<String, Path> pages = new TreeMap<>();
        for (Path file : files) {
            Matcher matcher = PAGE.matcher(file.getFileName().toString());
            if (matcher.matches()) {
                pages.put("LOV-" + matcher.group(1), file);
            }
        }
        return pages;
    }

    /** Those that name the law. A page has the date and number of the laws it changes in its links. */
    private static List<Announcement> announcements(Map<String, Path> pages, String lawId) throws IOException {
        String number = lawId.substring("LOV-".length());
        List<Announcement> out = new ArrayList<>();
        for (Map.Entry<String, Path> page : pages.entrySet()) {
            if (!page.getKey().equals(lawId)) {
                String html = content(page.getValue());
                if (html.contains(number)) {
                    out.add(AnnouncementReader.read(LawPage.read(html), page.getKey(), Collections.emptyMap()));
                }
            }
        }
        return out;
    }

    private static String content(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
