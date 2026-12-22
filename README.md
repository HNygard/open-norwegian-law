See also https://github.com/HNygard/norsk-lovtidend. That repo contains the data that is basis for Norwegian Law.

Deploying this app/API to https://open-norwegian-law.herokuapp.com/.

# Development


- Example application URL:
  http://localhost:8090/law-reference?lawRef=Offentleglova%20%C2%A72%20f%C3%B8rste%20ledd%20bokstav%20c

Running as JAR locally (same as heroku):

    mvn install
    java -jar target/norway-law-java-1.0-SNAPSHOT.jar

# Reading amendments

Package `no.law.amendment`. `InstructionReader` reads one instruction in an amending law:

| Instruction | Gives |
|---|---|
| § 5 annet og nytt tredje ledd skal lyde: | `replace § 5/ledd 2`, `insert § 5/ledd 3` |
| § 5 annet ledd oppheves. Nåværende tredje ledd blir nytt annet ledd. | `repeal § 5/ledd 2`, `renumber § 5/ledd 3 -> § 5/ledd 2` |
| I § 5 skal ordet «helserådet» erstattes med «styret». | `replace_words § 5: «helserådet» -> «styret»` |

Rules only. A line with a word or a combination the rules do not know gives nothing; it is never guessed.

`AnnouncementReader` reads a whole announcement, as https://github.com/HNygard/norsk-lovtidend has the pages
(`cache/<year>/LTI-lov/*.html`): for each change which law, which place, the new text and when it comes into force.

    AnnouncementReader.read(LawPage.read(html), "LOV-1999-12-10-83", Collections.emptyMap())

What looks like an instruction but is not fully understood, or whose text does not fit its places, is in
`announcement.unknown` with the reason.

# Consolidated laws

`Consolidator` puts the changes into the law as it was announced. `Consolidate` does it from a copy of norsk-lovtidend:

    mvn compile dependency:build-classpath -Dmdep.outputFile=target/classpath
    java -cp target/classes:$(cat target/classpath) no.law.amendment.Consolidate ../norsk-lovtidend/cache LOV-2001-01-05-1 [2008-12-31]

- The text is the law as adopted, up to the day given. Each change says when it came into force: a date, `Kongen`
  (decided later by the King), or null when the announcement says more than the rules read.
- A change that does not fit is left out, with the reason, and the law says `IKKE FULLSTENDIG`. Its § is marked `usikker`.
- Not official texts. Not read: corrections, laws announced before the pages in norsk-lovtidend begin, and
  decisions by the King on when a law comes into force.

Licence: the source pages are from https://github.com/HNygard/norsk-lovtidend, which quotes Lovdata
(2020-02-11): "Kunngjøringene i Norsk Lovtidend er offentlige dokumenter som kan benyttes fritt. Dette i
motsetning til Lovdatas ajourførte regelverk." The consolidated texts in `konsolidert/` are our own derivative
work from those free announcements, produced by this repo's code. We do not fetch or compare with Lovdata's
consolidated laws.

Where to see it: `Consolidate` prints one consolidated law to standard output. To consolidate every law and
keep the result in the repo, run:

    tools/consolidate-all.sh

This builds the code, reads the norsk-lovtidend copy at `../norsk-lovtidend/cache` (clone it from
https://github.com/HNygard/norsk-lovtidend; about 250 MB, not committed), and writes one file per law plus a
`SUMMARY.md` to `konsolidert/`. Laws are partitioned by the year they were made. Amending laws (laws whose only
content is changes to other laws, detected by `AnnouncementReader.newLaw`) go to `konsolidert/endringslover/<year>/`;
all other laws go to `konsolidert/<year>/`. This keeps git diffs in the year folders focused on real laws.
The output is deterministic (same input = same bytes) and committed, so git
diffs show how the consolidation changes as the code improves. Run it by hand when the consolidation code has
changed; a missed run is picked up by the next. A full run takes about 4 minutes.

Each law file starts with a header: "Egen konsolidering fra Norsk Lovtidend, ikke offisiell", the law id, when
it was announced, the latest change applied, and which amending laws were put in. Then the law text, with
`IKKE FULLSTENDIG` and the reasons for changes left out first, and `[usikker: ...]` on the §§ they concern.
`mvn compile` is enough; `mvn package` stops on four old tests (see "Kjente hull" below).

# Heroku

Setup:

    heroku login
    heroku git:remote -a open-norwegian-law

Deploying:

    git push heroku master

# TODO

- [x] Lese lovreferanse
- [x] Lese paragraf
- [x] Lese ledd
- [x] Lese punktum fra ledd
- [ ] Lese bokstav fra ledd
- [x] Lese lover fra Norsk Lovtidend
- [ ] Konsolidere lover fra Norsk Lovtidend (delvis, se «Kjente hull» under)
- [ ] Lov-sammenligner. Hente konsolidert fra Lovdata (privat formål) og sjekke mot konsolidert fra kode.

## Kjente hull

Tall fra siste kjøring over alle lovene i norsk-lovtidend (se `konsolidert/SUMMARY.md`):

- 4 762 lover er konsolidert; 801 av dem er endret eller opphevet etter at de ble kunngjort.
- 22 550 endringer er satt inn, 7 812 er utelatt med grunn.
- Av de 801 med endringer er 173 fullstendige: alle endringene vi fant, er satt inn. De andre 628 er merket `IKKE FULLSTENDIG`.

Hull:

- Sidene for 2023 mangler nesten helt i norsk-lovtidend (6 lover, mot rundt 240 andre år). Endringer fra 2023 er ikke med.
- En endringslov som mangler i kopien, blir ikke oppdaget. «Fullstendig» betyr derfor bare at alle endringene vi
  fant, er satt inn.
- Ikke håndtert: rettelser, Kongens senere vedtak om ikrafttredelse (endringen står med `Kongen`, uten dato), og
  tekst som flyttes mellom paragrafer.
- Fire gamle tester feiler på master, fra før konsolideringen: `NorwegianLawTextName_to_LawIdTest.lawName` og
  `.lawDate`, `NorwegianText_to_LawReferenceTest.refTest` og `LawReferenceFinderTest.lovReferanse`. Oppslag på
  «offentleglova» gir loven fra 1970 (LOV-1970-06-19-69), ikke LOV-2006-05-19-16. Kortnavnet i
  `laws/2006/2006-05-19-16.json` ble endret til «offentleglova, offl», og `Law` bruker navnet helt, uten å dele på komma.
- Lovene under «Aktuelle lover for ajourføring først»:

| Lov | Satt inn | Utelatt |
|---|---:|---:|
| LOV-2002-06-28-57 valgloven | 154 | 20 |
| LOV-2001-06-15-53 pasientskadeloven | 60 | 1: LOV-2008-05-09-33 er oppført som endring, men ingen endring ble lest |
| LOV-2001-06-15-59 stiftelsesloven | 30 | 21 |
| LOV-2001-06-15-70 inndelingslova | 49 | 5 |
| LOV-2001-06-15-75 dyrehelsepersonelloven | 15 | 4 |
| LOV-2001-06-15-81 lov om elektronisk signatur | 11 | 5 |
| LOV-2002-06-21-34 forbrukerkjøpsloven | 16 | 1: LOV-2024-06-14-32 endrer § 61 a, som ikke finnes i teksten vi har |
| LOV-2007-12-14-116 lov om studentsamskipnader | 20 | 4 |

Hvorfor endringer er utelatt (grunnen står i utskriften, her samlet):

| Grunn | Antall |
|---|---:|
| Paragrafen eller kapitlet finnes ikke i teksten (`no § 5-2`, `several § 5-2`) | 1 961 |
| Leddet, punktumet eller nummeret finnes ikke (`§ 5 has no ledd 3`) | 1 633 |
| Instruksjonen ble lest, men ikke forstått (`not understood`) | 1 186 |
| Loven er oppført som endret, men ingen endring ble lest (`listed as changed, but no change was read`) | 735 |
| Tekst mellom leddene i paragrafen (`has text between its ledd`) | 621 |
| Nummereringen stemmer ikke etter omnummerering (`ledd 3 became 2, not 1`) | 455 |
| Antall steder og antall tekster stemmer ikke (`2 places, 3 texts`) | 425 |
| Lister i paragrafen eller punktumet | 301 |
| Stedet finnes allerede (`there is a § 5 already`) | 190 |
| Annet | 305 |

# TODO - Ajourføring

Kritierie:
- [X] Lov etter 2000
- [X] Har endringslover

Aktuelle lover for ajourføring først:
- LOV-2002-06-28-57 - Lov om valg til fylkesting og kommunestyrer (valgloven)
- LOV-2001-06-15-53 - Lov om erstatning ved pasientskader mv. (pasientskadeloven)
- LOV-2001-06-15-59 - Lov om stiftelser (stiftelsesloven)
- LOV-2001-06-15-70 - Lov om fastsetjing og endring av kommune- og fylkesgrenser (inndelingslova)
- LOV-2001-06-15-75 - Lov om veterinærer og annet dyrehelsepersonell
- LOV-2001-06-15-81 - Lov om elektronisk signatur
- LOV-2002-06-21-34 - Lov om forbrukerkjøp (forbrukerkjøpsloven)
- LOV-2007-12-14-116 Lov om studentsamskipnader

