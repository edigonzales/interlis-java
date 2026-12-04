# Abschluss der Validator-Performancearbeit

## P6.1 – Pilot verworfen

Der Produktstand bleibt B, `447427f02c7d03a4ad893beeca99976dca757bf0`.
Der Kandidat mit Baum `c0efa83a5fe7ff48e4e6ecee6777718fd7a28206`
blieb in separaten Worktrees. Sein Diff umfasst 17 zusätzliche
Produktzeilen in `CurveValidity.java` und +114/−5 Zeilen in
`CurveValidityTest.java`. Er enthält ausschliesslich den
Nachbarsegment-Kurzpfad mit explizitem Vorzeichen ±1 und fachliche
Gegenproben. Auf `codex/validator-performance-final` bleibt der
Produktbaum von B erhalten.

Die Ringproben bestehen beide Zeit- und Allokationsgates. Die drei
MVStore-Ziele bestehen die Punktschwellen der Vorprüfung. Im reinen
Skalar-2.3-Kontrollfall auf Memory steigt Prozess-Peak-RSS von
550,45 auf 603,43 MiB im Median. Der gepaarte Quotient beträgt
1,0943 [1,0357–1,1563]. Das Intervall liegt vollständig oberhalb
der 2-%-Grenze für den Punktschätzer des Nichtzielfalls. Cgroup-Peak
steigt auf 1,0920 [1,0347–1,1524]. Der Zeitquotient liegt bei
1,0462 [1,0111–1,0825]. Die Paare belegen einen zusätzlichen
Speicherbefund. Die Ursache des Anstiegs im Skalarpfad bleibt offen.

Bei FFF auf MVStore verzeichnet ausschliesslich C eine
CPU-Drosselung. Das gewertete Paar 4 enthält eine Drosselperiode
mit 5’250 µs. Das ungewertete Paar 2 enthält zwei Perioden mit
620 µs zusammen. Es gibt keinen belegten fremden Störeinfluss und
keine OOM-Ereignisse. Der vorab festgelegte Abbruch folgt aus dem
Skalarbefund und der offenen Cgroup-Freigabe. Die Zeitreihe bleibt
einschliesslich des langsamen FFF-Laufs im Rohbeleg. Die definitive
B/C-Matrix und die M2-Phasenallokation entfallen nach dem Abbruch.

| Linux-Vorprüfung | Zeit C/B [95-%-KI] | Prozess-RSS oder Threadallokation C/B [95-%-KI] |
| --- | ---: | ---: |
| Ring 2.3, 10 Kanten | 0,553 [0,505–0,605] | 0,537 [0,530–0,545] Allokation |
| Ring 2.4, 256 Kanten | 0,623 [0,607–0,638] | 0,480 [0,479–0,480] Allokation |
| Gebäude SO, MVStore | 0,898 [0,874–0,922] | 0,917 [0,879–0,956] RSS |
| Geologie SO, MVStore | 0,940 [0,907–0,974] | 0,948 [0,910–0,986] RSS |
| FFF AG, MVStore | 0,991 [0,881–1,116] | 0,958 [0,887–1,034] RSS |
| Skalar 2.3, Memory | 1,046 [1,011–1,082] | 1,094 [1,036–1,156] RSS |
| AREA 2.4, MVStore | 1,018 [0,938–1,104] | 1,026 [0,969–1,086] RSS |
| Beschädigte Geometrie, Memory | 0,961 [0,904–1,021] | 1,056 [0,997–1,118] RSS |

Je Plattform bestanden 98 Geometrie-, 252 Validator- und 44 CLI-Tests
auf C. Die 35 Tests der Klasse `CurveValidityTest` liefen zusätzlich
mit B-Produktcode. Alle 120 CLI-Berichte aus der Linux-Vorprüfung
stimmen mit den vollständigen P4-Sollberichten überein. Alle 15
instrumentierten Geometriezellen liefern identische SDK-Berichte.
Der Kurzpfad überspringt genau die zuvor zertifizierten Paare.
Auf C bleiben 39’135 bzw. 13’771 Schnittaufrufe bei Gebäude bzw.
Geologie. Bei FFF bleiben 20’223 je Aufnahme und Abschluss.
Die öffentliche Java-API 0.15 sowie die CLI- und Formatverträge
bleiben unverändert.

OpenCode 2.3.0 mit `deepseek/deepseek-flash` bestätigte die
Invariante, prüfte Rückläufe, nicht endliche Projektionen und
wiederholte Stützpunkte und rechnete die beiden Abbruchbefunde nach.
Die ursprüngliche Auswertung verwendete für das RSS-Screening die
untere Intervallgrenze von 1,05 als Schwelle und bezeichnete
unentschiedene Zellen als bestanden. Die korrigierte Auswertung
zeichnet Punkt- und obere Intervallgrenzen aus und lässt die
definitiven Pilotgates offen. Die Rohdaten blieben unverändert.
Berichte und Review stehen in `p6/p61/`. Der geprüfte Kandidatendiff
hat SHA-256 `939846b834fe184ca794e5d20b0e5e55a81697109179a82b4e901f8220308e54`.

## Messbasis für P6

Die Baseline B ist der integrierte P4-Stand
`447427f02c7d03a4ad893beeca99976dca757bf0`. Gegenüber dem unter P4
gemessenen Produktstand `f4fd6cc62351fd6778e89f7759f0e9ed88ad88d1` hat
sich ausschliesslich der P4-Bericht geändert. Der Geometriecommit
`545c4c9dbfaa9acfafac67b5318e425986f4acab` und die P5.1-Änderungen
`1cfd7874` fehlen in B. Für den Pilot kommen nur die beiden Dateien
`CurveValidity.java` und `CurveValidityTest.java` aus
`cd46d4b2..545c4c9d` infrage. Die P5.3-Messung hatte P5.1 als Basis
und prüfte `5deda517`. Produkt und Tests sind dort identisch mit
`545c4c9d`. Der einzige Unterschied ist der P5-Bericht.
Die freigegebenen Ausnahmen gelten für den ursprünglichen P4-Vergleich.
[P4-Abnahme](validator-area-performance.md#abschliessende-abnahmeentscheidung)

### Eingaben und erwarteter Prüfumfang

Pfade beziehen sich auf `VALIDATOR_BENCHMARK_ROOT`, standardmässig
`build/validator-benchmark/`. Die SHA-256 der Manifeste fixieren die
Transferdateien und ihre vollständigen lokalen Modelle.

| Manifest | Dateien | SHA-256 |
| --- | ---: | --- |
| `continue-inputs.sha256` | 56 | `d18a634093cec7b0df5995f868205b34cc5c9adf6c0842a02556b2268f45716f` |
| `p2-reference-inputs.sha256` | 4 | `7f22f5dda6a89669c151aca64cdb784603021d8c24ab3b263f94a32ac8c18bca` |
| `p2-extra-inputs.sha256` | 3 | `9b45daaa727389ddcbffaf51b0d6a7ec810fcb5d1ab8bd9c35d0dbd3bae94caa` |
| `p4/inputs.sha256` | 16 | `225e9213846b4407ba0e0c161510045375e89123c01b1154fa3582684f5d41a8` |
| `p5/scale-inputs.sha256` | 11 | `881084ae964244157c9b8f50baf24fd8af4bd85c5f0d46a01d710691be1670fc` |

| Workload | Objekte | Backends | Zeitgate |
| --- | ---: | --- | --- |
| `scalar-23`, `scalar-24` | je 60’036 | Memory, MVStore, File-Pool | T4 |
| `geometry` | 2’005 | Memory, MVStore, File-Pool | T3 |
| `so-buildings` | 112’210 | MVStore, File-Pool | T2, T3 |
| `so-geology` | 15’195 | MVStore, File-Pool | T2, T3 |
| `unique-four-23` | 50’000 | Memory, MVStore, File-Pool | T4 |
| `unique-text-23`, `unique-composite-24` | je 50’000 | Memory, MVStore | T4 |
| `p2-reference-24` | 13’200 | Memory, MVStore, File-Pool | T4 |
| `area-23`, `area-24`, `without-gaps-24` | 1’315, 1’327, 1’315 | Memory, MVStore | T3 |
| `fff-ag-complete` | 19’123 | MVStore, File-Pool | T2, T3 |
| Reader und lokale Prüfung, 2.3 und 2.4 | je 60’036 | kein Dataset-Store | T4 |

In den 31 Dataset-Zellen läuft die CLI offline mit lokalem Modellverzeichnis,
`--json --max-diagnostics 16` und vollem Lieferumfang bis EOF und Cleanup.
Der Runner prüft alle Zähler, Exitcodes, Cleanup und Berichtsgleichheit
innerhalb der Reihe. Ein separater Abgleich prüft die Sollberichte unter
`p4/p44/main/*/1-C/report.json` und `p4/p44/sdk-all/`. CLI-JSON wird
strukturell verglichen. Nur `version`
und bei einem Plattformwechsel der Präfix desselben nach Manifest
identifizierten Dateipfads dürfen normalisiert werden. SDK-Berichte
erhalten die Reihenfolge sämtlicher Diagnosen, Datenorte, Zeugen und
Coverage-Einträge. FFF endet mit Exit 5 bei null Verletzungen und genau
der offenen Regel `ILI23:METAOBJECT.NameUnique`. Alle sonstigen
Hauptzellen erwarten Exit 0 und null Verletzungen oder offene Prüfungen.
Die lokale Einzelpassprobe misst Reader und LOCAL_ONLY nach Modell- und
Planaufbau und vergleicht den vollständigen Report.

Die Fehlerpfade laufen mit den unveränderten Aufrufen `controls`,
`damaged`, `p2-damaged` und `p2-frequent-24`. Die gepaarten Zeitkontrollen
verwenden Memory und die Geometrievariante `area-damaged.xtf` (2’005
Objekte, 2 Befunde), in XTF 2.3 `frequent.xtf` aus `continue-inputs`
und in XTF 2.4 `frequent.xtf` aus `p2-extra-inputs` (je 60’036 Objekte
und 30’000 Befunde). Alle drei erwarten Exit 1 und Abschluss. Vier native
Fehlerkontrollen laufen separat vor dem Referenzvergleich auf Memory,
offline, mit lokalen Originalmodellen und `--json --max-diagnostics 16`.
Sie erwarten je Exit 1, Abschluss und die Berichte unter
`p4/p44/reference/controls/<Fall>/control-C/stdout.log`.

| Archivierter Fall | Soll |
| --- | --- |
| `area-23-Parcel-overlap` | 2 Objekte, 88 Verstösse, 16 Beispiele `GEOMETRY_AREA_OVERLAP` an Segment 1–16 von p2 mit p1 als Zeuge. |
| `area-24-MultiParcel-overlap` | 2 Objekte, 80 Verstösse, 16 Beispiele `GEOMETRY_AREA_OVERLAP` an Segment 1–16 von p1317 mit p1316 als Zeuge. |
| `without-gaps-missing` | 1’314 Objekte, ein `SET_CONSTRAINT_FALSE` mit `GEOMETRY_GAP` an p86/50, weitere Orte p131/26, p171/1, p132/69. |
| `without-gaps-where` | 1’315 Objekte, ein `SET_CONSTRAINT_FALSE` mit `GEOMETRY_GAP` an p86/50, weitere Orte p131/26, p172/1, p133/69. |

Unveränderte Voll- und Negativlieferungen während der
Kapazitätsprobe verwenden die P5-Modelle, vier Sektoren, 16 Beispiele
und 1’200 s Prozesslimit. Die beschädigte Million erwartet Exit 1,
vier späte Befunde mit den Datenorten aus P5 sowie
`Incomplete context for VALUE_RANGE`. Der vollständige P5-Bericht
ist pro Grösse und Variante die Vergleichsbasis.

### Messplan und Entscheidungsschwellen

Hauptplattform ist Linux ARM64 in Docker Desktop 29.9.2 auf Apple M5
mit Kernel 7.0.14-linuxkit und Ubuntu 24.04.5. Der Host verwendet
macOS 27.0.1. Das Linux-Image für die Benchmarks hat den Digest
`sha256:58fd7a206bdb9a3ff91032699b083f8943b71d7bdd2698cfbd2e04f538f1b8d4`.
Die deklarierte lokale Annahme ist 4 vCPU, 4 GiB cgroup-v2-Limit,
Swap aus für die Prozesscontainer und Gast-Disk für temporäre Stores.
Die Container erhalten CPU 0–3, `cpu.max=400000 100000` und
`memory.swap.max=0`. Der Gast hat eine Swapdatei für andere Prozesse.
Die Stores liegen auf OverlayFS (193 GiB frei bei der Einrichtung).
Eingaben und Rohbelege liegen auf einem VirtioFS-Mount. Diese
Bedingungen gelten für B, C und ilivalidator.
Die tatsächlichen Zielgrenzen im OpenShift-Betrieb sind unbekannt.
Der zusätzliche Mac-Lauf verwendet Temurin 25.0.5+8 wie der Linux-Gast.
Die Messungen halten `-Xms256m -Xmx2g -XX:+UseG1GC`, 300 s
Prozesslimit, eine frische JVM und einen frischen Store je Prozess fest.
Prozess-RSS wird unter Linux aus GNU time in KiB gelesen, unter Darwin
in Bytes. Jede Linux-CLI-Ausführung bekommt eine eigene Cgroup. Peak,
Ereignisse und Drosselung werden vor und nach dem Prozess erfasst.
Instrumentierte Proben, Builds, Reviews und Downloads liegen ausserhalb
der Zeitreihen. Die Host-JVM im Runnerprotokoll dient der untimed
Berichtsprüfung. Gemessen wird ausschliesslich im ausgewiesenen Gast.
Der dortige CLI-Launcher und das `java` im Gast-PATH verwenden beide
`/opt/java/openjdk/bin/java` aus dem gepinnten Image.
Die Konfiguration und effektiven Befehle stehen in `p6/linux-env/`
und in den jeweiligen Probenausgaben.

P6.1 verwendet je zwei ungewertete und acht gewertete alternierende
Paare. Die Zielfälle sind Gebäude SO, Geologie SO und FFF AG je auf
MVStore. Kontrollfälle sind `scalar-23` auf Memory, `area-24` auf MVStore
und `geometry` mit `area-damaged.xtf` auf Memory. Die Ringproben aus
`p5/p53/StraightNeighbourProbe.java` prüfen pro frischem Prozess
ILI23 mit 10 Kanten (40’000/80’000 Warmup-/Messoperationen) und ILI24
mit 256 Kanten (2’000/4’000). Sie messen Aufbereitung und vollständige
lokale Prüfung mit konsumiertem Ergebnis und Threadallokation je
Operation. Der unveränderte Java-Probe hat SHA-256
`50e2a09faa5ad9a5b354a82c0166e5a603ab46e9ae21ce57b6c1fd853f8307b2`.
Zeit und Allokation müssen beide Ringgates bestehen. Für
mindestens zwei der drei CLI-Ziele muss `R ≤ 0,95` gelten, im dritten
`R ≤ 1,02`. Relevante Zeit- oder Speicherregressionen beenden den Pilot.
Die separaten Aufnahme-/Abschlussproben müssen M2 plausibel machen.

Bei bestandener Vorprüfung folgen 33 Linux-Zeit- und 31 RSS-Gates
mit je zwei ungewerteten und 20 gewerteten AB/BA-Paaren. Die genannten
Fehler- und Kapazitätszellen und die fünf P4-Direktproben (Streifen,
Kamm, gemischter Rand, Multi-Komponenten, Gap/Inseln) verwenden je
zwei ungewertete und acht gewertete Paare. Die Mac-Kontrolle enthält
die drei MVStore-Ziele, beide Ringproben und beide Singlepass-Fälle
mit mindestens acht gewerteten Paaren. Bleibt B Produktstand, werden
die 33 Hauptzellen und vier gültigen Kapazitätszellen unter Linux
je einmal aufgewärmt und dreimal gemessen. Die vollständigen Fehler-
und Kapazitätskontrollen bleiben Pflicht.

Die P4-Probe `ValidatorAreaProbe.java` verwendet die archivierten
Argumente `strips 1024 360 720`, `combs 128 240 360`,
`neighbours 16 600 2200`, `disjoint-multi 256 90 90` und
`gap 256 160 240`. Die Argumente fixieren Grösse, Aufwärm- und
Messoperationen. Die beiden lokalen Skalarproben erwarten je 1’740’108
geprüfte Regelvorkommen. Ihre Sollberichte stammen aus
`p4/p44/main/singlepass/{23,24}-C.report`.

`R` ist der geometrische Mittelwert der gepaarten C/B-Quotienten.
Das zweiseitige 95-%-t-Intervall `[L,U]` wird auf den Logquotienten
berechnet und zurücktransformiert. Die t-Faktoren für 8 und 20 Paare
sind 2,3646242515927844 und 2,093024054408263. Verglichen wird vor
Rundung. Absolute Mediane und Spannweiten bleiben pro Lane sichtbar.

| Gate | Vorab festgelegte Grenzen |
| --- | --- |
| T1, A1 | Je Ring `R_time ≤ 0,80`, `U_time ≤ 0,95`, `R_alloc ≤ 0,75`, `U_alloc ≤ 0,90`. |
| T2 | Mindestens zwei Zielfälle mit `R ≤ 0,95`, `U ≤ 1,00`. Der dritte mit `R ≤ 1,00`, `U ≤ 1,02`. |
| T3 | `R ≤ 1,00`, `U ≤ 1,02` für die übrigen Geometriezellen. |
| T4 | `R ≤ 1,02`, `U ≤ 1,02` für die übrigen Dataset- und lokalen Skalarfälle. |
| T5 | `R ≤ 1,02`, `U ≤ 1,02` für direkte P4-Proben und Zusatzkontrollen. Bei nachgewiesen genutztem Kurzpfad `R ≤ 1,00`. P4-Direktallokation `R ≤ 1,00`, `U ≤ 1,05`. |
| M1 | `R_RSS ≤ 1,00` in den drei Zielen, sonst `R_RSS ≤ 1,02`. Überall `U_RSS ≤ 1,05`, keine zusätzliche Retention oder Storebytes. |
| M2 | Mindestens ein Zielfall mit `R_RSS ≤ 0,95`, `U_RSS ≤ 1,00`. Alle drei erfüllen M1. In mindestens zwei Zielen `R_alloc ≤ 0,95`, `U_alloc ≤ 1,00` für Aufnahme und Abschluss gemeinsam. |

Mac verwendet separat `U_time ≤ 1,02`. Ein reproduzierbar über 5 %
höherer cgroup-Peak, ein OOM oder kandidatenspezifische Drosselung
lassen die Freigabe offen. Normale GC-, JIT- und I/O-Streuung bleibt
in der Stichprobe. Belegte externe Störungen erlauben einmal eine
vollständige Wiederholung der betroffenen Reihe. Fehlende oder
offene Produktgates führen zur Verwerfung.

Fachlich gelten die vollständige B/C-Parität, exakte Gegenproben zur
Segmentnachbarschaft und zu numerisch offenen Fällen, die bestehenden
JVM-, Paket-, WasmGC- und gepinnten Konformitätsprüfungen sowie
unveränderte öffentliche Verträge (SDK 0.15). Die Strukturprüfung
zählt erreichbare Nachbarpaare, exakte Schnittaufrufe und echte
Kurzpfade getrennt für Aufnahme und Coverage. Die fünf P4-Proben
prüfen dieselben Befunde und Skalierung. Store-Zugriffe, Decode,
Live-Heap, Allokation und Dateibytes werden getrennt beurteilt.

Die separate B-Instrumentierung hat unter macOS alle 15
Geometriezellen abgespielt und mit den vollständigen P4.4-SDK-Berichten
abgeglichen. Die Beobachtung prüft bei jedem zertifizierten Paar,
dass der bisherige Kern genau den erwarteten Endkontakt liefert.

| MVStore-Ziel | Phase | Besuchte Paare | Zertifizierte Nachbarpaare | Aufrufe des Schnittkerns auf B |
| --- | --- | ---: | ---: | ---: |
| Gebäude SO | Aufnahme | 1’242’878 | 1’203’743 | 1’242’878 |
| Geologie SO | Aufnahme | 737’250 | 723’479 | 737’250 |
| FFF AG | Aufnahme | 514’362 | 494’139 | 514’362 |
| FFF AG | Abschluss | 514’362 | 494’139 | 514’362 |

Gebäude und Geologie erreichten den Selbstschnitt im Abschluss
je nullmal. Rohdaten und Hashes stehen in `p6/mac-b/pairs/`.
`summary.tsv` hat SHA-256
`0c77baee280e208d04183c0d5a232d9f12dadb9f4f5417d4ebfc25f03f69dfe3`.
Der Mac-Build bestand 2’047 JVM-Tests und die Paketprüfung. Das Manifest
der CLI-Installation ist bytegleich mit der archivierten P4-Installation
und hat SHA-256 `3594330c365f760856120ffdae14d902b49a7beb343f020a667a3f852c2906a8`.

Der native Linux-Build bestand ebenfalls alle 2’047 JVM-Tests,
`installDist` und `compilerZipChecksum`. Das CLI-Manifest stimmt
bytegenau mit dem Mac- und P4-Manifest überein. Linux ARM64 wird vom
bestehenden Plattformpaket nicht unterstützt. `packageTest` stoppte
dort beim `compilerRuntime`-Task. Die Paketprüfung ist auf macOS
belegt. Der erste Linux-Build auf VirtioFS scheiterte an einem
Dateirechtetest. Derselbe Test bestand im Build auf der Gastplatte
mit normalem Benutzerkonto. Belege stehen in `p6/linux-build/`.

Auf B bestanden die WasmGC-Validatorprobe und die gepinnten Suites
unter macOS. Codeberg `88576ffc4cd491dd72d2375eb897ea9f3f55d2c3`
meldete 574 PASS und 19 erwartete XFAIL. Die swisstopo-Suite
`f30711184d2374feacb81c5742382d35597164ca` meldete 222 bestandene
Originalfälle und die bekannte Abweichung `RSU.T16a`. Die Linux-Smokes
bestätigten vier Positiv-/Negativbefundegruppen aus `controls`, die
beiden vollständigen lokalen Skalarberichte und beide direkten Ringe.
Ein früher Controls-Aufruf überlappte den Export der Installation und
scheiterte beim Laden einer Klasse. Der erste Ringaufruf enthielt
keine Java-Hauptklasse. Beide Aufrufe wurden unter korrigierten
Bedingungen wiederholt. Die Smokes sind ungewertet. Belege stehen
unter `p6/mac-b/` und `p6/p60/`.

Für den Referenzvergleich ist ilivalidator 1.15.1 fixiert. ZIP und
JAR-Closure stehen unter `p35-rss/iliv-release*` mit Haupt-JAR
`194f58e572f7ca532c7c547f5a8b351a7b28c3f5e41b4c837004aa852bfe3e1f`
und ZIP `7e5d1f8461b1a53966e245690c75fdefffc0cd7d07645e6eae10a81174155a`.
Vorgesehen sind beide SO-Lieferungen je mit MVStore und File-Pool,
beide Skalarfälle und alle drei UNIQUE-Fälle auf Memory sowie FFF und
die drei nativen AREA-/WithoutGaps-Fälle auf MVStore. Positiv- und
Negativkontrollen mit `--modeldir` und `--allObjectsAccessible` gehen
voran. Fachlich vergleichbare Zellen erhalten je zwei ungewertete und
acht gewertete alternierende Paare. Zellen mit unterschiedlichem
Prüfumfang erhalten vollständige Scope-Belege und einen einzelnen
orientierenden Lauf. Das Ziel je vergleichbarer Zelle ist
`R_time ≤ 0,80` mit `U_time < 1` und `R_RSS ≤ 1` mit separat
ausgewiesener Unsicherheit.

### Aufrufe

```sh
# JVM und Distribution auf Linux ARM64, packageTest zusätzlich auf macOS
./gradlew check :interlis-validator-cli:installDist compilerZipChecksum
./gradlew packageTest
./gradlew swisstopoConformance -PswisstopoSuiteDir=/path/to/pinned/suite-interlis codebergConformance
./gradlew :interlis-wasm-teavm:validationBrowserSmoke

export VALIDATOR_BENCHMARK_ROOT=/path/to/build/validator-benchmark
evidence="$VALIDATOR_BENCHMARK_ROOT/p6"
export VALIDATOR_BENCHMARK_PROCESS="$evidence/linux-env/run-process.sh"

# Vorprüfung und getrennte direkte Allokationsproben
python3 "$evidence/ring-tools/straight_neighbour_pairs.py" "$evidence/linux-rings" "$B" "$C"
tools/benchmark-validator.sh p6-screen "$B" "$C" p6/linux-screen
python3 "$evidence/results.py" "$evidence/linux-screen" --pairs 8
python3 "$evidence/pair-eligibility/support_samples.py" phase "$evidence/linux-phase" "$B" "$C" \
  --wrapper "$VALIDATOR_BENCHMARK_PROCESS"

# Bei Weiterführung des Piloten die volle Paarmessung ohne historische Gate-Auswertung
tools/benchmark-validator.sh p6-main "$B" "$C" p6/linux-main
python3 "$evidence/results.py" "$evidence/linux-main" --pairs 20
tools/benchmark-validator.sh p6-errors "$B" "$C" p6/linux-errors
python3 "$evidence/results.py" "$evidence/linux-errors" --pairs 8
python3 "$evidence/pair-eligibility/support_samples.py" direct "$evidence/linux-area-direct" "$B" "$C" \
  --wrapper "$VALIDATOR_BENCHMARK_PROCESS"

# Bei Verwerfung des Piloten die B-Ausgangswerte und Kapazität
tools/benchmark-validator.sh p6-baseline "$B" "$B" p6/linux-final
python3 "$evidence/results.py" "$evidence/linux-final"
python3 "$evidence/linux-env/capacity.py" "$evidence/linux-scale"

# Für den Sollabgleich matrix=linux-final und P=B oder matrix=linux-main und P=C
sh tools/verification/validator-coverage.sh --p4 "$B" "$P" \
  "$evidence/linux-sdk" "$evidence/$matrix/timing.tsv"
python3 "$evidence/pair-eligibility/check_frozen_reports.py" "$evidence/$matrix" "$evidence/linux-sdk"
# Bei linux-main an den letzten Aufruf --paired anhängen

# Einzelne vollständige Fehlerkontrollen für den verbleibenden Produktstand
for mode in controls damaged p2-damaged p2-frequent-24; do
  tools/benchmark-validator.sh "$mode" "$P" "$P" "p6/linux-$mode"
done

# Referenz-Scope vor der Serie sowie die vorab benannten Vergleichsfälle
revision=$(git -C "$P" rev-parse HEAD)
reference="$evidence/reference-prep/reference.py"
python3 "$reference" "$P" "$revision" "$evidence/reference-controls" controls
python3 "$reference" "$P" "$revision" "$evidence/reference-pairs" measure \
  so-buildings-mvstore so-buildings-file-pool so-geology-mvstore so-geology-file-pool \
  scalar-23 scalar-24 unique-four-23 unique-text-23 unique-composite-24 \
  --preflight "$evidence/reference-controls"
```

Die Messwerkzeuge ausserhalb des Versionsbaums sind zusammen mit den
Rohbelegen in `p6/` abgelegt. `p6-main` und `p6-screen` liefern
`timing.tsv` mit Rohdaten und `runs.tsv` mit fachlich geprüften
Läufen. `results.py` liest diese Reihen und berechnet die oben
definierten Quotienten. Die Phasenprobe erfasst Threadallokation
für Aufnahme und Abschluss und prüft die vollständigen SDK-Berichte.

Für eine Gastmessung kann `VALIDATOR_BENCHMARK_PROCESS` ein lokaler
Prozesswrapper sein. Er erhält das absolute Ausgabeverzeichnis, das
Timeout in Sekunden und den Befehl als einzelne Argumente. Er muss
Exitcode und getrennte Streams erhalten, das Gast-Store-Cleanup
prüfen und `time.txt` mit `real <Sekunden>` und `rss_kib <KiB>`
schreiben. Die Singlepass-Probe liest ihren Zeitwert aus der JVM.
Die Messumgebung des Wrappers gehört zu den Rohbelegen.
