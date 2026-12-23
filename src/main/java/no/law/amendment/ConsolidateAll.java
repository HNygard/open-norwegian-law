package no.law.amendment;

import no.law.text.LawPage;
import no.law.text.StructuredLaw;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Consolidates every law in a norsk-lovtidend cache and writes one file per law plus a summary:
 * <pre>ConsolidateAll norsk-lovtidend/cache konsolidert/</pre>
 * Output is deterministic: same input gives same bytes. Files are named by law id, in year folders:
 * konsolidert/&lt;year&gt;/LOV-YYYY-MM-DD-N.txt, with konsolidert/SUMMARY.md at the top.
 * All page contents are read into memory once; the per-law search is then in-memory.
 */
public class ConsolidateAll {
    private static final Pattern LAW_DATE = Pattern.compile("LOV-(\\d{4})-(\\d{2}-\\d{2})");

    public static void main(String[] args) throws IOException {
        System.exit(run(args));
    }

    static int run(String[] args) throws IOException {
        if (args.length != 2) {
            System.err.println("Usage: ConsolidateAll <folder with announcements> <output folder>");
            return 1;
        }
        Path cache = Paths.get(args[0]);
        Path out = Paths.get(args[1]);
        Files.createDirectories(out);

        Map<String, Path> pages = Consolidate.pages(cache);
        List<String> lawIds = new ArrayList<>(pages.keySet());
        Collections.sort(lawIds);

        System.err.println("Reading " + pages.size() + " pages...");
        Map<String, String> contents = new TreeMap<>();
        for (Map.Entry<String, Path> page : pages.entrySet()) {
            contents.put(page.getKey(), Consolidate.content(page.getValue()));
        }

        // Determine which laws are amending laws (no §§ of their own) by reading each
        // law's own page as an announcement. Amending laws go to endringslover/<year>/,
        // real laws to <year>/.
        Map<String, Boolean> isAmendingLaw = new TreeMap<>();
        for (String lawId : lawIds) {
            Announcement own = AnnouncementReader.read(LawPage.read(contents.get(lawId)), lawId, Collections.emptyMap());
            isAmendingLaw.put(lawId, !own.newLaw);
        }

        // Remove stale files from a previous run, so the output matches the cache exactly.
        Set<String> expectedPaths = lawIds.stream()
                .map(id -> pathFor(id, isAmendingLaw.get(id)))
                .collect(Collectors.toSet());
        try (Stream<Path> walk = Files.walk(out)) {
            walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".txt"))
                    .filter(p -> !expectedPaths.contains(out.relativize(p).toString()))
                    .forEach(p -> p.toFile().delete());
        }
        try (Stream<Path> walk = Files.walk(out)) {
            walk.filter(Files::isDirectory)
                    .filter(p -> !p.equals(out))
                    .filter(p -> isEmptyDir(p))
                    .sorted(Comparator.reverseOrder())
                    .forEach(p -> p.toFile().delete());
        }

        int totalApplied = 0;
        int totalNotApplied = 0;
        int complete = 0;
        int incomplete = 0;
        int withAmendments = 0;
        int completeWithAmendments = 0;
        int amendingLawCount = 0;
        Map<String, Integer> reasons = new TreeMap<>();
        Map<String, int[]> perYear = new TreeMap<>(); // year -> [total, complete, incomplete]

        for (String lawId : lawIds) {
            StructuredLaw law = LawPage.read(contents.get(lawId)).law(lawId);
            List<Announcement> announcements = announcements(contents, lawId);
            Consolidated consolidated = Consolidator.consolidate(law, announcements, null);

            boolean amending = isAmendingLaw.get(lawId);
            if (amending) {
                amendingLawCount++;
            }
            Path dir = out.resolve(pathFor(lawId, amending)).getParent();
            Files.createDirectories(dir);
            Files.write(dir.resolve(lawId + ".txt"), lawFile(consolidated).getBytes(StandardCharsets.UTF_8));

            totalApplied += consolidated.applied.size();
            totalNotApplied += consolidated.notApplied.size();
            boolean hasAmendments = !consolidated.applied.isEmpty() || !consolidated.notApplied.isEmpty()
                    || consolidated.repealedBy != null;
            if (hasAmendments) {
                withAmendments++;
            }
            boolean isComplete = consolidated.isComplete();
            if (isComplete) {
                complete++;
                if (hasAmendments) {
                    completeWithAmendments++;
                }
            } else {
                incomplete++;
            }
            String year = yearOf(lawId);
            perYear.computeIfAbsent(year, y -> new int[3])[0]++;
            perYear.get(year)[isComplete ? 1 : 2]++;
            for (Consolidated.Change change : consolidated.notApplied) {
                reasons.merge(change.why, 1, Integer::sum);
            }
        }

        Files.write(out.resolve("SUMMARY.md"),
                summary(lawIds.size(), complete, incomplete, withAmendments, completeWithAmendments,
                        totalApplied, totalNotApplied, reasons, perYear, amendingLawCount)
                        .getBytes(StandardCharsets.UTF_8));
        return 0;
    }

    /** The relative path for a law's output file: endringslover/<year>/ for amending laws, <year>/ for others. */
    private static String pathFor(String lawId, boolean isAmendingLaw) {
        String year = yearOf(lawId);
        return (isAmendingLaw ? "endringslover/" : "") + year + "/" + lawId + ".txt";
    }

    private static boolean isEmptyDir(Path dir) {
        try (Stream<Path> entries = Files.list(dir)) {
            return !entries.findAny().isPresent();
        } catch (IOException e) {
            return false;
        }
    }

    /** Same as {@link Consolidate#announcements(Map, String)} but on pre-read content. */
    private static List<Announcement> announcements(Map<String, String> contents, String lawId) throws IOException {
        String number = lawId.substring("LOV-".length());
        List<Announcement> out = new ArrayList<>();
        for (Map.Entry<String, String> page : contents.entrySet()) {
            if (!page.getKey().equals(lawId) && page.getValue().contains(number)) {
                out.add(AnnouncementReader.read(LawPage.read(page.getValue()), page.getKey(), Collections.emptyMap()));
            }
        }
        return out;
    }

    /** One law as a readable text file: header with source and range, then the consolidated law. */
    static String lawFile(Consolidated consolidated) {
        StringBuilder out = new StringBuilder();
        out.append("Egen konsolidering fra Norsk Lovtidend, ikke offisiell.\n");
        out.append("Lov: ").append(consolidated.law.lawId).append("\n");
        out.append("Kunngjort: ").append(dayOf(consolidated.law.lawId)).append("\n");

        TreeSet<String> amendingLaws = new TreeSet<>();
        consolidated.applied.forEach(c -> amendingLaws.add(c.changedBy));
        consolidated.notApplied.forEach(c -> amendingLaws.add(c.changedBy));
        if (consolidated.repealedBy != null) {
            amendingLaws.add(consolidated.repealedBy);
        }

        if (amendingLaws.isEmpty()) {
            out.append("Ingen endringer funnet.\n");
        } else {
            String latest = amendingLaws.last();
            out.append("Siste endring: ").append(dayOf(latest)).append("\n");
            out.append("Endringslover: ").append(String.join(", ", amendingLaws)).append("\n");
        }
        out.append("\n---\n\n");
        out.append(consolidated);
        return out.toString();
    }

    /** "LOV-2001-01-05-1" -> "2001". */
    static String yearOf(String lawId) {
        Matcher matcher = LAW_DATE.matcher(lawId);
        if (!matcher.find()) {
            throw new IllegalArgumentException("Not a law id: " + lawId);
        }
        return matcher.group(1);
    }

    /** "LOV-2001-01-05-1" -> "2001-01-05". */
    private static String dayOf(String lawId) {
        Matcher matcher = LAW_DATE.matcher(lawId);
        if (!matcher.find()) {
            throw new IllegalArgumentException("Not a law id: " + lawId);
        }
        return matcher.group(1) + "-" + matcher.group(2);
    }

    private static String summary(int total, int complete, int incomplete, int withAmendments,
                                  int completeWithAmendments, int applied, int notApplied,
                                  Map<String, Integer> reasons, Map<String, int[]> perYear,
                                  int amendingLawCount) {
        StringBuilder out = new StringBuilder();
        out.append("# Konsolidering fra Norsk Lovtidend\n\n");
        out.append("Egen konsolidering, ikke offisiell. Kilde: https://github.com/HNygard/norsk-lovtidend\n\n");
        out.append("\"Fullstendig\" betyr at alle endringene vi fant i kunngjøringene er satt inn.\n");
        out.append("Det er ikke sjekket mot offisiell tekst, og en endringslov som mangler i kilden\n");
        out.append("(f.eks. det meste av 2023) blir ikke oppdaget.\n\n");
        out.append("## Tall\n\n");
        out.append("- Lover konsolidert: ").append(total).append("\n");
        out.append("- Endringslover: ").append(amendingLawCount).append(" (i endringslover/)\n");
        out.append("- Andre lover: ").append(total - amendingLawCount).append("\n");
        out.append("- Fullstendige: ").append(complete).append("\n");
        out.append("- Ikke fullstendige: ").append(incomplete).append("\n");
        out.append("- Med endringer: ").append(withAmendments).append("\n");
        out.append("  - Fullstendige: ").append(completeWithAmendments).append("\n");
        out.append("  - Ikke fullstendige: ").append(incomplete).append("\n");
        out.append("- Uten endringer funnet: ").append(total - withAmendments).append("\n");
        out.append("- Endringer satt inn: ").append(applied).append("\n");
        out.append("- Endringer utelatt: ").append(notApplied).append("\n\n");
        out.append("## Per år\n\n");
        out.append("| År | Lover | Fullstendige | Ikke fullstendige |\n");
        out.append("|---|---:|---:|---:|\n");
        perYear.forEach((year, counts) -> out.append("| ").append(year)
                .append(" | ").append(counts[0])
                .append(" | ").append(counts[1])
                .append(" | ").append(counts[2])
                .append(" |\n"));
        out.append("\n## Utelatte endringer, gruppert etter grunn\n\n");
        out.append("| Grunn | Antall |\n");
        out.append("|---|---:|\n");
        reasons.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .forEach(e -> out.append("| ").append(e.getKey()).append(" | ").append(e.getValue()).append(" |\n"));
        return out.toString();
    }
}
