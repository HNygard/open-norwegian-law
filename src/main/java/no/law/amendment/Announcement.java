package no.law.amendment;

import java.util.ArrayList;
import java.util.List;

/** What an announced law changes in other laws. Made by {@link AnnouncementReader}. */
public class Announcement {
    /** "LOV-1999-12-10-83" */
    public final String lawId;
    public final String title;
    /** The laws the page itself lists as changed. */
    public final List<String> changedLaws;
    /** It has §§ of its own. */
    public boolean newLaw = false;
    public final List<Amendment> amendments = new ArrayList<>();
    public final List<InForce> inForce = new ArrayList<>();
    /** What looks like an instruction, but could not be read for sure. */
    public final List<Unknown> unknown = new ArrayList<>();

    Announcement(String lawId, String title, List<String> changedLaws) {
        this.lawId = lawId;
        this.title = title;
        this.changedLaws = changedLaws;
    }

    /** A line that says when the changes come into force. */
    public static class InForce {
        public final String part;
        public final String text;
        /** The parts it is about: "Endringene under I og II trer i kraft straks." Empty when it names none. */
        public final List<String> parts;
        /** "2000-01-01", or null when the line says more than one thing. */
        public String date;
        /** "Kongen" or "departementet" when it was left to them. */
        public String decidedBy;

        InForce(String part, String text, List<String> parts) {
            this.part = part;
            this.text = text;
            this.parts = parts;
        }
    }

    public static class Unknown {
        public final String part;
        /** Null when the law itself is what is unknown. */
        public final String lawId;
        public final String instruction;
        public final String why;
        /** The text that follows the instruction. */
        public final String text;
        /** The §§ it is about, as far as they can be told. */
        final NamedProvisions provisions;

        Unknown(String part, String lawId, String instruction, String why, String text, NamedProvisions provisions) {
            this.part = part;
            this.lawId = lawId;
            this.instruction = instruction;
            this.why = why;
            this.text = text;
            this.provisions = provisions;
        }

        @Override
        public String toString() {
            return lawId + ": " + instruction + " (" + why + ")";
        }
    }
}
