# K1a · Grammatik und verlustfreie Syntax

Paket-Ausgang `c83cfbade5ac92bfb0befb0c7d07a9118b59927c` auf `codex/compiler-correction`.
Produktbasis `9eca0c4218729e0ebf6970b605eaac4fddbde9f0`.
Audit-Tip `6c979afd3f384b89a8561785b9cd58c6c06d638f`.
Index und Arbeitsbaum waren beim Start sauber. Die Paketbasis unterscheidet
sich von der Produktbasis ausschliesslich durch K0-Bericht und Status.
`build/k1a/audit-identity.log` vergleicht die verwendeten Audit-Dokumente
byteweise mit den Git-Blobs und protokolliert die SHA-256 der beiden
deutschen Handbücher, ihrer Textextrakte und des ili2c-JARs. Das Artefakt
ili2c 5.6.8 hat SHA-256
`db7ae9eaef3dda2d6b6a2dcbb33144d58f8cfd5989beee8fe1e55d8f1b0b9f42`.

## Einzelentscheide

Druckseiten gemäss den gepinnten Originalen vom 13.04.2006 und 24.04.2024.
Die Zuordnung folgt P1 und A2 aus dem Korrekturplan sowie den
C9-Einzelentscheiden. Rohbelege der Reproduktion stehen in den jeweiligen
Audit-Phasenakten und in `build/k1a/before.xml`.

| IDs | Entscheid und massgebliche Probe |
|---|---|
| C2-01 | **BEHOBEN.** 2.3 §§2.7.1, 2.8.11, 2.13 S. 34, 46, 62–63. 2.4 §§3.7.1, 3.8.11, 3.13 S. 43, 59, 80–82. Vergleich, Implikation, Pfad, Attributkonstante und Rollenoperator sind feste Lexer-Tokens. Die Positivformen bleiben parsebar. Zwischenräume, Block- und Zeilenkommentare setzen getrennte Zeichen nicht zu einem Operator zusammen. `n--1` behält in 2.4 zwei Minuszeichen, davon das zweite als Vorzeichen, und den rechten Wert −1. In einem Ausdruck kann `< >Name` aus einem Kleinervergleich und einer Klassenkonstante bestehen. Der feste NEQ wird nur aus `<>` oder `!=` gebildet. |
| C2-02, R-C2-01 | **BEHOBEN.** 2.3 §§2.6.1, 2.8.11 S. 32, 46–47 und 2.4 §§3.6.1, 3.8.11 S. 40, 59–60. Semikolon trennt die Beschränkungen in der Strukturreferenz und in CLASS-, STRUCTURE- und ATTRIBUTE-Typen. Kommaformen werden abgelehnt. Der unbelegte Grammatikzweig ohne Aufrufer ist entfernt. |
| C2-03 | **BEHOBEN.** 2.3 §§2.2.5, 2.7.1 S. 24, 34 und 2.4 §§3.2.5, 3.7.1 S. 28–29, 43. Leere Rollenklammern ergeben Quellfehler. Ohne Klammer publiziert die Kontrolle die Assoziation. Vorhandene Rollen mit Eigenschaften bleiben durch die Modultests abgedeckt. |
| C2-06, C2-14 | **BEHOBEN.** 2.3 §§2.2.8.1–2 S. 25–26 und 2.4 §§3.2.8.1–2 S. 31. `*/` und `/*` nach `!!` bis zum Zeilenende ändern die Blocktiefe nicht. Der Abschluss auf der nächsten Zeile erhält einen zusammenhängenden Trivia-Span und `Next`. Ohne tatsächlichen Abschluss scheitert das Gate. Der Quellenvertrag liefert für ein isoliertes D800 im Kommentar `ILI-SYN-0001` auf genau einer UTF-16-Einheit in Revision 18. Das gültige Supplementärzeichen bleibt erhalten. Frische und wiederverwendende Analyse finden `Neighbour` am gleichen Originalbereich. |
| C2-07 | **BEHOBEN.** 2.3 §2.13 S. 62 und 2.4 §3.13 S. 80 zur Termfaltung. Der innere Knoten von `a OR b OR a` belegt `a OR b` auch in einem Fragment hinter CRLF und Supplementärzeichen. Die gleiche Bereichsbildung gilt für AND und die 2.4-Rechenoperatoren. |
| C2-08 | **BEHOBEN für die Sammlungskante aus C4.5.** Direktes `LIST OF LIST` bzw. `BAG OF BAG` ergibt allein `SOURCE_ERRORS`, ohne die zuvor behauptete Implementierungslücke. Die getrennten Auslöser Exponent und fehlender TEXT-Typ bleiben beim Recovery-Anteil von P1. |
| C2-12, R-C2-02, C4.6-02, C4.6-03 | **BEHOBEN.** 2.3 §§2.12–13 S. 61–64 und 2.4 §§3.12–13 S. 79–84. Falsches `(BASKET)` im Prädikat und eigenständiges `ALL` ergeben Quellfehler am Marker. `DEFINED(THIS)` und `objectCount(ALL)` gelingen. Der 2.4-SET-Kopf bewahrt Name und Filter an ihren vorgesehenen Positionen. `INTERLIS:` und der Name nach `WHERE` werden abgelehnt. Ein eigener Negativfall führt den 2.4-Kopf gegen 2.3. |
| C2-13, R-C2-03 | **BEHOBEN** für die Vollquelle, ursprüngliche Fragmenthypothese **WIDERLEGT/ERLEDIGT**. `UNIQUE a == "x"` und `UNIQUE a,b:` sind Quellfehler ohne `INSPECTION_PATH` oder `INCOMPLETE_SUPPORT`. `UNIQUE a,b` bleibt gültig. Die Pfadproduktion enthält die beiden normfremden Zweige nicht mehr. 2.3 §§2.12–13 S. 61, 63. 2.4 §§3.12–13 S. 79–80, 82. |
| C4.1-01, C4.1-08, R-C4.1-01 | **BEHOBEN.** Falsche Endnamen von Struktur, Modell und benannter Assoziation ergeben `ILI-SYN-0002` auf `Wrong` mit dem Öffnungsnamen als verwandter Quellstelle. Die Syntaxprüfung gilt auch für Topic, Klasse, View und Grafik. Der Editor leitet die Korrektur aus den beiden Originalbereichen ab. 2.3 §§2.5.1–3, 2.7.1 S. 27–30, 34 und 2.4 §§3.5.1–3, 3.7.1 S. 33–37, 43. |
| C4.1-02, R-C4.1-02 | **BEHOBEN.** 2.3 §2.5.3 S. 30 und 2.4 §3.5.3 S. 37 geben Attributabschnitt, Constraints und Parameter in genau dieser Reihenfolge vor. Späte Attribute sowie zusätzliche `ATTRIBUTE`- und `PARAMETER`-Marker werden abgelehnt. Ein geordneter Rumpf, leere Klasse und leere Struktur bleiben zulässig. Der gültige Parameterentwurf aus dem Review ist kein Negativfall. |
| C4.1-07 | **BEHOBEN.** 2.3 §2.8.12.3 S. 51 und 2.4 §3.8.12.3 S. 66 verlangen bei der Linienform einen einfachen Namen der Linienstruktur. `Curve: Seg` mit der passenden Struktur bindet. `Curve: M.Seg` ergibt einen Syntaxfehler am Punkt. Der Builder fordert von einem beschädigten Kontext keinen zweiten Namen an. |
| C4.2-04 | **BEHOBEN.** 2.3 §2.8.5 S. 43 und 2.4 §3.8.5 S. 54 trennen `NUMERIC` und das Grenzpaar. `NUMERIC -7.00..+7.00` wird abgelehnt. Das Intervall ohne Präfix publiziert die Lexeme −7.00 und +7.00 in der geschriebenen Reihenfolge. Abstraktes `NUMERIC` bleibt gültig. |
| C4.5-05, C4.5-06, R-C4.5-05 | **BEHOBEN.** 2.3 §§2.2.7, 2.8.2 S. 25, 39–40 und 2.4 §§3.2.7, 3.8.2 S. 29–31, 49–51. ORDERED/CIRCULAR am Unterbaum sind ungültig. `LOCAL.foo` und `BASKET(foo)` liefern einen Quellfehler am reservierten Wort. `(local(foo,bar),UUIDOID,normal) ORDERED` publiziert fünf Knoten in dieser Reihenfolge mit `ordered=true`. |
| C4.7-01, C4.7-12 | **BEHOBEN.** 2.3 §2.15 S. 67–70 und 2.4 §3.15 S. 89–91. JOIN und UNION benötigen mindestens zwei Basen. Bei fehlendem INSPECTION-Pfad liefert der SDK-Syntaxdienst in STRICT und EDITOR eine Diagnose am originalen Semikolon. Das Gate lehnt ab und `CLASS Next` bleibt per Sprachabfrage erreichbar. Die gültige Variante publiziert den Pfad, dessen Syntaxbereich genau `items` umfasst. |
| C4.7-09, R-C4.7-03 | **BEHOBEN** für die Kurzform in 2.3. §2.15 S. 69–70 verlangt Factor. Die ungetypte Kurzform mit AND wird in 2.3 abgewiesen, der direkte Faktor gelingt. Die behauptete Freigabe in der getypten 2.3-Alternative bleibt **WIDERLEGT/ERLEDIGT**. Für 2.4 bleibt **OFFENE AUSLEGUNG** zwischen Expression (§3.15 S. 88, erlaubt das AND) und Factor (S. 91, würde es sperren). Der vorhandene 2.4-Ausgang bleibt erhalten. |
| C4.8-08 | **BEHOBEN.** 2.4 §3.8.8 S. 57 und §3.2.4 S. 28. `REFSYS "EPSG:2056"` ergibt in 2.4 genau zwei Achsen und den publizierten Code. Eindimensionale Klausel, `Aucun` und `EPSG:-1` sind Quellfehler. 2.3 §2.8.8 S. 45 hat keine solche Klausel. |
| Namensgrenze | **BEREITS BEHOBEN.** 2.3 §2.2.2 S. 23 und 2.4 §3.2.2 S. 27. Je Edition publiziert der Compiler die Domäne aus 255 ASCII-Zeichen. Bei 256 Zeichen umfasst der Primärbereich das vollständige unzulässige Lexem. |

Die 2.3-LIST-/BAG-Produktion verlangt eine Strukturreferenz. 2.4 erlaubt
`AttrType`, darunter `TEXT*7`, und weiterhin Strukturrestriktionen. Die
Kontrolle liest Typ, Listen-/Bag-Art und Länge 7 tatsächlich aus dem Schema.
Die 2.3-Diagnose nutzt genau den Bereich `TEXT*7`. Die ersetzte zweite Versionsprüfung in der Typbindung entfällt. Die Bereinigung schliesst auch die Grammatikseite der skalaren
Phantomrestriktion C4.5-01/R-C4.5-02. Die übrigen Bindungsfragen aus P3
werden hier nicht abgenommen. 2.3 §2.6.1 S. 32 und 2.4 §3.6.1 S. 40.

## A2 und Paketgrenzen

- **C2-11 · OFFENE AUSLEGUNG.** 2.3 §§2.2.1/2.2.3 S. 23–24 und 2.4
  §§3.2.1/3.2.3 S. 27–28 lassen sich als ASCII-Quellrepertoire mit
  Kommentarausnahme lesen. Die Stringproduktion lässt sich auch als eigene
  weitere Zeichenklasse lesen. Die enge Lesart würde `VERSION "😀"`
  abweisen und die maskierte Form zulassen. Die weite akzeptiert beide mit
  demselben Zeichenwert. Das bestehende Verhalten folgt weiterhin der
  zweiten Lesart. Ein isoliertes UTF-16-Surrogat ist unabhängig davon durch
  den Quellvertrag entschieden.
- **C4.2-11 · OFFENE AUSLEGUNG.** Die 2.4-Beispielform
  `NUMERIC .. NUMERIC` auf S. 46 bleibt gegenüber der Typ-Produktion auf
  S. 54 offen. Der Compiler weist die Beispielform am `..` ab und
  publiziert den abstrakten Typ mit alleinstehendem `NUMERIC`.
- **C4.2-12 · BESTEHENDER PROFILENTSCHEID.** Die Auslegung der beiden
  Normstellen zur Nullmantisse bleibt offen. Der Quellenvertrag erlaubt
  sie ausdrücklich. In beiden Editionen liefert `0.0e0..0.1e1` die Werte
  0 und 1. Die Nichtnullmantisse `0.01e1` wird als Typgrenze abgewiesen.
- Die übrigen A2-IDs betreffen Einheiten oder Beschaffenheit fachlicher
  Typen (C4.2-08/-09/-10, R-C4.2-03, C4.5-10, C4.10-07/-08).
  C2-04, C2-05, C2-09 und die Enum-Segmentherkunft C4.5-07/-08/-09 sind
  im Audit anderen Arbeitspaketen bzw. A4 zugeordnet.
- Fehlende Attributtypen vor `END`, der enge Typfehlstellenbereich,
  fehlerhafte TEXT-/Exponent-Eingaben sowie Abstieg und Überlauf bei
  Kardinalität, Textlänge und Achsen sind der Recovery-/Grenzwert-Anteil
  von P1 (C1-02, R-C1-01, R-C1-04, C2-08 Rest, C2-10, C4.2-01,
  C4.5-02, C4.8-10).

## Verträge und Tests

Die Implementierung verwendet die einzige ANTLR-Grammatik und den bestehenden
Syntaxadapter. Der Formatter verwendet die neuen Tokenbereiche direkt und
die END-Korrektur verwendet die Diagnoseorte. Die Grammatikidentität im
Syntaxfingerprint wurde fortgeschrieben. Java-SDK 0.16, Diagnosekatalog
`interlis-diagnostics/v4` und Bridge `interlis.compiler/3.0` behalten ihre
Versionen. Signaturen, definierten Diagnosecodes und Nachrichtenargumente
ändern sich nicht. Der geänderte Code bei END-Namensabweichungen und das
aktualisierte Format-Golden setzen die bereits zugesagte Syntax um.

```sh
export JAVA_HOME="$HOME/.sdkman/candidates/java/25.0.3-tem"
export GRADLE_USER_HOME="$PWD/build/compiler-correction-inputs/gradle-home"
export TMPDIR="$PWD/build/k1a/tmp/"
./gradlew --offline --console=plain --project-cache-dir "$PWD/build/k1a/project-cache" \
  "-Djava.io.tmpdir=$TMPDIR" :interlis-compiler:test :interlis-workspace:test \
  :interlis-lsp:test :interlis-compiler-cli:test :interlis-compiler-cli:installDist
```

Der erste Lauf gegen die unveränderte Produktgrammatik mit
`:interlis-compiler:test --tests '*GrammarContractTest'` endete mit Exit
**1** und 14 fachlichen Fehlschlägen in 16 Fällen. Beide Namensgrenzproben
waren bereits grün. Das ursprüngliche Fragmentpaar zu `<>` wurde auf eine
numerische rechte Seite eingegrenzt. Damit kann der getrennte Text nicht
alternativ als gültige Relation auf eine Klassenkonstante geparst werden.

Der abschliessende Modullauf unter Temurin 25.0.3+9 und Gradle 9.8.1
lieferte Exit **0**. Compiler **929** (26 neue parametrisierte Fälle),
Workspace **31**, LSP **101**, CLI **166**. Insgesamt **1’227** ausgeführt,
0 Fehlschläge, 0 Fehler und 0 Skips. XML und Prozessbelege unter
`build/k1a/junit/`, `build/k1a/verification-candidate.log` und
`build/k1a/verification-final.exit`.

`python3 -B build/k1a/cli-pairs.py` prüfte an der installierten Distribution
mit `check --offline --json` je Edition sieben Prozessaufrufe. Der Treiber
endete mit Exit **0**. Je drei Kontrollen liefen mit CLI-Exit **0**, darunter
die rohe und maskierte Unicode-Version. Die übrigen vier je Edition
lieferten CLI-Exit **1** und `SOURCE_ERRORS`, mit dem jeweiligen Syntaxbereich
`Wrong`, `==`, `;` bzw. `.`. Die END-Diagnose enthält `S` als verwandte
Quellstelle. Beim beschädigten UNIQUE-Kontext ist der durch Recovery
eingesetzte Doppelpunkt kein geschriebener Constraint-Kopf. Damit entfällt
die zuvor irreführende 2.3-Versionsdiagnose auf `a`. INSPECTION und Linienform
können nach dem Syntaxfehler weitere Bindungsdiagnosen liefern. Die
strukturierten Prozessantworten stehen unter `build/k1a/cli/`.

## B1/B2-Guard

`build/k1a/measure.py` verwendet den bestehenden
`tools/verification/model-resolution-benchmark.py` mit dem in K0
verifizierten Darwin-`wait4`-Treiber. Die Vorgängerdistribution stimmt mit
den 14 gesicherten K0-Dateihashes überein. Der Kandidat ist die Distribution
aus dem abschliessenden Modullauf. JAR-Hashes, aufgerufene Befehle und
Eingabedatei-Hashes liegen unter `build/k1a/`. Die B1-/B2-Eingaben sind
bytegleich zu den jeweiligen K0-Eingaben. Beide Editionen verwenden
dasselbe JDK und gleiche VM-Optionen je Launcher. Die drei Launcher
rotieren über drei Vorläufe und zehn gemessene frische Prozesse je Fall.

```sh
K0_RUN_SUFFIX=-final python3 -B build/k1a/measure.py 2.3 B1 B2
K0_RUN_SUFFIX=-final python3 -B build/k1a/measure.py 2.4 B1 B2
python3 -B build/k1a/summarize.py -final
```

Beide Messreihen endeten mit Exit **0**. Alle **120 Messprozesse** und
**36 Vorläufe** lieferten Exit 0, gültige RSS-Werte und null HTTP-Zugriffe.
Das Run-Protokoll bestätigt die Rotation. Zellen zeigen Wall-Median
[Min, Max, p90] in Sekunden, CPU-Median in Sekunden und Peak-RSS in MiB.

| Edition | Fall | Vorgänger | Kandidat | ili2c | Kandidat/Vorgänger | Kandidat/ili2c |
|---|---|---:|---:|---:|---:|---:|
| 2.3 | B1 | 0.264 [0.246, 0.282, 0.272] · 0.544 · 106.1 | 0.267 [0.247, 0.286, 0.269] · 0.552 · 105.8 | 0.120 [0.116, 0.138, 0.123] · 0.226 · 57.6 | 1.009 | 2.215 |
| 2.3 | B2 | 0.309 [0.306, 0.327, 0.323] · 0.643 · 112.1 | 0.313 [0.279, 0.331, 0.325] · 0.635 · 112.4 | 0.124 [0.114, 0.129, 0.128] · 0.229 · 58.6 | 1.012 | 2.517 |
| 2.4 | B1 | 0.262 [0.240, 0.280, 0.272] · 0.542 · 104.7 | 0.259 [0.237, 0.265, 0.265] · 0.535 · 105.5 | 0.117 [0.111, 0.122, 0.121] · 0.216 · 56.8 | 0.988 | 2.221 |
| 2.4 | B2 | 0.308 [0.291, 0.317, 0.315] · 0.632 · 112.0 | 0.310 [0.295, 0.322, 0.317] · 0.634 · 112.9 | 0.125 [0.120, 0.134, 0.133] · 0.236 · 57.5 | 1.007 | 2.472 |

Die 60 Sekunden vor den Reihen ergaben 77,584 % bzw. 78,532 % CPU-Leerlauf.
Die Zeitreihe ist damit informativ. Im ersten gepaarten Lauf vor der
abschliessenden Diagnosekorrektur lagen die Wall-Medianfaktoren zum
Vorgänger bei 0,996 bis 1,007. Im Schlusslauf liegen sie bei 0,988 bis
1,012. Die CPU- und RSS-Differenzen liegen in vergleichbarer Grössenordnung.
Diese Daten ergeben keinen belastbaren Hinweis auf eine Regression.
Die 1,10-Zielgrenze gegenüber ili2c bleibt in allen vier Fällen offen.
Rohwerte und Host-Stichproben stehen in `build/k1a/runs-*-final/runs.jsonl`
und `build/k1a/host-*-final.tsv`.

`Closure.java` aus K0 bestätigt über das öffentliche Schema und die
ili2c-Metamodellsicht in B1 genau `Root@1`. B2 enthält in beiden Editionen
`Base@1`, `Branch@1`, `Leaf@1`, `Root@1` und die vier Kanten
`Root → Branch`, `Root → Leaf`, `Branch → Base`, `Leaf → Base`.
Das Beifangmodell bleibt ausserhalb der Closure. Die separate JDI-Probe
`TraceCli.java` zählt je Distribution und Edition einen Dokumentparse
in B1 und vier in B2. B2 braucht drei lexikalische Modellscans, einen
Repository-Closurelauf und sechs Aufrufe der inneren Resolver-Prepare-Methode.
B1 braucht keinen Modellscan oder Repository-Closurelauf und einen
Prepare-Aufruf. Baseline und Kandidat stimmen bei diesen Zählern überein.
Die Proben endeten mit Exit **0**. Ablauf und Rohlog unter
`build/k1a/guard.sh`, `build/k1a/trace.log` und
`build/k1a/closure-and-trace-final.log`.

Die zuletzt verschärfte Grafik-END-Assertion prüft zusätzlich das
Compile-Gate. Der isolierte Nachlauf mit
`:interlis-compiler:test --tests '*GraphicBindingContractTest.conditionsTargetsAssignmentsAndDependenciesHaveSpecificErrors'`
lieferte Exit **0**, einen Fall, keine Fehler und keine Skips.
Rohbelege unter `build/k1a/graphic-end.{log,exit,xml}`. Der Produktstand und
die übrige Testauswahl entsprechen dem Modullauf.

## Offene Nachweise

Die formale ruhige Leistungsreihe, die breiten externen Konformitätssuites
und die portablen Backends bleiben Integrationsnachweise. Die engen
Normfragen und der abgetrennte P1-Recovery-/Grenzwertumfang sind oben
dokumentiert.

## Reviewverifikation und Abnahme

Das unabhängige Review bewertete den Kandidaten
`b50fa3509adde9e2daddb9cd2dc5322f238bb7ad` mit **PASS**. Es prüfte den
Originalcode, die Normstellen und die vorliegenden Prozess- und JUnit-Belege
statisch. Die anschliessende Verifikation bestätigte die zugehörigen
Audit-Blobs am gepinnten Audit-Tip sowie die Norm-, ili2c- und
Distributionshashes.

| Reviewbefund | Prüfung am Kandidaten |
|---|---|
| Operatoren · C2-01 | `InterlisLexer` und `InterlisParser` lesen die festen Schreibweisen als einzelne Tokens. `fixedOperatorsKeepTheirSpelling` prüft die Zerlegung mit Leerraum und Kommentaren. Die SDK-Probe liest `< >Name` in beiden Editionen als `LT` mit Klassenkonstante und in 2.4 `n--1` als Subtraktion mit dem exakten rechten Wert −1. |
| Kommentare und Originalbereiche · C2-06/-07/-14 | Lexer und `CollectingLexerErrorListener` behandeln Blocktiefe und UTF-16-Diagnose. Die JUnit-Proben bestätigen zusammenhängendes Trivia, den Quellfehler beim offenen Block, den Einheitenbereich des isolierten Surrogats, CRLF-Rekonstruktion, den inneren Ausdrucksbereich und die unveränderte Navigation zu `Neighbour` bei frischer und wiederverwendender Analyse. |
| ENUM · C4.5-05/-06, R-C4.5-05 | `enumTree` und die Tokenklassifikation trennen äussere Modifikatoren und Namen. JUnit bestätigt die Ablehnungen, die SDK-Probe publiziert `local`, `local.foo`, `local.bar`, `UUIDOID` und `INTERLIS1` in dieser Reihenfolge mit `circular=true` in beiden Editionen. |
| Klassen- und Strukturrümpfe · C4.1-02, R-C4.1-02 | `classOrStructureDef` gibt die Abschnittsfolge vor. JUnit bestätigt die Ablehnungen für späte Attribute und wiederholte Marker. Die SDK-Probe publiziert eine Signaturklasse mit Attribut, Constraint und `PARAMETER Size: BOOLEAN; zeta: TEXT;`. Die Syntax führt `Size` und `zeta` als Parameter in Quellreihenfolge. |
| NUMERIC und LIST/BAG · C4.2-04, C2-08 und Sammlungskante aus C4.5 | Grammatik und `SyntaxTreeBuilder.collectionType` trennen begrenzte und abstrakte numerische Typen sowie die Editionsregeln. JUnit verifiziert die publizierten Grenzlexeme, in 2.4 die Sammlungsart mit `TEXT*7`, in 2.3 den Primärbereich `TEXT*7` und bei direkter Verschachtelung ausschliesslich `SOURCE_ERRORS`. |
| SET, UNIQUE und INSPECTION · C2-12/-13, R-C2-02/-03, C4.6-02/-03, C4.7-12 | `constraintHead`, Argumentproduktion und `inspection` bilden die überprüften Formen ab. JUnit und CLI bestätigen die Ablehnungen und Originalbereiche sowie das navigierbare Nachbarsymbol nach unvollständiger INSPECTION. Die SDK-Probe liest in 2.4 `Marked`, den Basketmarker, `flag` als Filter und den separaten Aufruf `INTERLIS.objectCount(ALL)>=0` und bestätigt die Versionsablehnung in 2.3. |
| END-Namen · C4.1-01/-08, R-C4.1-01 | `SyntaxTreeBuilder.endName` nutzt die beiden geschriebenen Tokens. Die früheren semantischen Namensvergleiche sind entfernt. JUnit und CLI prüfen Modell, Struktur, Assoziation und Grafik. Die SDK-Probe prüft zusätzlich Topic, Klasse und View in STRICT und EDITOR samt Originalbereichen, Rekonstruktion, revisionsgebundener Editor-Korrektur und erfolgreicher Kompilierung der korrigierten Modelle. |
| Koordinaten · C4.8-08 | Koordinatenproduktion und `SyntaxTreeBuilder.coordinateType` prüfen Achszahl und EPSG-Schreibweise. JUnit deckt zwei Achsen und die Negativformen ab. Die SDK-Probe publiziert in 2.4 auch drei Achsen mit `EPSG:2056`. In 2.3 zeigt `ILI-SYN-0006` auf das Token `REFSYS`. |
| Weitere Paketproben · C2-02/-03, R-C2-01, C4.1-07, C4.7-01 und Namensgrenze | Der JUnit-Nachlauf bestätigt Semikolonlisten in allen vier Produktionen, Rollen ohne leere Klammern, den einfachen Linienstrukturnamen, die Mindestzahl der JOIN-/UNION-Basen und den vollständigen Quellbereich des 256 Zeichen langen Namens. |
| Offene Auslegungen und Grenzen | Die SDK-Probe bestätigt für C2-11 den gleichen Modellversionswert U+1F600 bei roher und maskierter Schreibweise und für C4.2-11/-12 die oben dokumentierten numerischen Ergebnisse. Der JUnit-Nachlauf bestätigt die Editionsgrenze der 2.3-Kurzform und das bestehende 2.4-Verhalten bei C4.7-09. Die übrigen Recovery-/Grenzwertfälle bleiben ausserhalb von K1a. |

```sh
sh build/k1a/gradle.sh :interlis-compiler:test --tests '*GrammarContractTest' \
  --tests '*GraphicBindingContractTest.conditionsTargetsAssignmentsAndDependenciesHaveSpecificErrors'
"$JAVA_HOME/bin/java" -cp 'interlis-compiler-cli/build/install/interlis-compiler/lib/*' \
  build/k1a/verify/ReviewProbe.java
```

Beide Aufrufe lieferten mit Temurin 25.0.3+9 Exit **0**. Der JUnit-Nachlauf
enthält **27** Fälle ohne Fehler und Skips. Logs, XML und der SDK-Treiber
liegen unter `build/k1a/verify/`. Der archivierte Modullauf umfasst weiterhin
1’227 Fälle ohne Fehler und Skips. `verification-final.log` enthält den
vollständigen erfolgreichen `verification-candidate.log` und einen
angehängten `BUILD FAILED`-Abschnitt. `modules-final.exit` ist **1** und sein
Log nennt den Fehlfall zur 2.3-Linienform. Für die Abnahme zählen der
separate erfolgreiche Modullauf und die konkreten Nachläufe am Reviewstand.
Der aktuelle Nachlauf enthält auch den zuvor fehlgeschlagenen Fall.
Die ursprünglichen Belege bleiben erhalten.

Die Rohdaten bestätigen den B1/B2-Guard mit 120 Messprozessen und 36
Vorläufen, rotierter Reihenfolge, null HTTP-Zugriffen und unveränderten
Parse- und Resolverzahlen. Die CPU-Leerlaufwerte begrenzen die Aussagekraft
der Zeitmessung wie oben beschrieben. Der Paketvergleich liefert keinen
belastbaren Regressionshinweis.

Produkt- und Testquellen entsprechen dem unabhängig geprüften Commit.
`git diff --check` ist erfolgreich. Der Abschlussbeleg ist die einzige
Änderung im Arbeitsbaum. Der Index ist sauber. Der Abschlusscommit liegt
beim Runner.

ACCEPT

## Runner-Abnahme

Unabhängig geprüft: `b50fa3509adde9e2daddb9cd2dc5322f238bb7ad`. OpenCode: PASS. Angeforderte Modelle erfolgreicher CLI-Aufrufe: gpt-6.2-sol (xhigh), deepseek/deepseek-flash (Provider-Standard), gpt-6.2-sol (high)
