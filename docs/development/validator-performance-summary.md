# Abschluss der Validator-Performancearbeit

## P6-Messarchiv

Das lokale Archiv `~/validator-benchmarks/interlis-java/p6/performance-p6-ee7309ac.tar.gz`
umfasst 393’670’162 Bytes (375,4 MiB).

| Identität | Wert |
| --- | --- |
| SHA-256 des Archivs | `a7da0f464f87c417f0af4c69e3c37e951cfe707dfa3570389351766700e916e9` |
| P6-Abschlussstand | `ee7309ac03b1dd04147e9e0fbd02838a6d6164e7` |
| Vermessener Produktstand B | `447427f02c7d03a4ad893beeca99976dca757bf0` |
| Werkzeugrevision | `0e064b23ab92ece21eeb0d8873b09ac68a6e5874` |
| Historischer Vergleichsstand H | `101bfca9a569cd339848e13749f8acb09f25ef04` |

`evidence/SHA256SUMS` erfasst die einzelnen Dateien. Das Archiv
enthält Rohzeiten, Ressourcenwerte, vollständige Berichte und
Kontrollläufe aller P6-Serien, die verwendeten Transferdateien und
Modelle, die B-, C- und H-Installationen, den ilivalidator-Release
und die historischen Sonden, Kandidatendiffs und Reviewnachweise.
Die verwendeten Messdaten benötigen keinen externen Download.
`evidence/maintenance/INVENTORY.md` nennt die Ablagen und Grenzen.
`evidence/maintenance/tool-files.sha256` identifiziert die
versionierten Werkzeuge. Die Archivprüfsumme gehört zum abgeschlossenen
Messbestand. Die Dokumentation dieser Prüfsumme ist ein Folgecommit.

`evidence/p6/linux-env/image.tar` enthält das ausgeführte Linux-ARM64-Image mit
OCI-Index `sha256:58fd7a206bdb9a3ff91032699b083f8943b71d7bdd2698cfbd2e04f538f1b8d4`.
Die Installationsmanifeste prüfen die aufbewahrten Originalbytes.
Für Neubauten ist keine Byteidentität nachgewiesen.

Prüfe das Archiv und entpacke es in ein leeres Verzeichnis. Führe die
Auswertung aus einem sauberen Checkout der Werkzeugrevision aus. Die
Auswertung benötigt Python ab 3.9 und liest nur die extrahierten Dateien.

```sh
archive="$HOME/validator-benchmarks/interlis-java/p6"
(cd "$archive" && shasum -a 256 -c performance-p6-ee7309ac.tar.gz.sha256)
restore=$(mktemp -d)
tar -xzf "$archive/performance-p6-ee7309ac.tar.gz" -C "$restore"
(cd "$restore/evidence" && shasum -a 256 -c SHA256SUMS)
export VALIDATOR_BENCHMARK_ROOT="$restore/evidence"
p6="$VALIDATOR_BENCHMARK_ROOT/p6"
tools="$PWD/tools/verification/validator-benchmark"
out=$(mktemp -d)

python3 "$tools/results.py" "$p6/linux-final" > "$out/linux.tsv"
python3 "$tools/capacity.py" "$p6/linux-scale" --from-runs > "$out/capacity.tsv"
python3 "$tools/reference.py" --from-runs "$p6/reference-pairs" > "$out/ilivalidator.tsv"
python3 "$tools/reference.py" --from-runs "$p6/reference-historical-pairs" > "$out/historical.tsv"
python3 "$tools/check_frozen_reports.py" "$p6/linux-final" "$p6/linux-sdk" > "$out/parity.tsv"
python3 "$tools/straight_neighbour_pairs.py" "$p6/p61/linux-rings" --from-runs > "$out/ring.tsv"
python3 "$tools/results.py" "$p6/p61/linux-screen" --pairs 8 > "$out/screen.tsv"
status=0
python3 "$tools/p6_gates.py" screen "$out/screen.tsv" --ring "$out/ring.tsv" \
  --cgroup "$p6/p61/linux-screen" > "$out/gates.tsv" || status=$?
test "$status" -eq 1
```

Die Solltabellen sind in dieser Reihenfolge `p62/summary.log`,
`linux-scale/summary.tsv`, `reference-pairs/summary.tsv`,
`reference-historical-pairs/summary.tsv`, `p62/parity.log`,
`p61/linux-rings/summary.tsv`, `p61/linux-screen-summary.tsv` und
`p61/linux-screen-gates.tsv`, jeweils relativ zu `$p6`. Die
quantitative Pilotprüfung muss `FAIL` ergeben. Bei der Gegenprobe
im Linux-Container wichen zwei Konfidenzgrenzen des Piloten in der
letzten darstellbaren Stelle ab. Die dekodierten Werte und die
Gateurteile stimmten innerhalb dieser Rundungsgenauigkeit überein.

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

### Status der Pilotgates

| Gate | Status | Beleg |
| --- | --- | --- |
| F1 | PASS | Offene Linien mit Links-/Rechtskurve in beiden Sprachprofilen, B und C. |
| F2 | PASS | Gedrehte und umgekehrte Ringe, gleicher XY-Punkt mit abweichender Höhe in Linie und Flächenrand. |
| F3 | PASS | Exakte Positionen und Zeugen für Rücklauf, Teilüberlappung, Degeneration, Kreuzung und wiederholten Stützpunkt. |
| F4 | PASS | B/C-Gegenprobe mit kollabierender Double-Projektion und nicht endlichen Werten. Alle vier Endpunkte brauchen Exaktheit für den Kurzpfad. |
| F5 | PASS | Geometrietests zu Geraden und Bögen, expliziten und impliziten Radien, Z-Werten und Linsen. Die Bogenpfade verwenden weiterhin den Schnittkern. |
| F6 | OFFEN | Identische SDK-Berichte in 15 Geometriezellen. Die zusätzlichen nativen Fehlerkontrollen liefen vollständig auf B. |
| F7 | OFFEN | Beschädigte Geometrie im C-Screen stimmt mit P4 überein. Die übrigen vollständigen Fehler-/Referenzläufe liegen für B vor. |
| F8 | OFFEN | Gezielte JVM-Abnahme und unveränderter Cancellation-Punkt in C. Keine abschliessenden C-Kontrollen über alle Store- und Fehlerpfade. |
| F9 | OFFEN | 120 vorläufige CLI-Berichte und 15 SDK-Zellen. Die definitive C-Matrix entfiel. |
| F10 | OFFEN | C bestand die gezielten JVM-Tests. Die regulären JVM-, Paket-, WasmGC- und Konformitätsbelege beziehen sich auf B. |
| S1 | PASS | Zwei interne Geometrie-/Testdateien. Diff und Artefaktmanifest geprüft. |
| S2 | PASS | `p61/pair-parity.tsv` belegt exakte Paarpopulation und Kernaufrufe getrennt nach Aufnahme und Abschluss. |
| S3 | OFFEN | Die fünf P4-Direktproben mit C entfielen. |
| S4 | OFFEN | Store- und Live-Heap-Vergleich mit C nicht vollständig ausgeführt. |
| S5 | PASS | Beide direkten Ringproben bestehen T1 und A1. |
| T1, A1 | PASS | Linux, acht gewertete Paare je Ring. |
| T2 | OFFEN | Vorab-Punktschwellen bestanden, definitive Stichprobe entfiel. |
| T3, T4, T5 | OFFEN | Keine definitive C-Serie. Der Skalar-Kontrollfall zeigt bereits im Screen einen Anstieg. |
| M1 | OFFEN | Die vollständige C-RSS-Matrix entfiel. Der Skalar-Kontrollfall verfehlt die Nichtunterlegenheit im Screen. |
| M2 | OFFEN | Die frühen RSS-Schätzwerte für Gebäude und Geologie liegen unter 0,95. Der Nachweis der Phasenallokation entfiel. |

## P6.2 – Linux-Abschlussmessung auf B

31 Dataset-Zellen und zwei lokale Skalarprüfungen liefen mit je einem
ungewerteten und drei gewerteten Prozessen. Alle 124 CLI-Berichte,
31 SDK-Replays und acht lokalen Berichte stimmen mit P4 überein.
Alle Eingaben wurden vollständig gelesen. FFF erreicht Exit 5 mit
19’123 Objekten, null Verletzungen und genau der bekannten offenen
Regel. Die Tabelle zeigt Median und Spannweite der drei gewerteten Läufe.
Auch die Kontroll- und Fehlerpfade `controls`, `damaged`, `p2-damaged`,
`p2-frequent-24` und die vier nativen beschädigten AREA-/Gap-Fälle
bestanden. Die vier nativen Fehlerberichte sind bytegleich mit P4.

| Workload | Store | Objekte | Exit | Zeit s | Prozess-Peak-RSS MiB |
| --- | --- | ---: | ---: | ---: | ---: |
| `scalar-23` | memory | 60’036 | 0 | 2,32 [2,29–2,35] | 588,2 [577,8–603,8] |
| `scalar-24` | memory | 60’036 | 0 | 2,39 [2,35–2,42] | 609,3 [577,9–649,4] |
| `geometry` | memory | 2’005 | 0 | 1,96 [1,76–2,17] | 464,4 [388,9–556,1] |
| `scalar-23` | mvstore | 60’036 | 0 | 2,76 [2,65–2,82] | 566,6 [548,3–593,7] |
| `scalar-24` | mvstore | 60’036 | 0 | 2,82 [2,81–2,83] | 600,9 [570,0–622,7] |
| `geometry` | mvstore | 2’005 | 0 | 1,86 [1,83–1,88] | 414,9 [411,3–429,8] |
| `scalar-23` | file-pool | 60’036 | 0 | 2,85 [2,82–2,88] | 513,1 [477,7–527,1] |
| `scalar-24` | file-pool | 60’036 | 0 | 2,91 [2,86–3,23] | 532,4 [528,5–548,0] |
| `geometry` | file-pool | 2’005 | 0 | 1,73 [1,67–1,80] | 402,4 [394,1–434,8] |
| `so-buildings` | mvstore | 112’210 | 0 | 6,23 [5,58–6,50] | 804,9 [789,1–811,0] |
| `so-geology` | mvstore | 15’195 | 0 | 2,67 [2,67–2,70] | 510,6 [505,3–587,1] |
| `so-buildings` | file-pool | 112’210 | 0 | 5,20 [5,10–5,22] | 549,2 [543,0–580,0] |
| `so-geology` | file-pool | 15’195 | 0 | 2,65 [2,59–2,77] | 463,5 [461,5–514,0] |
| `unique-four-23` | memory | 50’000 | 0 | 1,46 [1,39–1,52] | 437,8 [420,2–453,7] |
| `unique-four-23` | mvstore | 50’000 | 0 | 1,58 [1,51–1,61] | 396,1 [390,4–398,1] |
| `unique-four-23` | file-pool | 50’000 | 0 | 1,56 [1,54–1,58] | 388,7 [376,0–408,3] |
| `unique-text-23` | memory | 50’000 | 0 | 1,24 [1,24–1,27] | 297,2 [296,5–297,5] |
| `unique-composite-24` | memory | 50’000 | 0 | 1,99 [1,87–2,03] | 422,4 [384,4–430,8] |
| `unique-text-23` | mvstore | 50’000 | 0 | 1,32 [1,30–1,34] | 300,0 [295,3–306,4] |
| `unique-composite-24` | mvstore | 50’000 | 0 | 1,86 [1,83–1,86] | 429,0 [387,0–453,7] |
| `p2-reference-24` | memory | 13’200 | 0 | 1,17 [1,13–1,24] | 282,9 [280,8–283,7] |
| `p2-reference-24` | mvstore | 13’200 | 0 | 1,39 [1,26–1,46] | 290,5 [289,8–291,7] |
| `p2-reference-24` | file-pool | 13’200 | 0 | 1,29 [1,28–1,36] | 276,6 [274,9–277,4] |
| `area-23` | memory | 1’315 | 0 | 5,81 [5,69–7,83] | 915,9 [890,1–1065,3] |
| `area-24` | memory | 1’327 | 0 | 6,61 [6,52–7,16] | 926,2 [909,9–959,3] |
| `without-gaps-24` | memory | 1’315 | 0 | 5,72 [5,58–5,86] | 855,5 [804,6–883,4] |
| `area-23` | mvstore | 1’315 | 0 | 5,78 [5,73–5,90] | 897,7 [839,2–931,4] |
| `area-24` | mvstore | 1’327 | 0 | 5,85 [5,78–6,54] | 934,0 [917,3–967,9] |
| `without-gaps-24` | mvstore | 1’315 | 0 | 5,67 [5,65–6,00] | 815,9 [793,4–860,7] |
| `fff-ag-complete` | mvstore | 19’123 | 5 | 5,37 [5,32–5,38] | 1103,9 [975,9–1125,9] |
| `fff-ag-complete` | file-pool | 19’123 | 5 | 5,22 [5,07–5,51] | 1059,1 [981,1–1062,2] |
| `scalar-23` | local | 60’036 | – | 0,76 [0,73–0,77] | – |
| `scalar-24` | local | 60’036 | – | 0,76 [0,76–0,81] | – |

### Kapazität und Betrieb auf Linux ARM64

Alle vier Kapazitätszellen liefen mit je einem ungewerteten und drei
gewerteten Prozessen. Die beschädigte Million wurde einmal je Backend
geprüft. Sie lieferte beide Dubletten, den fehlenden Verweis und den
späten ungültigen Zahlenwert an den eingefrorenen Datenorten. Beide
Berichte blieben vollständig, meldeten die erwartete offene
Wertebereichsprüfung und endeten mit Exit 1. Die Kapazitätsberichte
sind bytegleich mit den P5-Sollberichten. Kein OOM und vollständiges
Store-Cleanup in allen Läufen.

| Objekte | Store | Zeit s | Prozess-RSS MiB | Cgroup-Peak MiB |
| ---: | --- | ---: | ---: | ---: |
| 250’000 | MVStore | 4,95 [4,83–5,03] | 732,3 [717,7–742,9] | 991,4 [976,5–1’002,2] |
| 250’000 | File-Pool | 5,77 [5,28–6,13] | 679,9 [632,1–686,4] | 907,7 [860,0–914,1] |
| 1’000’000 | MVStore | 16,14 [15,83–19,30] | 1’235,5 [1’184,5–1’272,8] | 2’291,0 [2’255,5–2’296,0] |
| 1’000’000 | File-Pool | 18,27 [17,88–21,51] | 1’002,7 [979,1–1’100,6] | 1’965,2 [1’941,4–2’074,6] |

Die Betriebskontrolle zeigt Cgroup-Peak einschliesslich Dateicache
getrennt vom Prozess-RSS. Je Fall stammen die Dateispitzen aus
einem separaten ungewerteten Prozess mit Beobachtungen alle 200 ms.
Die Stichprobe kann kurze Spitzen zwischen den Beobachtungen verfehlen.
Logische und belegte Dateigrössen stehen
in `p6/linux-real-store-observations/summary.tsv` und
`p6/linux-scale-store-observations/runs.jsonl`.

| Vollbestand | Store | Cgroup-Peak MiB, Median [Spanne] | Temp-Spitze MiB, Einzelbeobachtung |
| --- | --- | ---: | ---: |
| Gebäude SO | MVStore | 1’225,2 [1’209,5–1’230,9] | 228,03 |
| Gebäude SO | File-Pool | 738,0 [731,0–767,8] | 6,62 |
| Geologie SO | MVStore | 551,1 [546,2–628,0] | 5,48 |
| Geologie SO | File-Pool | 499,7 [496,8–550,8] | 0,89 |
| FFF AG | MVStore | 1’191,8 [1’063,4–1’214,3] | 61,14 |
| FFF AG | File-Pool | 1’118,2 [1’040,1–1’121,3] | 33,58 |
| Kapazität, 1 Mio. | MVStore | 2’291,0 [2’255,5–2’296,0] | 598,16 |
| Kapazität, 1 Mio. | File-Pool | 1’965,2 [1’941,4–2’074,6] | 467,96 |

Alle 132 Hauptprozesse schlossen vollständig ab und zeigten keine
OOM-Ereignisse oder Drosselperioden. Die höchste beobachtete
Cgroup-Spitze der Kapazitätsprobe trat beim Aufwärmen der Million auf
MVStore mit 2’699,9 MiB auf. Bei der gemischten Million
lag die Zeit mit MVStore niedriger. File-Pool hatte bei allen
gemessenen grossen Beständen den niedrigeren RSS- und Cgroup-Median.
In der Gebäudelieferung fiel auch die File-Pool-Laufzeit niedriger
aus. Für die vorhandenen Aufträge mit knappem Speicher ist File-Pool
damit eine belegte Option. Bei einer zeitkritischen gemischten
Retention mit vielen Zielpfaden und UNIQUE-Schlüsseln ist MVStore
anhand dieser Kapazitätsprobe zu beurteilen. Die Befunde gelten für
die eingefrorenen Lieferungen, die beobachtete Gast-Disk und den
deklarierten 4-GiB-Container. Gemessen wurde Linux ARM64 auf Apple M5.
Messwerte für x86_64 und den OpenShift-Betrieb fehlen.

Rohbelege stehen in `p6/linux-final/`, `p6/linux-sdk/`,
`p6/linux-scale/` und `p6/p62/`. `exits.tsv` verzeichnet die
Stufen-Exits. Die Einzelprozesse stehen in `linux-final/timing.tsv`,
`linux-final/singlepass/runs.tsv` und `linux-scale/runs.jsonl`.
Die Fehlerreihen liegen in `p6/linux-controls/`, `p6/linux-damaged/`,
`p6/linux-p2-damaged/`, `p6/linux-p2-frequent-24/` und
`p6/linux-native-negative/`. Der Sollabgleich verwendet
`p4/p44/main/` und `p4/p44/sdk-all/`. `parity.log` zählt die
verglichenen Berichte je Fall. Der tatsächlich ausgeführte Validator hat das
CLI-Manifest `3594330c365f760856120ffdae14d902b49a7beb343f020a667a3f852c2906a8`.
Die Runner-Schnittstelle erhält für `p6-baseline` zweimal den B-Pfad
und schreibt dasselbe Manifest zusätzlich unter `artifacts-C.sha256`.
Alle Messprozesse dieser Reihe tragen Lane B.

### Zusatzkontrolle auf macOS

Dieselbe C-Installation wurde auf dem Mac vor dem Ablegen der Pilotartefakte
in acht gewerteten Paaren je Fall geprüft. Die Werte bleiben von der
Linux-Reihe getrennt. Die drei MVStore-Ziele und beide Ringproben haben
`U_time ≤ 1,02`. Beide lokalen Skalarintervalle und die zusätzliche
AREA-2.4-Kontrolle bleiben offen. Der Skalar-Dataset-Kontrollfall auf
dem Mac reproduziert den Linux-Anstieg im gewöhnlichen Lauf nicht.
Die Pilotentscheidung folgt weiterhin aus dem Linux-Screening.

| macOS-Probe | Median B / C | Zeitquotient C/B [95-%-KI] |
| --- | ---: | ---: |
| Gebäude SO, MVStore | 4,930 / 4,565 s | 0,930 [0,911–0,948] |
| Geologie SO, MVStore | 2,605 / 2,400 s | 0,926 [0,885–0,968] |
| FFF AG, MVStore | 4,970 / 4,830 s | 0,982 [0,951–1,014] |
| ILI23-Ring | 4’472 / 2’594 ns je Operation | 0,597 [0,563–0,634] |
| ILI24-Ring | 129’342 / 84’489 ns je Operation | 0,639 [0,619–0,661] |
| Skalar lokal 2.3 | 0,772 / 0,765 s | 1,015 [0,968–1,064] |
| Skalar lokal 2.4 | 0,835 / 0,835 s | 0,998 [0,916–1,088] |

Der Zeitquotient ist das geometrische Mittel der C/B-Paarquotienten.
Alle 120 CLI- und 40 lokalen Berichte stimmen mit P4 überein.
Der Mac-Diff `p6/mac-c.diff` ist bytegleich mit dem Linux-Kandidatendiff.
Das C-Installationsmanifest hat SHA-256
`903aed2ac3e13436ac5631d5438f692cbc0ff4fdd8f4742ec81e2df3ea3ea040`.
RSS-Rohdaten, Allokationen und die zusätzlichen Kontrollen stehen in
`p6/mac-screen/`, `p6/mac-rings/` und `p6/p62/mac-summary.tsv`.

## P6.3 – Vergleich mit ilivalidator 1.15.1

P ist der unveränderte B-Validator. Beide Lanes liefen offline mit
Temurin 25.0.5+8, demselben Linux-Image, den gleichen Heap- und
cgroup-Grenzen und frischen Stores auf Gast-Disk. Beide verwendeten
die gleichen lokalen Originalmodelle. Die Referenz lief mit
`--modeldir`, `--allObjectsAccessible` und ihrem Standard-Store.
Für den Transfer und alle Modell- und JAR-Dateien liegen Prüfsummen
in `p6/reference-controls/manifest.sha256`.

Die 56 Vorprüfungen je Lane belegen EOF und Cleanup. Die
gepaarten Zellen decken den folgenden beobachteten Prüfumfang ab.

- **Gebäude und Geologie SO.** Originalmodell-Kontrollen decken gültige
  Oberflächen, gebogene Löcher, ein Loch ausserhalb der Fläche und
  Selbstschnitt ab. Geologie ergänzt eine gültige Linie und eine
  Linie mit degeneriertem Abschnitt. Beide vollständigen Lieferungen
  erreichen 112’210 bzw. 15’195 Objekte mit Exit 0.
- **Skalar 2.3 und 2.4.** Die vollständigen Lieferungen enthalten je
  60’036 Objekte. Beide Lanes prüfen UNIQUE und Referenzen. Die Referenz
  protokolliert zusätzlich die erwarteten beiden Multiplizitätsregeln.
  Die Negativproben belegen denselben fehlenden Verweis und dieselbe
  Dublette. P meldet drei zusätzliche offene Kardinalitätsprüfungen bei
  fehlendem Ziel. Die gepaarten Zellen verwenden die vollständigen
  gültigen Lieferungen.
- **UNIQUE.** Je 50’000 Objekte und dieselben Schlüsselpopulationen.
  Einzelproben bestätigen die unabhängigen Schlüsselregeln, TEXT,
  Composite, BASKET und die aktive bzw. inaktive WHERE-Selektion.

Bei den vier folgenden Fällen unterscheiden sich die fachlichen
Prüfungen. Die einmaligen Vorläufe sind Orientierungswerte. Alle
erreichten EOF und Cleanup.

| Fall | Objekte | Exit P / Referenz | Zeit P / Referenz s | Prozess-RSS P / Referenz MiB | Prüfumfang |
| --- | ---: | ---: | ---: | ---: | --- |
| Native AREA 2.3 | 1’315 | 0 / 1 | 6,28 / 1,45 | 948,1 / 542,2 | Referenz meldet 27 lokale Schnitte und lässt AREA-Topologie aus. |
| Native AREA/MULTIAREA 2.4 | 1’327 | 0 / 1 | 6,00 / 1,27 | 877,3 / 512,6 | Referenz meldet 28 lokale Schnitte und lässt AREA-Topologie aus. |
| WithoutGaps 2.4 | 1’315 | 0 / 1 | 5,86 / 1,57 | 857,9 / 475,8 | Referenz führt den Set-Constraint aus und meldet zusätzlich 27 lokale Schnitte. |
| FFF AG vollständig | 19’123 | 5 / 0 | 7,57 / 5,67 | 1’068,6 / 871,5 | Beide führen AREA-Prüfungen aus. P meldet die bekannte offene Prüfung `METAOBJECT.NameUnique`. Die Randidentitätsprüfungen unterscheiden sich. |

### Gepaarte Ergebnisse

Je Zelle gingen zwei ungewertete und acht gewertete alternierende
Paare in die Reihe ein. Alle 180 Prozesse lieferten die erwarteten
vollständigen Berichte und räumten den Store auf. Absolute Werte
sind Median und Spannweite der gewerteten Prozesse.
`R` ist jeweils P/Referenz über die
gepaarten Logquotienten.

| Fall | Laufzeit P / Referenz, s | Zeit R [95-%-KI] | Prozess-RSS P / Referenz, MiB | RSS R [95-%-KI] |
| --- | ---: | ---: | ---: | ---: |
| `so-buildings-mvstore` | 5,95 [5,56–6,69] / 9,54 [9,17–10,38] | 0,625 [0,580–0,674] | 789,4 [767,4–823,4] / 491,1 [485,4–551,9] | 1,584 [1,509–1,663] |
| `so-buildings-file-pool` | 5,35 [5,23–6,11] / 10,05 [9,48–12,32] | 0,529 [0,511–0,547] | 566,3 [519,9–597,1] / 498,4 [490,9–555,3] | 1,108 [1,032–1,190] |
| `so-geology-mvstore` | 3,17 [2,81–4,25] / 4,54 [4,39–5,20] | 0,698 [0,624–0,782] | 499,9 [462,9–512,9] / 449,6 [434,7–504,0] | 1,091 [1,051–1,133] |
| `so-geology-file-pool` | 3,22 [2,94–4,59] / 5,00 [4,46–6,06] | 0,669 [0,609–0,734] | 489,8 [436,2–507,9] / 430,6 [409,4–465,1] | 1,101 [1,045–1,160] |
| `scalar-23` | 2,91 [2,72–3,09] / 3,18 [2,97–3,87] | 0,892 [0,838–0,950] | 575,4 [544,9–608,9] / 473,8 [405,1–490,1] | 1,236 [1,152–1,327] |
| `scalar-24` | 3,21 [2,83–3,63] / 3,47 [2,78–3,87] | 0,934 [0,835–1,045] | 577,0 [521,5–644,5] / 476,7 [406,2–491,2] | 1,239 [1,158–1,326] |
| `unique-four-23` | 1,79 [1,65–2,81] / 1,52 [1,42–1,90] | 1,184 [1,075–1,304] | 430,8 [414,2–451,8] / 374,3 [327,4–397,8] | 1,170 [1,073–1,275] |
| `unique-text-23` | 1,54 [1,37–1,77] / 1,54 [1,28–2,30] | 0,990 [0,818–1,197] | 297,5 [293,6–299,8] / 315,2 [310,2–333,7] | 0,932 [0,910–0,955] |
| `unique-composite-24` | 2,75 [2,11–3,49] / 2,88 [2,41–3,41] | 0,953 [0,812–1,119] | 410,9 [381,6–424,1] / 457,1 [453,3–517,4] | 0,861 [0,820–0,904] |

Die vier SO-Zellen erreichen das Zeitziel von 20 % bei `U < 1`.
In denselben vier Zellen ist der höhere Prozess-Peak-RSS belegt.
Skalar 2.3 ist rund 11 % schneller und verfehlt das 20-%-Ziel.
Vierfach-UNIQUE läuft rund 18 % länger. Bei Skalar 2.4, TEXT-UNIQUE
und Composite ist die Richtung der Laufzeitänderung offen und der
jeweilige Punktschätzer verfehlt das 20-%-Ziel. Das RSS-Ziel
erreichen TEXT-UNIQUE und Composite mit Intervallobergrenzen unter 1.
Von den neun vergleichbaren Zellen erfüllt keine beide Entwicklungsziele.

Die paarweise erfassten Cgroup-Spitzen stehen getrennt in
`p6/p63/reference-resources.tsv`. Bei Gebäude/File-Pool liegen die
Cgroup-Mediane bei 754,5 / 809,4 MiB, obwohl Prozess-RSS bei P höher ist.
Bei Gebäude/MVStore liegen sie bei 1’209,3 / 801,9 MiB. Keine Lane
meldete ein OOM-Ereignis. Ein gewerteter Vierfach-UNIQUE-Lauf von P
verzeichnete eine Drosselperiode mit 262 µs und blieb in der Stichprobe.
Eine separate Live-Heap-Reihe für ilivalidator wurde nicht ausgeführt.

`p6/reference-pairs/runs.tsv` enthält Rohwerte und Prüfumfang je
Prozess. Berichte, Befehle, Cleanup und Cgroup-Snapshots stehen
in den Probenverzeichnissen. `summary.tsv` enthält die ungerundeten
Paarquotienten. Der Artefaktsatz und die einzelnen Eingabepfade sind
im Manifest jeder Reihe festgehalten.

### Einordnung gegenüber dem Stand vor PR #44

Die unveränderte archivierte Installation
`101bfca9a569cd339848e13749f8acb09f25ef04` wies die gleichen
SO-Kontrollen und bytegleiche vollständige Hauptberichte auf.
Für beide SO-Lieferungen liefen je zwei ungewertete und acht gewertete
MVStore-Paare auf demselben Linux-Gast. Die Quotienten beziehen sich
auf P gegenüber diesem historischen Produktstand.

| Fall | Zeit P / vor PR #44, Median s | Zeitquotient [95-%-KI] | Prozess-RSS P / vor PR #44, Median MiB | RSS-Quotient [95-%-KI] |
| --- | ---: | ---: | ---: | ---: |
| Gebäude SO | 6,77 / 9,55 | 0,719 [0,645–0,801] | 812,6 / 767,6 | 1,050 [1,023–1,078] |
| Geologie SO | 3,37 / 3,95 | 0,880 [0,796–0,972] | 503,7 / 431,2 | 1,180 [1,077–1,292] |

Beide Zeitreihen zeigen kürzere Laufzeit und höheren Prozess-RSS
gegenüber diesem Produktstand. Im gewerteten Gebäudepaar 8
verzeichnete der ältere Stand vier Drosselperioden mit insgesamt
165’814 µs und P eine Periode mit 8’900 µs. Das Paar bleibt in
der Stichprobe. Die Rohdaten mit den Spannweiten
der Einzelreihen stehen in `p6/reference-historical-pairs/`.

## P6.4 – Regressionen im weiteren Betrieb

Die Testanleitung hält drei Stufen fest. Die reguläre Prüfung stützt
sich auf fachliche und deterministische Regressionen. Bei einem
gezielten Performancecheck wählt `targeted` vorhandene Zellen vorab
und wertet vier oder 20 Paare aus. Für bewusst angeordnete Kampagnen
stehen die vollständige Matrix und die Zusatzfälle zur Verfügung.
Die historischen Modi und Grenzwerte behalten ihre Bedeutung.
[Testanleitung](testing.md#performance-regressionen-im-validator)

Die technische Runner-Prüfung unter `p6/p64/` verwendet eingefrorene
Berichte mit synthetischen Zeit- und RSS-Eingaben, um beide Paarzahlen,
die Zellenauswahl und Fehler bei ungültiger oder doppelter Auswahl
zu prüfen. Die aus den P4-Rohdaten neu berechnete historische
Ausgabe ist bytegleich mit dem Archivbericht. Eine zusätzliche
Vier-Paar-Gegenprobe mit Streuung prüft den t-Faktor unabhängig
von der konstanten synthetischen Reihe.

Der Abschlussdiff gegen B umfasst zwei Entwicklungsdokumente und die
beiden bestehenden Benchmark-Werkzeuge. Der Produktbaum ist
unverändert. Das erneut geprüfte Installationsmanifest entspricht der
gemessenen Linux-Installation. Die verworfenen C-Artefakte bleiben mit
Diff und Prüfsummen ausschliesslich als Messbeleg in `p6/p61/`.
Die temporären Kandidaten-Quelländerungen wurden entfernt.
Der Nachweis steht in `p6/p64/product-identity.txt`.

Die unabhängigen Prüfungen mit OpenCode 2.3.0 und
`deepseek/deepseek-flash` liegen bei den jeweiligen Nachweisen
unter `p6/p60/`, `p6/p61/`, `p6/p62/` und `p6/p64/`.

<details>
<summary>P6.0 – Eingefrorener Messplan und Reproduktion</summary>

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

export VALIDATOR_BENCHMARK_ROOT=/absolute/path/to/restored/evidence
evidence="$VALIDATOR_BENCHMARK_ROOT/p6"
probes="$PWD/tools/verification/validator-benchmark"
export VALIDATOR_BENCHMARK_PROCESS="$probes/run-process.sh"
export VALIDATOR_BENCHMARK_WORKTREES="$B:$C"

# Vorprüfung und getrennte direkte Allokationsproben
python3 "$probes/straight_neighbour_pairs.py" "$evidence/replay-linux-rings" "$B" "$C"
tools/benchmark-validator.sh p6-screen "$B" "$C" p6/replay-linux-screen
python3 "$probes/results.py" "$evidence/replay-linux-screen" --pairs 8
python3 "$probes/support_samples.py" phase "$evidence/replay-linux-phase" "$B" "$C" \
  --wrapper "$VALIDATOR_BENCHMARK_PROCESS"

# Bei Weiterführung des Piloten die volle Paarmessung ohne historische Gate-Auswertung
tools/benchmark-validator.sh p6-main "$B" "$C" p6/replay-linux-main
python3 "$probes/results.py" "$evidence/replay-linux-main" --pairs 20
tools/benchmark-validator.sh p6-errors "$B" "$C" p6/replay-linux-errors
python3 "$probes/results.py" "$evidence/replay-linux-errors" --pairs 8
python3 "$probes/support_samples.py" direct "$evidence/replay-linux-area-direct" "$B" "$C" \
  --wrapper "$VALIDATOR_BENCHMARK_PROCESS"

# Bei Verwerfung des Piloten die B-Ausgangswerte und Kapazität
tools/benchmark-validator.sh p6-baseline "$B" "$B" p6/replay-linux-final
python3 "$probes/results.py" "$evidence/replay-linux-final"
python3 "$probes/capacity.py" "$evidence/replay-linux-scale"

# Für den Sollabgleich matrix=replay-linux-final und P=B oder matrix=replay-linux-main und P=C
sh tools/verification/validator-coverage.sh --p4 "$B" "$P" \
  "$evidence/replay-linux-sdk" "$evidence/$matrix/timing.tsv"
python3 "$probes/check_frozen_reports.py" "$evidence/$matrix" "$evidence/replay-linux-sdk" \
  --report-root "$VALIDATOR_BENCHMARK_ROOT"
# Für replay-linux-main zusätzlich --paired verwenden

# Einzelne vollständige Fehlerkontrollen für den verbleibenden Produktstand
for mode in controls damaged p2-damaged p2-frequent-24; do
  tools/benchmark-validator.sh "$mode" "$P" "$P" "p6/replay-linux-$mode"
done

# Referenz-Scope vor der Serie sowie die vorab benannten Vergleichsfälle
revision=$(git -C "$P" rev-parse HEAD)
reference="$probes/reference.py"
python3 "$reference" "$P" "$revision" "$evidence/replay-reference-controls" controls
python3 "$reference" "$P" "$revision" "$evidence/replay-reference-pairs" measure \
  so-buildings-mvstore so-buildings-file-pool so-geology-mvstore so-geology-file-pool \
  scalar-23 scalar-24 unique-four-23 unique-text-23 unique-composite-24 \
  --preflight "$evidence/replay-reference-controls"
```

Die wiederverwendbaren Werkzeuge liegen unter
`tools/verification/validator-benchmark/`. Die im Abschluss tatsächlich
verwendeten lokalen Fassungen und Kommandos bleiben Teil der Rohbelege.
`p6-main` und `p6-screen` liefern
`timing.tsv` mit Rohdaten und `runs.tsv` mit fachlich geprüften
Läufen. `results.py` liest diese Reihen und berechnet die oben
definierten Quotienten. Die Phasenprobe erfasst Threadallokation
für Aufnahme und Abschluss und prüft die vollständigen SDK-Berichte.
`p6_gates.py screen` wertet die gepaarte Sechs-Zellen-Matrix aus.
`p6_gates.py main` erwartet die gepaarte Vollmatrix mit 20 gewerteten
Paaren. `operating-summary.py` fasst die archivierten P6-Betriebsdaten
aus deren festen Verzeichnissen zusammen.

Für eine Gastmessung kann `VALIDATOR_BENCHMARK_PROCESS` ein lokaler
Prozesswrapper sein. Er erhält das absolute Ausgabeverzeichnis, das
Timeout in Sekunden und den Befehl als einzelne Argumente. Er muss
Exitcode und getrennte Streams erhalten, das Gast-Store-Cleanup
prüfen und `time.txt` mit `real <Sekunden>` und `rss_kib <KiB>`
schreiben. Die Singlepass-Probe liest ihren Zeitwert aus der JVM.
Die Messumgebung des Wrappers gehört zu den Rohbelegen.

</details>
