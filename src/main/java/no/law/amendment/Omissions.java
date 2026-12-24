package no.law.amendment;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

final class Omissions {
    private final Map<String, Group> families = new TreeMap<>();
    private final Map<String, Group> unknown = new TreeMap<>();
    private final Map<String, Group> missing = new TreeMap<>();

    private static class Group {
        int count;
        final Set<String> laws = new LinkedHashSet<>();
    }

    void add(String law, Consolidated.Change change, String source) {
        String family = change.why.replaceAll("«.*?»", "«…»")
                .replaceAll("§ \\d[\\p{L}\\d-]*(?: [a-zA-Z]\\b)?(, [\\d][\\p{L}\\d-]*)*", "§ X")
                .replaceAll("chapter [IVXLCDM\\d]+[a-zA-Z]?", "chapter X")
                .replaceAll("bokstav [a-zæøå]\\b", "bokstav X")
                .replaceAll("became \\d+, not \\d+", "became M, not K")
                .replaceAll(", \\d+ texts", ", M texts")
                .replaceAll("\\d+", "N");
        if (family.equals("not understood")) {
            recordExample(unknown, pattern(change.instruction), law);
        } else if (family.equals("listed as changed, but no change was read")) {
            recordExample(missing, listedPattern(law, source), law);
        }
        recordExample(families, family, law);
    }

    private static void recordExample(Map<String, Group> groups, String name, String law) {
        Group group = groups.computeIfAbsent(name, ignored -> new Group());
        group.count++;
        if (group.laws.size() < 3) group.laws.add(law);
    }

    private static String table(Map<String, Group> groups) {
        StringBuilder out = new StringBuilder("| Grunn | Antall | Eksempler |\n|---|---:|---|\n");
        groups.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue().count, a.getValue().count))
                .forEach(e -> out.append("| ").append(e.getKey()).append(" | ")
                        .append(e.getValue().count).append(" | ")
                        .append(String.join(", ", e.getValue().laws)).append(" |\n"));
        return out.toString();
    }

    @Override
    public String toString() {
        return table(families) + "\n### not understood\n\n" + table(unknown)
                + "\n### listed as changed, but no change was read\n\n"
                + "Mønster i kunngjøringen, ikke en tolket endring.\n\n" + table(missing);
    }

    private static String listedPattern(String law, String source) {
        org.jsoup.nodes.Element body = org.jsoup.Jsoup.parse(source).getElementById("documentBody");
        if (body == null) return "Uten dokumenttekst";
        String text = body.text().toLowerCase(java.util.Locale.ROOT);
        if (text.matches(".*følg(j)?[ae]nde (lov)?føresegner vert «.*")) return "Felles ordbytte";
        String id = "lov/" + law.substring(4);
        String fallback = "Ingen egen referanselinje";
        for (org.jsoup.nodes.Element link : body.select("[data-id]")) {
            String ref = link.attr("data-id");
            if (!ref.equals(id) && !ref.startsWith(id + "/")) continue;
            org.jsoup.nodes.Element line = link.closest("p, tr, h2, h3, li");
            if (line == null) continue;
            String kind = pattern(line.text());
            if (!kind.equals("Lovhenvisning") && !kind.equals("Annet")) return kind;
            fallback = kind;
        }
        if (text.contains("endringar i følgjande lover") || text.contains("endringer i følgende lover"))
            return "Felles lovliste";
        return fallback;
    }

    private static String pattern(String instruction) {
        String s = instruction.toLowerCase(java.util.Locale.ROOT);
        if (s.contains("opphev")) return "Oppheving";
        if (s.contains("«")) return "Sitat eller ordbytte";
        if (s.contains("endring")) return "Endringsinnledning";
        if (s.contains("overskrift") || s.contains("tittel")) return "Overskrift eller tittel";
        if (s.contains("blir") || s.contains("vert ")) return "Omnummerering eller flytting";
        if (s.contains("bokstav")) return "Bokstav";
        if (s.contains("punktum")) return "Punktum";
        if (s.contains("ledd")) return "Ledd";
        if (s.contains("kapittel")) return "Kapittel";
        if (s.contains("§§")) return "Flere paragrafer";
        if (s.contains("§")) return "Paragraf";
        if (s.contains("lov ")) return "Lovhenvisning";
        return "Annet";
    }
}
