# Lokale Validator-Performance

## P3-Abnahmeentscheidung vom 1. Dezember 2026

Der Auftraggeber akzeptiert die sieben unentschiedenen Zeitgates und
die sechs belegten Peak-RSS-Regressionen der [abschliessenden P3-Matrix](#erneute-vollständige-p3-matrix-gegen-d)
für den vermessenen Produktstand `7793e335c4479ecf9a3250a82584cdbd19308a5d`.
Die übrigen RSS-Zellen behalten den in der Matrix ausgewiesenen Status.

P4 beginnt auf dem integrierten Stand `a613a045ca8bbfecf18b5f8e7b243685e2cbcb1e`
mit der späteren TeaVM-Korrektur `7bb95e38bfdaf2e281a81893996a01254bb5fd1b`.
Sämtliche P4-Gates gelten für den Vergleich mit diesem Stand unverändert.
[P3-Integration](https://github.com/edigonzales/interlis-java/pull/47)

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

## P3.4 – Gesamtabnahme gegen B nach P2

Ausgangsbranch ist `codex/validator-performance-baseline`.
B ist `d2c625c923effdd04129c801930b99a3399c6d91`. Der gemessene
Produktstand C auf `codex/validator-performance-singlepass` ist
`46a5665d50538a3d7e449c4ed5802d158ab69d52`. Beide Installationen
wurden in separaten sauberen Worktrees ausgeführt.

| Schritt | Lokaler Commit |
| --- | --- |
| P3.0 Baseline | `0daffc77` |
| P3.1 XTF | `e389b5e6` |
| P3.1 Speicher | `be11d7fb` |
| P3.1 Kern, tiefe Werte | `c2619512` |
| P3.2 Rundung | `96bde1cc` |
| P3.3 Zähler und Diagnosepfade | `46a5665d` |

`./gradlew check packageTest :interlis-validator-cli:installDist`
bestand am gemessenen Stand mit Java 25.0.5+8. Die JVM-Berichte
enthalten 2’039 Tests, die Paketberichte sechs Tests. Es gab keine
Fehler oder übersprungenen Tests. Die Paketprüfung umfasste den
SDK-Consumer und die Validator-Distribution. Der inkompatible
Java-SDK-Vertrag ist seit P3.1 auf 0.15 erhöht. Die CLI lehnt
`--budget` ab und behält `--max-diagnostics`.

Der Apple M5 lief unter macOS 27.0.1 am Netz. Die Hauptmessung nutzte
`-Xms256m -Xmx2g -XX:+UseG1GC`, denselben lokalen Offline-Modellbestand,
dieselben Eingabehashes und 16 Diagnosebeispiele im CLI. Die Messung
erfasste 1’012 Dataset-Prozesse und 88 separate Reader-plus-Local-
Prozesse. Je Fall blieben die ersten zwei Paare ungewertet. Die übrigen
20 Paare wechselten B/C und C/B. Es gab keine verworfenen Messwerte.
Zeit und RSS in den folgenden Tabellen sind Median [Minimum, Maximum]
der gewerteten Läufe. Die Intervallgrenzen sind vor dem Rundungsschritt
der Ausgabe ausgewertet worden.

17 der 23 Dataset-Zeitgates und beide Reader-plus-Local-Zeitgates
bestehen. Die sechs anderen Zeitintervalle umfassen 1. Beim Peak-RSS
besteht eine Zelle, neun weitere Zellen haben R ≤ 1 und U > 1. Sechs
haben R > 1 und umfassen 1. Sieben haben L > 1 und belegen eine
RSS-Regression. **P3 ist mit diesem Ergebnis nicht gesamtabgenommen.**

### Dataset-Zeit und Peak-RSS

| Workload / storage | Baseline time s | Candidate time s | Time R [L, U] | Time decision | Baseline peak RSS MiB | Candidate peak RSS MiB | RSS R [L, U] | RSS decision |
| --- | ---: | ---: | ---: | --- | ---: | ---: | ---: | --- |
| scalar-23 / memory | 2.26 [2.18, 2.44] | 2.14 [2.06, 2.35] | 0.947903383 [0.931956587, 0.964123046] | Passed | 488.88 [480.34, 514.88] | 488.11 [473.69, 537.55] | 0.998858531 [0.987351073, 1.010500108] | Inconclusive (check retention) |
| scalar-24 / memory | 2.36 [2.31, 2.65] | 2.20 [2.17, 2.28] | 0.928416631 [0.915858400, 0.941147060] | Passed | 489.38 [475.88, 539.02] | 486.80 [479.22, 560.88] | 0.997052434 [0.974015006, 1.020634744] | Inconclusive (check retention) |
| geometry / memory | 1.66 [1.59, 1.78] | 1.70 [1.58, 2.18] | 1.034758150 [0.997835803, 1.073046713] | Inconclusive | 480.20 [418.75, 543.55] | 423.22 [383.61, 551.06] | 0.922066047 [0.863368779, 0.984753927] | Passed |
| scalar-23 / mvstore | 2.54 [2.49, 2.80] | 2.43 [2.38, 2.64] | 0.949009518 [0.937094963, 0.961075558] | Passed | 476.22 [401.02, 515.16] | 474.22 [469.27, 509.41] | 1.023392447 [0.992414291, 1.055337585] | Open |
| scalar-24 / mvstore | 2.62 [2.56, 2.71] | 2.46 [2.42, 2.55] | 0.940044769 [0.927363095, 0.952899864] | Passed | 483.99 [464.59, 550.36] | 480.02 [458.56, 552.22] | 0.990873712 [0.952957207, 1.030298849] | Inconclusive (check retention) |
| geometry / mvstore | 1.78 [1.72, 1.86] | 1.76 [1.68, 2.20] | 1.004754137 [0.976991656, 1.033305523] | Inconclusive | 472.45 [400.36, 537.89] | 466.26 [403.44, 505.09] | 0.973142747 [0.927036568, 1.021542019] | Inconclusive (check retention) |
| scalar-23 / file-pool | 3.15 [3.03, 3.37] | 3.03 [2.93, 3.22] | 0.962280380 [0.950835983, 0.973862524] | Passed | 408.57 [391.05, 414.83] | 404.34 [392.88, 424.94] | 1.002820038 [0.988352624, 1.017499225] | Open |
| scalar-24 / file-pool | 3.30 [3.16, 3.60] | 3.14 [2.98, 3.57] | 0.957452440 [0.933288845, 0.982241650] | Passed | 401.73 [380.16, 459.83] | 410.06 [377.48, 480.19] | 1.037241277 [1.003149057, 1.072492129] | Regression |
| geometry / file-pool | 1.90 [1.84, 2.36] | 1.87 [1.82, 2.04] | 0.974813274 [0.950214821, 1.000048514] | Inconclusive | 478.33 [413.39, 503.53] | 462.61 [398.19, 495.95] | 0.955759011 [0.906153358, 1.008080233] | Inconclusive (check retention) |
| so-buildings / mvstore | 5.75 [5.50, 6.30] | 5.13 [4.87, 5.32] | 0.885176901 [0.868567442, 0.902103981] | Passed | 654.36 [605.63, 683.08] | 670.79 [618.31, 757.23] | 1.037340580 [1.016504049, 1.058604222] | Regression |
| so-geology / mvstore | 2.86 [2.78, 3.21] | 2.74 [2.68, 2.92] | 0.960816077 [0.942158159, 0.979843485] | Passed | 398.09 [376.36, 458.59] | 407.30 [381.72, 432.19] | 1.014080332 [0.983476152, 1.045636865] | Open |
| so-buildings / file-pool | 5.57 [5.22, 6.19] | 4.93 [4.66, 5.42] | 0.889696385 [0.865379609, 0.914696450] | Passed | 457.10 [437.86, 479.09] | 460.49 [419.22, 482.19] | 1.004705712 [0.984880201, 1.024930309] | Open |
| so-geology / file-pool | 2.83 [2.77, 2.95] | 2.81 [2.70, 2.88] | 0.983373522 [0.970549106, 0.996367395] | Passed | 394.91 [382.69, 405.44] | 409.08 [370.14, 484.58] | 1.067510565 [1.025890339, 1.110819319] | Regression |
| unique-four-23 / memory | 1.20 [1.18, 1.57] | 1.17 [1.12, 1.30] | 0.962026628 [0.935497527, 0.989308048] | Passed | 384.57 [375.16, 392.14] | 402.90 [393.48, 409.09] | 1.044860586 [1.038156841, 1.051607619] | Regression |
| unique-four-23 / mvstore | 1.37 [1.34, 1.44] | 1.34 [1.29, 1.54] | 0.979073911 [0.962061915, 0.996386728] | Passed | 378.83 [374.03, 384.81] | 381.59 [373.80, 395.13] | 1.011455752 [1.005030388, 1.017922196] | Regression |
| unique-four-23 / file-pool | 1.69 [1.65, 1.78] | 1.65 [1.60, 1.83] | 0.980389615 [0.960373587, 1.000822815] | Inconclusive | 320.46 [314.14, 359.02] | 320.80 [317.23, 324.77] | 0.994996891 [0.981111874, 1.009078414] | Inconclusive (check retention) |
| unique-text-23 / memory | 1.06 [1.04, 1.15] | 1.01 [0.99, 1.19] | 0.949868521 [0.929528498, 0.970653626] | Passed | 306.56 [303.09, 308.55] | 313.96 [311.42, 318.25] | 1.026161277 [1.022205489, 1.030132373] | Regression |
| unique-composite-24 / memory | 1.67 [1.64, 1.81] | 1.52 [1.49, 1.62] | 0.909535570 [0.895295119, 0.924002528] | Passed | 379.48 [374.22, 384.78] | 379.39 [374.59, 386.48] | 1.000687156 [0.996495436, 1.004896508] | Open |
| unique-text-23 / mvstore | 1.18 [1.17, 1.28] | 1.12 [1.09, 1.18] | 0.941430252 [0.927365653, 0.955708157] | Passed | 308.94 [303.44, 346.91] | 307.19 [303.72, 310.72] | 0.990209319 [0.976766721, 1.003836918] | Inconclusive (check retention) |
| unique-composite-24 / mvstore | 1.84 [1.81, 1.93] | 1.69 [1.64, 1.88] | 0.933389834 [0.913728998, 0.953473716] | Passed | 378.31 [374.94, 438.95] | 377.79 [371.05, 392.19] | 0.993929691 [0.976871693, 1.011285553] | Inconclusive (check retention) |
| p2-reference-24 / memory | 1.14 [1.10, 1.23] | 1.14 [1.10, 1.26] | 1.000147702 [0.984620758, 1.015919499] | Inconclusive | 297.75 [291.31, 301.14] | 301.41 [294.66, 306.23] | 1.015951478 [1.008095025, 1.023869160] | Regression |
| p2-reference-24 / mvstore | 1.29 [1.21, 1.59] | 1.26 [1.21, 1.46] | 0.972642433 [0.951237424, 0.994529103] | Passed | 299.49 [293.05, 305.78] | 297.33 [292.69, 310.02] | 0.998136615 [0.987614803, 1.008770523] | Inconclusive (check retention) |
| p2-reference-24 / file-pool | 1.33 [1.28, 1.48] | 1.32 [1.25, 1.44] | 0.984223915 [0.959717021, 1.009356605] | Inconclusive | 289.47 [285.00, 297.63] | 292.83 [284.98, 298.81] | 1.007866543 [0.998942376, 1.016870435] | Open |

### Reader plus lokale Validierung

Je Lauf wurden 60’036 Objekte in drei Baskets verarbeitet. B und C
erreichen je 1’740’108 lokale Regelanwendungen. Der Leser und die
lokale Prüfung werden nach der Modell- und Planvorbereitung in
frischen JVMs ohne explizites In-Prozess-Warmup gemessen.

| XTF | Baseline time s | Candidate time s | Time R [L, U] | Time decision |
| --- | ---: | ---: | ---: | --- |
| 23 | 0.89 [0.87, 0.94] | 0.76 [0.73, 0.80] | 0.841290482 [0.829010638, 0.853752224] | Passed |
| 24 | 0.96 [0.94, 1.03] | 0.79 [0.77, 0.83] | 0.818830293 [0.804854344, 0.833048929] | Passed |

### Fachliche und strukturelle Kriterien

| ID | Ergebnis und Nachweis |
| --- | --- |
| F1 | Alle 23 vollständigen SDK-Berichte stimmen mit B überein. Beide vollständigen lokalen Berichte sind bytegleich. Verglichen wurden auch Coverage, nicht ausgeführte Regeln, Beispiele, Datenorte und Reihenfolge. |
| F2 | Die vorhandenen Fehlertransfers werden vollständig gelesen. Ein gezielter Transfer je XTF-Version liefert an drei Stellen fehlerhafte Zahl-, Boolean-, Datum-/Zeit-, Referenz-, Ordnungs- und Geometriewerte. Beide Lanes prüfen sieben Objekte bis zum Ende und melden je 30 Verletzungen, darunter je drei unabhängige Bereichs- und Constraintverletzungen. Der CLI-Exit ist 1 und `completed=true`. |
| F3 | Ownership erkennt Fehler vor Auswahl und Aufbewahrung. `DatasetMalformedValueTest` prüft REFERENCE- und nicht selektierte Werte und zwei Vorkommen desselben fehlerhaften Werts unter einem unpassenden Container. |
| F4 | Beide XTF-Versionen melden bei 30’000 Fehlern alle Verstösse mit 16 Beispielen. Die kurzen Fehlertransfers zeigen je nach Maximum drei oder 30 Beispiele. Die drei gespeicherten Beispiele entsprechen exakt dem Anfang der vollständigen Liste. |
| F5 | `GeometryAndIdentityTest` und die XTF23-LINEATTR-Probe prüfen unveränderte und geänderte Pfade, Halbwerte beider Vorzeichen, verschiedene Skalen, Lexeme, Basket-Bindings und deaktivierte Rundung. |
| F6 | FFF, AREA, SURFACE, Kreisbögen, Löcher, Multi-Geometrien und beschädigte Teilgeometrien sind geprüft. Die Topologie-, Evidenz- und Fehlerberichte stimmen mit B überein. Bestehende fehlende Voraussetzungen und unentscheidbare analytische Ergebnisse bleiben separat ausgewiesen. |
| F7 | Ownership, Snapshot, Typ, tatsächlicher Slot, Translationen und eingebettete Rollen werden geprüft. Die abgeleitete LINEATTR-Gegenprobe zeigt zwei nicht ausgeführte Regeln mit leerem Slot und je zwei Kandidaten in gleicher Reihenfolge. |
| F8 | Header und Payload bleiben getrennt. Retention, ein gemeinsamer UNIQUE-Durchlauf, Referenzen, Listen/Bags, NULL/UNDEFINED, WHERE-/BASKET-Scopes und Hostfunktionen sind in den SDK-Vergleichen, den Store-Spuren und den JVM-Fachtests abgedeckt. |
| F9 | Die benannten Pipelinequoten sind gelöscht. Laufende Gegenproben umfassen über eine Million Identitäten, 340’000 Werte, 17 MiB Textwerte über mehrere Felder, einen 256-MiB-Payload, einen Key über 8 MiB und 600’001 AREA-Positionsbesuche. Der Nachweis für die frühere Million AREA-Paare bleibt der eingegrenzte Quell-/API- und Skalierungsnachweis aus P3.1. |
| F10 | Die SDK-Probe über 420 Strukturen mit je einer LIST-Kante erreicht Änderung, Store-Roundtrip und spätere Hostauswertung. Separate Tests prüfen Abbruch beim Lesen und Schreiben tiefer Werte. Die XTF-XML-Tiefengrenze bleibt in der Grenztabelle ausgewiesen. |
| F11 | Abbruch am langen Wert, beim Storezugriff und im Abschluss, technische Store-Fehler und Cleanup sowie ungültige Tags, überlaufende Längen und unvollständige Records werden durch die JVM-Fälle abgedeckt. Die Prüfung zählt solche Abbrüche getrennt von vollständig gelesenen fachlichen Fehlern. |
| F12 | Die drei Backends liefern gleiche fachliche Berichte. Getrennte Sessions am selben Plan haben eigene Zähler, Reihenfolgen und Beispiele. SDK-, Paket- und Vertragsprüfungen sind bestanden. |
| S1 | Im kurzen Dataset-Trace entfallen zwei Budget-Aufrufe und 13 Budget-Wertbesuche. Ownership bleibt bei 2/15, Rundung bei 2/15 und lokale fachliche Besuche bei 12. Im normalen gerundeten lokalen Pfad integriert C die Malformed-Erkennung in die Rundung. Ungerundet besucht der einzige erforderliche Rohwertpass dieselben 13 Feldwerte wie B. |
| S2 | Unveränderte Knoten einschliesslich Event und Objekt werden wiederverwendet. Tests prüfen Identität und betroffene Pfade. Source-Review prüft den Zeitpunkt der Ersatzcollections. Die direkten Allokationsquoten unverändert sind 0,315, 0,615 und 0,777. |
| S3 | Pro Session wird jeder beobachtete Slot- bzw. Constraint-Schlüssel einmal gespeichert. Bekannte Regeln verändern einen primitiven Zähler. Zwei verschachtelt genutzte Sessions belegen Reihenfolge und Isolation. |
| S4 | Die validen wiederholten Regeln liegen bei 3’018 → 2’602 Bytes/op, beschädigt bei 3’399 → 3’063 Bytes/op. Alle direkten Geometriefälle mit wenig oder vielen Änderungen haben L ≤ 1 für Zeit und Allokation. Die Acht-Segment-Zeitintervalle lassen weiterhin beide Richtungen zu. P3.3 ändert den gemessenen Pfad von `NumericRounding.prepare` für die vorbereitete, typisierte Geometrie nicht. |
| S5 | Die beobachteten Store- und Retention-Pfade bleiben fachlich und strukturell gleich. Die separaten Peak-RSS-Gates bleiben aufgrund der Messresultate teilweise offen oder verletzt. |

### Store und Finish

Im P2-Referenzfall öffnen B und C je zwei Objekt-Header-Scans. Pro Lane
entfallen 27’600 Header-GETs auf die Zielauflösung ohne Payload-GET im
Header-Pfad. Die 42’000 Payload-GETs gehören zu den benötigten
Vorkommens- und retained Zugriffen. Beide Lanes decodieren 26’400
retained Vorkommen. Im Composite-Fall startet UNIQUE einen gemeinsamen
Durchlauf, decodiert 50’000 Header und liest 40’000 Payloads. Die 10’000
ausgeschlossenen Kandidaten lösen hier keinen Payload-GET aus.

| Eingabe / Backend | Einträge nach Ingest → Finish | Logische Bytes nach Ingest → Finish | Physische Peak-Bytes |
| --- | ---: | ---: | ---: |
| Referenz / Memory | 26’409 → 26’409 | 6’196’714 → 6’196’714 | 0 |
| Referenz / MVStore | 26’409 → 26’409 | 6’302’314 → 6’302’314 | 6’684’672 |
| Referenz / File-Pool | 26’409 → 26’409 | 6’196’714 → 6’196’714 | 5’602’771 |
| Composite / Memory | 100’006 → 240’013 | 9’079’785 → 23’181’042 | 0 |

Alle Werte in der Tabelle sind in B und C gleich. Der Anstieg bei
Composite entsteht in beiden Lanes während der Abschlussarbeit.
Die separaten Methoden- und Store-Berichte unter `p34-store` sind
bytegleich. Der Speicher- und Grössenvergleich für neu erlaubte Werte
ist in P3.1 gesondert ausgewiesen.

Die Store-Prüfung der sieben RSS-Regressionszellen zeigt in B und C
gleiche logische Einträge und Bytes. Der Referenzbestand mit Memory
ist in `p34-store` belegt. Sechs weitere Zellen liegen unter
`p34/diagnostics/store-deltas`. In fünf dieser sechs Zellen ist auch
die physische Grösse gleich. Bei
SO-Gebäuden mit MVStore bleiben 224’423 Einträge und 14’363’333
logische Bytes je Lane gleich. Die Dateipeaks der drei einzelnen
B/C-Replays betragen in Bytes 243’052’544 / 243’085’312,
243’073’024 / 243’200’000 sowie 243’212’288 / 243’093’504.
Die Differenz wechselt ihre Richtung. Damit ergibt sich hier keine
reproduzierbare Zunahme physischer Store-Grössen. Der separate
RSS-Befund für diese Zelle bleibt bestehen.

### Profile und Ursachenprüfung

Die folgenden separaten JFR-Läufe liefern Allokationssamples und
beobachtete Heapwerte. Die Werte sind Prozessbeobachtungen. Die
zeitlich isolierte Direktprobe verwendet zusätzlich exakte
Thread-Allokationszähler im Messfenster. Die Profile gehören nicht
zur Hauptzeit- oder RSS-Statistik.

| Profil / Lane | Allokationssamples MiB | Heap used / committed / nach GC MiB | GCs | GC-Pausen ms | GC-CPU ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| unchanged / B | 2946.7 | 239.0 / 390.0 / 7.1 | 17 | 142.9 | 250.0 |
| dense / B | 6371.2 | 326.2 / 534.0 / 7.4 | 27 | 85.9 | 210.0 |
| singlepass-23 / B | 947.7 | 154.6 / 258.0 / 13.1 | 8 | 47.6 | 210.0 |
| singlepass-24 / B | 1102.4 | 155.9 / 356.0 / 15.4 | 8 | 53.9 | 220.0 |
| unchanged / C | 1881.5 | 283.9 / 472.0 / 7.3 | 12 | 46.9 | 150.0 |
| dense / C | 4978.0 | 295.4 / 482.0 / 7.6 | 24 | 61.5 | 290.0 |
| singlepass-23 / C | 883.3 | 154.9 / 310.0 / 13.1 | 7 | 39.7 | 170.0 |
| singlepass-24 / C | 968.1 | 156.0 / 258.0 / 15.6 | 7 | 43.2 | 160.0 |

Weitere JFR-Aufzeichnungen decken Skalare, mehrere UNIQUE-Fälle und
alle Referenzbackends ab. Die zwölf gezielten Diagnosereplays unter
`p34/diagnostics/replay` verwenden zusätzlich Native Memory Tracking und
GC-Heap-Logging. Die ursprüngliche Diagnosesonde war beim zweiten
Fall gescheitert, weil sie auf das bereits bereinigte temporäre
Verzeichnis der Hauptmessung zeigte. Die Diagnose wurde mit frischen
Verzeichnissen komplett neu ausgeführt. Die Hauptmessung blieb davon
unberührt.

Bei XTF24 mit File-Pool und bei SO-Gebäuden mit MVStore zeigt die
instrumentierte Gegenprobe je 62 MiB mehr belegten Heap-Rahmen in C.
Die Allokationssamples liegen gleichzeitig um 147 bzw. 1’013 MiB
tiefer. Der Heap nach GC liegt bei den Gebäuden 15,5 MiB tiefer.
Bei SO-Geologie mit File-Pool, Vierfach-UNIQUE im Memory-Backend
und Referenz mit Memory kippt die RSS-Richtung unter Instrumentierung.
Beim Text-UNIQUE-Fall zeigt die Probe 7,9 MiB mehr RSS,
3,7 MiB mehr Heap nach GC und 10,9 MiB mehr NMT-Compiler-Speicher am
Prozessende. Letzterer ist kein zeitgleicher Anteil des RSS-Maximums.

Die Daten zeigen Unterschiede bei Heap-Commitment, GC und JVM-internem
Speicher. Sie isolieren keine gemeinsame Produktursache für die sieben
RSS-Regressionen. Die Zeitintervalle der drei Geometriezellen,
des File-Pool-UNIQUE-Falls und beider betroffenen Referenzzellen
bleiben offen. Die diagnostisch instrumentierten Prozesse ersetzen
keine Hauptmessung. Es wurde keine Schwelle oder JVM-Einstellung
der Hauptmessung geändert.


### Zusätzliche Fehlerpfadmessung

Einzelwerte der Negativkontrollen gaben Anlass zu einer separaten
Paarmessung. Sie lief mit zwei ungewerteten und acht gewerteten Paaren
pro Fall, alternierender Reihenfolge und identischen Diagnosegrenzen.
Alle 80 Prozesse lieferten vollständige, je Fall gleiche Berichte.
Während dieser Zusatzmessung waren weitere Prozesse auf dem Rechner
aktiv. Einzelne Laufzeiten stiegen bis auf 21,64 s. Die Rohdaten
einschliesslich der Lastbeobachtung bleiben unter `p34/error-pairs`.
Die Zusatzmessung ist daher in der Zeitbewertung nicht entscheidbar.
Ihre Intervalle belegen keine Zeit- oder RSS-Regression im Fehlerpfad.

| Fehlerfall | B Zeit s | C Zeit s | Zeit R [L, U] | B RSS MiB | C RSS MiB | RSS R [L, U] |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| scalar-23-mixed | 5.95 [4.73, 9.87] | 5.57 [5.05, 9.26] | 0.966 [0.741, 1.259] | 429.07 [398.84, 492.11] | 438.30 [414.78, 476.67] | 1.004 [0.937, 1.077] |
| scalar-23-frequent | 5.05 [4.61, 19.14] | 5.93 [4.87, 16.93] | 1.090 [0.934, 1.273] | 481.30 [422.02, 525.34] | 485.16 [456.92, 552.48] | 1.029 [0.964, 1.099] |
| scalar-24-frequent | 7.65 [5.06, 16.75] | 7.65 [5.09, 21.64] | 1.062 [0.830, 1.360] | 524.77 [453.25, 592.09] | 480.91 [435.16, 555.81] | 0.922 [0.823, 1.032] |
| reference-memory | 1.39 [1.29, 1.68] | 1.36 [1.23, 2.41] | 1.026 [0.873, 1.206] | 296.64 [290.69, 300.62] | 300.65 [292.09, 307.81] | 1.012 [0.994, 1.031] |

Nach dem Rückgang der Rechnerlast wurde die vollständige Serie
einmal nach demselben Plan wiederholt. Wieder lieferten alle 80
Prozesse vollständige und über beide Lanes gleiche Berichte.
Die Zeiten der drei Skalarfälle haben nun U < 1. Die Referenzzeit
und alle vier Peak-RSS-Intervalle umfassen weiterhin 1. Die
Zusatzmessung bewertet ausschliesslich die auffälligen Fehlerfälle.
Die Rohdaten beider Serien bleiben erhalten.

| Fehlerfall | B Zeit s | C Zeit s | Zeit R [L, U] | B RSS MiB | C RSS MiB | RSS R [L, U] |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| scalar-23-mixed | 2.45 [2.39, 2.55] | 2.31 [2.20, 2.49] | 0.948 [0.913, 0.985] | 484.06 [475.33, 497.33] | 486.02 [477.39, 497.78] | 1.001 [0.987, 1.015] |
| scalar-23-frequent | 2.41 [2.40, 2.79] | 2.35 [2.29, 2.39] | 0.942 [0.897, 0.990] | 496.07 [486.55, 502.42] | 488.05 [482.78, 497.78] | 0.989 [0.972, 1.007] |
| scalar-24-frequent | 2.62 [2.50, 2.78] | 2.53 [2.45, 2.60] | 0.957 [0.936, 0.979] | 495.30 [491.69, 503.36] | 491.94 [479.59, 513.12] | 0.992 [0.975, 1.011] |
| reference-memory | 1.23 [1.18, 1.34] | 1.24 [1.18, 1.40] | 1.017 [0.982, 1.054] | 299.93 [293.50, 302.61] | 301.90 [293.00, 309.44] | 1.009 [0.990, 1.028] |

### Wiederholung und Reviewnachweis

Die Befehle sind mit ihren tatsächlichen Argumenten, Laufzeiten und
Exits unter `build/validator-benchmark/p34` aufgezeichnet. B und C
bezeichnen die oben genannten separaten Worktrees. R bezeichnet den
absoluten Pfad zu `build/validator-benchmark`.

```sh
./gradlew check packageTest :interlis-validator-cli:installDist
sh tools/benchmark-validator.sh p3-main "$B" "$C" p34-main
sh tools/verification/validator-coverage.sh "$B" "$C" "$R/p34-sdk-coverage" "$R/p34-main/timing.tsv"
sh tools/benchmark-validator.sh damaged "$B" "$C" p34-damaged
sh tools/benchmark-validator.sh p2-damaged "$B" "$C" p34-p2-damaged
sh tools/benchmark-validator.sh p2-frequent-24 "$B" "$C" p34-p2-frequent-24
sh tools/benchmark-validator.sh controls "$B" "$C" p34-controls
sh tools/benchmark-validator.sh profile "$B" "$C" p34-profile-scalar scalar
sh tools/benchmark-validator.sh profile "$B" "$C" p34-profile-p2-reference p2-reference
sh tools/benchmark-validator.sh profile "$B" "$C" p34-profile-dataset dataset
```

Die eingefrorenen Eingabemanifeste sind `continue-inputs.sha256`,
`p2-reference-inputs.sha256` und `p2-extra-inputs.sha256`. Die
Hauptmessung enthält zusätzlich die Installationshashes beider Lanes
und die Umgebung in `p34-main/environment.txt`. Die Probequellen
wurden je Lane kompiliert. Die SHA-256-Werte binden den jeweiligen
SDK-Store-Probequelltext und die beiden Reader-plus-Local-Proben.

| Probe | B SHA-256 | C SHA-256 |
| --- | --- | --- |
| SDK Store | `d33bdd6d2a915f5a6a506747d842c036d92876fa6fc575fa6d3b0fc7ee78e44e` | `ae6d6f0925336bcdd32fde7f8da09d8bfc98e794384a2111765fdeca48a1be40` |
| Reader plus lokale Validierung | `351873c1981d3585d1a3540afe87ee9dd19e25f72bac6751d90b6563ad3b8987` | `29b40664fea36903ed5d0aaa53cc8dac46b08343b9b4b3e91ef24ecee1c5aeac` |

Die unabhängigen Prüfungen verwenden OpenCode 2.3.0 und
`deepseek/deepseek-flash`. Die jeweilige Ablage enthält den
Befehlsverlauf, den geprüften Stand und die Reviewantwort. Die
Nachreviews dokumentieren die bearbeiteten Befunde.

| Prüfung | Ablage unter `build/validator-benchmark` |
| --- | --- |
| P3.0 | `p30/review`, `p30/review-followup` |
| P3.1 XTF | `p31-xtf/review`, `p31-xtf/review-followup` |
| P3.1 Speicher | `p31-storage/review`, `p31-storage/review-followup` |
| P3.1 Kern | `p31-core/review`, `p31-core/review-followup` |
| P3.2 | `p32/review`, `p32/review-followup` |
| P3.3 | `p33/review`, `p33/review-followup` |
| P3.4 | `p34/review`, `p34/review-followup` |

Das Abschlussreview hat Zeit- und RSS-Gates aus den Rohdaten
nachgerechnet und die Berichte byteweise verglichen. Es bestätigt
die fehlende Gesamtabnahme und sieht in den vorliegenden Profilen
keinen auf einen Produktpfad eingegrenzten Korrekturbefund. Der
vollständige Diff von B zur gemessenen C-Revision ist in
`p34/review/product.diff` mit SHA-256 festgehalten. Die beiden
Reviewhinweise betrafen die Zuordnung der zusätzlichen Store-Proben
und die Ablage dieses Produktdiffs.

## P3-Nachuntersuchung – Peak-RSS und offene Zeitgates

Die Nachuntersuchung verwendet dieselben Modelle, Eingaben, Backends
und Releases B und C wie die Hauptmessung. Die Builds der vier
Zwischenstände stammen aus sauberen, separaten Worktrees. Die
Binärhashes und vollständigen SHAs liegen unter
`build/validator-benchmark/p35-rss`.

### Vergleich der Implementierungsstände

Vier Läufe pro Implementierungsstand und Fall, mit umgekehrter
Reihenfolge je Paar und verschobenem Start je Paarblock. Die Zellen
zeigen den Median der Gesamtlaufzeit in s und des Peak-RSS in MiB.
Die kurze Reihe verfolgt Änderungen zwischen den Ständen.

B ist `d2c625c9`. Die Zwischenstände sind XTF `e389b5e6`, Storage
`be11d7fb`, Core `c2619512` und Rundung `96bde1cc`. C ist
`46a5665d`. Jeder Lauf liefert den kanonischen Bericht der
Hauptmessung und räumt seinen temporären Store auf.

| Fall | B | xtf | storage | core | rounding | C |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| scalar-24-file-pool | 3.08 / 454.2 | 3.16 / 445.1 | 2.98 / 467.3 | 2.98 / 452.2 | 2.96 / 443.9 | 2.90 / 448.3 |
| so-buildings-mvstore | 5.36 / 621.3 | 5.49 / 625.8 | 5.33 / 646.3 | 5.31 / 641.5 | 5.06 / 632.7 | 4.71 / 676.4 |
| so-geology-file-pool | 2.48 / 392.3 | 2.53 / 393.4 | 2.57 / 398.4 | 2.54 / 401.1 | 2.49 / 387.3 | 2.46 / 402.0 |
| unique-four-23-memory | 1.05 / 387.9 | 1.08 / 402.6 | 1.04 / 391.8 | 1.04 / 403.8 | 1.03 / 398.4 | 1.04 / 410.4 |
| unique-four-23-mvstore | 1.19 / 378.6 | 1.19 / 387.9 | 1.21 / 383.4 | 1.15 / 386.5 | 1.15 / 380.1 | 1.17 / 397.7 |
| unique-text-23-memory | 0.93 / 305.8 | 0.95 / 310.5 | 0.94 / 307.6 | 0.94 / 308.4 | 0.92 / 308.7 | 0.91 / 314.2 |
| p2-reference-24-memory | 0.99 / 294.1 | 0.97 / 300.7 | 0.98 / 296.9 | 0.97 / 301.2 | 0.99 / 300.8 | 0.97 / 297.9 |

### Separater B/C-Vergleich

Die ursprüngliche B/C-Abnahmematrix bleibt im Bericht. Aus dieser
Matrix gehen die sieben RSS-Regressionen und sechs offenen Zeitgates
in die Nachmessung ein. Hinzu kommen fünf weitere Zellen, deren
RSS-Punktschätzer in der ursprünglichen B/C-Matrix über 1 lagen.
Sie verwendet erneut zwei ungewertete und 20 gewertete alternierende
Paare, 300 s Timeout und die unveränderten JVM-Optionen
`-Xms256m -Xmx2g -XX:+UseG1GC`. Jeder Prozess liefert denselben
kanonischen Fachbericht. Die Werte sind Median [Minimum, Maximum];
die gepaarten Intervalle beruhen auf ungerundeten Ergebnissen.

| Fall | Messgrösse | B | C | R [L, U] | Befund |
| --- | --- | ---: | ---: | ---: | --- |
| scalar-24-file-pool | Zeit s | 3.18 [3.02, 3.57] | 3.03 [2.90, 3.29] | 0.936811060 [0.915968156, 0.958128245] | Bestanden |
| scalar-24-file-pool | RSS MiB | 404.02 [389.28, 475.81] | 415.53 [386.58, 486.44] | 1.019770871 [0.980097819, 1.061049835] | Offen |
| so-buildings-mvstore | Zeit s | 5.67 [5.27, 6.85] | 4.90 [4.64, 6.88] | 0.885306685 [0.853862183, 0.917909169] | Bestanden |
| so-buildings-mvstore | RSS MiB | 649.27 [563.88, 669.17] | 668.15 [627.45, 723.03] | 1.045148335 [1.021456826, 1.069389342] | Regression |
| so-geology-file-pool | Zeit s | 2.59 [2.52, 2.71] | 2.51 [2.44, 2.89] | 0.973260514 [0.956492232, 0.990322761] | Bestanden |
| so-geology-file-pool | RSS MiB | 391.97 [368.08, 418.62] | 403.31 [378.00, 463.91] | 1.031532743 [0.999065728, 1.065054851] | Offen |
| unique-four-23-memory | Zeit s | 1.07 [1.05, 1.15] | 1.02 [1.00, 1.05] | 0.945070055 [0.932207955, 0.958109618] | Bestanden |
| unique-four-23-memory | RSS MiB | 388.49 [374.39, 404.25] | 409.41 [403.97, 433.38] | 1.060418062 [1.049226371, 1.071729131] | Regression |
| unique-four-23-mvstore | Zeit s | 1.21 [1.17, 1.36] | 1.19 [1.15, 1.23] | 0.969310246 [0.951634003, 0.987314818] | Bestanden |
| unique-four-23-mvstore | RSS MiB | 379.51 [372.55, 398.41] | 388.05 [381.50, 408.42] | 1.023562699 [1.013793371, 1.033426169] | Regression |
| unique-text-23-memory | Zeit s | 0.96 [0.94, 1.00] | 0.91 [0.89, 1.07] | 0.967803584 [0.945208538, 0.990938760] | Bestanden |
| unique-text-23-memory | RSS MiB | 305.98 [300.47, 309.20] | 313.12 [307.03, 317.95] | 1.023768187 [1.018776650, 1.028784180] | Regression |
| p2-reference-24-memory | Zeit s | 1.01 [1.00, 1.05] | 1.01 [0.98, 1.06] | 0.996975880 [0.986972908, 1.007080232] | Offen |
| p2-reference-24-memory | RSS MiB | 297.46 [292.06, 306.91] | 301.72 [294.38, 306.06] | 1.012683639 [1.004560530, 1.020872433] | Regression |
| geometry-memory | Zeit s | 1.67 [1.63, 1.82] | 1.66 [1.59, 1.78] | 0.990775157 [0.968686530, 1.013367462] | Offen |
| geometry-memory | RSS MiB | 465.00 [398.42, 510.94] | 467.30 [401.64, 505.11] | 0.983245034 [0.945091790, 1.022938519] | Offen (R ≤ 1) |
| geometry-mvstore | Zeit s | 1.77 [1.69, 1.92] | 1.77 [1.67, 1.87] | 0.999949749 [0.982230286, 1.017988872] | Offen |
| geometry-mvstore | RSS MiB | 465.59 [398.11, 519.28] | 412.66 [396.48, 480.14] | 0.944032322 [0.901587443, 0.988475418] | Bestanden |
| geometry-file-pool | Zeit s | 1.74 [1.69, 1.85] | 1.75 [1.70, 2.03] | 1.010554232 [0.984087446, 1.037732836] | Offen |
| geometry-file-pool | RSS MiB | 479.66 [403.62, 533.97] | 462.84 [401.36, 597.36] | 0.970678755 [0.912499865, 1.032566997] | Offen (R ≤ 1) |
| unique-four-23-file-pool | Zeit s | 1.63 [1.56, 1.79] | 1.52 [1.47, 1.68] | 0.935812893 [0.913314669, 0.958865330] | Bestanden |
| unique-four-23-file-pool | RSS MiB | 324.69 [303.73, 361.67] | 320.15 [312.94, 323.69] | 0.960207934 [0.935861040, 0.985188224] | Bestanden |
| p2-reference-24-file-pool | Zeit s | 1.17 [1.12, 1.34] | 1.15 [1.12, 1.23] | 0.979466854 [0.961151837, 0.998130868] | Bestanden |
| p2-reference-24-file-pool | RSS MiB | 290.37 [283.11, 293.83] | 291.10 [284.73, 298.89] | 1.004504984 [0.997248710, 1.011814058] | Offen |
| scalar-23-mvstore | Zeit s | 2.69 [2.63, 2.93] | 2.58 [2.52, 2.74] | 0.954271729 [0.939409078, 0.969369525] | Bestanden |
| scalar-23-mvstore | RSS MiB | 475.73 [420.19, 485.47] | 471.41 [417.69, 483.41] | 0.983532513 [0.953332340, 1.014689384] | Offen (R ≤ 1) |
| scalar-23-file-pool | Zeit s | 3.20 [3.11, 3.48] | 3.08 [2.97, 3.32] | 0.951120560 [0.938855409, 0.963545943] | Bestanden |
| scalar-23-file-pool | RSS MiB | 405.77 [395.70, 427.53] | 409.30 [398.97, 481.36] | 1.015114232 [0.990286573, 1.040564350] | Offen |
| so-geology-mvstore | Zeit s | 2.80 [2.71, 3.01] | 2.70 [2.61, 2.79] | 0.962552011 [0.950077795, 0.975190011] | Bestanden |
| so-geology-mvstore | RSS MiB | 394.34 [376.41, 468.30] | 405.05 [377.47, 444.39] | 1.001103977 [0.966102357, 1.037373695] | Offen |
| so-buildings-file-pool | Zeit s | 5.49 [5.18, 5.65] | 4.81 [4.61, 4.93] | 0.876384864 [0.863885093, 0.889065498] | Bestanden |
| so-buildings-file-pool | RSS MiB | 469.19 [436.80, 480.28] | 468.73 [435.75, 490.31] | 1.004985229 [0.982908067, 1.027558268] | Offen |
| unique-composite-24-memory | Zeit s | 1.63 [1.60, 1.81] | 1.48 [1.44, 1.66] | 0.902262934 [0.888101305, 0.916650384] | Bestanden |
| unique-composite-24-memory | RSS MiB | 378.88 [362.89, 384.03] | 378.99 [364.17, 384.42] | 1.001715340 [0.997690652, 1.005756263] | Offen |

Bei SO-Gebäuden/MVStore, Vierfach-UNIQUE/Memory und MVStore,
Text-UNIQUE/Memory und Referenz/Memory liegen die neuen unteren
RSS-Intervallgrenzen erneut über 1. Bei XTF 2.4/File-Pool und
SO-Geologie/File-Pool umfassen die Intervalle 1 und R bleibt über 1.
Die neue Reihe weist die Zeiten von Vierfach-UNIQUE/File-Pool und
Referenz/File-Pool unter der Baseline aus. Alle drei Geometriezeiten
und die Referenzzeit mit Memory bleiben in dieser Reihe offen.

### Heap-Belegung, GC und Produktallokation

Die separate Phasensonde liest die Allokationsbytes des
Validator-Threads über `ThreadMXBean`. In einem eigenen Lauf misst
sie den belegten Java-Heap nach erzwungener vollständiger GC.
Die Werte pro Phase sind unabhängig von Store-Bytes und Prozess-RSS.

Bei SO-Gebäuden/MVStore nimmt die Allokation während der Aufnahme
von 9’358 auf 8’170 MiB ab. Nach vollständiger GC belegt diese
Phase 53,36 MiB in B und 53,19 MiB in C. Die live beobachtete Menge
bei Vierfach-UNIQUE, Text-UNIQUE und Referenz bleibt ebenfalls in
derselben Grössenordnung. Ein mit der Eingabemenge wachsender
Retentionsunterschied zeigt sich in diesen Messpunkten nicht.

Im Diagnoseprofil mit adaptivem G1 liegen Rundung und C beim
Gebäude-Bestand bei 647,3 und 669,5 MiB Peak-RSS, bei
Vierfach-UNIQUE/Memory bei 402,4 und 412,9 MiB. Mit auf 768 MiB
festgelegtem und vorberührtem Heap liegen die Paarmediane bei
961,6 und 957,1 MiB sowie 912,8 und 912,0 MiB. Dieser Eingriff
ändert die physische Heap-Belegung der Sonde. Bei gleicher
768-MiB-Heapgrösse ohne Vorberühren liegen die Mediane bei
706,2 / 696,3 MiB und 633,1 / 636,5 MiB. Damit verschwindet
der Gebäudeabstand bereits mit fester Heapgrösse.
Bei Vierfach-UNIQUE bleibt ohne Vorberühren eine kleinere
Differenz. Zusammen mit den gleichen Live- und Store-Werten
grenzt das die Befunde auf die JVM-Heap-Belegung und deren
GC-Verlauf ein. Die Messung weist keinen einzelnen Auslöser
innerhalb von G1 nach. Diese Läufe bleiben ausserhalb der
P3-Akzeptanzstatistik.

### Korrektur im Store-Decoder

In der Referenzprobe steigt der Median der Threadallokation im
Abschluss von 387,5 MiB in B auf 406,6 MiB in C. Die separaten
JFR-Stacks zeigen zusätzliche Stack-Arrays, Iteratorfortsetzungen
und Consumer des in P3.1 entstandenen iterativen Recorddecoders.
Der neue Decoder legt den Stack erst beim ersten ausstehenden
Unterwert an. Skalare Felder werden direkt in gespeicherter
Reihenfolge dekodiert. Für echte Verschachtelung wächst der
Stack weiter und Cancellation wird innerhalb langer Werte geprüft.

Vier neue Phasenreplays je Stand liefern identische vollständige
SDK-Berichte und gleiche Einträge und Bytes. Die Werte zeigen
Threadallokation beim Abschluss in MiB.

| Fall | B | C | Korrektur D |
| --- | ---: | ---: | ---: |
| XTF 2.4/File-Pool | 2’033,31 [1’986,68; 2’042,80] | 2’085,87 [2’074,68; 2’099,19] | 2’042,33 [2’012,91; 2’052,62] |
| Referenz/Memory | 387,49 [386,79; 388,70] | 406,57 [404,26; 406,93] | 386,36 [385,41; 387,14] |

Der Referenzfall erreicht wieder Baseline-Niveau. Bei XTF 2.4
bleibt in dieser Abschlussphase zusätzliche Allokation gegenüber B.
Die gezielten Validierungs- und CLI-Tests prüfen die Store-Roundtrips,
tiefe Werte und Cancellation. Eine neue Gegenprobe prüft die
empfindliche Fortsetzung nach einer verschachtelten Collection
und die gespeicherte Reihenfolge sowohl der Felder als auch der
Kinder.

Sechs kurze CLI-Replays je Stand. Angegeben ist der Median der
Gesamtlaufzeit in s und des Peak-RSS in MiB.

| Fall | B | C | D |
| --- | ---: | ---: | ---: |
| scalar-24-file-pool | 3.06 / 405.7 | 2.90 / 408.0 | 2.83 / 399.2 |
| p2-reference-24-memory | 0.97 / 298.8 | 0.94 / 301.1 | 0.94 / 296.2 |

D ist Commit `7793e335c4479ecf9a3250a82584cdbd19308a5d`.
Das Produktreview mit OpenCode 2.3.0 und `deepseek/deepseek-flash`
prüfte den Pfad einschliesslich Tiefe und gespeicherter Reihenfolge.
Der aufgezeigte Abbruchpunkt bei leeren Strukturen ist wieder
vorhanden und durch einen gezielten Regressionstest abgesichert.
Das unabhängige Nachreview hat den finalen Codec-Diff und die
erneuten B/C/D-Proben geprüft. Beide Reviews liegen in
`p35-rss/codec-review` und `p35-rss/codec-review-followup`.

`./gradlew check packageTest :interlis-validator-cli:installDist`
bestand im separaten D-Worktree mit 2’041 JVM-Tests und sechs
Pakettests ohne Fehler oder übersprungene Tests. Die frisch
gebaute CLI-Installation ist bytegleich mit der gezielt
vermessenen D-Installation. Der öffentliche SDK-Vertrag bleibt
bei 0.15.

### Erneute vollständige P3-Matrix gegen D

Die Hauptmessung verwendet wieder dieselben 23 Dataset-Zellen und
zwei Reader-plus-Local-Fälle. Sie enthält 1’012 Dataset- und 88
Reader-plus-Local-Prozesse, je 20 gewertete Paare. Es gelten
unverändert beide Zeitbedingungen R ≤ 1 und U ≤ 1 sowie die
unveränderten Peak-RSS-Regeln. Die alte Hauptmatrix B/C bleibt
als eigener Messstand erhalten.

Von 25 Zeitgates bestehen 18. Sieben sind unentschieden. Die
Matrix weist keine Zeitregression aus. Beim Peak-RSS bestehen zwei
Zellen direkt. Neun haben R ≤ 1 und U > 1. Sechs haben R > 1 mit
1 im Intervall. In sechs Zellen liegt L über 1.

| Workload / storage | Baseline time s | Candidate time s | Time R [L, U] | Time decision | Baseline peak RSS MiB | Candidate peak RSS MiB | RSS R [L, U] | RSS decision |
| --- | ---: | ---: | ---: | --- | ---: | ---: | ---: | --- |
| scalar-23 / memory | 2.33 [2.29, 2.58] | 2.19 [2.14, 2.26] | 0.929832565 [0.918413879, 0.941393221] | Passed | 488.46 [469.56, 535.38] | 486.58 [478.25, 496.61] | 0.992902119 [0.980798184, 1.005155427] | Inconclusive (check retention) |
| scalar-24 / memory | 2.41 [2.36, 2.56] | 2.26 [2.19, 2.43] | 0.939299091 [0.928173797, 0.950557735] | Passed | 489.71 [478.98, 558.30] | 487.34 [471.02, 516.16] | 0.984815208 [0.959994618, 1.010277533] | Inconclusive (check retention) |
| geometry / memory | 1.71 [1.61, 1.98] | 1.69 [1.62, 1.99] | 0.994241493 [0.953026688, 1.037238682] | Inconclusive | 493.30 [412.03, 588.06] | 465.62 [401.50, 563.67] | 0.943265577 [0.890642831, 0.998997487] | Passed |
| scalar-23 / mvstore | 2.56 [2.53, 2.64] | 2.43 [2.39, 2.48] | 0.946855867 [0.940066990, 0.953693772] | Passed | 476.39 [409.09, 486.14] | 474.08 [416.27, 483.94] | 0.995066956 [0.966493991, 1.024484639] | Inconclusive (check retention) |
| scalar-24 / mvstore | 2.72 [2.64, 2.91] | 2.59 [2.49, 2.74] | 0.944926251 [0.928027247, 0.962132980] | Passed | 478.18 [455.34, 536.11] | 475.53 [462.61, 551.91] | 1.002843202 [0.974193789, 1.032335147] | Open |
| geometry / mvstore | 1.85 [1.79, 1.94] | 1.84 [1.77, 2.14] | 1.012283245 [0.990203734, 1.034855083] | Inconclusive | 473.66 [409.94, 519.02] | 448.55 [401.22, 577.73] | 0.974796448 [0.918528819, 1.034510943] | Inconclusive (check retention) |
| scalar-23 / file-pool | 3.24 [3.14, 3.62] | 3.08 [2.99, 3.24] | 0.948346487 [0.931838036, 0.965147403] | Passed | 413.00 [383.13, 427.06] | 403.43 [394.31, 456.36] | 0.997134555 [0.975654035, 1.019088001] | Inconclusive (check retention) |
| scalar-24 / file-pool | 3.30 [3.19, 3.47] | 3.14 [3.05, 3.26] | 0.954376400 [0.939738558, 0.969242249] | Passed | 406.11 [388.52, 475.63] | 404.18 [385.86, 469.27] | 1.006636141 [0.977058722, 1.037108925] | Open |
| geometry / file-pool | 1.92 [1.86, 2.03] | 1.93 [1.87, 2.06] | 0.997911240 [0.979010294, 1.017177090] | Inconclusive | 462.27 [401.22, 494.56] | 460.16 [403.78, 468.97] | 0.978332545 [0.942854049, 1.015146056] | Inconclusive (check retention) |
| so-buildings / mvstore | 5.83 [5.51, 6.41] | 5.08 [4.95, 5.53] | 0.879843446 [0.860008956, 0.900135380] | Passed | 638.30 [571.56, 685.20] | 665.51 [607.27, 717.48] | 1.042912549 [1.022408572, 1.063827724] | Regression |
| so-geology / mvstore | 2.82 [2.74, 3.11] | 2.74 [2.68, 2.91] | 0.966692440 [0.947955699, 0.985799520] | Passed | 392.16 [373.61, 405.34] | 393.31 [366.70, 427.95] | 1.006338372 [0.983616969, 1.029584637] | Open |
| so-buildings / file-pool | 5.52 [5.34, 5.67] | 4.90 [4.65, 5.05] | 0.883692437 [0.873436312, 0.894068992] | Passed | 463.60 [425.52, 488.94] | 470.73 [457.00, 490.78] | 1.019716130 [1.000629331, 1.039167005] | Regression |
| so-geology / file-pool | 2.83 [2.75, 3.15] | 2.82 [2.73, 2.98] | 0.983335749 [0.965995598, 1.000987166] | Inconclusive | 388.41 [367.97, 406.67] | 407.67 [368.95, 484.38] | 1.067969436 [1.020906065, 1.117202410] | Regression |
| unique-four-23 / memory | 1.19 [1.15, 1.30] | 1.14 [1.12, 1.20] | 0.948816100 [0.934942046, 0.962896038] | Passed | 384.55 [369.08, 393.61] | 401.50 [389.83, 413.48] | 1.047107038 [1.037838046, 1.056458812] | Regression |
| unique-four-23 / mvstore | 1.36 [1.32, 1.40] | 1.31 [1.28, 1.37] | 0.965072055 [0.951913312, 0.978412697] | Passed | 381.98 [377.11, 389.81] | 384.71 [371.44, 394.94] | 1.003765206 [0.996047931, 1.011542273] | Open |
| unique-four-23 / file-pool | 1.66 [1.63, 1.82] | 1.63 [1.58, 1.78] | 0.971941042 [0.945298277, 0.999334721] | Passed | 324.86 [314.97, 350.17] | 319.83 [317.05, 325.34] | 0.987766907 [0.978550213, 0.997070410] | Passed |
| unique-text-23 / memory | 1.08 [1.05, 1.25] | 1.03 [0.99, 1.22] | 0.946440789 [0.915711713, 0.978201058] | Passed | 306.13 [295.56, 309.86] | 313.39 [309.89, 321.09] | 1.025649837 [1.019433678, 1.031903899] | Regression |
| unique-composite-24 / memory | 1.69 [1.65, 1.92] | 1.51 [1.49, 1.67] | 0.884906857 [0.864755645, 0.905527648] | Passed | 379.70 [367.70, 381.91] | 378.05 [375.55, 381.41] | 0.998770501 [0.994206316, 1.003355639] | Inconclusive (check retention) |
| unique-text-23 / mvstore | 1.22 [1.16, 1.26] | 1.13 [1.10, 1.28] | 0.933921508 [0.916150797, 0.952036920] | Passed | 308.62 [305.03, 351.00] | 307.99 [299.20, 311.38] | 0.982083421 [0.962329532, 1.002242800] | Inconclusive (check retention) |
| unique-composite-24 / mvstore | 1.87 [1.81, 2.39] | 1.74 [1.66, 1.81] | 0.910328978 [0.878309274, 0.943515994] | Passed | 378.52 [352.70, 426.45] | 378.09 [364.28, 401.59] | 1.001702815 [0.982856652, 1.020910351] | Open |
| p2-reference-24 / memory | 1.15 [1.11, 1.29] | 1.14 [1.10, 1.29] | 0.986009359 [0.968116512, 1.004232903] | Inconclusive | 298.31 [292.98, 303.13] | 304.44 [296.09, 307.92] | 1.018709984 [1.011870637, 1.025595559] | Regression |
| p2-reference-24 / mvstore | 1.26 [1.21, 1.44] | 1.25 [1.20, 1.33] | 0.983610520 [0.957184535, 1.010766074] | Inconclusive | 298.53 [292.88, 308.53] | 297.54 [293.58, 311.31] | 1.000925080 [0.990562742, 1.011395820] | Open |
| p2-reference-24 / file-pool | 1.32 [1.27, 1.45] | 1.31 [1.26, 1.57] | 1.000469138 [0.970893136, 1.030946104] | Inconclusive | 290.47 [285.27, 299.59] | 288.74 [282.39, 299.73] | 0.999273196 [0.991438777, 1.007169524] | Inconclusive (check retention) |

| XTF | Baseline time s | Candidate time s | Time R [L, U] | Time decision |
| --- | ---: | ---: | ---: | --- |
| 23 | 0.89 [0.87, 0.94] | 0.76 [0.73, 0.84] | 0.856178644 [0.841666566, 0.870940941] | Passed |
| 24 | 0.97 [0.95, 1.01] | 0.80 [0.78, 0.91] | 0.837205096 [0.821931744, 0.852762261] | Passed |

Die sechs belegten RSS-Regressionen liegen bei SO-Gebäuden auf
MVStore und File-Pool, SO-Geologie/File-Pool, Vierfach-UNIQUE/Memory,
Text-UNIQUE/Memory und Referenz/Memory. In der ursprünglichen
B/C-Matrix waren XTF 2.4/File-Pool und Vierfach-UNIQUE/MVStore
Regressionen. In der B/D-Matrix sind diese Zellen offen mit R > 1.
SO-Gebäude/File-Pool wechselt von offen zu einer belegten Zunahme
mit L = 1,000629331. Die Matrix weist keine Zeitregression aus.
Alle drei Geometriezeiten, SO-Geologie/File-Pool und die drei
Referenzzeiten bleiben unentschieden.

Die sechs B/D-RSS-Regressionszellen wurden zusätzlich am fixierten
D-Stand nachgemessen. In beiden Lanes sind die vollständigen
SDK-Berichte, Eintragszahlen und logischen Store-Bytes gleich.
Der belegte Java-Heap wurde nach vollständiger GC an zwei
Phasengrenzen gemessen. Die Mediane stammen aus zwei Läufen pro
Lane und Phase und sind in MiB angegeben.

| Fall | Nach Aufnahme B / D | Nach Abschluss B / D |
| --- | ---: | ---: |
| SO-Gebäude/MVStore | 53,444 / 52,433 | 53,459 / 52,449 |
| SO-Gebäude/File-Pool | 29,916 / 29,923 | 29,959 / 29,970 |
| SO-Geologie/File-Pool | 10,197 / 10,149 | 10,230 / 10,188 |
| Vierfach-UNIQUE/Memory | 22,197 / 22,182 | 51,241 / 51,208 |
| Text-UNIQUE/Memory | 18,836 / 18,813 | 26,623 / 26,586 |
| Referenz/Memory | 13,410 / 13,427 | 13,518 / 13,532 |

Die Live-Werte erklären die Prozess-RSS-Differenzen nicht.
Die gezielten Proben zeigen einen Einfluss der JVM-Heap-Belegung
und eine separat behobene Mehrallokation im Decoder. Für die
verbleibenden RSS-Gates ist kein weiterer Korrekturbefund im
Produktpfad nachgewiesen. Die Akzeptanzoptionen bleiben unverändert.
**P3 ist weiterhin nicht gesamtabgenommen.**

### Fachliche Gleichheit und Fehlerpfade

Alle 23 vollständigen SDK-Berichte stimmen byteweise mit B überein.
Auch die beiden vollständigen lokalen Berichte sind bytegleich.
Die Reader-plus-Local-Proben prüfen je 60’036 Objekte und
1’740’108 lokale Regelanwendungen. Die gespeicherten Kontroll-
und Fehlerfall-Berichte sind über beide Lanes gleich; pro
XTF-Version zählen sie auch 30’000 Verstösse bei 16 Beispielen.
Die kurzen Fehlertransfers melden pro Version 30 Verstösse bei
wahlweise drei oder 30 Beispielen in derselben Reihenfolge.

Die einmaligen Kontrollwerte gaben Anlass zu einer separaten
Paarmessung für Referenz/File-Pool und beschädigte Geometrie/Memory.
Sie umfasst je zwei ungewertete und acht gewertete Paare. Die
Zeitintervalle umfassen 1: Referenz R 0,992 [0,949; 1,038],
Geometrie R 1,001 [0,946; 1,058]. Referenz-Peak-RSS umfasst
1, Geometrie-Peak-RSS liegt darunter. Alle Läufe prüfen dieselben
Objekte und erzielen dieselben vollständigen Fehlerberichte.
Die separate Messung ändert die Hauptgates nicht.

### Reproduzierbarkeit

Die Hauptmatrix und die unabhängigen SDK-Vergleiche liegen in
`p35-main` und `p35-sdk-coverage` unter `build/validator-benchmark`.
B und D wurden mit den eingefrorenen Eingaben und denselben
akzeptierten JVM-Flags verglichen.

```sh
sh tools/benchmark-validator.sh p3-main "$B" "$D" p35-main
sh tools/verification/validator-coverage.sh "$B" "$D" "$R/p35-sdk-coverage" "$R/p35-main/timing.tsv"
```

Die Build-, Kontroll- und Profilbefehle mit Exitstatus liegen in
`p35-rss`. Die SDK- und lokalen Laufzeitproben wurden jeweils gegen
die installierte Lane kompiliert. Rohdaten der alten B/C- und der
neuen B/D-Zellen, CLI-Berichte, Phasenproben, GC-Logs und
Allokationsstacks bleiben in ihren eigenen Unterverzeichnissen.
Der Produktdiff ist mit SHA-256 an den Reviewstand unter
`p35-rss/codec-review-followup` gebunden. In den Standardlogs
der B/D-Matrix steht das Lane-Kürzel C für die Kandidatenrolle D.
Das unabhängige Abschlussreview hat Gates nachgerechnet und die
vollständigen Berichte byteweise verglichen. Review und Nachreview
liegen unter `p35-rss/report-review` und `p35-rss/report-review-followup`.

### Vergleich mit ilivalidator

Verglichen wurde mit ilivalidator 1.15.1. Das Release-ZIP und die
Hashdatei `iliv-release.sha256` für ZIP und JARs liegen in
`p35-rss`. Alle Lanes
verwenden denselben Java-25-Build, G1, denselben Heap, dieselben
lokalen Quelldateien und frische Prozesse und temporäre Stores.
ilivalidator nutzt `--modeldir` und `--allObjectsAccessible`
und seinen Standard-Store. B, C und D nutzen `--offline`, das
angegebene Backend und 16 Diagnosebeispiele.
[Upstream-Release](https://github.com/claeis/ilivalidator/releases/tag/ilivalidator-1.15.1)

Für die fünf Skalar-/UNIQUE-Fälle stimmen Abschluss und Objektzahl
überein. ilivalidator protokolliert die erwarteten UNIQUE-Regeln.
Vorgeschaltete Negativkontrollen prüfen Referenz- und UNIQUE-
Verletzungen bei Skalaren und UNIQUE-Verletzungen bei den drei
dedizierten UNIQUE-Fällen. Diese Kontrollen belegen den beobachteten
Prüfumfang. Aus ihnen folgt keine vollständige Gleichheit der
Validatorsemantik. Die beiden SO-Bestände dienen als Orientierung.
Dort stimmen erfolgreicher Lauf und Objektzahl, einzelne
Geometrieprüfungen wurden in diesem Vergleich nicht abgeglichen.

Sechs alternierende Durchläufe je Fall. In den Zellen stehen
Medianzeit in s / Median-Peak-RSS in MiB. B und C nutzen Memory
für Skalar und UNIQUE, MVStore für SO-Gebäude und File-Pool für
SO-Geologie.

| Fall | B | C | ili |
| --- | ---: | ---: | ---: |
| scalar-23 | 2.58 / 489.4 | 2.45 / 484.5 | 3.66 / 358.7 |
| scalar-24 | 2.67 / 492.9 | 2.46 / 490.8 | 3.76 / 325.1 |
| unique-text-23 | 1.04 / 305.2 | 0.99 / 314.2 | 1.19 / 326.2 |
| unique-four-23 | 1.23 / 387.2 | 1.17 / 403.1 | 1.27 / 340.8 |
| unique-composite-24 | 1.67 / 378.9 | 1.50 / 378.1 | 1.78 / 411.8 |
| so-buildings | 5.80 / 638.2 | 5.06 / 644.9 | 8.85 / 388.9 |
| so-geology | 2.87 / 394.1 | 2.74 / 398.4 | 3.86 / 355.5 |

Der zusätzliche Vergleich ersetzt B durch den korrigierten D-Stand.
XTF 2.4 nutzt hier File-Pool, Vierfach-UNIQUE weiterhin Memory.
Die Prüffälle, Negativkontrollen, Prozesse und sechs alternierenden
Durchläufe wurden in derselben Reihe für C, D und ilivalidator
ausgeführt. Die Mediane zeigen Zeit in s / Peak-RSS in MiB.

| Fall | C | D | ili |
| --- | ---: | ---: | ---: |
| scalar-24 | 2.98 / 446.6 | 2.89 / 405.8 | 3.41 / 362.5 |
| unique-four-23 | 1.00 / 412.3 | 0.99 / 407.8 | 1.16 / 341.7 |

Der Vergleich enthält die Modellvorbereitung, Transferprüfung,
Abschlussarbeit und Prozess- beziehungsweise Store-Cleanup.
Die bei Skalaren unterschiedlichen Peak-RSS-Werte
beschreiben den ganzen Prozess und enthalten die verschiedenen
Prüf- und Speicherstrategien. Die ilivalidator-Reihe ist kein
P3-Akzeptanzgate. Rohdaten, Befehle und fachliche Gegenproben
stehen in `p35-rss/iliv-repeat` und `p35-rss/iliv-corrected`.

### Peak-RSS nach Speicherbereichen bei SO-Gebäuden/MVStore

Die gezielte B/D-Sonde verwendet dieselben installierten Artefakte,
eingefrorenen Eingaben und G1-Heap-Optionen wie die Hauptmatrix.
Auf macOS 27.0.1 mit Temurin 25.0.5+8 wurden vier alternierende
Pilotpaare mit RSS-Abtastung und acht weitere Paare mit zusätzlicher
Speicherbereichsabfrage ausgeführt. Die JSON-Berichte aller 32 Läufe
einschliesslich der Gegenproben waren bytegleich und enthielten
112’210 Objekte. Alle temporären Stores wurden entfernt.

Der Prozess-Peak stammt aus `wait4`, die laufende Prozess-RSS aus
`PROC_PIDTASKINFO`. `PROC_PIDREGIONPATHINFO` liefert residente Seiten
mit Adressen und Dateipfaden. Der JVM-Startlog grenzt den G1-Heap
nach Adressen ab. Pro Prozess zählt der Sweep mit der höchsten
niedrigeren RSS vor und nach dem Sweep, bei höchstens 2 MiB
RSS-Änderung und ohne Heap-Grenzüberlappung. Bei 14 von 16 Läufen
liegt die mittlere RSS dieses Sweeps höchstens 4 MiB unter dem
Lebenszeit-Peak. Die übrigen Abstände betragen 9,25 und 27,94 MiB.

| Messgrösse in MiB | B Median | D Median | Median der Paardifferenzen D − B |
| --- | ---: | ---: | ---: |
| Prozess-Peak | 659,86 | 702,66 | +42,58 |
| Prozess-RSS am gewählten Sweep | 659,40 | 697,59 | +35,86 |
| Residenter Java-Heap am Sweep | 495,59 | 554,34 | +56,84 |
| Prozess-RSS abzüglich residentem Java-Heap | 160,91 | 147,65 | −8,51 |
| Residente Dateimappings ausserhalb des Heaps | 40,03 | 40,62 | +0,05 |
| Residente MVStore-Dateimappings | 0 | 0 | 0 |
| Zugesicherter Heap am nächstgelegenen GC-Messpunkt | 505 | 567 | +62 |

D hat in allen acht Speicherbereichspaaren einen höheren Prozess-Peak.
Die vier Pilotpaare streuen stärker (D höher in zwei Paaren).
In allen 4’031 Speicherbereichsabfragen fehlt ein Mapping der
Store-Datei. Auch das separate `vmmap -w -pages`-Gegenpaar zeigt
keins. Die Heap-Residentwerte beider Werkzeuge liegen dort maximal
3,90 MiB auseinander. H2 2.4.240 nutzt für den Store positionsbezogene
`FileChannel`-Zugriffe.

Drei separate Paare mit `gc+ergo+heap=trace` zeigen, dass G1 den Heap
abhängig von den beobachteten GC-Pausenzeitanteilen erweitert. In zwei
Paaren endet D bei 567 bzw. 570 MiB zugesichertem Heap gegenüber
505 MiB in B. Im dritten Paar enden beide bei 567 MiB. Zusammen mit
den früheren Live-Heap-Sonden erklärt das einen grösseren residenten
Heap bei gleicher fachlicher Arbeit. Die Sonde ermittelt keinen
konkret zu korrigierenden Produktpfad. Sie gilt für diese eine
Messzelle und ändert weder die Hauptmatrix noch den offenen P3-Status.

Sonde, Auswertung, geprüfte Artefakt- und Eingabemanifeste, RSS-
und GC-Zeitreihen, Speicherabbilder sowie das OpenCode-Nachreview
liegen unter `build/validator-benchmark/p35-peak-attribution`.
