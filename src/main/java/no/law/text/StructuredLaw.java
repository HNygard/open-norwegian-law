package no.law.text;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** A law by chapter, §, ledd and item. */
public class StructuredLaw {
    /** "LOV-2001-01-05-1" */
    public final String lawId;
    public String name;
    /** In the order of the law. A part of a chapter comes after it and has it as its parent. */
    public List<Chapter> chapters = new ArrayList<>();

    public StructuredLaw(String lawId, String name) {
        this.lawId = lawId;
        this.name = name;
    }

    /**
     * @param number "5" or "2-5a"
     * @return the first § with the number, or null
     */
    public Provision provision(String number) {
        return chapters.stream().flatMap(c -> c.provisions.stream()).filter(p -> p.number().equals(number)).findFirst().orElse(null);
    }

    public StructuredLaw copy() {
        StructuredLaw copy = new StructuredLaw(lawId, name);
        Map<Chapter, Chapter> copies = new IdentityHashMap<>();
        for (Chapter chapter : chapters) {
            Chapter c = new Chapter(chapter.name, chapter.level);
            c.repealed = chapter.repealed;
            chapter.provisions.forEach(p -> c.provisions.add(p.copy()));
            chapter.texts.forEach(t -> c.texts.add(t.copy()));
            copies.put(chapter, c);
            copy.chapters.add(c);
        }
        chapters.forEach(chapter -> copies.get(chapter).parent = copies.get(chapter.parent));
        return copy;
    }
}
