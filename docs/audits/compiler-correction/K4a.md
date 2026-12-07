# K4a · Typrelationen, Restriktionen und Verengung

Der Kandidat behebt die Typrelationen für Ausrichtungen, Gefässe und
eingeschränkte CLASS-/STRUCTURE-Werte, bindet Inline-Enums bei
Collection-Erweiterungen und prüft NAME-/URI-Konstanten im Zielkontext.

| Stand | SHA |
|---|---|
| Produktbasis | `9eca0c4218729e0ebf6970b605eaac4fddbde9f0` |
| Audit-Tip | `6c979afd3f384b89a8561785b9cd58c6c06d638f` |
| Paket-Ausgang | `ee0f88620f2914531beea7949242dcf5922afc8f` |
| Geprüfter Kandidat | `1b5ae17c27f39323ada1e197a8aa98c16865c930` |

Der Index war leer und der Arbeitsbaum zu Beginn sauber auf
`codex/compiler-correction`. Korrekturplan und C9-Einzelentscheide im
gepinnten Verzeichnis stimmen bytegleich mit dem Audit-Commit überein.
Die SHA-256 der deutschen Norm-PDFs 2.3 und 2.4 sowie von ili2c 5.6.8
stimmen mit K0 überein. Das Referenz-JAR hat den SHA-256
`db7ae9eaef3dda2d6b6a2dcbb33144d58f8cfd5989beee8fe1e55d8f1b0b9f42`.
[K0](K0.md) · [Auditplan](../../../build/compiler-correction-reference/docs/audits/compiler-final/KORREKTURPLAN.md) · [C9-Einzelentscheide](../../../build/compiler-correction-reference/docs/audits/compiler-final/C9/evidence/final/einzelentscheide.md)

## Einzelentscheide

| ID | Entscheid und fachlicher Nachweis |
|---|---|
| C4.2-02, R-C4.2-01 | **BEHOBEN.** In beiden Editionen erlauben `canExtend` und `canAssign` zwei unabhängig deklarierte Typen derselben Ausrichtungs- oder Gefässart. Die Tests prüfen HALIGNMENT, VALIGNMENT, BLACKBOX XML und BLACKBOX BINARY je in beiden Richtungen gegen die andere Variante. Gleichartige Typen gelingen bei direktem `EXTENDS`, Attributzuweisung und Funktionsargument. Ein Variantenwechsel ergibt an jedem Ort `SOURCE_ERRORS`. `TypeCompatibility` besitzt die Regel. Die EXISTENCE-Prüfung verwendet für diese gleichen Regeln ihren bestehenden Zuweisungspfad. 2.3 §§2.8, 2.8.4, 2.8.10 S. 37, 41, 46 und 2.4 §§3.8, 3.8.4, 3.8.10 S. 46–47, 51–52, 59. [C4.2-SDK-Gegenprobe](../../../build/compiler-correction-reference/docs/audits/compiler-final/C4.2/evidence/final/zuweisung.log) |
| C4.2-03 | **BEHOBEN.** `STRUCTURE RESTRICTION (A)` kann zu `STRUCTURE RESTRICTION (B)` verengt werden, wenn B von A erbt. Die direkte Erweiterung derselben Basis zu `CLASS RESTRICTION (B)` ergibt `SOURCE_ERRORS` und `canExtend` liefert `DISALLOWED`. Eine freie STRUCTURE-Basis erlaubt diese CLASS-Erweiterung. Der Klassenwert `>B` bleibt der eingeschränkten STRUCTURE zuweisbar und als Funktionsargument gültig. `>C` mit sachfremder Klasse und `>S` mit sachfremder Struktur liefern Quellfehler. Die gemeinsame Erweiterungsrelation prüft die Typart vor der Zuweisungsprüfung. 2.3 §2.8.11 S. 46 und 2.4 §3.8.11 S. 59–60. [C4.2-Originalseite](../../../build/compiler-correction-reference/docs/audits/compiler-final/C4.2/evidence/final/2.3-s46.png) |
| C4.2-06 | **BEHOBEN.** Bei Attributüberschreibung und Funktionsargument binden `"Alexis"`, `"mailto:editor@example.org"` und `"https://example.org/a"` als NAME bzw. URI. Der SDK-Ausdruck liefert den dekodierten Wert, die genaue Länge und das Originallexem über seinen Quellbereich. Die SDK-Relation zum Zieltyp ist `ALLOWED`. `"2 Alex"`, `"CLASS"`, relativer URI-Text und `%zz` ergeben `SOURCE_ERRORS` mit `ILI-SEM-0005`. Ein Ausdruck vom Typ TEXT bleibt einem NAME-/URI-Ziel unzuweisbar. Die Kontrolle `TEXT*6` nimmt `"Alexis"` an und weist `"TooLong"` ab. Compiler und Validator verwenden dieselbe bislang im Validator liegende lexikalische Regel für NAME und URI. 2.3 §§2.2.2, 2.6.1, 2.8.1 S. 23, 31–32, 38 und 2.4 §§3.2.2, 3.6.1, 3.8.1 S. 27, 39–40, 48. Die vier archivierten ungültigen Literale akzeptiert ili2c weiterhin. [C4.2-Schemawerte](../../../build/compiler-correction-reference/docs/audits/compiler-final/C4.2/evidence/final/schema.log) |
| C4.5-01, R-C4.5-02 | **BEREITS BEHOBEN** durch die K1a-Grammatik. Fremde Restriktionen nach numerischem Intervall, BOOL oder Enum sowie die zweite Referenzrestriktion geben am unmittelbaren Vorgänger und am Kandidaten `SOURCE_ERRORS`. Auch eine falsche Art am Referenzziel scheitert. Die gültige Strukturkontrolle bewahrt `Part` und die zulässige Wurzel `Detail` in beiden Editionen. In 2.4 publiziert die BOOL-Kontrolle `LIST[0..3] of BOOLEAN`. Die einfache Referenzrestriktion publiziert `LIST[0..3] of REF(Target)` mit `Child` als einziger erlaubter Wurzel. Die bestehende Bindung in `StructureBindings` genügt für diese Fälle. 2.3 §§2.6.1, 2.6.3–4 S. 32–33 und 2.4 §§3.6.1, 3.6.3–4 S. 40–42. [C4.5-Gegenproben](../../../build/compiler-correction-reference/docs/audits/compiler-final/C4.5/evidence/final/sdk-review.log) |
| C4.5-03 | **BEHOBEN** in 2.4. `TypeBindings` übergibt der vorhandenen Enum-Zusammenführung den effektiven Basiselementtyp. LIST und BAG behalten ihre Art und `1..3`. Das Kind erhält die Knoten `sun, sun.pale, sun.dark, moon` in dieser Reihenfolge, mit `ORDERED` und einer Kante zum Enum der Basis. Die drei Blätter sind `sun.pale, sun.dark, moon`. `canExtend` und `canAssign` zum Basistyp sind `ALLOWED`. Das Funktionsargument gelingt auch über den benannten Basiselementtyp. Ein unabhängiges Enum mit gleichen Namen, eine BOOL-Basis und ein neues Geschwisterelement `star` in der geschlossenen Liste führen in den jeweiligen Deklarations- oder Aufrufproben zu `SOURCE_ERRORS`. Der geschlossene Fall meldet `ENUM_FINAL`. 2.3 bleibt für skalare Elemente gesperrt. 2.3 §2.6.1 S. 32 und 2.4 §§3.6.1, 3.8.2 S. 40, 49–51. [Effektive Referenzblätter](../../../build/compiler-correction-reference/docs/audits/compiler-final/C4.5/evidence/final/referenz.log) |
| R-C4.5-04 | **BEHOBEN für die K4a-Elementproben.** Native Tests sichern den vollständigen Enum-Baum, die Variantenrelationen und die Fremdrestriktion auf der gültigen und der fehlerhaften Seite. Die ursprüngliche SDK-Probe bestätigt Typart und Wurzeln am gebauten Kandidaten. Die verbleibenden Pfad-/Diagnosefälle der P3-Testlücke liegen ausserhalb K4a. [P5-Auditprobe](../../../build/compiler-correction-reference/docs/audits/compiler-final/C4.5/evidence/final/p5.log) |

### A2 und Paketgrenzen

- **C4.2-09 · OFFENE AUSLEGUNG.** 2.3 §2.8 S. 37 nennt fehlende
  Textlänge als Beispiel für Abstraktheit. §2.8.1 S. 38 und die
  entsprechende 2.4-Regel S. 48 beschreiben TEXT ohne Länge ausdrücklich
  als unbegrenzt. Die enge Lesart sperrt die konkrete Deklaration, die
  spezielle Textregel lässt sie zu. Beide archivierten Deklarationen liefen
  in beiden Editionen mit Exit 0. Das Produkt folgt der speziellen Textregel.
- **C4.2-10 · OFFENE AUSLEGUNG.** In 2.3 §2.8.6 S. 43 ergeben zwei
  optionale Gruppen formal eine leere Form. Die weite Lesart würde
  `D EXTENDS Base = ;` als Wiederholung des Basisformats behandeln.
  Die enge verlangt eine ausgeschriebene Typform. `format-leer` und
  `format-leer-geerbt` bleiben in der Produktauslegung Quellfehler.
  Die 2.4-Produktion §3.8.6 S. 54 beschreibt vollständige Alternativen.
- **C4.5-10 · OFFENE AUSLEGUNG.** 2.3 §2.8.2 S. 40 und 2.4 §3.8.2
  S. 51 verbieten die Erweiterung einer bereits zirkulären Basis.
  Für die erstmalige Einführung von CIRCULAR auf einer offenen
  ungeordneten Basis stehen die Zulassung mit neuem Zirkularitätsflag
  und das bestehende Produkturteil `ENUM_ORDER` gegenüber. Die
  archivierte Probe liefert in beiden Editionen Produkt 1, ili2c 0.
- Die restlichen P3-IDs `C2-04`, `C4.2-05`, `C4.3-05`,
  `C4.5-04`, `R-C4.5-03` und `C4.6-01` erfassen Feldpflicht,
  Kardinalitätsauslassung, OTHERS, Duplikatdiagnose und Prozentgrenzen.
  Sie liegen ausserhalb der K4a-Typrelationen. Für die übrigen
  Zahlen-/Einheitenfragen aus A2 gilt deren Zuordnung in K0.

Die Sprachsemantik-Dokumentation beschreibt die gemeinsamen Entscheidungen.
Java-SDK 0.17, Diagnosekatalog v4 und Bridge 3.0 gelten weiterhin.
Die Korrekturen setzen bestehende Sprach- und Typverträge um. Die
öffentlichen Signaturen und die Form der Diagnose- und Wire-Daten bleiben
gleich. Die gemeinsame Textregel liegt im qualifiziert exportierten
Modellpaket für Compiler und Validator.

## Ausgeführte Prüfungen

JDK Temurin 25.0.3+9 und Gradle 9.8.1. `sh build/k4a/gradle.sh` ruft
`./gradlew --offline --console=plain` mit dem vorbereiteten lokalen
Gradle-Home und dem Paket-Projektcache auf. Die Vorab-Distribution
`build/k4a/baseline` wurde vor Produktänderungen gebaut.
Die gemessene Kandidatendistribution liegt unter `build/k4a/final-dist`.

| Befehl nach dem Wrapper-Präfix bzw. lokaler Aufruf | Exit und Ergebnis |
|---|---|
| `:interlis-compiler-cli:installDist` am Paket-Ausgang | 0. Vorab-Distribution gesichert. `baseline-build.log` |
| `:interlis-compiler:test --tests '*TypeSpecializationContractTest' --tests '*TextLiteralContractTest'` vor Produktänderungen | 1. 23 Fälle, 16 gezielte Fehlschläge, 0 Fehler und Skips. 8 Variantenpaare fielen auf `DISALLOWED`, 2 CLASS-Wechsel auf `ALLOWED`, 2 Inline-Sammlungen auf `ENUM_BASE` und 4 gültige NAME-/URI-Konstanten auf Typfehler. `red.log`, `red-xml/` |
| Dieselbe Selektion plus `:interlis-validation:test --tests '*ScalarRuleTest' :interlis-compiler-cli:installDist` nach der Korrektur | 0. 23 Compiler- und 7 Validatorfälle, je 0 Fehler, Fehlschläge und Skips. `targeted.log` |
| `:interlis-compiler:test :interlis-model:test` | 0. 981 Compiler- und 26 Modellfälle, je 0 Fehler, Fehlschläge und Skips. Dieser Lauf liegt vor der Entfernung der doppelten EXISTENCE-Variantenprüfung. `modules.log` |
| `:interlis-compiler:test` mit `--tests` für `TypeSpecializationContractTest`, `TextLiteralContractTest`, `ExistenceValueFamiliesContractTest`, `StructureValueContractTest`, `SharedExtensionContractTest`, `EnumAndOperatorContractTest` und `LanguageSurfaceContractTest`, dazu `:interlis-compiler-cli:installDist` | 0. 73 Fälle, 0 Fehler, Fehlschläge und Skips am finalen Produktcode. `final-tests.log`, `final-test-xml/` |
| Einzelaufrufe `:interlis-compiler:test --tests '*TextLiteralContractTest'` und `:interlis-compiler:test --tests '*TypeSpecializationContractTest'` nach Ergänzung der letzten Tests | Je 0. 12 Text- und 14 Spezialisierungsfälle, je 0 Fehler, Fehlschläge und Skips. Frische und wiederverwendende Analyse stimmen beim Editieren von `"Alexis"` über `"2 Alex"` zu `"Helene"` bei Diagnosen, Typ und Quellrevision überein. Funktionsargumente prüfen zusätzlich Inline-Enum-Erweiterungen über benannte Basiselemente. `text-edits.log`, `enum-arguments.log` |
| `python3 -B build/k4a/archived-probes.py` | 0. 32 Quellen, je ein CLI-Aufruf für Vorgänger, Kandidat und ili2c. Beide 2.4-Inline-Overrides wechseln von 1 auf 0 und stimmen mit der Referenz überein. Die zugehörigen 2.3-Fälle bleiben Quellfehler. `archived-probes.log` |
| `javac -cp 'build/k4a/final-dist/lib/*' -d build/k4a/sdk-classes build/k4a/{SchemaCheck,SchemaProbe}.java`, dann `java -cp 'build/k4a/sdk-classes:build/k4a/final-dist/lib/*' SchemaCheck` mit den archivierten positiven BOOL-, Referenz-, LIST- und BAG-Quellen | 0. Vier Schemas mit den oben genannten Elementen, Wurzeln und Erweiterungsrelationen. `sdk-controls.log` |

Ein Zwischenlauf schlug fehl, weil der erste Ansatz einen bereits definierten
TEXT-Deskriptor ersetzen wollte und weil der erste FINAL-Test nur einen
erlaubten Unterbaum unter einem vorhandenen Blatt ergänzte. Der Kandidat
bindet einen passenden Literaltyp über die bestehende Ausdrucksvervollständigung.
Der FINAL-Test fügt ein Geschwisterelement in die geschlossene Ebene ein.
Der Zwischenlauf liegt in `build/k4a/first.log`.

## B1/B2-Performanceguard

`python3 -B build/k4a/measure.py 2.3 B1 B2` lief mit Exit 0 über den
Projektbenchmark und den geprüften Darwin-`wait4`-Timer aus K0. Dieselben
Eingabedateien und JDK-Optionen galten für alle Launcher. Je Fall und
Launcher liefen drei Vorläufe und zehn gemessene frische Prozesse. Die
Launcher-Reihenfolge rotierte über alle drei Programme. Alle 78 Prozesse
lieferten Exit 0 und erzeugten null HTTP-Anfragen. Der Host hatte vor
der Reihe über 60 Sekunden **74,125 % CPU-Leerlauf**. Die Zeitreihe ist
damit informativ. Beide Fälle verwenden lokale Dateien. Die Hashes
der Eingaben und Distributions-JARs stehen in
`build/k4a/benchmark-inputs.sha256` und
`build/k4a/distributions.sha256`. Rohdaten liegen in `build/k4a/runs-2.3/runs.jsonl`,
die Hostmessung und der Runner-Exit in `build/k4a/host-2.3.tsv`
und `build/k4a/measure.log`.

| Fall | Launcher | Median s | Min–Max s | p90 s | CPU-Median s | Peak-RSS MiB |
|---|---|---:|---:|---:|---:|---:|
| B1 | Vorgänger | 0,273 | 0,263–0,291 | 0,289 | 0,569 | 104,9 |
| B1 | Kandidat | 0,268 | 0,256–0,283 | 0,269 | 0,552 | 104,4 |
| B1 | ili2c | 0,123 | 0,121–0,132 | 0,130 | 0,234 | 57,1 |
| B2 | Vorgänger | 0,320 | 0,306–0,346 | 0,326 | 0,657 | 112,1 |
| B2 | Kandidat | 0,316 | 0,308–0,336 | 0,325 | 0,643 | 112,4 |
| B2 | ili2c | 0,127 | 0,122–0,133 | 0,129 | 0,241 | 58,2 |

Die Kandidatenmediane liegen beim 0,98- bzw. 0,99-Fachen des Vorgängers.
Gegen ili2c liegen B1 und B2 bei rund 2,18× bzw. 2,49×. Das Gesamtziel
≤ 1,10 bleibt offen.

`sh build/k4a/closure-and-traces.sh` lieferte Exit 0. Die SDK-/ili2c-
Kontrolle sah `Root@1` in B1. B2 enthält `Base@1`, `Branch@1`,
`Leaf@1` und `Root@1` mit vier Kanten `Root → Branch`,
`Root → Leaf`, `Branch → Base` und `Leaf → Base`. Die separaten
CLI-Traces messen bei beiden Produktständen in B1 einen Parse und eine
Resolvervorbereitung. B2 misst vier Parses, drei Header-Scans, sechs
Resolvervorbereitungen und einen Repository-Closure-Aufruf. Die
überladenen Einstiege zeigen denselben Aufruf auf zwei Ebenen.
Beleg in `build/k4a/closure-and-traces.log`.

## Abnahme nach unabhängigem Review

Das vom Runner übergebene Review lautet **PASS** für den oben genannten
Kandidaten. Branch, leerer Index und sauberer Arbeitsbaum wurden vor der
Verifikation geprüft. Die einschlägigen Auditakten stimmen bytegleich mit
dem Audit-Tip überein. Die SHA-256 der Norm-PDFs, des Referenz-JARs und aller
JARs beider Distributionen stimmen mit den gesicherten Werten überein.

| Reviewbefund | Verifikation am Kandidaten |
|---|---|
| C4.2-02, R-C4.2-01 | `TypeCompatibility.assign` vergleicht die jeweilige Variante und `extend` nutzt dieselbe Regel. Die acht Variantenfälle im JUnit-Beleg prüfen Erweiterung, Zuweisung und Argumente. Zusätzlich ausgeführte EXISTENCE-Gegenproben mit unabhängig deklarierten Typen bestätigen dieselbe Entscheidung vor und nach dem Entfernen der Sonderzweige in `ConstraintBindings`. |
| C4.2-03 | Die Normstelle in 2.3 §2.8.11 und 2.4 §3.8.11 bestätigt die Sperre im Erweiterungspfad. Die beiden JUnit-Fälle bestätigen die Ablehnung der direkten Erweiterung, die zulässige CLASS-Erweiterung einer freien STRUCTURE und das zulässige Argument `>B` bei passender Restriktionsmenge. |
| C4.2-06 | `ExpressionBindings` übernimmt die Länge des ursprünglichen Literals. `TypeCompatibility.assign` prüft die Zielgrenze. `validName` und `validUri` entsprechen den bisherigen Validatorregeln. Der Abgleich mit den Normtabellen ergibt 154 reservierte Wörter in 2.3 und 168 in 2.4. Die Längenprobe des Reviews wurde an die Sprachsyntax angepasst, wie unten beschrieben. |
| C4.5-01, R-C4.5-02 | Die Grammatik bindet `RESTRICTION` an die dafür vorgesehenen Typformen. Die archivierten Skalar- und doppelten Referenzzusätze ergeben bei beiden Distributionen `SOURCE_ERRORS`. Die SDK-Kontrollen bestätigen BOOLEAN als Elementtyp und `Child` als einzige erlaubte Referenzwurzel. |
| C4.5-03 | `TypeBindings` gibt den effektiven Basiselementtyp an die bestehende Enum-Zusammenführung. LIST und BAG sind durch die nativen Fälle und die archivierte SDK-Ausgabe abgedeckt. Die neue Probe belegt die LIST-Erweiterung über eine Modellgrenze samt Basisbindung, Ordnung und Quellrevisionen. |
| R-C4.5-04 | Die fünf Elementproben aus dem achtteiligen P5-Nachweis sind durch die nativen und SDK-Gegenproben belegt. Die beiden reservierten Enum-Pfadformen sind in K1a belegt. Die Primärduplikatdiagnose `R-C4.5-03` gehört zum verbleibenden K4/P3-Umfang. Die öffentlichen Enum-Quellbereiche und Navigation `C4.5-07/-08/-09` sind K10/P9 zugeordnet. |
| A2 | Die drei K4-Fragen sind in K0 so zugeordnet. Die archivierten Proben zeigen für offenes TEXT, die leere FORMAT-Form und neu eingeführtes CIRCULAR jeweils dasselbe Produktverhalten am Paket-Ausgang und am Kandidaten. |

Die Gegenproben liegen unter `build/k4a/verify/` und liefen mit Temurin 25.

- `python3 -B build/k4a/verify/existence.py` liefert Exit 0. Die 16 Modelle
  ergeben je Distribution acht Erfolge und acht Ablehnungen mit
  `SOURCE_ERRORS` und `ILI-SEM-0005` am Zielpfad. [Rohlog](../../../build/k4a/verify/existence.log)
- `bin/interlis-compiler check --offline --no-cache --json --root Derived`
  mit `cross-model/Base.ili` und `cross-model/Derived.ili` liefert beim
  Vorgänger Exit 1 mit `SOURCE_ERRORS` und `ENUM_BASE`, beim Kandidaten
  Exit 0. Die Java-Quellprobe `ReviewSchema.java` nutzt die SDK-JARs aus
  `final-dist/lib/*` und liefert Exit 0. Sie prüft `LIST {1..3}`,
  `ordered=true`, die Basisbindung sowie `ALLOWED` für `canExtend` und
  `canAssign`. Die Blattfolge ist `open.daily, open.weekend, closed`.
  Die geerbten Knoten stammen aus `Base.ili@7`, die neuen aus `Derived.ili@11`.
  [CLI-Zusammenfassung](../../../build/k4a/verify/cli-summary.log) · [SDK-Rohlog](../../../build/k4a/verify/sdk.log)
- `NAME*3` ist in beiden Editionen syntaktisch ungültig. Beide
  vorgeschlagenen Literale ergeben an diesem Ziel Exit 1 mit
  `SOURCE_ERRORS` und `ILI-SYN-0002`. Die zulässigen Grenzpaare beim
  CLI-Aufruf mit denselben Offline-Optionen sind `NAME` mit 255/256 und
  `URI` mit 1023/1024 Zeichen sowie `TEXT*3` mit `"Ale"`/`"Alex"`.
  In beiden Editionen gelingt der Wert an der Grenze. Jedes zusätzliche
  Zeichen ergibt Exit 1 mit `SOURCE_ERRORS` und `ILI-SEM-0005`.
  Die SDK-Probe bestätigt Typart, exakte Länge, Quelllexem und Revision
  der gültigen Literale. [CLI-Zusammenfassung](../../../build/k4a/verify/cli-summary.log) · [SDK-Rohlog](../../../build/k4a/verify/sdk.log)
- Der Rotlauf belegt 23 Fälle mit den erwarteten 16 Fehlschlägen. Die
  gezielte Selektion am finalen Produktcode belegt 73 Fälle ohne Fehler,
  Fehlschläge oder Skips, darunter neun EXISTENCE-Fälle. Der Modullauf mit
  981 Compiler- und 26 Modellfällen stammt vom Stand vor dem Entfernen
  der doppelten EXISTENCE-Zweige. Für diesen letzten Eingriff genügen die
  gezielte Selektion und die direkten Vorher/Nachher-Gegenproben.
  Der gezielte Offline-Aufruf `sh build/k4a/gradle.sh :interlis-compiler:test
  --tests '*TextLiteralContractTest'` bestätigt alle zwölf Textfälle
  ohne Fehler, Fehlschläge oder Skips, einschliesslich der Revisionsprobe.
  Gradle meldete `BUILD SUCCESSFUL`. Der Kontrollaufruf lieferte Exit 0
  mit `UP-TO-DATE` und bytegleichem XML. [Gradle-Rohlog](../../../build/k4a/verify/text-tests.log) · [JUnit-XML](../../../build/k4a/verify/TEST-guru.interlis.compiler.TextLiteralContractTest.xml)

Die B1/B2-Rohbelege bestätigen gleiche Closure sowie gleiche Parse- und
Resolverzahlen. Die Zeitreihe bleibt bei 74,125 % CPU-Leerlauf informativ.
Das Gesamtziel, eine ruhige Leistungsmessung und die portable
Laufzeitprüfung bleiben offene Nachweise.

K4a ist auf dem geprüften Kandidaten abgenommen. In der Verifikation war
ein Berichtsnachtrag erforderlich.

ACCEPT

## Runner-Abnahme

Unabhängig geprüft: `1b5ae17c27f39323ada1e197a8aa98c16865c930`. OpenCode: PASS. Angeforderte Modelle erfolgreicher CLI-Aufrufe: gpt-6.2-sol (xhigh), deepseek/deepseek-flash (Provider-Standard), gpt-6.2-sol (high)
