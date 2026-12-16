package no.law.text;

import java.util.ArrayList;
import java.util.List;

/** A chapter, or a part of one. */
public class Chapter {
    /** "Kapittel 2. Valg". Null for the §§ outside the chapters. */
    public String name;
    /** 0 outside the chapters, 1 for a chapter, 2 for a part of it ... */
    public final int level;
    /** The chapter this is a part of, or null. */
    public Chapter parent;
    public List<Provision> provisions = new ArrayList<>();
    /** Text outside the §§. */
    public final List<Unit> texts = new ArrayList<>();
    public boolean repealed;

    public Chapter(String name, int level) {
        this.name = name;
        this.level = level;
    }

    @Override
    public String toString() {
        return name + " " + provisions;
    }
}
