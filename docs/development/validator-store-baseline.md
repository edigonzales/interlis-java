# Messbasis für den Datensatzspeicher

Vergleichsbasis B ist `79103a4c233f67053b8fa0e453f5988fd7fd76bb` auf
`origin/codex/validator-performance-baseline`. Der Merge-Commit hat denselben
Git-Tree wie der PR-Head `d20e0591ec299dad9de313d2fcc34eb0c6b49dad`.
Gegenüber dem gemessenen P1-Produktstand
`683ae6430cda7004080f5c39d791bb89ae504336` hat sich ausschliesslich die
Testanleitung geändert. Die aktiven Linux-, Windows- und Portable-Jobs
waren erfolgreich. Der Workflow hat den pausierten macOS-Job und die
Veröffentlichung übersprungen und startet auf dem Integrationsbranch
keinen separaten Push-Lauf.
[PR #45](https://github.com/edigonzales/interlis-java/pull/45),
[PR-CI](https://github.com/edigonzales/interlis-java/actions/runs/46268345405)

Der lokale `./gradlew check :interlis-validator-cli:installDist` lief mit
Temurin `25.0.5+8-LTS` auf Apple M5, macOS 27.0.1, ARM64 und Netzstrom.
Die 2’024 JVM-Tests hatten keine Fehler oder übersprungenen Tests.
Der Buildlog liegt unter `build/validator-benchmark/p20-check-install.log`.
B und `codex/validator-performance-store` verwenden getrennte Worktrees.

## Eingaben und Aufrufe

`continue-inputs.sha256` fixiert 56 bestehende Dateien inklusive der
vollständigen SO-Transfers, der FFF-Teillieferung, der generierten
Skalar-/UNIQUE-Bestände, der Modelle und der Gegenproben. Das Manifest hat
SHA-256 `d18a634093cec7b0df5995f868205b34cc5c9adf6c0842a02556b2268f45716f`.
Die Eingaben bleiben unter `build/validator-benchmark/continue-inputs`.
Beide Lanes verwenden dieselben absoluten Pfade, lokale Modellverzeichnisse,
Offline-Auflösung, den Umfang `supplied-dataset` und 16 Diagnosebeispiele
im Hauptlauf. Der Launcher verwendet `-Xms256m -Xmx2g -XX:+UseG1GC`,
frische Prozesse und Stores sowie ein Prozesslimit von 300 Sekunden.

`p2-reference-inputs.sha256` fixiert das Modell `ReferenceInventory24` und die drei
XTF-Dateien. Das Manifest hat SHA-256
`7f22f5dda6a89669c151aca64cdb784603021d8c24ab3b263f94a32ac8c18bca`.
Die beiden Primäreingaben liefern je drei Baskets, darin je 200 Ziele,
1’800 reine Referenzträger und 200 Referenzträger mit einer zusätzlichen
Prüfung des Zielwerts. Der gültige Lauf prüft 13’200 Objekte,
12’000 Referenzen und 1’200 Anwendungen von `ReadRecordedCode`.
Die Ziele kommen innerhalb des Baskets nach den Referenzen. Die gebundene,
verzögerte Regel liest alle zwölf skalaren Zielwerte über die Referenz.
Sie vergleicht Code mit Sollwert, gleicht die Seriennummer mit beiden
Inspektionseinträgen ab und prüft die Paare aus Beschreibungen, Notizen
und Messwerten. Die breiten Texte und zwei Inspektionsstrukturen ergeben
pro Ziel rund 2,8–3,9 kB Text. Die Gegenprobe meldet am Anfang der Ostdatei
einen unbrauchbaren Skalar, ein fehlendes Ziel und eine falsche Bedingung.
Sie erreicht dieselbe Objektzahl. Der gültige Bestand erwartet Exit 0,
keine Verletzungen und keine offenen Prüfungen. Die Gegenprobe erwartet
Exit 1, drei Verletzungen und einen vollständig abgeschlossenen Lauf.

`p2-extra-inputs.sha256` fixiert den aus dem gültigen XTF-2.4-Skalarbestand
abgeleiteten Transfer mit 30’000 defekten Zahlenlexemen sowie die
100-Basket-Variante der Vierfach-UNIQUE-Arbeitsprobe. Das Manifest hat
SHA-256 `9b45daaa727389ddcbffaf51b0d6a7ec810fcb5d1ab8bd9c35d0dbd3bae94caa`.
Die Variante erhält Modell und 10’000 Objekte in gleicher Reihenfolge.
Der Skalarfall erwartet 60’036 geprüfte Objekte, Exit 1 und einen
vollständigen Bericht mit 30’000 Verletzungen und gekürzten Beispielen.

```sh
export JAVA_HOME=/path/to/temurin-25.0.5
export VALIDATOR_BENCHMARK_ROOT=/path/to/original-worktree/build/validator-benchmark
tools/benchmark-validator.sh prepare-p2
tools/benchmark-validator.sh prepare-p2-extra
tools/benchmark-validator.sh baseline "$B" "$B" p20-baseline
tools/benchmark-validator.sh profile "$B" "$B" p20-core-profiles cores
tools/benchmark-validator.sh baseline "$B" "$B" p20-reference-r3-baseline p2-reference
tools/benchmark-validator.sh profile "$B" "$B" p20-reference-r3-profile p2-reference
tools/benchmark-validator.sh p2-damaged "$B" "$B" p20-reference-r3-damaged
tools/benchmark-validator.sh p2-frequent-24 "$B" "$B" p20-scalar24-damaged
tools/benchmark-validator.sh p2-main "$B" "$C" p2-comparison
sh tools/verification/validator-coverage.sh "$B" "$C" "$VALIDATOR_BENCHMARK_ROOT/p2-coverage" \
  "$VALIDATOR_BENCHMARK_ROOT/p2-comparison/timing.tsv"
```

## Baseline-Läufe

Jede Zelle enthält einen Kontrolllauf und drei Wiederholungen. Die Tabelle
zeigt Median und Spannweite der drei Wiederholungen. Alle 92 Prozesse
prüften die erwartete Objektzahl, meldeten keine Verletzungen und keine
offenen Prüfungen und räumten den Store auf. Die zugehörigen `runs.tsv`,
CLI-Berichte, Launcher-Checksummen und Modellauflösungsargumente stehen in
`p20-baseline` und `p20-reference-r3-baseline`.

| Workload / Backend | Zeit s | Peak-RSS MiB |
| --- | ---: | ---: |
| Skalar 2.3 / Memory | 5,19 [4,95–5,28] | 598,3 [593,1–605,4] |
| Skalar 2.4 / Memory | 5,06 [5,00–5,06] | 598,4 [596,2–608,7] |
| Geometrie / Memory | 1,90 [1,85–1,91] | 484,8 [432,3–486,9] |
| Skalar 2.3 / MVStore | 5,73 [5,62–5,75] | 609,2 [565,5–623,5] |
| Skalar 2.4 / MVStore | 5,61 [5,54–5,66] | 639,4 [639,2–648,0] |
| Geometrie / MVStore | 2,12 [1,96–2,17] | 480,5 [452,6–530,7] |
| Skalar 2.3 / File-Pool | 6,03 [5,93–6,14] | 425,5 [424,3–428,9] |
| Skalar 2.4 / File-Pool | 6,06 [5,94–6,15] | 437,0 [419,3–437,7] |
| Geometrie / File-Pool | 2,06 [1,99–2,15] | 482,5 [396,5–484,0] |
| SO Gebäude / MVStore | 6,11 [5,98–6,12] | 705,2 [656,8–706,0] |
| SO Geologie / MVStore | 2,71 [2,70–2,71] | 406,5 [400,4–409,2] |
| SO Gebäude / File-Pool | 5,55 [5,53–5,69] | 474,6 [471,0–475,0] |
| SO Geologie / File-Pool | 2,64 [2,61–2,76] | 395,1 [385,4–411,7] |
| Vierfach-UNIQUE / Memory | 1,44 [1,41–1,45] | 427,9 [427,5–429,8] |
| Vierfach-UNIQUE / MVStore | 1,57 [1,56–1,68] | 431,7 [427,2–434,3] |
| Vierfach-UNIQUE / File-Pool | 2,06 [2,02–2,35] | 318,0 [310,2–323,2] |
| TEXT-UNIQUE / Memory | 1,19 [1,19–1,20] | 339,7 [339,1–343,2] |
| Composite/WHERE / Memory | 2,03 [2,00–2,06] | 427,6 [425,8–428,7] |
| TEXT-UNIQUE / MVStore | 1,29 [1,25–1,33] | 401,5 [397,4–401,8] |
| Composite/WHERE / MVStore | 2,15 [2,12–2,20] | 426,2 [423,8–426,7] |
| Referenzen / Memory | 1,64 [1,58–1,90] | 336,5 [333,6–336,6] |
| Referenzen / MVStore | 1,76 [1,71–1,79] | 336,9 [334,1–340,7] |
| Referenzen / File-Pool | 1,76 [1,76–1,93] | 300,1 [288,3–300,5] |

Die P1-Gegenproben unter `p20-p1-damaged` und `p20-p1-controls` erreichten
die erwarteten Diagnosen samt Vollständigkeit. Der häufig beschädigte
XTF-2.3-Skalarbestand meldete bei 60’036 Objekten 30’000 Verletzungen.
Dasselbe erwartete Ergebnis erreichte die entsprechende XTF-2.4-Probe
in `p20-scalar24-damaged`. Die Referenz-Gegenprobe meldete auf allen drei
Backends dieselben drei Befunde mit Herkunft und zwei offenen Angaben
zum betroffenen Prüfkontext. Ihre Berichte liegen in
`p20-reference-r3-damaged`. Die Originalberichte des ersten Modells
wurden separat aufbewahrt und mit dem korrigierten Checker nachgeprüft.
Die zwei lokalen Durchläufe je XTF-Version unter `p20-p1-singlepass`
prüften je 60’036 Objekte und 1’740’108 lokale Anwendungen ohne Verstoss.

## Profile und Arbeitsmengen auf B

JFR und GC-Logs stammen aus separaten Launcherläufen. Der Heap ist nur
an GC-Ereignissen beobachtet. Die Allokationsspalte verwendet die Gewichte
der JFR-Stichproben. RSS stammt aus `/usr/bin/time` für denselben Prozess.

| Workload / Backend | Heap-used MiB | Committed MiB | Heap nach GC MiB | Peak-RSS MiB | Geschätzte KiB je Objekt | GC-Pause ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Skalar 2.3 / Memory | 442,9 | 474,0 | 321,6 | 610,9 | 113,8 | 94,2 |
| SO Geologie / MVStore | 211,7 | 310,0 | 36,6 | 422,7 | 240,8 | 45,1 |
| Composite/WHERE / MVStore | 271,1 | 310,0 | 107,4 | 441,8 | 46,2 | 37,7 |
| Vierfach-UNIQUE / Memory | 268,1 | 310,0 | 106,0 | 443,3 | 26,9 | 25,9 |
| Referenzen / Memory | 187,0 | 258,0 | 37,0 | 350,2 | 104,1 | 18,0 |
| Referenzen / MVStore | 190,1 | 258,0 | 41,6 | 355,5 | 105,9 | 17,6 |
| Referenzen / File-Pool | 154,1 | 258,0 | 10,9 | 306,7 | 109,4 | 24,4 |

Im Skalarprofil liegen 221 von 360 CPU-Stichproben inklusiv im
Codec, vor allem unter Referenzen, Kardinalitäten und UNIQUE. Die
kopierten Arrays aus dem Memory-Cursor sind die grösste direkte
Allokationsstelle dieser Stichprobe. Der Codec erscheint in 31 von
81 Stichproben bei Vierfach-UNIQUE und in 50 von 137 bei Composite/WHERE.
Schlüsselbildung, Ausdrucksauswertung, XTF und MVStore tragen ebenfalls
bei. Im Referenzfall umfasst der Objektstore 78 von 113 Memory- und 73
von 108 MVStore-Stichproben. Geologie verbringt 83 von 165
Stichproben in der Geometrieengine und fünf im Codec. Dort speichert B
15’195 Header-only-Objekte. Inklusive Stackanteile können sich überlappen.
Die Stapelzusammenfassungen liegen in `p20-jfr-stacks.txt` und
`p20-reference-r3-jfr-stacks.txt`.

Bei den Strukturproben sind die Objektbytes die Summe der beiden mittleren
Byte-Spalten. Der Header enthält den Storekey. Die letzte Spalte erfasst
alle Storebereiche. Datensätze sind in Dezimalbytes ausgewiesen.

| Workload / Memory nach Ingest | Objektentries | Headerbytes | Payloadbytes | Header-only | Storebytes |
| --- | ---: | ---: | ---: | ---: | ---: |
| Skalar 2.3 | 60’036 | 28’915’158 | 121’439’252 | 36 | 152’795’160 |
| Skalar 2.4 | 60’036 | 28’915’158 | 121’439’252 | 36 | 152’795’072 |
| Vierfach-UNIQUE | 50’000 | 23’877’780 | 34’294’998 | 0 | 59’801’544 |
| Composite/WHERE | 50’000 | 24’872’226 | 46’215’216 | 10’000 | 73’191’308 |
| Referenzen | 13’200 | 7’098’940 | 17’428’978 | 0 | 25’230’205 |

Die 36 Header-only-Einträge jedes gemischten Skalarbestands benötigen
zusammen 17’370 Headerbytes. Die 10’000 Header-only-Einträge in
Composite/WHERE benötigen 4’974’446 Headerbytes. Geologie hat 8’934’660
Headerbytes und null Payloadbytes.

Im Referenzbestand liefern 1’200 direkte Header-GETs auf jedem Backend
11’178’726 Payloadbytes bei null Payload-Decodes. Ein Header-Scan liefert
17’428’978 Payloadbytes und decodiert ausschliesslich Header. Die gezielte
Kandidatenauswahl von 1’200 Zielobjekten liefert zusätzlich 6’250’252
Payloadbytes der 12’000 ausgeschlossenen Objekte. Diese Gegenprobe ruft
den Kandidatenfilter direkt auf. Im Produktpfad verwenden Referenzprüfung
und verzögerte Bedingungen auf B je einen vollständigen Scan. Zusammen
decodieren sie 26’400 Root-Payloads. Von den 43’200 Objekt-GETs nach
Ingest stammen 27’600 Header-GETs aus `ReferenceResolver.check` und
15’600 Full-GETs aus der Zielwertauswertung. Die GETs liefern 425’250’216
Wertebytes. Die 23 Header-GETs je Ziel machen davon 257’110’698
Payloadbytes aus. Die beiden Cursorscans liefern weitere 48’844’636
Wertebytes. Die 42’000 Root-Payload-Decodes führen selber 60’000
verschachtelte Struktur-Decodes aus.
Auf allen drei Backends bestätigt der SDK-Bericht 10’800
Referenzprüfungen für `HeaderItem`, 1’200 für `ValueItem` und 1’200
ausgewertete `ReadRecordedCode`-Bedingungen.
Der gezielte MVStore-Zugriff auf die 1’000 AREA-Objekte im FFF-Ausschnitt
liefert bei reinen Header-GETs 7’236’646 Payloadbytes, davon bis zu
75’211 Byte je Objekt, und decodiert keine Payload.

Die direkte Thread-Allokationsprobe misst nach 5’000 Aufwärmoperationen
10’000 Operationen mit konsumierten Ergebnissen. Auf Memory benötigt
ein Header-GET im Referenzbestand auf B rund 11’217 Byte. Der von Storage
I/O isolierte Full-Decode eines gemischten XTF-2.4-Skalarrecords benötigt
rund 8’518 Byte. Am selben Ingest-Checkpoint liegen für den Referenzfall
25’230’205 logische Byte und 26’112’000 physische Byte auf MVStore vor.
Der File-Pool belegt dort 24’425’192 Dateibyte. Sein Schlüsselindex liegt
im Heap. Seine Datei wächst durch Anhängen, auch beim Überschreiben.
Vor Cleanup ist der aktuelle Dateistand deshalb zugleich der Spitzenstand.

Method-Traces der 1/4/8-UNIQUE-Arbeitsproben zeigen je Fall einen Aufruf
des gemeinsamen Scans und genau 1’000 bzw. 10’000 Header- und
Payload-Decodes. Composite/WHERE hat einen Scan mit 50’000 Header- und
40’000 Payload-Decodes. Bei 10’000 unveränderten Objekten liefert B fünf
Metadata-GETs bei vier Baskets und 101 bei 100 Baskets. Derselbe
XTF-2.4-Skalartransfer benötigt am kanonischen Quellpfad 28’915’158 und
unter einem nach Geschäftsgebiet und Quartal benannten, tiefer
verschachtelten Pfad 33’958’182 Headerbytes. Seine Payload bleibt gleich.
S2 verwendet die kanonischen Eingabepfade der eingefrorenen Datensätze.
Befehle, Method-Traces und SDK-Berichte liegen in `p20-structure/reviewed/`.

Kompiliere die beiden Sonden gegen die JARs der Launcher-Installation.
`measure.sh` schreibt beim Wiederholen in ein neues Verzeichnis. Die
Argumente stehen in `*.command` und bei geändertem Einstieg in
`*.replay.command`.
Die Historienprobe verwendet den privaten Codec von B. Die gemeinsame
Speicherzählung und der SDK-Bericht verwenden die CLI-Modellauflösung und
den öffentlichen Speichervertrag. Beide Proben laufen ausserhalb der
Zeitkampagne.

```sh
lib="$B/interlis-validator-cli/build/install/interlis-validator/lib"
probe="$VALIDATOR_BENCHMARK_ROOT/p20-structure/reviewed"
mkdir -p "$probe/sources"
for name in ValidatorStoreProbe LegacyValidatorStoreReads; do
  git show "5a440a02b00facb0fb200957e9767a190c931809:tools/verification/$name.java" > "$probe/sources/$name.java"
done
"$JAVA_HOME/bin/javac" -cp "$lib/*" -d "$probe/classes" \
  "$probe/sources/ValidatorStoreProbe.java" "$probe/sources/LegacyValidatorStoreReads.java"
```

## Vertrag für den Objektstore

Der Objektstore gehört einer einzelnen Datensatzsitzung und hält seine
Records bis zum Sitzungsende. Der Codec bindet numerische Referenzen an die
genau deklarierte Referenz der gebundenen Schemarevision. Kanonisierung für
die fachliche Auswertung bleibt eine getrennte Operation. Der vom Host
geöffnete Store ist exklusiv, anfangs leer und wird vom Host geschlossen.

B speichert Input- und Basketordinal, aktuelle BID samt Herkunft, optionale
Original-BID, TID, OID, Objektquelle und Operation, Konsistenz, Recordtag
und deklarierten Typ vor der Objektlast. Auch ein Lookup für Typ und Scope
überträgt den ganzen Record. Der Basketrecord enthält bereits Inputordinal
und Basketereignis. Der Inputrecord enthält die Transferquelle. Beim
Schreiben stehen beide Kontexte fest. Der kompakte Objektkopf verwendet
das Basketordinal, die Typ-ID und objektindividuelle Werte. Abweichende
Original-BID und Kennungsherkunft bleiben explizit. `TransferReader.readNext`
prüft über `TransferSequence` die exakte aktuelle BID samt Herkunft gegen
den aktiven Basket, auch bei neutralen SDK-Ereignissen. Der Datensatzlauf
weist explizite inkrementelle Objektoperationen bereits beim Einlesen ab.
Fehlende Objektquellen sowie übereinstimmende oder abweichende Quellen
gegenüber `StartTransfer.source()` bleiben unterscheidbar. `InputId`
dient weiter der Identität des Inputs. Der reine Typ-/Scope-Filter braucht
keine Rekonstruktion der Identität. Das Basketordinal ist im Run eindeutig.
Vorkommen in gleich benannten Baskets verschiedener Inputs bleiben durch
das Basketordinal getrennt. Die Prüfsichten erhalten ursprüngliche BID,
OID/TID, `IdOrigin` und den Konsistenzzustand.

Ein logischer Objekteintrag erhält einen unabhängig lesbaren Header und
höchstens einen Payload. Eine leere Projektion benötigt keinen zweiten
Record. Vollständige leere Werte und Projektionen bleiben unterscheidbar.
Kandidatentyp und Retention werden vor dem Payloadzugriff geprüft. Die
Handle-Reihenfolge und der gemeinsame UNIQUE-Durchlauf bleiben erhalten.
Den dichten und den spärlichen Zugriff prüft die Strukturprobe getrennt.

`DatasetLimits.maxObjects` zählt weiterhin gelieferte Objekte. Der
Recordgrenzwert `maxRecordBytes` umfasst die vollständige kodierte
Darstellung aus Header und Payload, einschliesslich aller Flags,
Längenfelder und objektindividueller Herkunft. Die Prüfung erfolgt vor
dem ersten Schreibzugriff. Wie in B belastet jeder Schlüssel das
Storage-Bytebudget. Sämtliche zusätzlich gespeicherten Schlüssel und
Werte zählen zu `StorageUsage.bytes()` und zum Bytebudget. Das unveränderte
Dateibudget erfasst die gesamte temporäre Datei.

Der Speicher erhält eine Operation für einen einzigen logischen
Objektschlüssel mit zwei getrennt lesbaren Komponenten. `maxEntries`
und `StorageUsage.entries()` zählen diesen Eintrag einmal. Gewöhnliche
`ValidationTable`-Einträge behalten ihre bisherige Zählung. Auf Memory
und File-Pool können beide Komponenten am selben Indexeintrag liegen.
MVStore adressiert die Payload über eine private Map desselben Eintrags.
Nur ein vorhandener Objektschlüssel kann eine Payload haben. Der Host
kann die private Map weder über `StorageArea` öffnen noch separat
beschreiben. Der zweite physische Schlüssel ist an eine zugelassene
Objektzeile gebunden. Die Probe bilanziert ihn mit den physischen Records
und Bytes. Bei MVStore kann die Zahl physischer Zeilen daher um höchstens
eine pro Objekt mit Payload über der Zahl logischer Speichereinträge liegen.
Diese Änderung der Zuordnung gilt mit dem neuen SPI-Vertrag. Dieselbe Zahl
logischer Einträge ist bei unveränderten Byte- und Dateibudgets zulässig.
Ein Grenztest
prüft genau diese Anzahl mit und ohne Payload. Ein weiterer Test weist
ein Objekt ab, dessen Header und Payload zusammen `maxRecordBytes`
überschreiten. Fehlschläge beim Schreiben beenden die Sitzung vor einem
erfolgreichen Bericht. Cursorbesitz, Pufferbesitz und Cleanup gelten weiter.

Die Trennung braucht eine zusätzliche Speicheroperation für die
Hostimplementierungen. Bei Einführung gilt der neue SPI-Vertrag unter
Java-SDK 0.14 mit aktualisierter Transfer- und Validator-Anleitung. P2.0
beschreibt die Entscheidung beim unveränderten SDK 0.13.

## Messpunkte und Abnahme

Die Strukturprobe bilanziert Recordkeys und Werte bei geschlossenem
Ingest und nach `finish`. Headerbytes in B umfassen den tatsächlich
decodierten Prefix und den Objektkey. Die am `get` und Cursor
ausgegebenen Bytes enthalten in B auch den unverbrauchten Rest. Die
Anzahl fachlicher Decodes und die tatsächlich bezogene Payload werden
separat ausgewiesen. Phase, logische Bytes, physische Dateigrösse,
Heap-used, committed Heap, Heap nach GC und Prozess-Peak-RSS haben
eigene Messwerte.

| Gate | P2-Grenze gegenüber B |
| --- | --- |
| S1 | Konstante kleine planlokale Symbol-ID, bei 32 Bit genau 4 B. Gleiche ID liefert dieselbe Ref-Instanz. Indexgrösse folgt der Modellgrösse. |
| S2 | Mindestens 50 % weniger mittlere Headerbytes inklusive Keys in Skalar 2.3, Skalar 2.4 und im Referenzfall. Leere Projektionen und kurze/lange Quellen werden gesondert betrachtet. |
| S3 | Header-GET und Header-Scan liefern auf allen drei Backends null Payloadbytes, auch bei grossen Werten. Metadata-Reads erscheinen separat. |
| S4 | Ausgeschlossene Kandidaten verursachen null Payloadbytes. Bei 1/4/8 UNIQUE-Regeln bleibt es bei höchstens einem logischen Schlüsseldurchlauf und einem Decode je ausgewertetem Objekt. Weitere zufällige Reads und Zeugen werden getrennt gezählt. |
| S5 | Mindestens 30 % weniger Objektstorebytes für Vierfach-UNIQUE und Composite/WHERE sowie mindestens 20 % weniger gesamte logische Storebytes für Composite/WHERE und Skalar 2.4 nach Ingest. Finish-Gesamtbytes und temporäre Spitze nehmen nicht reproduzierbar zu. |
| S6 | Gemeinsame Herkunft liegt einmal vor. Sequentielle Metadata-GETs wachsen mit Scopewechseln. Thread-Allokation pro Operation sinkt in der Referenzprobe und beim Decode des vollständig retained Skalarrecords um mindestens 25 %. |

Die bestehenden Arbeitsproben verwenden 1’000 und 10’000 Objekte mit
jeweils 1/4/8 Regeln. Beim durchgehend passenden Typ erwartet die Probe je
einen Objektbesuch und Payload-Decode für die Schlüssel aller Regeln. Der
Composite/WHERE-Bestand wählt 40’000 von 50’000 Objekten aus und bildet
140’000 Schlüssel. Die gezielten Referenzproben zählen ausschliessliche
Header-GETs und -Scans, akzeptierte und verworfene Kandidaten sowie
Full-Reads auf denselben Zielhandles.

| C-Zählpunkt | Vergleich auf beiden Lanes |
| --- | --- |
| Symbolindex | Kodierbreite anhand kurzer und langer deklarierter Symbolreferenzen prüfen. Dieselbe ID aus zwei Records decodieren und die Ref-Instanz vergleichen. Eintragszahl, Ref-Anzahl und Allokation beim einmaligen Indexaufbau separat erfassen. |
| Header- und Payloadbytes | Physische Header- und Payloadkomponenten am Ingest- und Finish-Checkpoint nach Schlüssel und Wert summieren. Header-only separat ausweisen. Die fachliche Unterscheidung zwischen leerer Projektion und leerem vollständigem Wert hat einen eigenen F3-Test. |
| Header- und Kandidatenzugriff | Bei GET und Cursor den tatsächlich gelesenen Speicherteil zählen. Für reine Headerabläufe und verworfene Handles müssen Payload-Reads und -Bytes null sein. Die B-Probe ermittelt den Payloadanteil im zurückgegebenen Record. Beim C-Zugriff werden Header- und Payloadoperationen getrennt gezählt. Die Backendpfade prüfen zusätzlich, dass Headerzugriffe direkt den Headerbereich lesen. |
| UNIQUE und Referenzen | Gezielte Methoden-Traces um `finish` protokollieren logische Scans, Header- und Root-Payload-Decodes sowie zufällige Backendszugriffe. Die direkte Kandidatenprobe läuft gesondert über denselben Store. |
| Thread-Allokation | Die Schwelle gilt für den Header-GET über inhaltsgleiche Zielhandles des Referenzfalls und für den isolierten Full-Decode von XTF-2.4-Skalarobjekten. Full-GET und isolierter Ziel-Payload-Decode bleiben zusätzliche Diagnosewerte. Die Probe konsumiert dieselben TIDs bzw. Werte und nutzt 5’000 Aufwärm- und 10’000 Messoperationen. |

Ein separater SDK-Durchlauf prüft alle 23 Zellen auf beiden Ständen mit
denselben Modell- und Transferargumenten wie der Launcher. Er vergleicht den
vollständigen Bericht inklusive lokaler Regeln, Constraints, Dataset-Regeln,
Kandidaten, Auswertungen, unentscheidbaren Anwendungen und Scope. Die
`unchecked`-Ausgabe bleibt zusätzlich Teil des CLI-Berichtsvergleichs.
Die Coverage-Berichte für B liegen in `p20-sdk-coverage/`.
Bei den fehlerhaften Referenz- und Skalarfällen kann dieselbe Sonde mit
der erwarteten Zahl der Verletzungen aufgerufen werden. Die SDK-Durchläufe
liegen ausserhalb der Laufzeit- und RSS-Abnahme.

`p2-main` verwendet die 20 Bestandszellen der Testanleitung und ergänzt
die Referenzzelle auf Memory, MVStore und File-Pool. Jede Zelle läuft
mit zwei ungewerteten Paaren und zwanzig Paaren in alternierender
Reihenfolge. Je Paar geht `ln(C/B)` in das zweiseitige 95-%-t-Intervall
mit 19 Freiheitsgraden ein. Für die Laufzeit verlangt jede Zelle
`R ≤ 1,00` und `U ≤ 1,00`. Die Einzelzellen Vierfach-UNIQUE,
Composite/WHERE und Referenzen verlangen auf Memory und MVStore
`R ≤ 0,85` und `U ≤ 0,95`. Ein Zeitintervall über 1 bleibt offen.
Die Laufzeit stammt wie in P1 aus dem nativen `time`-Report. Auf dem
Messhost liefert `real` eine Auflösung von 0,01 s. Die Auswertung rechnet
mit den gespeicherten Stichprobenwerten und ungerundeten Quotienten. Die
gerundeten Tabellenwerte dienen der Darstellung.
Für RSS ist `R > 1,00` offen. Bei `R ≤ 1,00 < U` entscheidet die
Evidenz zu zusätzlicher Retention oder Allokation. Historisch akzeptiert
wurden in P1 19,30 % kürzere Zeit bei TEXT/MVStore, +5,04 % RSS bei
Geologie/MVStore gegen den Stand vor PR #44 und +4,76 % RSS bei
Skalar 2.3/File-Pool gegen die frühere Baseline. Gegen B gelten die
P2-Schwellen je Zelle. Die historische RSS-Spitze bei Geologie lag nahe
dem Ende des Einlesens. Die Ursache wurde dort keiner Codec-Operation
zugeordnet.
