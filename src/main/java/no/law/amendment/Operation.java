package no.law.amendment;

import no.law.text.Provision;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** What one instruction in an amending law does, and where. */
public final class Operation {
    public enum Action {
        /** The text at the place is replaced by the text that follows the instruction. */
        REPLACE,
        /** The text that follows is new at the place. */
        INSERT,
        REPEAL,
        /** The place gets a new number ({@link #to}). */
        RENUMBER,
        /** {@link #oldWords} become {@link #newWords}. */
        REPLACE_WORDS,
        /** The whole law, so there is no place. */
        REPEAL_LAW,
        /** Changes nothing, but says where the next instructions are: "I § 5 gjøres følgende endringer:" */
        CONTEXT
    }

    public final Action action;
    public final List<Place> place;
    public final List<Place> to;
    public final String oldWords;
    public final String newWords;

    private Operation(Action action, List<Place> place, List<Place> to, String oldWords, String newWords) {
        this.action = action;
        this.place = place;
        this.to = to;
        this.oldWords = oldWords;
        this.newWords = newWords;
    }

    public static Operation of(Action action, List<Place> place) {
        return new Operation(action, place, null, null, null);
    }

    public static Operation renumber(List<Place> place, List<Place> to) {
        return new Operation(Action.RENUMBER, place, to, null, null);
    }

    public static Operation replaceWords(List<Place> place, String oldWords, String newWords) {
        return new Operation(Action.REPLACE_WORDS, place, null, oldWords, newWords);
    }

    /** The numbers of the §§ it is about: where it was and where it goes. */
    Set<String> provisions() {
        return Stream.of(place, to == null ? place : to).flatMap(List::stream).filter(p -> p.kind == Place.Kind.PARAGRAF)
                .map(p -> Provision.number(p.value)).collect(Collectors.toSet());
    }

    /** "replace § 5/ledd 2", "renumber § 7 -> § 8", "replace_words § 5: «a» -> «b»" */
    @Override
    public String toString() {
        return action.name().toLowerCase() + " " + Place.toString(place)
                + (to == null ? "" : " -> " + Place.toString(to))
                + (oldWords == null ? "" : ": «" + oldWords + "» -> «" + newWords + "»");
    }
}
