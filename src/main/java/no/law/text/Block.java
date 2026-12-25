package no.law.text;

import java.util.List;

/** One piece of an announcement, in the order of the page. */
public class Block {
    public enum Type {
        /** The start of part I, II ... with its name, or of a chapter. */
        PART,
        /** A § of the announced law itself that has changes of other laws in it. */
        OWN_PROVISION,
        PROVISION,
        HEADING,
        TEXT
    }

    public final Type type;
    /** The part's name. */
    public final String name;
    public final Provision provision;
    public final Unit unit;
    /** Set as law text. Instructions are not. */
    public final boolean lawText;

    private Block(Type type, String name, Provision provision, Unit unit, boolean lawText) {
        this.type = type;
        this.name = name;
        this.provision = provision;
        this.unit = unit;
        this.lawText = lawText;
    }

    public static Block part(String name) {
        return new Block(Type.PART, name, null, null, false);
    }

    /** @param header the § without its text */
    public static Block ownProvision(Provision header) {
        return new Block(Type.OWN_PROVISION, header.name, header, null, false);
    }

    public static Block provision(Provision provision) {
        return new Block(Type.PROVISION, null, provision, null, false);
    }

    public static Block heading(Unit unit) {
        return new Block(Type.HEADING, null, null, unit, false);
    }

    public static Block text(Unit unit, boolean lawText) {
        return new Block(Type.TEXT, null, null, unit, lawText);
    }

    public Block asLawText() {
        return new Block(type, name, provision, unit, true);
    }

    /** The text of a paragraph or heading, "" for the others. */
    public String text() {
        return unit == null ? "" : unit.text;
    }

    public List<Unit> items() {
        return unit.items;
    }

    @Override
    public String toString() {
        return type + " " + (name != null ? name : provision != null ? provision.toString() : unit == null ? "" : unit.allText());
    }
}
