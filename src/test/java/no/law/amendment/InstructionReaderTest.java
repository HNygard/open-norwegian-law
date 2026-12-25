package no.law.amendment;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/** One line of an amending law gives what it does, and where. The lines are from real announcements. */
public class InstructionReaderTest {
    @Test
    void bareLetterPair() {
        assertUnknown("§ 6-40 femte ledd b og B) oppheves.");
        assertReads("§ 6-40 femte ledd b og c skal lyde:", "replace § 6-40/ledd 5/bokstav b", "replace § 6-40/ledd 5/bokstav c");
    }

    @Test
    void pairedMoves() {
        assertReads("Nåværende fjerde, femte og sjette ledd blir henholdsvis femte, sjette og sjuende ledd.",
                Collections.singletonList(new Place(Place.Kind.PARAGRAF, "3-2")),
                "renumber § 3-2/ledd 4 -> § 3-2/ledd 5", "renumber § 3-2/ledd 5 -> § 3-2/ledd 6", "renumber § 3-2/ledd 6 -> § 3-2/ledd 7");
        assertReads("§ 5 nåværende bokstav e og f blir hhv. ny bokstav f og g.",
                "renumber § 5/bokstav e -> § 5/bokstav f", "renumber § 5/bokstav f -> § 5/bokstav g");
        assertUnknown("§ 2 første ledd og § 3 annet ledd blir henholdsvis tredje og fjerde ledd.");
        assertReads("§ 85 annet ledd oppheves. Nåværende tredje og fjerde ledd blir henholdsvis annet og tredje ledd.",
                "repeal § 85/ledd 2", "renumber § 85/ledd 3 -> § 85/ledd 2", "renumber § 85/ledd 4 -> § 85/ledd 3");
        assertUnknown("§ 2 annet, tredje og fjerde ledd blir henholdsvis tredje og fjerde ledd.");
        assertReads("Nåværende annet og tredje ledd blir henholdsvis tredje og fjerde ledd.",
                Collections.singletonList(new Place(Place.Kind.PARAGRAF, "7")),
                "renumber § 7/ledd 2 -> § 7/ledd 3", "renumber § 7/ledd 3 -> § 7/ledd 4");
    }

    @Test
    void pluralLetters() {
        assertReads("§ 2 bokstav h og i oppheves. Nye bokstaver k og l skal lyde:",
                "repeal § 2/bokstav h", "repeal § 2/bokstav i", "insert § 2/bokstav k", "insert § 2/bokstav l");
        assertReads("§ 2 bokstaver æ til å oppheves.", "repeal § 2/bokstav æ", "repeal § 2/bokstav ø", "repeal § 2/bokstav å");
        assertReads("§ 2 bokstaver y til æ oppheves.", "repeal § 2/bokstav y", "repeal § 2/bokstav z", "repeal § 2/bokstav æ");
        assertReads("§ 2a-2 nye bokstaver f, g, h og i skal lyde:", "insert § 2a-2/bokstav f", "insert § 2a-2/bokstav g",
                "insert § 2a-2/bokstav h", "insert § 2a-2/bokstav i");
        assertReads("§ 2-3 første ledd nye bokstaver k, l og m skal lyde:", "insert § 2-3/ledd 1/bokstav k", "insert § 2-3/ledd 1/bokstav l", "insert § 2-3/ledd 1/bokstav m");
    }


    @Test
    void rangeOfCapitals() {
        assertReads("§§ 6A til 6C oppheves.", "repeal § 6A", "repeal § 6B", "repeal § 6C");
        assertUnknown("§§ 6A til 6c oppheves.");
    }

    @Test
    void lettersWithoutBokstavAfterAMove() {
        assertReads("§ 5 bokstav f oppheves. Nåværende bokstav g og h blir f og g.",
                "repeal § 5/bokstav f", "renumber § 5/bokstav g -> § 5/bokstav f", "renumber § 5/bokstav h -> § 5/bokstav g");
        assertReads("§ 5 nåværende bokstaver d til f blir nye e til g.",
                "renumber § 5/bokstav d -> § 5/bokstav e", "renumber § 5/bokstav e -> § 5/bokstav f", "renumber § 5/bokstav f -> § 5/bokstav g");
        assertReads("§ 5 fjerde ledd nåværende bokstav h blir ny i.", "renumber § 5/ledd 4/bokstav h -> § 5/ledd 4/bokstav i");
        assertReads("§ 5 nåværende bokstav b til d blir c til d og ny e.",
                "renumber § 5/bokstav b -> § 5/bokstav c", "renumber § 5/bokstav c -> § 5/bokstav d", "renumber § 5/bokstav d -> § 5/bokstav e");
        assertUnknown("§ 5 annet ledd blir a.");
        assertUnknown("§ 5 bokstav b blir i § 6 bokstav a.");
    }

    @Test
    void rangeThatNamesTheKindTwice() {
        assertReads("§ 5 nr. 4 oppheves. Nåværende nr. 5 til nr. 7 blir nr. 4 til nr. 6.",
                "repeal § 5/nr 4", "renumber § 5/nr 5 -> § 5/nr 4", "renumber § 5/nr 6 -> § 5/nr 5", "renumber § 5/nr 7 -> § 5/nr 6");
        assertReads("§ 3-2 til § 3-4 oppheves.", "repeal § 3-2", "repeal § 3-3", "repeal § 3-4");
        assertUnknown("§ 16 til § 16-1 oppheves.");
    }

    @Test
    void rangeThatEndsInANewOne() {
        assertReads("§ 6-10 nåværende tredje til femte ledd blir fjerde til nytt sjette ledd.",
                "renumber § 6-10/ledd 3 -> § 6-10/ledd 4", "renumber § 6-10/ledd 4 -> § 6-10/ledd 5", "renumber § 6-10/ledd 5 -> § 6-10/ledd 6");
        assertReads("§ 3 annet til nytt fjerde punktum skal lyde:",
                "replace § 3/punktum 2", "replace § 3/punktum 3", "insert § 3/punktum 4");
    }

    @Test
    void movesWithTil() {
        assertUnknown("§ 2 første ledd og § 3 annet ledd blir til tredje og fjerde ledd.");
        assertReads("Nåværende § 2 tredje ledd andre punktum blir til nytt fjerde punktum.", "renumber § 2/ledd 3/punktum 2 -> § 2/ledd 3/punktum 4");
    }

    @Test
    void currentLedd() {
        assertReads("Någjeldende § 19-9 blir ny § 19-18 og skal lyde:", "renumber § 19-9 -> § 19-18", "replace § 19-18");
        assertReads("Någjeldende § 3 tredje og fjerde ledd blir nytt fjerde og femte ledd.", "renumber § 3/ledd 3 -> § 3/ledd 4", "renumber § 3/ledd 4 -> § 3/ledd 5");
        assertReads("Någjeldende tredje ledd blir nytt fjerde ledd.",
                Collections.singletonList(new Place(Place.Kind.PARAGRAF, "10-1")), "renumber § 10-1/ledd 3 -> § 10-1/ledd 4");
        assertReads("§ 3 annet ledd oppheves. Någjeldende tredje ledd blir nytt annet ledd.", "repeal § 3/ledd 2", "renumber § 3/ledd 3 -> § 3/ledd 2");
    }

    @Test
    void nynorskStykke() {
        assertReads("§ 12 første stykke bokstav c skal lyde:", "replace § 12/ledd 1/bokstav c");
    }

    @Test
    void explicitLawTitle() {
        assertReads("Lovas tittel skal lyde:", "replace tittel");
        assertReads("Ny tittel på lova skal lyde:", "replace tittel");
        assertReads("Tittelen på lova skal lyde:", "replace tittel");
    }

    @Test
    void letterIInRanges() {
        assertReads("§ 2 bokstav g til i skal lyde:", "replace § 2/bokstav g", "replace § 2/bokstav h", "replace § 2/bokstav i");
        assertReads("§ 5 bokstav e oppheves. Nåværende bokstav h til i blir bokstav g til h.",
                "repeal § 5/bokstav e", "renumber § 5/bokstav h -> § 5/bokstav g", "renumber § 5/bokstav i -> § 5/bokstav h");
    }

    @Test
    void theWordI() {
        assertReads("§ 5 bokstav a og i § 6 annet ledd skal lyde:", "replace § 5/bokstav a", "replace § 6/ledd 2");
    }

    @Test
    void letterI() {
        assertReads("§ 78 bokstav h og ny bokstav i skal lyde:",
                "replace § 78/bokstav h", "insert § 78/bokstav i");
        assertReads("§ 27 første ledd bokstav i og j skal lyde:", "replace § 27/ledd 1/bokstav i", "replace § 27/ledd 1/bokstav j");
        assertReads("§ 2-30 første ledd bokstav i nr. 2 skal lyde:", "replace § 2-30/ledd 1/bokstav i/nr 2");
        assertReads("§ 5-43 første ledd ny bokstav i og j skal lyde:", "insert § 5-43/ledd 1/bokstav i", "insert § 5-43/ledd 1/bokstav j");
        assertReads("Noverande § 2-38 første ledd bokstav i blir ny bokstav k.", "renumber § 2-38/ledd 1/bokstav i -> § 2-38/ledd 1/bokstav k");
        assertReads("§ 1-1 andre ledd bokstav i oppheves.", "repeal § 1-1/ledd 2/bokstav i");
        assertReads("§ 37 første ledd bokstav i skal lyde:", "replace § 37/ledd 1/bokstav i");
    }

    @Test
    void replaceParagraph() {
        assertReads("§ 5 skal lyde:",
                "replace § 5");
        assertReads("§ 10-4 skal lyde:",
                "replace § 10-4");
        assertReads("§ 1 a skal lyde:",
                "replace § 1a");
        assertReads("§ 22 A-3 skal lyda:",
                "replace § 22A-3");
    }

    @Test
    void replaceLeddAndSentence() {
        assertReads("§ 16 første ledd første punktum skal lyde:",
                "replace § 16/ledd 1/punktum 1");
        assertReads("§ 4, første punktum, skal lyde:",
                "replace § 4/punktum 1");
        assertReads("§ 13 første leddet nr. 2 tredje punktum skal lyde:",
                "replace § 13/ledd 1/nr 2/punktum 3");
    }

    @Test
    void replaceOrderIsKept() {
        assertReads("§ 3 bokstav c femte ledd skal lyde:",
                "replace § 3/bokstav c/ledd 5");
        assertReads("§ 3 femte ledd bokstav c skal lyde:",
                "replace § 3/ledd 5/bokstav c");
    }

    @Test
    void replaceLast() {
        assertReads("§ 3 siste ledd skal lyde:",
                "replace § 3/ledd siste");
    }

    @Test
    void replaceSeveral() {
        assertReads("§ 7, fjerde og femte ledd skal lyde:",
                "replace § 7/ledd 4",
                "replace § 7/ledd 5");
        assertReads("§ 7 første til tredje ledd skal lyde:",
                "replace § 7/ledd 1",
                "replace § 7/ledd 2",
                "replace § 7/ledd 3");
        assertReads("§ 10-8 tredje leddet bokstavane a og b skal lyde:",
                "replace § 10-8/ledd 3/bokstav a",
                "replace § 10-8/ledd 3/bokstav b");
        assertReads("§ 3 første ledd og tredje ledd bokstav b skal lyde:",
                "replace § 3/ledd 1",
                "replace § 3/ledd 3/bokstav b");
        assertReads("§ 4 nr. 1 bokstav a og nr. 3 skal lyde:",
                "replace § 4/nr 1/bokstav a",
                "replace § 4/nr 3");
    }

    @Test
    void replaceHeadingAndIntro() {
        assertReads("§ 7 overskriften skal lyde:",
                "replace § 7/overskrift");
        assertReads("Overskriften til § 7 skal lyde:",
                "replace § 7/overskrift");
        assertReads("I § 7 skal overskriften lyde:",
                "replace § 7/overskrift");
        assertReads("Overskrifta i § 7 skal lyde:",
                "replace § 7/overskrift");
        assertReads("§ 7 paragrafoverskriften skal lyde:",
                "replace § 7/overskrift");
        assertReads("§ 7 overskriften og første ledd skal lyde:",
                "replace § 7/overskrift",
                "replace § 7/ledd 1");
        assertReads("I § 7 skal innledningen til annet ledd lyde:",
                "replace § 7/ledd 2/innledning");
        assertReads("Overskriften til kapittel 4 skal lyde:",
                "replace kapittel 4/overskrift");
        assertReads("Lovens tittel skal lyde:",
                "replace tittel");
    }

    @Test
    void replaceColonAlone() {
        assertReads("§ 42 nytt annet ledd:",
                "insert § 42/ledd 2");
        assertReads("§ 42 annet ledd:",
                "replace § 42/ledd 2");
    }

    @Test
    void insert() {
        assertReads("Ny § 10 a skal lyde:",
                "insert § 10a");
        assertReads("§ 43 (ny) skal lyde:",
                "insert § 43");
        assertReads("§ 5 første ledd nytt fjerde punktum skal lyde:",
                "insert § 5/ledd 1/punktum 4");
        assertReads("Nye §§ 9 a til 9 c skal lyde:",
                "insert § 9a",
                "insert § 9b",
                "insert § 9c");
        assertReads("I kapittel 3 skal ny § 3-7 lyde:",
                "insert kapittel 3/§ 3-7");
        assertReads("Nytt kapittel 7 A skal lyde:",
                "insert kapittel 7A");
    }

    /** The i in "§ 55 i" is a letter, the one in "§ 42 i kapittel 6" is a word. */
    @Test
    void letterOrWord() {
        assertReads("Ny § 55 i skal lyde:",
                "insert § 55i");
        assertReads("§ 216 i første ledd tredje punktum skal lyde:",
                "replace § 216i/ledd 1/punktum 3");
        assertReads("Nåværende § 44 blir § 42 i kapittel 6.",
                "renumber § 44 -> kapittel 6/§ 42");
        assertReads("Nåværende § 43 blir ny § 52 i nytt kapittel XI.",
                "renumber § 43 -> kapittel XI/§ 52");
    }

    /** "§§ 10–13" is four §§, "§ 10-13" is one, and "§§ 3-7 og 3-8" is two. */
    @Test
    void rangeOrNumberWithDash() {
        assertReads("§§ 10–13 i kapittel III skal lyde:",
                "replace kapittel III/§ 10",
                "replace kapittel III/§ 11",
                "replace kapittel III/§ 12",
                "replace kapittel III/§ 13");
        assertReads("§ 10-13 skal lyde:",
                "replace § 10-13");
        assertReads("§§ 3-7 og 3-8 oppheves.",
                "repeal § 3-7",
                "repeal § 3-8");
    }

    @Test
    void insertChangedAndNew() {
        assertReads("§ 5 annet og nytt tredje ledd skal lyde:",
                "replace § 5/ledd 2",
                "insert § 5/ledd 3");
        assertReads("§ 5 nye tredje og fjerde ledd skal lyde:",
                "insert § 5/ledd 3",
                "insert § 5/ledd 4");
        assertReads("§ 4-8 annet ledd nr. 2, 3 og nytt nr. 4 skal lyde:",
                "replace § 4-8/ledd 2/nr 2",
                "replace § 4-8/ledd 2/nr 3",
                "insert § 4-8/ledd 2/nr 4");
    }

    @Test
    void insertChapterNamedAfterTheParagraph() {
        assertReads("Ny § 217 a i kapittel 10 skal lyde:",
                "insert kapittel 10/§ 217a");
    }

    @Test
    void rangeWhereOnlyTheLastIsNew() {
        assertReads("§ 5 nåværende bokstav s til v blir bokstav t til ny bokstav w.",
                "renumber § 5/bokstav s -> § 5/bokstav t",
                "renumber § 5/bokstav t -> § 5/bokstav u",
                "renumber § 5/bokstav u -> § 5/bokstav v",
                "renumber § 5/bokstav v -> § 5/bokstav w");
        assertReads("§ 5 nr. 2 til nytt nr. 4 skal lyde:",
                "replace § 5/nr 2",
                "replace § 5/nr 3",
                "insert § 5/nr 4");
    }

    @Test
    void chapterWithItsParagraphsNamed() {
        assertReads("Nytt kapittel II a skal lyde:", "insert kapittel IIa"); // LOV-2002-12-20-107
        assertReads("Nytt kapittel V A med nye §§ 19 a til 19 h skal lyde:",
                "insert kapittel VA");
        assertReads("Kapittel 11 nytt avsnitt III med §§ 11-16 til 11-20 skal lyde:",
                "insert kapittel 11/avsnitt III");
    }

    @Test
    void moveToAnotherKindOfPlace() {
        assertUnknown("§ 5 tredje ledd blir ny § 6.");
        assertUnknown("§ 5 overskriften blir § 6.");
    }

    @Test
    void repealWithTheVerbFirst() {
        assertReads("oppheves § 30 nr. 8.",
                "repeal § 30/nr 8");
        assertReads("oppheves §§ 5 til og med 7.",
                "repeal § 5",
                "repeal § 6",
                "repeal § 7");
    }

    @Test
    void spellingsRomanChaptersAndTheirParts() {
        assertReads("Nytt kapittel VIII skal lyde:",
                "insert kapittel VIII");
        assertReads("Nåværende kapittel VI blir kapittel V.",
                "renumber kapittel VI -> kapittel V");
        assertReads("I kapittel II skal ny § 12 a lyde:",
                "insert kapittel II/§ 12a");
        assertReads("Kapittel 5 avsnitt III overskriften skal lyde:",
                "replace kapittel 5/avsnitt III/overskrift");
        assertReads("Overskriften til 3. kapittel skal lyde:",
                "replace kapittel 3/overskrift");
    }

    @Test
    void spellingsStopAfterTheNumber() {
        assertReads("§ 4. oppheves.",
                "repeal § 4");
        assertReads("§ 4. annet ledd oppheves.",
                "repeal § 4/ledd 2");
        assertReads("§ 8, 2. ledd skal lyde:",
                "replace § 8/ledd 2");
    }

    @Test
    void spellingsLetterWithoutTheWord() {
        assertReads("§ 44 første ledd g nr. 7 annet ledd femte punktum skal lyde:",
                "replace § 44/ledd 1/bokstav g/nr 7/ledd 2/punktum 5");
    }

    @Test
    void spellingsOldAndOdd() {
        assertReads("§ 3 skal heretter lyde:",
                "replace § 3");
        assertReads("§ 3 første leden skal lyde:",
                "replace § 3/ledd 1");
        assertReads("§§ 3 – 5 oppheves.",
                "repeal § 3",
                "repeal § 4",
                "repeal § 5");
    }

    @Test
    void words() {
        assertReads("I § 37 bokstav i erstattes «samtykket til» med «samtykket i».",
                "replace_words § 37/bokstav i: «samtykket til» -> «samtykket i»");
        assertReads("§ 4-1 tredje ledd, «handelsregisteret» erstattes med «Foretaksregisteret»",
                "replace_words § 4-1/ledd 3: «handelsregisteret» -> «Foretaksregisteret»");
        assertReads("I § 5 endres ordet «helserådet» til «styret».",
                "replace_words § 5: «helserådet» -> «styret»");
        assertReads("I § 5 skal ordet «helserådet» endres til «styret».",
                "replace_words § 5: «helserådet» -> «styret»");
        assertReads("I § 5 skal ordet «helserådet» erstattes med «styret».",
                "replace_words § 5: «helserådet» -> «styret»");
    }

    @Test
    void wordsSeveralPlacesAndWords() {
        assertReads("I § 22-12 andre og tredje ledd skal ordene «uførepensjon» og «uførepensjonen» erstattes med «uføretrygd» og «uføretrygden».",
                "replace_words § 22-12/ledd 2: «uførepensjon» -> «uføretrygd»",
                "replace_words § 22-12/ledd 2: «uførepensjonen» -> «uføretrygden»",
                "replace_words § 22-12/ledd 3: «uførepensjon» -> «uføretrygd»",
                "replace_words § 22-12/ledd 3: «uførepensjonen» -> «uføretrygden»");
    }

    @Test
    void wordsNotTheSameNumber() {
        assertUnknown("I § 5 skal ordene «a» og «b» erstattes med «c».");
    }

    /** 'I § 5 gjøres følgende endringer:' changes nothing, but says where the next lines are. */
    @Test
    void openingChangesNothing() {
        assertReads("I § 5-2 gjøres følgende endringer:",
                "context § 5-2");
        assertReads("I § 5-2 nr. 3 vert det gjort følgjande endringar:",
                "context § 5-2/nr 3");
        assertReads("Overskriften skal lyde:", Arrays.asList(new Place(Place.Kind.PARAGRAF, "5")),
                "replace § 5/overskrift");
    }

    @Test
    void repeal() {
        assertReads("§ 55 D oppheves.",
                "repeal § 55D");
        assertReads("§§ 4 og 6 oppheves.",
                "repeal § 4",
                "repeal § 6");
        assertReads("§ 1 bokstav b blir oppheva.",
                "repeal § 1/bokstav b");
        assertReads("Kapittel 5 vert oppheva.",
                "repeal kapittel 5");
    }

    @Test
    void repealAndMove() {
        assertReads("§ 5 annet ledd oppheves. Nåværende tredje ledd blir nytt annet ledd.",
                "repeal § 5/ledd 2",
                "renumber § 5/ledd 3 -> § 5/ledd 2");
        assertReads("§ 51 andre til fjerde ledd blir oppheva. Noverande femte ledd blir andre ledd.",
                "repeal § 51/ledd 2",
                "repeal § 51/ledd 3",
                "repeal § 51/ledd 4",
                "renumber § 51/ledd 5 -> § 51/ledd 2");
    }

    @Test
    void renumber() {
        assertReads("Nåværende § 7 blir ny § 8.",
                "renumber § 7 -> § 8");
        assertReads("§ 5 syvende og åttende ledd blir § 5 åttende og nytt niende ledd.",
                "renumber § 5/ledd 7 -> § 5/ledd 8",
                "renumber § 5/ledd 8 -> § 5/ledd 9");
        assertReads("Nåværende § 5-11 andre ledd tredje punktum blir nytt fjerde punktum.",
                "renumber § 5-11/ledd 2/punktum 3 -> § 5-11/ledd 2/punktum 4");
    }

    @Test
    void renumberWithNewText() {
        assertReads("Nåværende § 7 blir § 8 og skal lyde:",
                "renumber § 7 -> § 8",
                "replace § 8");
    }

    /** 'Nytt annet ledd skal lyde:' says nothing of the §: the line before did. */
    @Test
    void contextFromTheLineBefore() {
        assertReads("Nytt annet ledd skal lyde:", Arrays.asList(new Place(Place.Kind.PARAGRAF, "5"), new Place(Place.Kind.LEDD, "1")),
                "insert § 5/ledd 2");
        assertReads("§ 6 skal lyde:", Arrays.asList(new Place(Place.Kind.PARAGRAF, "5"), new Place(Place.Kind.LEDD, "1")),
                "replace § 6");
        assertReads("Nytt annet ledd skal lyde:", Arrays.asList(new Place(Place.Kind.PARAGRAF, "5"), new Place(Place.Kind.OVERSKRIFT, null)),
                "insert § 5/ledd 2");
        assertUnknown("Nytt annet ledd skal lyde:");
    }

    /** What the rules do not know is said to be unknown, never guessed. */
    @Test
    void unknownWord() {
        assertUnknown("§ 5 annet ledd tabellen skal lyde:");
        assertUnknown("Tillegget fastsettes slik:");
        assertUnknown("Endringane i § 79 blir oppheva.");
    }

    /** What the rules do not know is said to be unknown, never guessed. */
    @Test
    void ambiguousPlace() {
        assertUnknown("§§ 3 og 4 første ledd skal lyde:");
        assertUnknown("§ 5 annet og tredje ledd blir fjerde ledd.");
    }

    /** LOV-2000-06-16-41, after a line about § 28. */
    @Test
    void provisionLastInTheLine() {
        List<Place> before = Collections.singletonList(new Place(Place.Kind.PARAGRAF, "4"));
        assertReads("Overskriften og første ledd i § 5 skal lyde:", before, "replace § 5/overskrift", "replace § 5/ledd 1");
        assertReads("Ny bokstav f i § 11 skal lyde:", before, "insert § 11/bokstav f");
        assertReads("Annet ledd i ny § 10-6 skal lyde:", before, "replace § 10-6/ledd 2");
    }

    private static void assertReads(String line, String... expected) {
        assertReads(line, Collections.emptyList(), expected);
    }

    private static void assertReads(String line, List<Place> context, String... expected) {
        Optional<List<Operation>> found = InstructionReader.read(line, context);
        Assertions.assertTrue(found.isPresent(), "Not understood: " + line);
        Assertions.assertEquals(
                Arrays.asList(expected),
                found.get().stream().map(Operation::toString).collect(Collectors.toList()),
                line
        );
    }

    private static void assertUnknown(String line) {
        Assertions.assertEquals(Optional.empty(), InstructionReader.read(line, Collections.emptyList()), line);
    }

    @Test
    void chapterHeadingIsNotTheActTitle() {
        assertReads("I kapittel 2a skal kapitteloverskriften lyde:", "replace kapittel 2a/overskrift");
    }

    /** LOV-1990-06-15-19, LOV-1994-07-15-53, LOV-2008-12-12-105, LOV-1997-02-28-20 */
    @Test
    void titleOfTheProvision() {
        assertReads("§ 2-10 Høyeste engasjement med en enkelt kunde skal lyde:", "replace § 2-10");
        assertReads("§ 5-2 (Tilskudd fra staten) første og andre ledd skal lyde:", "replace § 5-2/ledd 1", "replace § 5-2/ledd 2");
        assertReads("§ 11-1 Særskilte ansettelsesbestemmelser for statlige universiteter og høyskoler tredje og fjerde ledd skal lyde:", "replace § 11-1/ledd 3", "replace § 11-1/ledd 4");
        assertReads("Ny § 5-2 Pålegg og tvangstiltak skal lyde:", "insert § 5-2");
        assertReads("§ 15-10 Fødselsstønad til enslig mor oppheves.", "repeal § 15-10");
        assertReads("Ny § 11 b Handel med terminer skal lyde:", "insert § 11b");
        assertUnknown("§ 2-38. Overgangsregel E annet ledd skal lyde:");
        assertUnknown("§ 26 Tilskotsregel nr. 4 skal lyde:");
        assertUnknown("§ 2-3 Eiendomsmeglerbrev og tittelen eiendomsmegler Overskriften skal lyde:");
        assertReads("§ 5 Første ledd skal lyde:", "replace § 5/ledd 1");
        assertReads("§ 5 Nytt tredje ledd skal lyde:", "insert § 5/ledd 3");
        assertUnknown("§ 20 Paragrafens overskrift skal lyde: kommunenes gjennomføring av loven.");
    }

    /** LOV-1988-06-10-44, LOV-1991-08-30-71, LOV-1996-12-20-106, LOV-2009-04-17-19 */
    @Test
    void numberOrLetterInParentheses() {
        assertReads("§ 2-9 (3) skal lyde:", "replace § 2-9/ledd 3");
        assertReads("§ 4-4 (b) skal lyde:", "replace § 4-4/bokstav b");
        assertReads("§ 4-4 (e) første punktum skal lyde:", "replace § 4-4/bokstav e/punktum 1");
        assertReads("§ 8-1 (2) nytt andre punktum skal lyde:", "insert § 8-1/ledd 2/punktum 2");
        assertReads("§ 7 (2) bokstav b lyde:", "replace § 7/ledd 2/bokstav b");
        assertReads("§ 1-2 (1) nr. 2 skal lyde:", "replace § 1-2/ledd 1/nr 2");
        assertReads("§ 7-1 (i) oppheves.", "repeal § 7-1/bokstav i");
        assertReads("Nåværende § 2-13 (3) blir § 2-13 (5).", "renumber § 2-13/ledd 3 -> § 2-13/ledd 5");
        assertReads("Nåværende § 4-4 bokstav (b), (c), (d) og (e) blir ny (c), (d), (e) og (f).", "renumber § 4-4/bokstav b -> § 4-4/bokstav c", "renumber § 4-4/bokstav c -> § 4-4/bokstav d",
                "renumber § 4-4/bokstav d -> § 4-4/bokstav e", "renumber § 4-4/bokstav e -> § 4-4/bokstav f");
        assertReads("I § 5 erstattes «§ 6 (2)» med «§ 7 (2)».", "replace_words § 5: «§ 6 (2)» -> «§ 7 (2)»");
        assertUnknown("§ 3 (2) første ledd skal lyde:");
        assertUnknown("§ 3 (2) nytt femte ledd skal lyde:");
    }
}
