package no.law.amendment;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * One step of the way to a place in a law: "§ 5", "ledd 2", "bokstav c".
 * <p>
 * A place is a list of these from the outside in, in the order the law says it, because
 * "bokstav c femte ledd" and "femte ledd bokstav c" are two places.
 */
public final class Place {
    public enum Kind {
        KAPITTEL("kapittel"), AVSNITT("avsnitt"), PARAGRAF("§"), LEDD("ledd"), BOKSTAV("bokstav"), NR("nr"),
        STREKPUNKT("strekpunkt"), PUNKTUM("punktum"),
        // These have no value
        OVERSKRIFT("overskrift"), INNLEDNING("innledning"), TITTEL("tittel");

        public final String text;

        Kind(String text) {
            this.text = text;
        }

        /** Stands outside the §§, or is one. */
        boolean isOuter() {
            return this == KAPITTEL || this == PARAGRAF;
        }

        boolean isWithoutValue() {
            return this == OVERSKRIFT || this == INNLEDNING || this == TITTEL;
        }
    }

    public final Kind kind;
    /** "5", "10a", "c", "siste" or null for the kinds without a value. */
    public final String value;

    public Place(Kind kind, String value) {
        this.kind = kind;
        this.value = value;
    }

    /** "§ 5/ledd 2/punktum 1" */
    public static String toString(List<Place> places) {
        return places.stream().map(Place::toString).collect(Collectors.joining("/"));
    }

    @Override
    public String toString() {
        return value == null ? kind.text : kind.text + " " + value;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Place && kind == ((Place) o).kind && Objects.equals(value, ((Place) o).value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, value);
    }
}
