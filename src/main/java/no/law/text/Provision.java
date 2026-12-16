package no.law.text;

import java.util.ArrayList;
import java.util.List;

/** One § with its title and its ledd. */
public class Provision {
    /** "§ 2-5 a" */
    public String name;
    public String title;
    public List<Unit> ledd = new ArrayList<>();

    public Provision(String name, String title) {
        this.name = name;
        this.title = title;
    }

    /** "2-5a" */
    public String number() {
        return number(name);
    }

    /** "§ 5 A" and "5 a" give "5a". */
    public static String number(String name) {
        return name == null ? "" : name.replaceAll("[§\\s\\u00a0.]", "").toLowerCase();
    }

    @Override
    public String toString() {
        return name + (title == null ? "" : ". " + title);
    }
}
