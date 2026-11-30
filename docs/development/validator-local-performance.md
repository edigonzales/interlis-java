# Lokale Validator-Performance

## P3.0 – Vergleichsbasis

B ist `d2c625c923effdd04129c801930b99a3399c6d91` auf
`codex/validator-performance-baseline`. Der lokale Ref und der am
30. November 2026 frisch abgefragte Remote-Ref stimmten überein. Der zweite
Merge-Elterncommit ist der abgenommene P2-Produktstand
`5a440a02b00facb0fb200957e9767a190c931809`. Beide Commits haben den Git-Baum
`58e05120a0ba1bd95e114b0c3691e40ea5c47c43`. P3 arbeitet auf
`codex/validator-performance-singlepass` mit B in einem separaten,
detached Worktree. Index und Arbeitsbaum waren vor dem Branchwechsel sauber.
Die P2-RSS-Ausnahmen gelten für die gemessene P2-Revision.
[P2-Merge](https://github.com/edigonzales/interlis-java/commit/d2c625c923effdd04129c801930b99a3399c6d91)

Der Gradle-Wrapper baut die Installation mit Temurin 25.0.5+8-LTS auf
Apple M5, macOS 27.0.1 und Netzstrom. Die Eingabepfade sind unter
`build/validator-benchmark/` verankert. Die vorhandenen Dateien und
Modelle bleiben in beiden Lanes am selben absoluten Pfad.

| SHA-256-Manifest | SHA-256 |
| --- | --- |
| `continue-inputs.sha256` | `d18a634093cec7b0df5995f868205b34cc5c9adf6c0842a02556b2268f45716f` |
| `p2-reference-inputs.sha256` | `7f22f5dda6a89669c151aca64cdb784603021d8c24ab3b263f94a32ac8c18bca` |
| `p2-extra-inputs.sha256` | `9b45daaa727389ddcbffaf51b0d6a7ec810fcb5d1ab8bd9c35d0dbd3bae94caa` |

## Inventur am Stand B

Die folgenden Mengenprüfungen gehören zum P3-Abbau. Cancellation und
die Prüfungen der fachlichen und technischen Konsistenz bleiben Teil
derselben Ausführungspfade.

| Bereich | Mechanismen am Stand B |
| --- | --- |
| Lokale Verarbeitung | `ValidationOptions.maxNestedDepth/maxValuesPerObject`, der Budgetanteil von `ValidationSession.checkValueBudget`, `ObjectBudget`, `NumericRounding.visit` und die Tiefenprüfung. Visit-/Consume-Verkabelung reicht bis zu Skalaren, Geometrie, Ableitung und Ausdrücken. |
| Dataset-Aufnahme | `DatasetOptions.limits` und `DatasetLimits`, Mengenprüfungen für Inputs in `DatasetValidationSession.readInput`, Baskets und Objekte in `accept`, Wertbesuche und Tiefe im Strukturpass `checkHandles`. `ValidationSession.checkValueBudget` besucht dieselben Container im Dataset-Pfad nach der Vorbereitung nochmals für die Budgetprüfung. |
| Records und Schlüssel | `StoredValueCodec` begrenzt Header plus Payload sowie Lese- und Schreibtiefe, `ValueSemantics` begrenzt kanonische Keybytes, Zwischenbytes und Tiefe. Die tiefenabhängige Projektionsentscheidung im Dataset berücksichtigt bisher die Codec-Grenze. Tiefenabhängige rekursive Codec- und Schlüsselpfade brauchen iterative Ausführung. Längenfelder, Tags und P2-Header/Payload-Format bleiben erhalten. |
| Dataset-Abschluss | `DatasetRuleContext.remainingWork` und `RelationCardinalities.remainingWork` begrenzen Constraint- und Relationsarbeit. Die Aufrufer reichen die Arbeitszählung durch Referenzen, Views, Schlüssel, Ableitungen, Hostfunktionen und Geometrie. |
| Storage | `InMemoryValidationStorage`, `MvStoreOptions`, `MvStoreValidationStorage` und `FilePoolValidationStorage` prüfen logische Einträge und Bytes. Dateigestützte Stores prüfen zusätzlich Datei- oder Schreibgrösse, MVStore mit `QuotaFileStore` und beim Checkpoint. Usage-Statistik, I/O-Fehler und Ownership bleiben. MVStore bewirtschaftet Cache und Schreibpuffer weiter mit 64 MiB und 1’024 KiB. |
| AREA | `JtsGeometryEngine.withAreaComponentLimit` und `CurveCoverage` begrenzen Komponenten je Vorbereitungspass und Flächenpaar-Kandidaten mit `MAX_FACE_PAIRS`. |
| XTF | `Xtf23ReadLimits` und `Xtf23Input` zählen Ereignisse und aggregierte Objekteinheiten. `Xtf24Input` und `Xtf24Output` zählen XML-Ereignisse und UTF-16-Einheiten pro Objekt und Protokolloperation. `Xtf24Reader/Writer` begrenzen den aggregierten Headertext und `Xtf24IdentityScope` die Zahl der IDs. `XtfHeaderProbe.HeaderStream` begrenzt den gesamten CLI-Header auf 8 MiB und gehört als aggregierte Protokollmenge zur Inventur. Die Identitätsprüfung bleibt in beiden Versionen, in `Xtf23IdentityScope` bereits ohne Anzahlquote. |
| CLI und Verbraucher | `ValidatorOptions.Budget`, Budgetmap, `--budget`, die Parameterzuordnung und separate Inputanzahlprüfung in `ValidatorCommand` sowie SDK-/Paketanwendungen, Tests und Store-Proben. Die CLI weist alte `--budget`-Aufrufe als unbekannte Option ab. Compiler-`AnalysisBudget` in `ModelPreparation` beschränkt die Modellbeschaffung und liegt ausserhalb von P3. Der betroffene veröffentlichte Java-SDK-Vertrag ist 0.14. |

Die lokale Rohwertsuche in `ValidationSession.checkValueBudget` löst
`reportMalformedValues` aus. Ihre Fehlererfassung bleibt unabhängig von
der Rundung und der Eignung von Wertfamilie oder Strukturtyp erhalten.
Bei deaktivierter Rundung ist ein eigener Rohwertpass erforderlich.
`DatasetValidationSession.checkHandles` erfasst diese Fehler vor der
Projektion, auch bei nicht selektierten Objekten und REFERENCE-Inputs.
Der Strukturpass ermittelt zudem Retention, Referenzen, eingebettete
Associations und Deferred-Prüfungen. `hasSlot` verlangt exakte
Slotzugehörigkeit, auch bei Rollen und trotz Deklarationsaliasen im
Pfadindex. Die spätere Prüfung von abgeleiteten LINEATTR-Werten behält
den bisher in `ObjectBudget.isDeferredDerivation` ausgedrückten Kontext.
Cancellation-Polling in den Rohwert-, Rundungs- und Regelwalkern sowie
beim Store-Zugriff und in `finish` bleibt erhalten. Die iterative
Record- und Schlüsselverarbeitung braucht auch in tiefen Einzelwerten
wirksame Abbruchpunkte.

Die hier aufgeführten übrigen Beschränkungen sind am Stand B bereits
vorhanden. Die angegebenen numerischen Caps sind Implementierungsgrenzen.
Bei XTF sind XML-Tiefe und Wertbaumtiefe des neutralen SDK getrennt.
Modellregeln wie `TEXT*n` oder Kardinalitäten sind fachliche Regeln.

| Codeort | Wirkung | Weiterführende Arbeit bei einer Aufhebung |
| --- | --- | --- |
| `Xtf23Input`, `Xtf24Limits/Input`, `Xtf23/24Output` | XML-Tiefe standardmässig 128, Text beziehungsweise einzelne Skalare typischerweise bis 1’048’576 UTF-16-Einheiten, Parser-Advance standardmässig 8 MiB je Operation. Namenslängen und Attributwerte werden separat geprüft. | Parser und Writer für tiefenunabhängige Frames und inkrementelle Verarbeitung grosser XML-Tokens auslegen. StAX-Pufferung und Abbruchverhalten auf beiden Versionen prüfen. |
| `Xtf23/24Input`, `Xtf23OidSpace`, `Xtf23Reader/Writer`, `Xtf24Wire/Reader/Writer`, `XtfHeaderProbe` | XML-Attribute und Namespace-Deklarationen je Element, OID-Space- und Modelldeklarationen im Header, einzelne technische Namen und Deklarationswerte. Die DTD-/External-Entity-Sperren sind XML-Sicherheitsregeln. | Deklarations- und Namenshaltung zusammen mit Modellauflösung und Writer überprüfen. Änderungsbedarf der einzelnen StAX-Einstellungen belegen. Die XML-Sicherheitsregeln weiter durchsetzen. |
| `Xtf23Lexemes/Reader/Writer`, `Xtf24Scalars/Blackbox` und XML-Fragmentpfade | Zahlenlexeme bis 4’096 Zeichen, begrenzte Dezimalexponenten, Pfad-/Identifierlängen und Grenzen für einzelne XML-/Base64-Werte. | Exakte Zahlen- und Tokenverarbeitung mit grösserer Darstellung, inkrementeller Dekodierung und klaren Fehlerzuständen über beide Adapter spezifizieren. |
| `ScalarRules`, `FormatRules`, `OidRules` | Textprüfung bis eine Million UTF-16-Einheiten. Zahlenmantisse bis 16’384 Bit und absoluter Scale bis 10’000. FORMATTED prüft höchstens 4’096 Zeichen und behandelt Parser-Stacküberlauf als technischen Fehler. OID begrenzt die Eingabelänge auf 4’096 und fängt nicht darstellbare Dezimalexponenten ab. | Text- und FORMATTED-Verarbeitung inkrementell und stackunabhängig machen. OID- und Dezimalarithmetik gegen repräsentierbare Fälle und normative Wertebereiche prüfen. |
| `ExpressionCompiler` | Modellgebundene Planung mit 128 Tiefenstufen und 16’384 Knoten, getrennt von gezählter Arbeit während der Datenauswertung. | Planaufbau und Auswertung tiefenunabhängig machen, DAG-Wiederverwendung und echte Zyklen fachlich absichern. |
| `DerivedValueResolver`, `ViewPlanner`, `ViewExecutor` | Grenze von 128 für Ableitungen, Override- und View-Abhängigkeiten sowie Join-Arity beziehungsweise Inspection-Pfade. | Ableitungs- und View-Auswertung mit expliziten Frames sowie unveränderter Reihenfolge, Nullpartnersemantik und Zykluserkennung ausführen. |
| `UnitConversions`, `LocalUnique` | Einheitenkonversionen begrenzen die Tiefe auf 128, lokale UNIQUE-Regeln haben eine separate Grenze von 128 Präfixschritten. | Konversions- und Präfixpfade für tiefenunabhängige iterative Auswertung und Abbruch überarbeiten. |
| `TransferGeometryAdapter`, `Interval.MAX_DIGITS` | Exakte räumliche Werte begrenzen Mantisse und Scale wie `ScalarRules`. Intervallarithmetik verfeinert bis 544 Stellen und kann unentscheidbar bleiben. | Zahlendarstellung und belastbare Beweisverfahren weiterentwickeln. Einen fehlenden Beweis weiter als unentscheidbar melden. |

## Messplan und direkte Proben

`p3-main` misst die unveränderten 23 Dataset-Kombinationen des P2-Runners
sowie XTF 2.3 und XTF 2.4 als Reader-plus-lokale-Validierung nach
Modell-/Planaufbau ohne explizites Aufwärmen im Prozess. Jeder Fall
verwendet zwei ungewertete und 20 gewertete Paare in wechselnder
Richtung. Zeit und RSS werden aus den logarithmierten gepaarten
Quotienten berechnet. Pro Zeitgate gelten `R ≤ 1` und `U ≤ 1` ungerundet.
Für RSS gilt bei `R ≤ 1 < U` die gesonderte Prüfung auf zusätzliche
Retention und Allokation. `R > 1` bleibt offen. Geschlossene Stores und
vollständige Ergebnisse sind Voraussetzung für die Auswertung.
Vergleich und Fehlerfallreplays laufen getrennt von den Zeitmessungen.
`validator-coverage.sh` kompiliert die SDK-Probe je Lane aus deren eigenem
Checkout und protokolliert beide Quellhashes. Im P3-Hauptlauf stammt auch
die Zeitprobe für Singlepass aus dem jeweiligen Checkout. Beide Lanes
verwenden die gemeinsame, gegen beide APIs geprüfte Report-Probe nur im
separaten vollständigen Singlepass-Reportvergleich. Die direkte Probe
wurde in P3.0 eingeführt. Ihre P3.0-Fassung wird für B eingefroren. Die
Fassung für C verwendet dieselben Eingaben und Messoperationen und wird
bei Bedarf auf die geänderte API migriert. Die beiden Quellhashes gehören
zur direkten Messung.

Die direkte Probe misst die isolierte Vorbereitung mit einem verschachtelten
Wert und einer Linie aus Geraden und Bögen mit 8, 64 oder 512 Segmenten.
Je Grösse werden unveränderte, dünn oder dicht geänderte sowie beschädigte
Eingaben geprüft. Eine zweite Operation speist gültige beziehungsweise
beschädigte Skalarobjekte mit deaktivierter Rundung in eine bereits offene
lokale Session. Sie enthält wiederholte Slot- und Constraintanwendungen.
Der Plan, Basket und die Werte stehen vor der Messung fest. Ein volatiles
Ergebnisfeld konsumiert jeden vorbereiteten Ereignisbaum. Die lokale
Session liefert ihren Report nach dem Messfenster.

Je Fall und Lane sind acht frische JVMs mit `-Xms256m -Xmx2g -XX:+UseG1GC`
vorgesehen, in paarweiser Reihenfolge B/C, C/B im Wechsel. Jeder Fork
verwendet 12’000 Aufwärm- und 24’000 Messoperationen. Die Auswertung berichtet
alle Forkwerte als gemessene Bytes des ausführenden Threads je Operation
und ns je Operation, Median und Spannweite je Lane und das zweiseitige
gepaarte 95-%-t-Intervall (7 Freiheitsgrade) der Verhältnisse. Für die
unveränderte Rundung und die gültigen wiederholten Regeln muss der obere
Intervallrand der Bytequote unter 1 liegen. Für wenig und viel
geänderte Werte ist ein unterer Intervallrand über 1 bei Bytes oder Zeit
ein Regressionsbefund. Die beschädigten Fälle dienen zusätzlich der
Kontrolle des Fehlerpfads und seiner vollständigen Zähler. Einzelne
JFR-Aufzeichnungen zeigen unabhängig davon GC, Heap und Allokationssamples.
JFR-Sampling und Prozess-Peak-RSS sind gesonderte Messgrössen.

P3.0 misst und reviewt die Ausgangslage. Produktgates F1–F12 und S1–S5
sowie die B/C-Abnahme beginnen mit den jeweiligen Produktänderungen.

### Kontrollen auf B

Die 23 Dataset-Zellen wurden je viermal ausgeführt. Alle 92 Prozesse
erreichten die erwartete Objektzahl mit null Verletzungen, vollständigem
Bericht und geschlossenem Store. Die Spanne der Zellmediane beträgt
1,37–9,15 s und 292–633 MiB Peak-RSS. Sie beschreibt diesen Baseline-Lauf.
Die B/C-Gates verwenden später ihre unmittelbar gepaarte B-Stichprobe.

| Bestand | Objekte | Speicher |
| --- | ---: | --- |
| Gemischte Skalare XTF 2.3 | 60’036 | Memory, MVStore, File-Pool |
| Gemischte Skalare XTF 2.4 | 60’036 | Memory, MVStore, File-Pool |
| FFF-Teillieferung, AREA und SURFACE | 2’005 | Memory, MVStore, File-Pool |
| SO Gebäude | 112’210 | MVStore, File-Pool |
| SO Geologie | 15’195 | MVStore, File-Pool |
| Vierfach-UNIQUE | 50’000 | Memory, MVStore, File-Pool |
| TEXT-UNIQUE XTF 2.3 | 50’000 | Memory, MVStore |
| Composite/BASKET/WHERE-UNIQUE XTF 2.4 | 50’000 | Memory, MVStore |
| Referenzbestand mit Zielpayloads | 13’200 | Memory, MVStore, File-Pool |

Die A/A-Kontrolle verwendet in beiden Lanes dieselbe Installation von B.
Alle 16 Dataset-Prozesse und zwölf Singlepass-Prozesse lieferten die
erwarteten Ergebnisse. Die Singlepass-Probe prüfte je Version drei Baskets,
60’036 Objekte, null Verletzungen und 1’740’108 Anwendungen lokaler Regeln.
Ein Geologie/MVStore-Lauf benötigte 3,80 s, die anderen drei 2,51–2,57 s.
Die Kontrolle behält sämtliche Stichproben und bewertet damit die
Streuung, ohne die B/C-Zeit- und Speichergates anzuwenden.

Die vier Dataset-A/A-Zellen ergaben in der Reihenfolge Skalar/Memory,
Vierfach-UNIQUE/Memory, Composite/MVStore und Geologie/MVStore
Zeitquotienten von 0,9966, 0,9950, 1,0478 und 0,8240. Die RSS-Quotienten
betrugen 0,9394, 1,0020, 0,9930 und 1,0144. Die Dataset-Basis, diese A/A-Läufe
und die Dataset-Profile liefen mit dem Runner aus B. Die P3-Erweiterung
ändert ihre Messfunktionen `measure` und `cell` nicht. Der neue Modus
und seine Auswertung verwenden die P3.0-Fassung.

Die Fehlerläufe auf B erreichten ihre erwarteten Endzustände. Bei je
30’000 Verletzungen blieben beide Skalartransfers mit je 60’036 Objekten
vollständig geprüft. Die drei Referenzläufe lieferten je 13’200 Objekte
und drei Verletzungen. Die Regelkontrollen bestätigten Zielreferenzen,
UNIQUE, AREA-Überlappungen und das ausgelöste SURFACE-SET-Constraint.

Die Rohwerte stehen unter `build/validator-benchmark/` in
`p30-baseline`, `p30-aa-dataset`, `p30-aa-singlepass`, `p30-singlepass-verified`,
`p30-damaged`, `p30-reference-damaged`, `p30-frequent-24` und
`p30-controls`. Die gesonderten Baseline-Profile stehen unter
`p30-profile-dataset`, `p30-profile-reference` und `p30`.
Die JFR- und physischen Store-Messungen des angenommenen P2-Produktstands
liegen unter `p2-geology-profile`. Das SHA-256-Manifest der CLI-Installation
von B stimmt mit dem entsprechenden C-Manifest des damaligen Hauptlaufs
überein. Die historischen Profile und die neuen A/A-Kontrollen bleiben
getrennte Messreihen.

Die SDK-Probe erzeugte in `p30-sdk-coverage` alle 23 vollständigen
B-Berichte. Sie stimmen bytegleich mit den vorhandenen Berichten des
identischen P2-Produktstands überein. Beide lokalen Berichte waren bei
Wiederholung bytegleich. Eine synthetische Messdatei mit Zeitquotient 0,90
bestand alle 23 P3-Zeitgates und verfehlte die sechs strengeren P2-Ziele.
Der historische P2-Statistikbericht wurde aus den Originalrohwerten
bytegleich rekonstruiert.

Die direkte B-Probe lief in P3.0 mit je einem Fork als Funktionskontrolle.
Bei 8, 64 und 512 unveränderten Segmenten mass sie 4’717, 12’927 und
83’928 B pro Operation. Bei 512 Segmenten mit einer Änderung waren es
84’176 B, bei flächendeckender Änderung 198’680 B. Die Session mit
wiederholten gültigen beziehungsweise beschädigten Regeln brauchte
3’056 beziehungsweise 3’455 B pro Ereignis. Die Werte einzelner Forks
fixieren die Eingaben und bestätigen die Laufbarkeit der Probe.
Die B/C-Entscheidung verwendet alle vorgesehenen Forks. JFR-Stichproben
zeigen in den Linienproben `NumericRounding.coordinate` und den
Linienumbau, in der Skalarprobe unter anderem `ValidationSession.count`.
Die Rohwerte und Quellenprüfsummen stehen in `p30/direct-B.tsv` und
`p30/probes.sha256`. Negative Halbwerte, Skalen und Lexemtreue werden
in den fachlichen Rundungstests geprüft. Die direkte Probe misst
Allokation und Zeit mit einer begrenzten Auswahl von Werten.

Die Hauptbefehle für P3.0 waren mit dem fixierten `JAVA_HOME`:

```sh
export VALIDATOR_BENCHMARK_ROOT="$PWD/build/validator-benchmark"
B="$VALIDATOR_BENCHMARK_ROOT/worktrees/P3-B"
(cd "$B" && ./gradlew :interlis-validator-cli:installDist)
tools/benchmark-validator.sh baseline "$B" "$B" p30-baseline p2-all
tools/benchmark-validator.sh probe "$B" "$B" p30-aa-dataset cores
tools/benchmark-validator.sh singlepass "$B" "$B" p30-aa-singlepass 3 paired
tools/benchmark-validator.sh profile "$B" "$B" p30-profile-dataset cores
tools/benchmark-validator.sh profile "$B" "$B" p30-profile-reference p2-reference
tools/benchmark-validator.sh damaged "$B" "$B" p30-damaged
tools/benchmark-validator.sh p2-damaged "$B" "$B" p30-reference-damaged
tools/benchmark-validator.sh p2-frequent-24 "$B" "$B" p30-frequent-24
tools/benchmark-validator.sh controls "$B" "$B" p30-controls
sh tools/verification/validator-coverage.sh "$B" "$B" \
  "$VALIDATOR_BENCHMARK_ROOT/p30-sdk-coverage" "$VALIDATOR_BENCHMARK_ROOT/p30-baseline/timing.tsv"
```

### Unabhängiges Review von P3.0

OpenCode `v2.3.0` mit `deepseek/deepseek-flash` prüfte B, die
ursprüngliche Änderung und die Rohwerte unabhängig. Die Gegenproben
bestätigten die 23 Zellen, Eingabe- und Artefakthashes, beide A/A-Kontrollen,
die Statistik, den getrennten Singlepass-Ausgabepfad und die Reproduktion
des P2-Berichts. Synthetische Fälle prüften fehlende und ungültige Zeilen,
überschrittene und unentschiedene Grenzen sowie den Grenzwert 1.

Das erste Review verlangte die Ergänzung der Writer-Quoten und der
lokalen Malformed-Erfassung. Beide Punkte und die konkreten Quellorte
für Inputquoten, exakte Slotzugehörigkeit, Deferred-Kontext und Abbruch
stehen jetzt in der Inventur. Der Runner hat einen expliziten
Singlepass-Ausgabepfad. Eine kurze echte Ausführung der Zeitprobe
verifiziert den Quellpfad und den Hash je Lane. Der volle P3-Hauptlauf
mit 22 Paaren je Zelle gehört zur Abnahme eines Produktkandidaten.
Die SDK-Probe wurde zusätzlich mit den zwei getrennten Checkouts
von B und dem baumgleichen P2-Produktstand überprüft. Der lokale
Messaufruf `p30/direct-pairs.py` verwendet je Szenario acht Paare
und schreibt alle Forkwerte vor der Aggregation. Dessen Ablauf ist
mit synthetischen Werten geprüft. Die realen B/C-Forks gehören zu
den Produktmessungen.

Reviewauftrag, Diffs, Checksummen, Befunde, Befehle und die Nachprüfung
liegen in `p30/review` und `p30/review-followup`. Das Review ist auf
P3.0 begrenzt.

## P3.1 – XTF-Mengensteuerung

Der erste Teilschritt entfernt die XTF-Mengenprüfungen aus der Inventur
von B. XML-Ereignisse, aggregierte Objekt- und Protokollmengen sowie
die Anzahl der XTF-2.4-Identitäten lösen keinen Abbruch mehr aus.
Das betrifft Reader, XTF-2.4-Writer und die CLI-Headerprobe.
Die Einzelgrenzen für XML-Tiefe, Parserfortschritt, Werte, Namen und
Deklarationen sowie DTD-/Entity-Sperren, Identitätsprüfung und
Cancellation gelten weiter. Die öffentliche Java-API steigt wegen des
entfallenden `Xtf23ReadLimits` und der gekürzten `Xtf24Limits` auf 0.15.
Die [SDK-Anleitung](../usage/sdk.md#getrennte-versionen) enthält die Migration.

Mit Java 25 liefen `:interlis-xtf:test` (143 Tests),
`:interlis-validator-cli:test` (46 Tests) und `CliApplicationTest`
(12 Tests) erfolgreich. Die Tests lesen 17 MiB XTF-2.3-Text in einzelnen
Werten und prüfen einen XTF-2.4-Roundtrip mit 340’000 Werten. Die CLI
validiert nach einem Header von mehr als 8 MiB vollständig weiter.
OpenCode 2.3.0 mit `deepseek/deepseek-flash` hat zusätzlich 1’000’001
Objekte mit eindeutigen XTF-2.4-Identitäten bis EOF gelesen.

B und der Zwischenstand lieferten identische CLI-Berichte in 8 gültigen
Läufen, 14 Fehlerläufen und den Skalar-/AREA-/SURFACE-Kontrollen.
Bei 30’000 Befunden je Sprachversion blieben die Transfers für alle
60’036 Objekte vollständig geprüft. Für die uncommittete Lane C
verweist die Commitspalte auf `0daffc77`. Der getestete Stand ist
dieser Commit plus der eingefrorene `reviewed.diff` in
`p31-xtf/review` (SHA-256 beginnt mit `8b47ed25`). Die gezielten
Zeit- und Fehlerläufe speichern den Diff und die Installationshashes.
Der unveränderte B-Runner wies die uncommittete C-Lane im ersten
Fehleraufruf ab. Die lokale Replay-Kopie zeichnete den Diff auch dort
auf. Die Zeitmessfunktionen blieben dabei unverändert.

Die Singlepass-Kontrolle mit sechs Paaren ergab für 2.3
`R/L/U = 1,025745 / 1,006585 / 1,045269` und für 2.4
`1,023954 / 0,950744 / 1,102802`. Zehn zusätzliche alternierende
2.3-Paare kompilierten denselben B-Probenquelltext auf beiden Lanes.
Ihre Mediane betrugen 0,751 s und 0,743 s, das Intervall
`1,034033 [0,942313, 1,134681]`. Der Hinweis auf langsamere
2.3-Läufe bleibt dokumentiert. Das verbindliche B/C-Zeitgate wurde
in diesem Teilschritt noch nicht ausgeführt.

Das unabhängige Review gab den Teilschritt fachlich frei. Die Zuordnung
der Rohdaten zum Diff wurde vervollständigt und ein leerer
`finally`-Block aus dem XTF-2.3-Reader entfernt. Der gezielte Testlauf
war grün und die Disassemblierung von `Xtf23Reader` ohne Debugdaten
war bytegleich. Befehle, Rohwerte, Review und Nachprüfung stehen in
`p31-xtf` und den zugehörigen Messverzeichnissen.

### Speicherquoten

Der zweite Teilschritt entfernt Eintrags-, Schlüssel-/Wertbyte- und
temporäre Dateiquoten aus Memory, MVStore und File-Pool. Die MVStore-
Dateistatistik zählt weiterhin die höchste Position nach einem
erfolgreichen Schreiben. Cache und Schreibpuffer bleiben bei 64 MiB und 1’024 KiB.
Die Usage-Statistik sowie die getrennten Header- und Payload-Zugriffe
bleiben erhalten. Tests für echte Schreibfehler, Abbruch und Cleanup
liefen mit der aktualisierten API erfolgreich.

Die sechs SDK-Berichte des Referenzbestands stimmen je Backend zwischen
B und dem Zwischenstand bytegleich überein. Auch nach `finish` stimmen
logische und physische Bytes mit B überein.

| Backend | Logische Einträge | Logische Bytes | Dateibytes | Beobachtete Dateispitze |
| --- | ---: | ---: | ---: | ---: |
| Memory | 26’409 | 6’196’714 | 0 | 0 |
| MVStore | 26’409 | 6’302’314 | 6’684’672 | 6’684’672 |
| File-Pool | 26’409 | 6’196’714 | 5’602’771 | 5’602’771 |

Die direkte Schreibprobe verarbeitet auf C einen Drei-Byte-Header,
einen Ein-Byte-Schlüssel und einen Payload von 256 MiB als einen
Eintrag mit 268’435’460 logischen Bytes
und prüft die zurückgelieferten Werte. B bricht an der früheren
Memory-Bytequote ab. Das ist eine Funktionsprobe für neu zugelassene
Daten. Die zwei alternierenden Referenzpaare pro Backend lieferten
vollständige, fachlich gleiche Berichte. Die vollständigen Zeit- und
RSS-Gates bleiben offen.

Der Teilschritt ist Teil der bereits für P3.1 erhöhten Java-API 0.15.
`p31-storage` enthält die gezielten Gradle-Läufe, die SDK-Berichte,
Probequellhashes und das Review. `p31-storage-reference` enthält die
gezielten Paare, den Zwischenstand als HEAD plus Diff und die
Installationsprüfsummen.

Das unabhängige Speicherreview mit OpenCode 2.3.0 und
`deepseek/deepseek-flash` fand einen Lifecycle-Test, dessen alter
Quotenabbruch nach der Migration ausblieb. Der Test löst jetzt einen
I/O-Fehler am Identitätsindex nach erfolgreichem Objektschreiben aus und
prüft die abgelegte Zeile, den leeren Identitätsindex und den terminalen
Sitzungszustand. Der anschliessende vollständige Modullauf
`:interlis-validation:test` bestand mit 245 Tests. Die ursprünglichen
Läufe umfassten ausserdem 20 MVStore- und 46 Validator-CLI-Tests.

### Datensatz, lokale Arbeit und tiefe Werte

Der restliche P3.1-Diff entfernt die Mengenprüfungen in Datensatzaufnahme,
Record- und Keybildung, Relations- und Constraintauswertung sowie die
beiden AREA-Quoten. Die CLI weist `--budget` als unbekannte Option ab.
Die in der Tabelle aufgeführten verbleibenden Implementierungsgrenzen
gelten weiter. Die Funktionsbindung verwendet für kooperative
Cancellation `FunctionContext.checkpoint()`.

Der bisherige Budgetpass entfällt. Auf dem Datensatzpfad erkennt der
Ownership-Pass weiterhin gelieferte Fehler vor Projektion und
Subjektauswahl. Die lokale Rundung erkennt beschädigte Nachkommen
während der nötigen Wertvorbereitung. Bei deaktivierter Rundung sucht
ein Rohwertpass nach solchen Werten. Bereits erkannte beschädigte
Objekte lösen die separate vollständige Meldung aller Vorkommen aus.
Die Tests prüfen in beiden Rundungsmodi zwei Vorkommen desselben
beschädigten Werts unter einem fachlich unpassenden Container und
eine nachfolgende unabhängige Bereichsprüfung.

Eine neutrale SDK-Probe liefert 420 Strukturebenen mit je einer
LIST-Kante. Sie bestätigt die Runden- und Prüfwerte am Blatt, den
Store-Roundtrip, die spätere Auswertung der gespeicherten Zielstruktur
durch eine gebundene Funktion und den Befund für eine abweichende zweite
Struktur. Die Probe prüft auch Kanonisierung und Abbruch beim Kodieren
und Dekodieren. Der tiefe Wert verwendet die SDK-Ereignisfolge. Die
separate XML-Tiefengrenze bleibt wirksam. Weitere Tests prüfen einen
Record über 16 MiB und einen zusammengesetzten Schlüssel über 8 MiB.

Die Validierungs-, Geometrie-, Speicher- und CLI-Modultests sind grün.
Die gezielten Skalar-, Referenz- und Fehlerläufe ergaben vollständige,
fachlich gleiche CLI-Berichte. Die Reader-plus-Local-Berichte beider
XTF-Versionen stimmen bytegleich mit B überein. Im retained
Referenzbestand stimmen vollständiger SDK-Bericht, logische Bytes und
beobachtete Dateigrössen je Backend ebenfalls mit B überein. Rohdaten,
Testzählungen und Probehashes stehen unter `p31-core` und in den
gleichnamigen Messverzeichnissen. Diese paarweisen Gegenproben verwenden
den letzten akzeptierten HEAD plus den jeweils aufgezeichneten Diff.
Die vollständigen Zeit- und RSS-Gates gehören zu P3.4.

Das unabhängige Review mit OpenCode 2.3.0 und
`deepseek/deepseek-flash` bestätigte die Traversierung, die über
`finish` benötigte späte Auswertung und die Abwesenheit der
Pipelinequoten. Es beanstandete die alte AREA-Angabe in der SDK-
Anleitung und forderte einen Grenzbeleg. Die zusätzliche AREA-Probe
durchläuft 600’001 Positionsbesuche bereits im Ursprungspass, prüft
alle 600’000 degenerierten Segmente und liefert `INVALID` mit
600’000 Befunden. Die frühere Paargrenze von einer Million wird
durch den Quell- und API-Abgleich mit `CurveCoverage` sowie die
vorhandenen AREA-Skalierungsfälle abgedeckt. Die kleinen B/C-
Kontrolltransfers überschreiten diese Paarzahl nicht.
Die Messverzeichnisse binden C mit `candidate-revision.txt` an
den tatsächlich verwendeten Diff und die Artefakthashes.

## P3.2 – Numerische Vorbereitung mit Änderungskopien

Die Rundung gibt unveränderte Transfer- und Geometriewerte einschliesslich
Ereignis und Objekt unverändert zurück. Eine Ersetzungsliste oder -map
entsteht beim ersten tatsächlich geänderten Kind. Jeder Pfad ausserhalb
dieser Änderung behält seine bestehenden Instanzen. Die Fortsetzungen
für Strukturen und Collections bleiben iterativ. Die Rundungspräzision
der Achsen wird für die aktuelle Koordinate oder Geometrie aus ihrem
Feld- und Basketkontext aufgelöst. Die bestehenden Regeln für Lexeme,
positive und negative Halbwerte, Bogenstützpunkte, Radien und LINEATTR
bleiben erhalten.

Die gezielte JUnit-Auswahl umfasst 31 Tests zu Geometrie, Identität,
Funktionsbindung, Fehlerfortsetzung und echter XTF23-/XTF24-Integration.
Sie enthält die Wiederverwendung jedes Geometrieknotens, unveränderte
Geschwister nach einer Änderung, beschädigte Komponenten, drei
unterschiedliche Achsenpräzisionen, verschiedene generische
Basketbindungen und eine testweise deaktivierte Rundung. Die kurze
FFF-/AREA-/SURFACE-Kontrolle liefert pro Lane 2’005 Objekte ohne Befund.
Die negativen Skalar-, AREA- und SURFACE-Kontrollen gleichen die
vollständigen CLI-Berichte ab. Je vier Reader-plus-Local-Paare liefern
in XTF 2.3 und 2.4 je 60’036 Objekte und 1’740’108 Regelanwendungen.
Die zwei Geometriepaare und vier Reader-plus-Local-Paare je Version
sind Zwischenkontrollen. Die Endabnahme verwendet 20 gewertete Paare.

### Direkte Rundungsprobe

B und C kompilieren denselben Probequelltext getrennt gegen ihre
Installationen. Die SHA-256-Prüfsumme für beide
Lanes ist in zwei lane-spezifischen Dateien festgehalten. Geometriestruktur und
Lexeme werden nach dem Messfenster konsumiert und geprüft. Eine
erste Abbruchserie verwendete den von Enum-Identitäten abhängigen
Objekthash. Der stabile Text-Hash behebt diesen Probeeffekt. Er
wird erst nach dem Zeit- und Allokationsfenster gebildet. Die
Aufwärm- und Messoperationen konsumieren weiterhin jedes Ergebnis
über dasselbe volatile Feld. Die beschädigte Variante enthält einen
kaputten Ordinatenwert neben einer intakten Linie. Die frühen
Kandidatenserien `checked`, `axis`, `coordinate`, `frames` und `segment`
bleiben mit ihren Zeitbefunden erhalten. Geänderte Kandidaten
lösen jeweils einen vollständigen Neustart der direkten Serie
aus.

Median [Minimum, Maximum] je Lane. Jede Zelle verwendet acht Paare.
Die Quoten sind das gepaarte geometrische Mittel mit zweiseitigem
95-%-t-Intervall. Die ungerundeten Einzelwerte, Prüfsummen und
Artefakthashes liegen in `build/validator-benchmark/p32/segments`.

| Segmente | Eingabe | B ns/op | C ns/op | Zeit R [L, U] | B Bytes/op | C Bytes/op | Bytes R [L, U] |
| ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 8 | Unverändert | 2330 [2177, 3444] | 1100 [1050, 1307] | 0.448 [0.406, 0.494] | 4706 [4694, 4729] | 1483 [1480, 1492] | 0.315 [0.315, 0.316] |
| 8 | Wenig geändert | 2483 [2309, 3179] | 2773 [2350, 3160] | 1.079 [0.990, 1.177] | 4927 [4880, 4969] | 3758 [3738, 3774] | 0.764 [0.760, 0.767] |
| 8 | Dicht geändert | 2565 [2224, 2687] | 2472 [2346, 2881] | 1.012 [0.930, 1.101] | 6449 [6430, 6473] | 4927 [4918, 4944] | 0.764 [0.762, 0.766] |
| 8 | Beschädigt | 4844 [3534, 5801] | 1418 [1404, 1505] | 0.304 [0.270, 0.342] | 6098 [6055, 6127] | 1884 [1871, 1895] | 0.309 [0.307, 0.311] |
| 64 | Unverändert | 3414 [3120, 3635] | 1581 [1535, 2234] | 0.503 [0.438, 0.579] | 12879 [12871, 12925] | 7929 [7922, 7947] | 0.615 [0.614, 0.616] |
| 64 | Wenig geändert | 3486 [3144, 3801] | 2905 [2724, 3089] | 0.841 [0.790, 0.896] | 13121 [13108, 13191] | 10960 [10924, 10993] | 0.835 [0.833, 0.837] |
| 64 | Dicht geändert | 4739 [4535, 5229] | 4214 [4027, 4351] | 0.878 [0.824, 0.936] | 27220 [27176, 27305] | 21623 [21584, 21665] | 0.794 [0.793, 0.795] |
| 64 | Beschädigt | 4578 [3991, 4845] | 1795 [1624, 2120] | 0.405 [0.364, 0.451] | 14218 [14186, 14252] | 8341 [8282, 8481] | 0.588 [0.585, 0.591] |
| 512 | Unverändert | 14777 [14294, 15902] | 7902 [7251, 8927] | 0.538 [0.509, 0.569] | 83936 [83928, 83992] | 65208 [65208, 65208] | 0.777 [0.776, 0.777] |
| 512 | Wenig geändert | 13427 [11368, 16591] | 9367 [8936, 9674] | 0.704 [0.625, 0.793] | 84224 [84176, 84256] | 73472 [73472, 73520] | 0.873 [0.872, 0.873] |
| 512 | Dicht geändert | 22547 [21923, 24365] | 19763 [19450, 21222] | 0.878 [0.854, 0.903] | 198632 [198616, 198696] | 160648 [160648, 160680] | 0.809 [0.809, 0.809] |
| 512 | Beschädigt | 15025 [14717, 15716] | 7918 [7650, 8212] | 0.526 [0.508, 0.545] | 85144 [85144, 85144] | 65576 [65576, 65576] | 0.770 [0.770, 0.770] |

Die obere Grenze der Allokationsquote für alle unveränderten Geometrien
liegt unter 1. Bei wenig und dicht geänderten Geometrien liegt keine
untere Intervallgrenze für Zeit oder Allokation über 1. Für die
wiederholten lokalen Regeln mit deaktivierter Rundung zeigt dieser
Zwischenstand höhere Allokation je Operation. Die Quote gültig beträgt
1,016 [1,009; 1,024], die Quote beschädigt 1,022 [1,012; 1,031].
Der Zählerpfad und seine direkte Abnahme gehören zu P3.3.

### Aufruf- und Besuchszählung

Die separate JFR-Methodenspur verarbeitet in beiden Lanes dieselben zwei
XTF24-Objekte mit verschachtelter LIST. Die nicht instrumentierten
Zeitmessungen laufen separat.

| Pfad | B Aufrufe und Wertbesuche | C Aufrufe und Wertbesuche |
| --- | --- | --- |
| Dataset | Ownership 2/15, Rundung 2/15, Budget 2/13, 12 lokale Regelbesuche | Ownership 2/15, Rundung 2/15, Budget 0/0, 12 lokale Regelbesuche |
| Lokal, Rundung aktiv | Rundung 2/15, kombinierter Budget-/Malformed-Pass 2/13, 12 lokale Regelbesuche | Rundung und Malformed-Erkennung 2/15, Budget 0/0, 12 lokale Regelbesuche |
| Lokal, Rundung deaktiviert | Kein Rundungsbesuch, kombinierter Budget-/Malformed-Pass 2/13, 12 lokale Regelbesuche | Kein Rundungsbesuch, notwendiger Malformed-Pass 2/15 einschliesslich beider Wurzeln, 12 lokale Regelbesuche |

Bei ausgeschalteter Rundung bleibt der Rohwertpass für beschädigte
Nachkommen erforderlich, auch wenn ein fachlicher Walker den Container
ablehnt. Im Datasetpfad wird die Fehlererkennung weiterhin vor
Retention und Projektion durch die Ownership-Prüfung abgedeckt.
`p32/traversal` enthält Fixture, Methodenfilter, Aufrufe und Rohspuren.
Die vollständigen lokalen Berichte des kurzen Traces sind zwischen
B und C in beiden Rundungskonfigurationen bytegleich.

Tests, direkte Serien, Kandidatendiffs und die unabhängige OpenCode-
Prüfung liegen unter `build/validator-benchmark/p32`. Das Review hat
den Produktstand freigegeben und die Ausweisung der Allokationszunahme
im Coverage-Zwischenstand, die Lane-Quellhashes und die klare Kennzeichnung
der CLI-Zwischenkontrollen verlangt. Die gezielte Testauswahl steht in
`segments/tests.command.txt`. Die CLI-Kontrollen
liegen in `p32-segments-geometry`, `p32-segments-singlepass` und
`p32-segments-controls`.

## P3.3 – Lokale Coverage und Diagnosepfade

Ein beobachteter Rule-/Kontextschlüssel besitzt einen primitiven
`long`-Zähler. Die geordneten Maps legen Schlüssel und Zähler erst beim
ersten Vorkommen an. Eine Session verwendet je einen separaten,
veränderlichen Suchschlüssel für Slot- und Constraintzählungen. Er
wird nur für synchrone Lookups genutzt. Die Reportreihenfolge bleibt
die Reihenfolge des ersten Auftretens je Kategorie. Der Plan enthält
keine Laufzähler.

Ein Feld übernimmt seinen Elternpfad bei der Prüfung. Der Slot-Schritt
entsteht erst bei fachlicher Verwendung oder für ein gespeichertes
Diagnosebeispiel. Der bisherige verzögerte Aufbau von Referenz- und
Relationsorten wartet jetzt auch auf einen freien Beispielplatz.
Gezählt wird unabhängig davon. Der bestehende exakte Rollen-/Slot-
Fallback bleibt erhalten. Die untersuchten Profile liefern keine
Grundlage für einen weiteren Index.

Der erforderliche ungerundete Rohwertpass setzt an den Feldern der
bekannten Objektwurzel an. Die neue Methodenspur zählt für dieselben
beiden Objekte wieder 13 statt 15 Wertbesuche. Sie bestätigt 12 lokale
Regelbesuche, unveränderte Dataset- und Rundungszählungen und
vollständige, bytegleiche lokale Berichte mit und ohne Rundung.

Acht alternierende Direktpaare je Fall, Median [Minimum, Maximum].
Die Fork-Werte, beide Probehashes und der Produktdiff stehen in
`build/validator-benchmark/p33/checked`.

| Eingabe | Messgrösse | B | C | R [L, U] |
| --- | --- | ---: | ---: | ---: |
| Gültig | ns/op | 1’913 [1’722, 2’002] | 1’614 [1’577, 1’680] | 0,860 [0,813; 0,910] |
| Gültig | Bytes/op | 3’018 [3’011, 3’033] | 2’602 [2’594, 2’609] | 0,861 [0,859; 0,864] |
| Beschädigt | ns/op | 2’011 [1’766, 2’269] | 1’967 [1’821, 2’228] | 0,986 [0,903; 1,077] |
| Beschädigt | Bytes/op | 3’399 [3’390, 3’421] | 3’063 [3’045, 3’123] | 0,906 [0,896; 0,916] |

Die Allokationszunahme aus dem P3.2-Zwischenstand ist damit behoben.
Die Zeit des beschädigten Direktfalls bleibt statistisch unentschieden.
Die vollständigen lokalen Berichte für 60’036 Objekte je XTF-Version
sind bytegleich mit B. Die Referenzzwischenkontrolle liefert für alle
drei Speicherbackends vollständige, gleiche CLI-Berichte über
13’200 Objekte. Beide Kontrollen gehören noch vor die Hauptmatrix.

Die Gradle-Auswahl umfasst 250 Validierungs-, 86 Geometrie- und
44 Validator-CLI-Tests ohne Fehler oder übersprungene Fälle. Ein Test
prüft zwei verschachtelt genutzte Sessions am selben Plan, mit je
unterschiedlicher Reihenfolge des ersten Auftretens, 150 gleichen
Zähleranwendungen und begrenzten Beispielen. Der bestehende Test über
100’000 Objekte prüft Constraintzähler und vollständige Fehlerzählung.
Das unabhängige Review liegt unter `p33/review`.

Das unabhängige Review hat den Produktdiff freigegeben und die
Zuordnung der Messung sowie eine gezielte Kontrolle für abgeleitete
LINEATTR-Werte verlangt. `p33/lineattrs` enthält die B/C-Gegenprobe.
Zwei Objekte beziehen ihre abgeleitete Oberfläche aus demselben Ziel.
Die bytegleichen SDK-Berichte enthalten in derselben Reihenfolge
zwei global ungeprüfte Regeln der Linienstruktur. Beide haben einen
leeren Slot, je zwei Kandidaten und den Status `UNSUPPORTED`.
Die bestehende parametrisierte Gegenprobe für Malformed-Nachkommen
im unpassenden Container wurde im Review erneut mit und ohne Rundung
ausgeführt. Der Isolationstest prüft nach der Testkorrektur
Diagnosecode, Pfad und TID der aufbewahrten Beispiele ausdrücklich.

Die C-Zeitzeilen aus P3.3 referenzieren den Elterncommit plus
Arbeitsbaumdiff. Der Produktdiff und die Prüfsummen der installierten
Artefakte liegen in `p33/checked`. Das Nachreview bindet denselben
Produktdiff an die korrigierte Dokumentation und Testassertion.
