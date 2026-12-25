package no.law.text;

import java.util.ArrayList;
import java.util.List;

/** One § with its title and its ledd. */
public class Provision {
    /** "§ 2-5 a" */
    public String name;
    public String title;
    public List<Unit> ledd = new ArrayList<>();
    /** The heading of a part that starts with this §. */
    public String headingBefore;
    /** The laws that changed it, "LOV-2009-06-19-85". */
    public final List<String> changedBy = new ArrayList<>();
    /** The laws that changed it in a way that could not be put in. */
    public final List<String> uncertain = new ArrayList<>();
    /** A change was left out since the whole § was last written: the numbers of its ledd may be others by now. */
    public boolean missesChange;
    /** A move of the § was left out: a later line about this number may mean another §. */
    public boolean missesMove;
    /** The number it had before it was last moved. */
    public String movedFrom;
    /** Its ledd before the whole § was last written anew: until that is in force, a later act may still change those. */
    public List<Unit> before = new ArrayList<>();

    public Provision(String name, String title) {
        this.name = name;
        this.title = title;
    }

    public Provision copy() {
        Provision copy = new Provision(name, title);
        ledd.forEach(l -> copy.ledd.add(l.copy()));
        copy.headingBefore = headingBefore;
        copy.changedBy.addAll(changedBy);
        copy.uncertain.addAll(uncertain);
        copy.missesChange = missesChange;
        copy.missesMove = missesMove;
        copy.movedFrom = movedFrom;
        before.forEach(l -> copy.before.add(l.copy()));
        return copy;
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
