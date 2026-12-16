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
- [ ] Lese lover fra Norsk Lovtidend
- [ ] Konsolidere lover fra Norsk Lovtidend
- [ ] Lov-sammenligner. Hente konsolidert fra Lovdata (privat formål) og sjekke mot konsolidert fra kode.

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

