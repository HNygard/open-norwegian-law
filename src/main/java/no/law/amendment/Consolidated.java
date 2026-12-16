package no.law.amendment;

import no.law.text.Chapter;
import no.law.text.Provision;
import no.law.text.StructuredLaw;
import no.law.text.Unit;

import java.util.ArrayList;
import java.util.List;

/** A law with the changes since put in. Made by {@link Consolidator}. */
public class Consolidated {
    /** As adopted: {@link Change#inForce} says when each change came into force. */
    public final StructuredLaw law;
    public final List<Change> applied = new ArrayList<>();
    /** What could not be put in, with the reason. The §§ it is about are marked uncertain. */
    public final List<Change> notApplied = new ArrayList<>();
    /** The law that repealed this one, or null. */
    public String repealedBy;

    Consolidated(StructuredLaw law) {
        this.law = law;
    }

    /** Every change we know of is in the text. */
    public boolean isComplete() {
        return notApplied.isEmpty();
    }

    /** The law to read, in Norwegian, with what could not be put in first. */
    @Override
    public String toString() {
        List<String> out = new ArrayList<>();
        out.add(law.name);
        out.add("");
        if (repealedBy != null) {
            out.add("OPPHEVET ved " + repealedBy);
            out.add("");
        }
        if (!isComplete()) {
            out.add("IKKE FULLSTENDIG: " + notApplied.size() + " endringer er ikke satt inn:");
            notApplied.forEach(c -> out.add("  " + c));
            out.add("");
        }
        for (Chapter chapter : law.chapters) {
            if (chapter.name != null) {
                out.add(chapter.name + (chapter.repealed ? " (opphevet)" : ""));
                out.add("");
            }
            chapter.texts.forEach(t -> addUnit(out, t, ""));
            chapter.provisions.forEach(p -> addProvision(out, p));
        }
        return String.join("\n", out);
    }

    private static void addProvision(List<String> out, Provision provision) {
        if (provision.headingBefore != null) {
            out.add(provision.headingBefore);
            out.add("");
        }
        out.add(provision.toString());
        provision.ledd.forEach(l -> addUnit(out, l, ""));
        if (!provision.uncertain.isEmpty()) {
            out.add("[usikker: " + String.join(", ", provision.uncertain) + "]");
        }
        out.add("");
    }

    private static void addUnit(List<String> out, Unit unit, String indent) {
        if (!unit.text.isEmpty()) {
            out.add(indent + unit.text);
        }
        for (Unit item : unit.items) {
            List<String> lines = new ArrayList<>();
            addUnit(lines, item, "");
            out.add(indent + "  " + marker(item) + (lines.isEmpty() ? "" : lines.get(0)));
            lines.stream().skip(1).forEach(line -> out.add(indent + "     " + line));
        }
        unit.table.forEach(row -> out.add(indent + String.join(" | ", row)));
        if (unit.after != null) {
            addUnit(out, unit.after, indent);
        }
    }

    private static String marker(Unit item) {
        return item.marker == null ? "" : item.marker + (item.marker.equals("-") ? " " : ") ");
    }

    public static class Change {
        /** "LOV-2009-06-19-85" */
        public final String changedBy;
        public final String instruction;
        /** A date, "Kongen" when it was left to the King, or null when it takes a reader to say. */
        public final String inForce;
        /** Why it could not be put in. Null when it is. */
        public final String why;

        Change(String changedBy, String instruction, String inForce, String why) {
            this.changedBy = changedBy;
            this.instruction = instruction;
            this.inForce = inForce;
            this.why = why;
        }

        @Override
        public String toString() {
            return changedBy + ": " + instruction + (why == null ? "" : " (" + why + ")");
        }
    }
}
