package no.law.amendment;

import no.law.amendment.Announcement.InForce;
import no.law.amendment.Announcement.Unknown;
import no.law.amendment.Consolidated.Change;
import no.law.amendment.Operation.Action;
import no.law.amendment.Place.Kind;
import no.law.text.Block;
import no.law.text.Chapter;
import no.law.text.Provision;
import no.law.text.StructuredLaw;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The law as announced + the amendments since = the law as it reads after them.
 * <p>
 * Nothing is guessed. A change whose place is not there, or that does not fit what is there, is left out and listed in
 * {@link Consolidated#notApplied} with the reason.
 */
public class Consolidator {
    private static final Pattern PART_NUMBER = Pattern.compile("^[IVXL]+");
    /** "I § 5 fjernes ordet «x»": and nothing about a ledd that comes or goes. */
    private static final Pattern ONLY_WORDS = Pattern.compile("(?iu)^(?!.*[«\"“][^»\"”]*[.!?])(?!.*\\b(?:lyd[ea]|oppheves|opphevast|blir|vert|nye?|nytt|flytt\\w*|utgår|går|stryk\\w*|sløyf\\w*|slett\\w*|(?:ledd|punktum|bokstav\\s+\\w|nr\\.?\\s+\\d+)\\s+(?:fjern\\w*|tas)|fjern(?:es|ast)\\s+[^«\"“]*\\b(?:ledd|punktum|bokstav|nr)|(?:til)?føy\\w*|punktum(?!met| i)\\s+etter)\\b)"
            + ".*\\b(?:endr(?:es|ast)|erstatt(?:es|ast)|bytt?(?:es|ast)|fjern(?:es|ast)|rett(?:es|ast))\\b.*[«\"“].*[»\"”]");
    private static final Pattern ENDS_SENTENCE = Pattern.compile("[.!?]");
    private static final Pattern LAW_ID = Pattern.compile("^\\w+-(\\d{4}-\\d{2}-\\d{2})(?:-(\\d+))?");

    /**
     * @param law   as announced. It is not changed.
     * @param until only the amending laws adopted up to this day, "2008-12-31". Null for all.
     */
    public static Consolidated consolidate(StructuredLaw law, List<Announcement> announcements, String until) {
        Consolidated out = new Consolidated(law.copy());
        Map<String, Set<String>> changedBefore = new HashMap<>();
        Map<String, List<Amendment>> changedByNewLaws = new HashMap<>();
        announcements.stream()
                .filter(a -> until == null || day(a.lawId).compareTo(until) <= 0)
                .sorted(Comparator.comparing((Announcement a) -> day(a.lawId)).thenComparing(a -> number(a.lawId)))
                .forEach(a -> {
                    apply(out, a);
                    changesOfAmendingLaws(out, a, changedBefore);
                    changesOfNewLaws(out, a, changedByNewLaws);
                    if (a.newLaw) {
                        changedByNewLaws.put(a.lawId, a.amendments.stream().filter(m -> law.lawId.equals(m.lawId) && !m.madeIn.isEmpty()).collect(Collectors.toList()));
                    } else {
                        changedBefore.put(a.lawId, a.amendments.stream().filter(m -> law.lawId.equals(m.lawId))
                                .flatMap(m -> provisions(m.operation).stream()).collect(Collectors.toSet()));
                    }
                });
        return out;
    }

    /** A change to an amending law, in a § that one changed here. Its new words are not in this law. */
    private static void changesOfAmendingLaws(Consolidated out, Announcement announcement, Map<String, Set<String>> changedBefore) {
        String by = announcement.lawId;
        for (Amendment amendment : announcement.amendments) {
            Set<String> numbers = provisions(amendment.operation);
            numbers.retainAll(changedBefore.getOrDefault(amendment.lawId, Collections.emptySet()));
            if (!numbers.isEmpty()) {
                out.notApplied.add(new Change(by, amendment.instruction, inForce(announcement, amendment.part), whyNotHere(amendment.lawId)));
                mark(out.law, numbers::contains, by, false, true);
            }
        }
        for (Unknown unknown : announcement.unknown) {
            Set<String> numbers = changedBefore.getOrDefault(unknown.lawId, Collections.emptySet()).stream()
                    .filter(unknown.provisions::contains).collect(Collectors.toSet());
            if (!numbers.isEmpty()) {
                out.notApplied.add(new Change(by, unknown.instruction, inForce(announcement, unknown.part), whyNotHere(unknown.lawId)));
                mark(out.law, numbers::contains, by, false, true);
            }
        }
    }

    /** "§ 44 nr. 1 oppheves." in a new law, where § 44 nr. 1 has a change that was made here. */
    private static void changesOfNewLaws(Consolidated out, Announcement announcement, Map<String, List<Amendment>> changedBefore) {
        for (Amendment amendment : announcement.amendments) {
            for (Amendment before : changedBefore.getOrDefault(amendment.lawId, Collections.emptyList())) {
                Set<String> numbers = isAbout(amendment, before.madeIn) ? provisions(before.operation) : new HashSet<>();
                if (amendment.operation.action == Action.REPLACE_WORDS) {
                    numbers.removeIf(number -> !hasWords(out.law.provision(number), amendment.operation.oldWords));
                }
                if (!numbers.isEmpty()) {
                    String why = "it changes " + before.madeIn.get(0) + " of " + amendment.lawId + ", which changed § " + String.join(", § ", numbers);
                    out.notApplied.add(new Change(announcement.lawId, amendment.instruction, inForce(announcement, amendment.part), why));
                    mark(out.law, numbers::contains, announcement.lawId, false, true);
                }
            }
        }
    }

    private static boolean hasWords(Provision provision, String words) {
        return provision != null && provision.ledd.stream().anyMatch(ledd -> ledd.allText().toLowerCase().contains(words.toLowerCase()));
    }

    /** Is it about that very number in the §? What else changes in the § may be about when the law takes effect. */
    private static boolean isAbout(Amendment amendment, List<Place> madeIn) {
        List<Place> place = amendment.operation.place;
        return madeIn.size() == 2 && place.size() > 1 && place.get(0).kind == Kind.PARAGRAF
                && Provision.number(place.get(0).value).equals(madeIn.get(0).value) && place.contains(madeIn.get(1));
    }

    private static String whyNotHere(String amendingLaw) {
        return "it changes " + amendingLaw + ", which changed the same §";
    }

    /** The §§ in the place of a change, and in the place it moves to. */
    private static Set<String> provisions(Operation operation) {
        return Stream.concat(operation.place.stream(), operation.to == null ? Stream.empty() : operation.to.stream())
                .filter(p -> p.kind == Kind.PARAGRAF).map(p -> Provision.number(p.value)).collect(Collectors.toSet());
    }

    private static Matcher lawId(String lawId) {
        Matcher matcher = LAW_ID.matcher(lawId);
        if (!matcher.find()) {
            throw new IllegalArgumentException("Not a law id: " + lawId);
        }
        return matcher;
    }

    private static String day(String lawId) {
        return lawId(lawId).group(1);
    }

    private static int number(String lawId) {
        String number = lawId(lawId).group(2);
        return number == null ? 0 : Integer.parseInt(number);
    }

    private static void apply(Consolidated out, Announcement announcement) {
        String by = announcement.lawId;
        String lawId = out.law.lawId;
        List<Amendment> mine = announcement.amendments.stream().filter(a -> lawId.equals(a.lawId)).collect(Collectors.toList());
        if (mine.removeIf(a -> a.operation.action == Action.REPEAL_LAW)) {
            out.repealedBy = by;
        }
        List<Unknown> unread = announcement.unknown.stream().filter(u -> lawId.equals(u.lawId)).collect(Collectors.toList());
        int before = out.applied.size() + out.notApplied.size();
        Map<Amendment, String> failed = LawEditor.apply(out.law, mine, unread);
        for (Amendment amendment : mine) {
            String why = failed.get(amendment);
            (why == null ? out.applied : out.notApplied).add(
                    new Change(by, amendment.instruction, inForce(announcement, amendment.part), why));
            mark(out.law, amendment.operation, by, why == null);
            if (why != null) {
                mark(out.law, provisionsOfChapter(out.law, amendment)::contains, by, false, true);
            } else if (amendment.operation.action == Action.INSERT && amendment.hasNewText()) {
                mark(out.law, provisionsOfNamesake(out.law, amendment)::contains, by, false, false);
            }
        }
        for (Unknown unknown : unread) {
            out.notApplied.add(new Change(by, unknown.instruction, inForce(announcement, unknown.part), unknown.why));
            mark(out.law, unknown.provisions::contains, by, false, !ONLY_WORDS.matcher(unknown.instruction).find());
        }
        boolean nothingRead = out.applied.size() + out.notApplied.size() == before && !by.equals(out.repealedBy);
        if (nothingRead && announcement.changedLaws.contains(lawId)) {
            out.notApplied.add(new Change(by, announcement.title, null, "listed as changed, but no change was read"));
        }
    }

    /** On the § itself: the laws that changed it, and those it could not take. */
    private static void mark(StructuredLaw law, Operation operation, String by, boolean applied) {
        List<Place> places = new ArrayList<>(operation.to == null || !applied ? operation.place : operation.to);
        if (operation.to != null && !applied) { // it stayed where it was
            places.addAll(operation.to);
        }
        Set<String> numbers = places.stream().filter(p -> p.kind == Kind.PARAGRAF).map(p -> Provision.number(p.value)).collect(Collectors.toSet());
        boolean onlyWords = operation.action == Action.REPLACE_WORDS && !ENDS_SENTENCE.matcher(operation.oldWords + operation.newWords).find()
                || LawEditor.last(operation.place).kind.isWithoutValue();
        mark(law, numbers::contains, by, applied, !onlyWords);
        if (operation.action == Action.RENUMBER && LawEditor.last(operation.place).kind == Kind.PARAGRAF && !applied) {
            law.chapters.stream().flatMap(c -> c.provisions.stream()).filter(p -> numbers.contains(p.number())).forEach(p -> p.missesMove = true);
        }
    }

    /** @param moves whether a ledd or a sentence may have another number after it */
    private static void mark(StructuredLaw law, Predicate<String> which, String by, boolean applied, boolean moves) {
        law.chapters.stream().flatMap(c -> c.provisions.stream()).filter(p -> which.test(p.number())).forEach(provision -> {
            List<String> marks = applied ? provision.changedBy : provision.uncertain;
            if (!marks.contains(by)) {
                marks.add(by);
            }
            provision.missesChange |= !applied && moves;
        });
    }

    /** The §§ in a chapter that was not changed, and those in the new text it did not get. */
    private static Set<String> provisionsOfChapter(StructuredLaw law, Amendment amendment) {
        Set<String> out = new HashSet<>();
        Place place = LawEditor.last(amendment.operation.place);
        if (place.kind != Kind.KAPITTEL && place.kind != Kind.AVSNITT || amendment.operation.action == Action.RENUMBER) {
            return out;
        }
        if (amendment.blocks != null) {
            amendment.blocks.stream().filter(b -> b.type == Block.Type.PROVISION).forEach(b -> out.add(b.provision.number()));
        }
        if (amendment.operation.action != Action.INSERT) {
            Place outer = amendment.operation.place.get(0);
            law.chapters.stream().filter(c -> isIn(c, Provision.number(outer.value)))
                    .flatMap(c -> c.provisions.stream()).forEach(p -> out.add(p.number()));
        }
        return out;
    }

    /** The §§ of an older chapter with the number of a new one: they may be out of force, or belong in another chapter now. */
    private static Set<String> provisionsOfNamesake(StructuredLaw law, Amendment amendment) {
        Place place = LawEditor.last(amendment.operation.place);
        if (place.kind != Kind.KAPITTEL || amendment.operation.place.size() > 1) {
            return Collections.emptySet();
        }
        String number = Provision.number(place.value);
        List<Chapter> same = law.chapters.stream().filter(c -> number.equals(NewTexts.chapterNumber(c.name))).collect(Collectors.toList());
        Set<String> inText = amendment.blocks.stream().filter(b -> b.type == Block.Type.PROVISION).map(b -> b.provision.number()).collect(Collectors.toSet());
        return same.size() < 2 ? Collections.emptySet() : law.chapters.stream().filter(c -> isIn(c, number))
                .flatMap(c -> c.provisions.stream()).map(Provision::number).filter(p -> !inText.contains(p)).collect(Collectors.toSet());
    }

    private static boolean isIn(Chapter chapter, String number) {
        return chapter != null && (number.equals(NewTexts.chapterNumber(chapter.name)) || isIn(chapter.parent, number));
    }

    /** A date, "Kongen", or null when it takes a reader to say. */
    private static String inForce(Announcement announcement, String part) {
        Matcher number = PART_NUMBER.matcher(part == null ? "" : part);
        String partNumber = number.find() ? number.group() : "";
        List<InForce> said = announcement.inForce.stream().filter(f -> f.parts.contains(partNumber)).collect(Collectors.toList());
        if (said.isEmpty()) {
            said = announcement.inForce.stream().filter(f -> f.parts.isEmpty()).collect(Collectors.toList());
        }
        return said.size() != 1 ? null : said.get(0).date != null ? said.get(0).date : said.get(0).decidedBy;
    }
}
