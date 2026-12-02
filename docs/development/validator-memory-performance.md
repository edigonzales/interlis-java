# Validator-Speicherverbrauch

## P5.0 – Reproduzierbare Ausgangslage

Nach `git fetch origin` zeigte `origin/codex/validator-performance-baseline`
auf den integrierten P4-Stand. Der Arbeitsbranch
`codex/validator-performance-memory` beginnt auf B. Für B wurde der
separate, saubere Worktree `build/validator-benchmark/worktrees/p5-b`
angelegt. Die beiden P4-Revisionen sind Vorfahren des Integrationsmerges.

| Rolle | Revision |
| --- | --- |
| P5-Baseline B | `447427f02c7d03a4ad893beeca99976dca757bf0` |
| Tree von B | `522474a4b576b3f8a3160be7f1f4ab46075b4714` |
| Gemessener P4-Produktstand | `f4fd6cc62351fd6778e89f7759f0e9ed88ad88d1` |
| P4-Abnahme und zweiter Elterncommit von B | `cd693e609943b3518c4b48c0cd33ffa06aa38e4c` |
| P3-Integration und erster Elterncommit von B | `a613a045ca8bbfecf18b5f8e7b243685e2cbcb1e` |

B hat denselben Tree wie der P4-Abnahmecommit. Der gesamte Diff zum
gemessenen P4-Produktstand ergänzt den P4-Bericht. Der Gradle-Wrapper
9.8.1 baute die Validator-Distribution auf B mit
`./gradlew --offline :interlis-validator-cli:installDist`. Der
Startskript- und JAR-Satz beider Installationen stimmt bytegenau überein.
Der SDK-Vertrag ist in B auf Version 0.15 dokumentiert. P4 verzeichnet
8 bestandene und 25 ausdrücklich akzeptierte Zeitgates sowie 5 bestandene
und 26 ausdrücklich akzeptierte Peak-RSS-Gates. Diese Entscheidungen
gelten für den P4-Produktstand. Die frische B/C-Gesamtabnahme verwendet
die P5-Grenzen.
[P4-Gesamtabnahme](validator-area-performance.md#abschliessende-abnahmeentscheidung)

Die Hauptmessungen liefen auf einem Apple M5 (Mac17,3, 10 logische CPUs,
24 GiB RAM) mit macOS 27.0.1 (26A434) am Netz. Die JVM war Temurin
25.0.5+8-LTS unter
`/Users/stefan/.sdkman/candidates/java/25.0.5.0+8-tem`. Jede Dataset-Zelle
verwendete den installierten Launcher, eine frische JVM mit
`-Xms256m -Xmx2g -XX:+UseG1GC`, das externe Prozesslimit von 300 s und
einen frischen privaten Store. Die Eingaben und Modelle kamen aus den
eingefrorenen absoluten Pfaden. Der Launcher arbeitete offline im
Scope `supplied-dataset` und gab JSON mit höchstens 16 Diagnosebeispielen
aus. `/usr/bin/time -lp` lieferte die gesamte Prozesslaufzeit und den
Peak-RSS. Die Singlepass-Sonde verwendete dieselben Heap- und GC-Optionen.
Ihre Zeit umfasst Aufnahme und lokale Prüfung der 60’036 Objekte nach
Modell- und Planaufbau.

### Identität der archivierten Baseline-Messungen

| Manifest unter `build/validator-benchmark/` | Dateien | SHA-256 |
| --- | ---: | --- |
| `p4/p44/main/artifacts-C.sha256` | 16 | `3594330c365f760856120ffdae14d902b49a7beb343f020a667a3f852c2906a8` |
| `continue-inputs.sha256` | 56 | `d18a634093cec7b0df5995f868205b34cc5c9adf6c0842a02556b2268f45716f` |
| `p2-reference-inputs.sha256` | 4 | `7f22f5dda6a89669c151aca64cdb784603021d8c24ab3b263f94a32ac8c18bca` |
| `p4/inputs.sha256` | 16 | `225e9213846b4407ba0e0c161510045375e89123c01b1154fa3582684f5d41a8` |

Der Audit prüfte die drei vollständigen Eingabedateisätze einschliesslich
Offline-Modellen und die ursprünglichen Eingabeprüfprotokolle. Die SHA-256
der Benchmarksteuerung und der Singlepass-Sonde stimmen mit dem Archiv
überein. Die Sonde wurde im ursprünglichen Lauf pro JVM aus dem Quelltext
gegen die gemessene Installation kompiliert.

| Messquelle | SHA-256 |
| --- | --- |
| `tools/benchmark-validator.sh` | `a3a7dccb6970a91050b0ab9fa259a86a140fad0694ba6c23c77f1dc3f623c9c1` |
| `tools/verification/ValidatorBenchmarkProbe.java` | `f6f4fc53bc63d301535ac2d745766d726446566361aa6dc54cfb00308c9b33c0` |

Die Archivspur C von P4 liefert damit für B 22 Läufe je Zelle. Der Audit
prüfte bei allen 682 Dataset-Läufen die Befehle, nativen Zeit- und
RSS-Werte, vollständigen JSON-Berichte, absoluten Eingabepfade,
diagnostischen Ergebnisse und das Store-Cleanup. Alle Laufberichte eines
Workloads stimmen über die Backendrollen bytegenau überein. Die
separaten SDK-Replays stimmen in allen 31 Zellen zwischen den P4-Spuren
überein. Die 44 Singlepass-Läufe haben jeweils 60’036 Objekte, null
Verletzungen und 1’740’108 lokale Prüfungen. Die vollständigen Berichte
der getrennten Replays stimmen für beide XTF-Versionen überein.

Der ursprüngliche Lauf bleibt unter `p4/p44/main/` erhalten. Der Audit
steht in `build/validator-benchmark/p5/p4-baseline-audit.log`. Die
Extrakte liegen daneben unter `p4-baseline-audit/`. `dataset-baseline.tsv` und `singlepass-baseline.tsv` enthalten alle Läufe
der übernommenen Spur samt gemessener Revision. Der Audit ist
reproduzierbar mit

```sh
python3 build/validator-benchmark/p5/check-p4-baseline.py \
  --output build/validator-benchmark/p5/p4-baseline-audit-replay
```

### Dataset-Baseline

Median und Spannweite beruhen auf den 20 gewerteten Läufen je Zelle.
Alle 31 Zellen erreichen den im Bericht ausgewiesenen Abschluss und
null Verletzungen. Bei der vollständigen FFF-AG-Lieferung bleibt die
bekannte Prüfung von `ILI23:METAOBJECT.NameUnique` offen. Die
beiden FFF-Zellen liefern deshalb den erwarteten Exitcode 5
bei vollständig gelesener Eingabe. Alle übrigen Zellen liefern
Exitcode 0.

| Workload | Backend | Objekte | Zeit in s, Median [Min–Max] | Peak-RSS in MiB, Median [Min–Max] |
| --- | --- | ---: | ---: | ---: |
| `scalar-23` | Memory | 60’036 | 2,285 [2,190–2,640] | 489,07 [475,16–621,58] |
| `scalar-23` | MVStore | 60’036 | 2,760 [2,640–3,060] | 472,53 [419,92–482,59] |
| `scalar-23` | File-Pool | 60’036 | 3,315 [3,200–4,040] | 400,41 [389,75–464,95] |
| `scalar-24` | Memory | 60’036 | 2,345 [2,310–2,530] | 486,41 [479,86–548,70] |
| `scalar-24` | MVStore | 60’036 | 2,755 [2,690–2,930] | 476,52 [451,66–561,53] |
| `scalar-24` | File-Pool | 60’036 | 3,410 [3,230–3,800] | 405,49 [384,61–465,56] |
| `geometry` | Memory | 2’005 | 1,780 [1,680–1,910] | 395,27 [378,44–434,16] |
| `geometry` | MVStore | 2’005 | 1,920 [1,840–2,240] | 409,66 [385,58–529,13] |
| `geometry` | File-Pool | 2’005 | 1,995 [1,890–2,450] | 373,55 [322,20–524,97] |
| `so-buildings` | MVStore | 112’210 | 5,440 [5,190–5,700] | 658,88 [610,36–716,64] |
| `so-buildings` | File-Pool | 112’210 | 5,260 [5,130–5,440] | 453,16 [428,25–467,72] |
| `so-geology` | MVStore | 15’195 | 2,800 [2,690–2,990] | 381,78 [372,36–395,95] |
| `so-geology` | File-Pool | 15’195 | 2,770 [2,690–3,210] | 386,95 [373,69–445,86] |
| `unique-four-23` | Memory | 50’000 | 1,250 [1,210–1,360] | 397,13 [386,09–409,58] |
| `unique-four-23` | MVStore | 50’000 | 1,470 [1,420–1,530] | 381,07 [367,25–385,55] |
| `unique-four-23` | File-Pool | 50’000 | 1,745 [1,700–1,840] | 320,45 [312,17–324,92] |
| `unique-text-23` | Memory | 50’000 | 1,115 [1,060–1,260] | 314,47 [311,56–316,83] |
| `unique-text-23` | MVStore | 50’000 | 1,245 [1,190–1,330] | 308,15 [303,06–311,50] |
| `unique-composite-24` | Memory | 50’000 | 1,650 [1,600–1,840] | 379,03 [356,88–383,19] |
| `unique-composite-24` | MVStore | 50’000 | 1,850 [1,780–1,960] | 378,23 [374,45–381,13] |
| `p2-reference-24` | Memory | 13’200 | 1,230 [1,180–1,320] | 303,81 [290,77–306,25] |
| `p2-reference-24` | MVStore | 13’200 | 1,395 [1,320–1,490] | 299,16 [288,80–309,89] |
| `p2-reference-24` | File-Pool | 13’200 | 1,405 [1,350–1,470] | 291,95 [284,80–299,84] |
| `area-23` | Memory | 1’315 | 5,365 [5,190–5,540] | 706,54 [654,67–733,17] |
| `area-23` | MVStore | 1’315 | 5,435 [5,180–5,950] | 710,24 [659,33–724,88] |
| `area-24` | Memory | 1’327 | 5,275 [5,150–5,510] | 707,46 [673,33–722,45] |
| `area-24` | MVStore | 1’327 | 5,305 [5,170–5,590] | 709,95 [662,03–731,72] |
| `without-gaps-24` | Memory | 1’315 | 5,395 [5,240–5,620] | 664,88 [619,44–703,22] |
| `without-gaps-24` | MVStore | 1’315 | 5,455 [5,330–5,650] | 683,56 [620,70–716,42] |
| `fff-ag-complete` | MVStore | 19’123 | 5,495 [5,210–5,810] | 858,76 [722,52–1’015,58] |
| `fff-ag-complete` | File-Pool | 19’123 | 5,450 [5,260–5,920] | 813,98 [765,80–968,94] |

### Singlepass-Baseline

| XTF-Version | Objekte | Lokale Prüfungen | Zeit in s, Median [Min–Max] |
| --- | ---: | ---: | ---: |
| 2.3 | 60’036 | 1’740’108 | 0,806190 [0,779450–0,891524] |
| 2.4 | 60’036 | 1’740’108 | 0,873505 [0,840071–0,975003] |

### Getrennte Speicherdiagnosen auf B

Zusätzlich zur Hauptmatrix wurden 18 Zellen in je vier frischen
Diagnoseprozessen vermessen. Der natürliche SDK-Replay misst die
ThreadMXBean-Differenzen des Single-Callers und die Phasenzeit. Der
Live-Replay misst den Heap nach vollständiger GC an denselben Grenzen.
Der Store-Replay zählt Zugriffe und prüft die Summe der getrennten
Key-/Value-Bereiche gegen `StorageUsage`. Er führt seine Inventurscans
ausserhalb der Zugriffszählung aus. Der JFR-Replay zeichnet CPU-
und gewichtete Allokationsstichproben, GC-Pausen, GC-CPU und den Heap
an den GC-Messpunkten auf. Alle 72 vollständigen SDK-Berichte stimmen
mit dem archivierten P4-Produktstand überein. Die SO- und FFF-Regelpfade
verwenden dieselbe Modell- und Geometriebindung wie die produktive CLI.

Zeit, Threadallokation, logische Storebytes und Dateispitze in der
folgenden Tabelle stammen aus dem natürlichen Replay. Die Live-Werte
stammen aus dem getrennten Live-Replay. Die Zugriffszähler und die
Bereichsbilanz werden im Store-Replay erhoben, CPU-Stichproben und
geschätzte Allokationen im JFR-Replay. «Plan» umfasst Modellauflösung, Kompilierung und
Transfer-/Validierungsplan. «Aufnahme» umfasst XTF-Reader, lokale
Prüfung, die Befüllung des Stores und Checkpoints je Eingabe. Der
Session- und Store-Aufbau liegt davor. «Abschluss» endet mit dem
fachlichen Bericht der Sitzung. Ausserhalb davon werden CLI-Hinweise
und Ausgabe vorbereitet und Sitzung und Store geschlossen. Der
Anschlusswert «Nach Close» stammt aus dem Diagnoseprozess, der den
Plan noch im lokalen Aufruf hält. Er dient zur Abgrenzung der
laufgebundenen Objekt- und Indexdaten. Die exakten Java-Threadzähler
erfassen an den Phasengrenzen zusätzliche noch lebende Threads. Die
JFR-Threadübersicht ordnet jedes erfasste Sample einem Thread zu.
Die GC-CPU steht separat im JFR- und GC-Protokoll.

| Zelle | Plan, Aufnahme, Abschluss s | Plan, Aufnahme, Abschluss MiB allokiert | KiB je Objekt Aufnahme + Abschluss | Live-Heap Aufnahme / Abschluss / nach Close MiB | Store am Abschluss MiB | Store-Dateispitze MiB |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| area-23-mvstore | 0,217 / 1,637 / 2,853 | 42,2 / 4’284,8 / 11’036,4 | 11’930,7 | 13,6 / 13,7 / 5,2 | 6,2 | 6,4 |
| area-24-mvstore | 0,352 / 1,970 / 3,010 | 42,7 / 4’280,6 / 11’051,1 | 11’831,0 | 13,7 / 13,8 / 5,3 | 6,3 | 6,4 |
| fff-ag-complete-file-pool | 0,490 / 1,766 / 2,191 | 173,7 / 3’095,8 / 3’801,5 | 369,3 | 10,6 / 23,8 / 6,9 | 41,8 | 33,6 |
| fff-ag-complete-mvstore | 0,472 / 1,789 / 1,999 | 172,5 / 3’213,8 / 3’929,4 | 382,5 | 50,7 / 62,4 / 7,0 | 41,9 | 61,7 |
| p2-reference-24-file-pool | 0,340 / 0,420 / 0,318 | 126,9 / 150,2 / 380,6 | 41,2 | 7,4 / 8,1 / 5,7 | 5,9 | 5,3 |
| p2-reference-24-memory | 0,368 / 0,422 / 0,317 | 126,5 / 155,6 / 386,7 | 42,1 | 13,5 / 14,1 / 5,8 | 5,9 | 0,0 |
| p2-reference-24-mvstore | 0,309 / 0,419 / 0,299 | 126,0 / 194,0 / 390,9 | 45,4 | 15,8 / 15,9 / 5,3 | 6,0 | 6,4 |
| scalar-23-memory | 0,240 / 0,877 / 1,181 | 46,6 / 998,6 / 2’005,5 | 51,2 | 33,8 / 81,0 / 5,8 | 33,0 | 0,0 |
| scalar-23-mvstore | 0,223 / 0,914 / 1,206 | 46,6 / 1’185,0 / 2’467,9 | 62,3 | 31,9 / 66,5 / 5,4 | 33,5 | 38,9 |
| scalar-24-memory | 0,247 / 0,887 / 1,025 | 46,5 / 1’103,6 / 2’012,8 | 53,1 | 33,7 / 81,0 / 5,8 | 33,0 | 0,0 |
| scalar-24-mvstore | 0,237 / 0,943 / 1,112 | 46,5 / 1’287,0 / 2’474,9 | 64,2 | 31,9 / 66,5 / 5,4 | 33,5 | 38,9 |
| so-buildings-file-pool | 0,452 / 4,044 / 0,010 | 181,8 / 7’669,7 / 1,6 | 70,0 | 29,8 / 30,4 / 7,4 | 13,7 | 6,7 |
| so-buildings-mvstore | 0,481 / 4,223 / 0,014 | 182,1 / 8’130,3 / 1,7 | 74,2 | 51,9 / 52,5 / 7,5 | 13,7 | 231,8 |
| so-geology-file-pool | 0,460 / 1,667 / 0,009 | 205,7 / 3’199,3 / 1,6 | 215,7 | 10,1 / 10,7 / 7,6 | 1,9 | 0,9 |
| so-geology-mvstore | 0,458 / 1,690 / 0,009 | 207,1 / 3’228,5 / 1,7 | 217,7 | 13,2 / 13,8 / 7,7 | 1,9 | 6,2 |
| unique-composite-24-memory | 0,253 / 0,820 / 0,327 | 47,6 / 768,7 / 595,8 | 27,9 | 22,5 / 46,7 / 5,2 | 22,1 | 0,0 |
| unique-four-23-memory | 0,233 / 0,466 / 0,309 | 43,0 / 360,7 / 492,3 | 17,5 | 22,1 / 51,2 / 5,0 | 21,7 | 0,0 |
| without-gaps-24-mvstore | 0,234 / 1,650 / 3,098 | 46,5 / 4’266,8 / 11’144,5 | 12’000,9 | 13,8 / 13,9 / 5,5 | 6,2 | 6,4 |

#### Prozess-RSS und residente Seiten

Die P3-Sonde mit `proc_pidinfo` wurde auf den fixierten B-Launcher
und die originalen CLI-Aufrufe angewandt. Der Lebenszeit-Peak stammt
aus Darwin-`wait4`. Die Tabelle aggregiert drei getrennte Läufe je
Zelle ohne JFR. Jeder Prozess lieferte den vollständigen eingefrorenen
CLI-Bericht und bereinigte den Store. Ein Sweep zählt nur, wenn die
beiden ihn umschliessenden RSS-Abfragen höchstens 2 MiB auseinanderliegen
und keine Region die Heapgrenze überlappt. Der Fehler zum Peak und
der zeitliche Abstand zum nächsten GC-Heapwert sind separat erfasst.
Die erste Serie endete beim Aufbau des ersten Memory-Kommandos, da
dessen archivierte Argumente kein `--temp-dir` enthalten. Bis dahin
waren sechs Disk-Läufe vollständig abgeschlossen. Diese sechs und die
anschliessenden Wiederholungen liefern je drei gültige Prozesse pro
Zelle. Das vorbereitete, ungestartete Kommando bleibt ausser Wertung.

| Zelle | Peak-RSS | Resident im Heapbereich | RSS minus Heapbereich | Nächster Heap-Commit | Median / maximaler Abstand Sweep zum Peak | Dateispitze | OS-Schreibbytes bis zur letzten Stichprobe |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| so-buildings-mvstore | 681,6 | 553,6 | 125,3 | 567,0 | 2,7 / 6,5 | 231,8 | 231,9 |
| so-buildings-file-pool | 450,7 | 306,3 | 143,6 | 372,0 | 0,9 / 1,6 | 6,7 | 0,1 |
| so-geology-mvstore | 388,5 | 226,3 | 161,5 | 310,0 | 0,8 / 0,8 | 6,2 | 6,3 |
| so-geology-file-pool | 445,9 | 287,3 | 158,3 | 372,0 | 0,8 / 1,7 | 0,9 | 0,1 |
| fff-ag-complete-mvstore | 892,2 | 726,7 | 177,9 | 732,0 | 0,9 / 1,5 | 61,1 | 60,6 |
| fff-ag-complete-file-pool | 832,5 | 692,8 | 171,7 | 716,0 | 0,3 / 2,5 | 33,6 | 33,7 |
| scalar-23-memory | 480,3 | 348,5 | 131,3 | 379,0 | 0,7 / 1,2 | 0,0 | 0,0 |
| scalar-24-memory | 495,6 | 360,3 | 131,6 | 378,0 | 0,3 / 0,9 | 0,0 | 0,0 |

Alle Werte in MiB. Die GC-Commit-Messung liegt maximal 75,2 ms vom Sweep
entfernt. Die Regionensumme liegt über die Einzelläufe rund 76 bis
84 MiB über der Prozess-RSS. Die Spalte «RSS minus Heapbereich» zeigt
die Differenz aus der eingeklammerten RSS und den Seiten im
Java-Heap-Adressbereich als Näherung für die Residenz ausserhalb.
Eine genaue Aufteilung dieses Rests auf native Komponenten ist offen.
Dieser Bereich enthält rund 1 MiB CDS-Mapping. Die übrigen Dateimappings
liegen im Median bei 47–49 MiB. Die Store-Dateien haben in allen
Sweeps null residente gemappte Seiten. Die Darwin-I/O-Zähler werden
bis zur letzten lebenden Stichprobe erfasst. Sie sind prozessweit und
hängen unter anderem davon ab, welche I/O-Vorgänge der Kernel dem
Prozess zurechnet. Die gemessenen Dateilängen und die in den
Speicher-API-Aufrufen gezählten Bytes bleiben davon getrennt. Für
den OS-Dateicache lässt sich aus den Regionsabfragen kein
prozessbezogener Beleg ableiten.

Bei Gebäude SO liegen auf MVStore 553,6 MiB im Heap-Adressbereich
und 125,3 MiB ausserhalb. Auf File-Pool liegen 306,3 MiB im
Heap-Adressbereich und 143,6 MiB ausserhalb. Diese Verteilung stützt
die P3-Hypothese der G1-Heap-Residenz für B. Die Differenz von rund
22 MiB im Live-Heap am Abschluss erklärt für sich allein den Abstand
der residenten Heap-Seiten nicht. Geologie erreicht auf beiden
Backends ähnlich hohe RSS ausserhalb des Heaps. Die RSS-Richtung
zwischen den Backends kehrt sich in dieser Stichprobe um. Der
Heap-Commit schwankt bei wiederholter gleicher fachlicher Last.
Es handelt sich um Diagnoseläufe. Die archivierten nativen
Hauptmatrixwerte bleiben die Performancebasis.

Acht weitere CLI-Prozesse trennen mit niedrigfrequentem JFR-MethodTrace
Modell und Planung, Aufnahme, Checkpoints, `finish` und Schliessen
im selben Prozess. JFR verschiebt die absoluten Peaks teilweise
in den JVM-Auslauf. Die zugeordneten grossen Sweeps treten je nach
Lauf in der Aufnahme, am späten Checkpoint, beim Abschluss und
beim Schliessen auf. Bei SO findet fast die gesamte beobachtete
Allokation bereits in der Aufnahme statt. Die beiden Befunde
zeigen die Entstehung und die spätere Residenz getrennt. Aus
einem späten Peak folgt keine entsprechend grosse Allokation
in `finish`. Die Einzelzeiten und der Abstand zu den
methodengenauen Phasengrenzen stehen in
`rss-cli-phases/peak-phases.tsv`.

#### Zugriffe, Retention und CPU-/Allokationsstichproben

Gebäude und Geologie behalten 112’210 beziehungsweise 15’195 Objektköpfe
ohne Payload. Im SDK-Replay lesen beide Fälle nach der Aufnahme
null Objektköpfe und null Payloadbytes per GET. Die physische
Dateispitze bei Gebäude/MVStore liegt bei rund 232 MiB für 13,70 MiB
logische Storebytes. File-Pool bleibt bei 6,74 MiB Dateilänge.
Dabei verbleiben Schlüssel, Positionsrecords und geordnete
Indexknoten im Heap. Die Zahlen belegen unterschiedliche Arbeit
bei gleicher fachlicher Retention. Der MVStore-Schreibpuffer
beträgt 1’024 KiB und der konfigurierte Cache 64 MiB. Zu den
lebenden Klassen am Gebäude-Abschluss gehören 116’230 H2-Cache-
Einträge mit 7,09 MiB flacher Objektgrösse und 16’396 Leaf-Pages
mit 0,75 MiB flacher Objektgrösse. H2 hält Werte und Indexe auch
über referenzierte Arrays. Die offenen Cursor registrieren
Versionspins und geben sie beim Schliessen frei. Die gezählten
Scans werden innerhalb ihrer jeweiligen fachlichen Phasen
geschlossen. Die Store-Sonde zählt die drei expliziten
Checkpoints des SDK-Laufs. Auf den Disk-Backends kommt der
Checkpoint beim Öffnen hinzu.

Im File-Pool-Gebäude-Profil zeigen 224’585 `TreeMap.Entry`
8,57 MiB flache Grösse und 112’213 Positionsrecords 3,42 MiB.
Bei Skalar 2.3 auf Memory zeigen 540’276 `TreeMap.Entry`
20,61 MiB und 60’036 `ObjectParts` 1,37 MiB. Die Klasse `byte[]`
belegt 54,58 MiB. Diese Klassensumme enthält auch den Heap
ausserhalb der Objekt- und Tabellenwerte. Die per Bereich
gemessenen logischen Storebytes und die Abnahme des Live-Heaps
von 81,0 auf 5,8 MiB nach Close ordnen einen grossen Teil davon
den laufgebundenen Tabellen zu. Skalar 2.4 zeigt vergleichbare
Werte. Die Probe enthält keine Aussage über die Retention eines
unbegrenzten Datenbestands.

Der P2-Referenzbestand liefert je Backend 43’200 direkte
Objektkopf-GETs und 42’000 Payload-GETs mit 66’473’459 Bytes
tatsächlich gelieferter Nutzlast. Beide Skalar-Memory-Zellen
liefern 120’000 Payloads mit 27’999’958 Bytes. Native AREA und
WithoutGaps zeigen hohe transiente Geometrieallokation bei
kleinerem Live-Heap. FFF verteilt die Allokation über
Aufnahme und Abschluss, mit 96’265’344 gelesenen Nutzlastbytes
im Abschluss. Die unveränderten P4-Proben zählen bei realem
FFF 13’299 `within`-Aufrufe und bei den kontaktreichen Native-
AREA- und WithoutGaps-Fällen 9’462. Die Stichproben erfassen
unterschiedliche Lasten. Dieselben Operationen werden bei
einem Pilot direkt wiederholt.

Auf Gebäude/MVStore schätzt das separate JFR-Profil 1’210,7 MiB
direkt bei den exakten numerischen Budgetprüfungen. Für
Geologie/MVStore sind es 997,0 MiB. Die Frames führen über
`unscaledValue()` zu temporären `BigInteger`/Magnitude-Arrays
für kompakte Zahlen. In den Skalar-Memory-Zellen schätzen die
JFR-Stichproben für `DatasetReferences.fields`, `projectLinks`
und `RelationProjector.embedded` zusammen rund 439 bzw. 590 MiB.
Die Stackklassierung ordnet jedes Sample genau einmal dem nächsten
erkannten Produktframe zu. Konvertierung und Auflösung der
Transferwerte sind separat von reiner Xerces-Tokenisierung
gezählt. Das Sample für Skalar 2.3 umfasst 9 Tokenisierungs-
und 9 typisierte Reader-Samples bei 136 CPU-Stichproben im
Gesamtprozess. Bei XTF 2.4 ergeben sich 7 und 25 von 148.
Die Zahlen beziehen sich auf die aufgelösten Frames und den
gesamten SDK-Replay. Sie ersetzen den direkten
Parser-/Reader-plus-Local-Vergleich in P5.3 nicht.

Die kurzen direkten Proben prüfen 24’000 vorbereitete Operationen
nach je 12’000 Warmups. Die lokale Coverage-Probe ergibt rund
2’496 B pro gültiger und 3’069 B pro beschädigter Operation.
Die Rundungsprobe mit 64 Segmenten und unveränderten Werten
ergibt rund 7’925 B pro Operation. Die fachlichen Zähler und
das Ergebnis der Rundungsprobe sind im Lauf geprüft. Modell-
und Planaufbau gehören jeweils zur Vorbereitung der Sonde.

Vollständige GC-Logs, JFR-Dateien, Phasenprotokolle, Bereichstabellen,
Klassenhistogramme, argumentgenaue Aufrufe und Rohsummen stehen
lokal unter `build/validator-benchmark/p5/` in `profiles`,
`rss-peak*`, `rss-cli-phases` und `short-local.tsv`. Die
aus den Rohdaten gebildeten Tabellen stehen daneben in
`phase-summary.tsv`, `rss-summary.tsv` und `jfr-summary.tsv`.

### Priorisierte Produktarbeit

1. **Exakte numerische Vergleiche bei der lokalen Aufnahme.** Die
   Hauptallokationsstelle auf den SO-Beständen ist anhand der
   Stacks bis zur Betragsprüfung eingegrenzt. Ein lokaler Pilot
   prüft einen beweisbar sicheren schnellen Pfad für kompakte
   Dezimalwerte und vermeidet wiederholte Optional-Transformationen
   bei den Grenzen. Genaue Grenzprüfungen, Reihenfolge der
   Bereichsdiagnosen und signed `bitLength` bleiben erhalten.
   Die Gegenproben decken Vorzeichen, Skalen und sehr grosse
   SDK-Zahlen mit ungecachter Präzision ab. Die isolierte
   Betragsprüfung, die Rundungsprobe und die SO-CLI-Läufe mit
   Allokation in der Aufnahme entscheiden über den Piloten.
   Die erwartete Wirkung sind mehrere hundert MiB weniger
   temporäre Allokation bei Gebäude/MVStore, falls der Pilot
   die bisherigen BigInteger- und Magnitude-Arrays auf dem
   häufigen kompakten Pfad weitgehend vermeidet. Eine vorgeschaltete
   Dezimalpräzisionsberechnung verwerfen wir wegen der Arbeit
   mit Zehnerpotenzen bei sehr grossen ungecachten Koeffizienten.
2. **Referenz- und Assoziationsdurchlauf im Skalarabschluss.**
   `DatasetReferences` bestimmt Slots, Typ und Pfad auch für
   primitive Werte, die keinen Referenzbeitrag leisten. Pro
   Skalarbestand sollen 480’000 Typ- und Pfadvorbereitungen und
   300’000 Slotprüfungen entfallen. Diese Mengen sind aus der
   Objektstruktur und der Traversierung der 60’000 vollständigen
   Item-Records abgeleitet. Die 36 Header-only-Ziele fallen vor
   der Referenzprüfung aus diesem Durchlauf. Die Alternative
   einer auf den Referenzdurchlauf zugeschnittenen Store-Codierung
   würde zusätzliche Repräsentationen brauchen. Der lokale
   Eingriff erhält das defekte Referenzvorkommen,
   eingebettete Assoziationen, wiederholte Strukturen,
   LINEATTR, die Besuchsreihenfolge und die vollständige
   Berichtslast. Beide Skalarfassungen und die Referenzprobe prüfen
   die vermiedenen Aufrufe, Threadallokation, Reportparität und
   unveränderte Cursor- und Payloadmengen.
3. **Temporäre Snapshot-Prüfstrukturen in `TransferObject`.**
   Derselbe Konstruktor wird beim typisierten Lesen und beim
   Dekodieren aus dem Store aufgerufen. Der Allokationsstack von
   Skalar 2.3 und FFF enthält die vorsorglich angelegte `IdentityHashMap`
   im Prüfpfad. Die Skalar-2.4-Stichprobe ist an dieser Stelle schwächer.
   Erwartet wird, dass bei flachen Objekten die temporäre Identitätsmap
   entfällt und bei kleinen verschachtelten Graphen ein kleineres
   Anfangsarray genügt. Der Versuch mit vier statt 21 erwarteten
   Einträgen würde in Temurin 48 Referenzplätze je kleiner Map sparen.
   Eine Vorverlagerung der Snapshotprüfung in die Wertkonstruktoren
   scheidet wegen des beobachtbaren SDK-Fehlerzeitpunkts aus. Der
   direkte Vergleich unterscheidet flache,
   normal verschachtelte, tiefe und breit geteilte Graphen.
   Der Pilot darf weder die Snapshotprüfung für einen
   öffentlich erzeugten Wert verschieben noch die iterative
   Behandlung tiefer und geteilter Werte verlieren. Eine
   kleinere oder bedarfsweise Prüfdatenstruktur genügt
   als Versuch. Das Ergebnis des direkten Vergleichs
   entscheidet über die Umsetzung.

Die drei Stellen betreffen unterschiedliche Arbeit. Materialisierte
Transferobjekte, Header/Payload-Trennung, Ownership, P1-Retention und
die P4-Geometrieindizes bleiben an ihren bestehenden Grenzen. Ein
breiter Geometrie-Lifecycle-Umbau und der Tausch des XML-Parsers
folgen aus den Aufnahmestichproben nicht. Für P5.3 bleiben das
Adjazenzprädikat zwischen geraden Randsegmenten und die getrennte
Tokenisierungsprobe als direkte Untersuchungen offen. Die
vorgegebenen Go-Grenzen für die relevanten Phasen, direkten
Sonden und CLI-Wirkung bleiben verbindlich. Für P5.2 weist die
Schreibverstärkung einen konkret zu prüfenden bestehenden
Disk-Pfad aus. Sie begründet allein weder eine Entfernung
von File-Pool oder MVStore noch ein neues Backend.

### Eingefrorene Skalierungsprobe

`tools/verification/prepare-validator-dataset.sh OUTPUT storage-scale`
erzeugt zwei Grössen desselben XTF-2.4-Bestands. Beide verwenden vier
Primärdateien und das Modell `StorageInventory24`. Das Modell übernimmt
die verzögerte Zielwertprüfung aus der P2-Referenzprobe und ergänzt
zwei zusammengesetzte UNIQUE-Regeln für TEXT- und Zahlenwerte. Die
vier ursprünglichen P2-Dateien wurden zusätzlich erzeugt und gegen
ihr bestehendes Manifest geprüft. Alle vier Hashes stimmen.

| Fachliche Sollmenge | 250’000 | 1’000’000 |
| --- | ---: | ---: |
| Primärdateien | 4 | 4 |
| Baskets je Datei | 25 | 100 |
| Wide Targets mit stabiler UUID und P2-Werten | 25’000 | 100’000 |
| Reine Referenzträger mit Ziel in der nächsten Datei | 125’000 | 500’000 |
| Träger der verzögerten Zielprüfung | 25’000 | 100’000 |
| Note-Objekte mit lokaler Prüfung und Header-only-Retention | 25’000 | 100’000 |
| Träger der globalen und der basketbezogenen UNIQUE-Regel | 50’000 | 200’000 |
| Fachliche Referenzprüfungen | 150’000 | 600’000 |
| Zielpfade im Ausdruck der verzögerten Prüfung | 325’000 | 1’300’000 |
| Gebildete UNIQUE-Gruppenschlüssel | 100’000 | 400’000 |
| Key-only-Identitätseinträge einschliesslich stabiler UUIDs | 275’000 | 1’100’000 |
| Überschriebene Zählerrecords je Basketscope | 100 | 400 |

Jeder Basket enthält 2’500 Objekte. Die UUID-Referenzen der reinen
Referenzträger verteilen sich über die Ziele im gleichrangigen Basket
der nächsten Datei. Der letzte Sektor referenziert den ersten.
Die Träger der verzögerten Regel stehen vor ihrem Ziel und benötigen
alle 13 Zielpfadauswertungen. Jede Auswertung soll auf die
modellgebundene Zielauflösung treffen. Das lokale Feld `reading`
der Registerobjekte bleibt bei der Projektion für UNIQUE entbehrlich.
Die beiden Negativeingaben ersetzen ausschliesslich den letzten
Sektor der jeweiligen Grösse. Im letzten Basket fehlen ein Ziel,
ein globaler und ein Basket-Schlüssel sind doppelt und beim letzten
Objekt ist `reading` ein ungültiges Zahlenlexem. Alle vier fachlichen
Befunde sollen bei vollständigem Abschluss gemeldet werden.

Das SHA-256-Manifest `scale-inputs.sha256` fixiert das Modell
und zehn Transferdateien. Seine SHA-256 lautet
`881084ae964244157c9b8f50baf24fd8af4bd85c5f0d46a01d710691be1670fc`.
Die CLI läuft mit `-Xms256m -Xmx2g -XX:+UseG1GC`, der Offline-Auflösung,
dem vollen Dataset-Scope und 16 Diagnosebeispielen. Diese Probe
verwendet ein gemeinsames externes Limit von 1’200 s. Der
native Prozesspeak und die vollständige Laufzeit stammen aus
`/usr/bin/time -l`. Die Backendreihenfolge wird zwischen
den vier Wiederholungen umgekehrt. Memory bildet eine zusätzliche
Vergleichsspur.

| Objekte | Backend | Zeit in s, Median [Spanne] | Peak-RSS in MiB, Median [Spanne] |
| ---: | --- | ---: | ---: |
| 250’000 | mvstore | 4,21 [4,15–4,39] | 663,0 [638,3–689,0] |
| 250’000 | file-pool | 5,61 [5,54–5,85] | 502,7 [501,4–506,7] |
| 250’000 | memory | 3,83 [3,74–3,95] | 607,2 [602,0–608,1] |
| 1’000’000 | mvstore | 14,56 [14,04–14,96] | 891,4 [861,7–929,5] |
| 1’000’000 | file-pool | 21,92 [20,42–22,56] | 769,6 [748,1–779,5] |
| 1’000’000 | memory | 12,96 [12,40–13,34] | 1’481,4 [1’476,6–1’528,1] |

Alle 24 Prozesse schlossen vollständig ab, meldeten null Verletzungen
und bereinigten ihre Stores. Pro Grösse waren die vollständigen
Berichte über alle Läufe bytegleich. Beide Disk-Backends verarbeiteten
auch die beschädigte Million-Objekt-Variante vollständig und lieferten
denselben Bericht mit Exit 1. Der Doppelschlüssel über Dateigrenzen
verknüpft `register-3` mit `register-199997`. Der Basketschlüssel
verknüpft `register-199996` mit `register-199998`. Die fehlende
Referenz liegt bei `observation-499999`. Der letzte Datensatz
`register-199999` trägt den abgrenzbaren Fehler bei `/reading`.

Die getrennte SDK-Sonde bestätigt die Storearbeit. Die Zähler enthalten
die produktiven Aufrufe bis zum Abschluss. Inventurscans liefern die
Bereichsbilanz separat.

| Objekte | Backend | Logische Bytes | Dateispitze in Bytes | Objektkopf-GETs | Payload-GETs | Tatsächlich gelieferte Payloadbytes |
| ---: | --- | ---: | ---: | ---: | ---: | ---: |
| 250’000 | mvstore | 144’483’175 | 154’353’664 | 800’000 | 725’000 | 1’389’369’739 |
| 250’000 | file-pool | 142’683’175 | 122’628’165 | 800’000 | 725’000 | 1’389’369’739 |
| 1’000’000 | mvstore | 580’030’832 | 627’527’680 | 3’200’000 | 2’900’000 | 5’564’967’382 |
| 1’000’000 | file-pool | 572’830’832 | 491’811’622 | 3’200’000 | 2’900’000 | 5’564’967’382 |

Bei der Million-Objekt-Variante verzeichnet MVStore intern 250’449
FileChannel-Lesevorgänge mit 1’312’505’600 Bytes und 474 Schreibvorgänge
mit 627’527’680 Bytes. Bei 250’000 Objekten sind es 7’492 Lesevorgänge
mit 50’946’048 Bytes und 120 Schreibvorgänge mit 154’353’664 Bytes.
Die internen Zugriffszähler enthalten auch Zugriffe, die das
Dateisystem aus dem Cache bedient. H2 meldet bei beiden Grössen am
Abschluss 63 MiB belegten Cache. `MvStoreValidationStorage.scans`
enthält an dieser Messgrenze null offene Scans und damit null von
dieser Klasse gehaltene Cursor-Versionspins. File-Pool speichert
die Schlüssel und Positionsrecords
bei beiden Grössen proportional zur Population. Die drei logischen
Objektkopfscans besuchen bei 1’000’000 Objekten zusammen 3’000’000
Einträge. Die 400 gesetzten Basketscope-Records werden je einmal
mit den abschliessenden Zählwerten überschrieben. Das zusätzliche
globale Scope entsteht einmal. Der Produktvergleich zu einem
eventuellen Ersatzpfad folgt in P5.2.

Befehle, vollständige CLI-Berichte und Rohwerte liegen unter
`scale-baseline/`, `scale-damaged/` und `scale-structure/` im
lokalen P5-Benchmarkverzeichnis. Der verkleinerte Vorlauf mit
10’000 Objekten prüfte denselben Modell- und Fehlerpfad vor
der eingefrorenen Messung.

## P5.1 – Temporäre Allokationen

### Numerische Bereichsprüfung

Zwei exakte Alternativen für die Betragsprüfung wurden in
`p51-numeric/NumericBudgetPilot.java` separat untersucht. Beide stimmen
mit der bestehenden Prüfung an den vorzeichenbehafteten
Koeffizientengrenzen, den Skalenrändern und sehr grossen SDK-Werten
überein. Die Variante mit einem gleich skalierten kompakten
Vergleichswert braucht im Median 18,69 ms und 61,04 MiB für acht
Millionen Prüfungen. Die Variante mit skalenlosem Koeffizienten
braucht 31,95 ms und 244,14 MiB. Die bestehende Prüfung braucht
10,69 ms und 9,44 MiB. Diese Laufzeit hängt auch davon ab, wie gut
die JVM temporäre Werte im isolierten Aufruf eliminieren kann. Beide
Varianten wurden nach dieser direkten Gegenprobe verworfen.

Der kleinere Eingriff in `ScalarRules.checkNumber` liest jede
optionale Grenze einmal und prüft ihre technische Darstellbarkeit
vor der Bereichsdiagnose. Die bisherige Betragsprüfung bleibt für
den tatsächlichen Wert und beide Grenzen erhalten. Ein JUnit-Fall
prüft die unveränderten Diagnoseargumente und die Priorität einer
Obergrenze ausserhalb der technischen Vergleichsgrenze vor einer
Bereichsverletzung. `ScalarRuleTest` lief mit acht Tests auf dem
Eingriff erfolgreich durch.

Bei 4’194’304 vollständigen Bereichsprüfungen mit 256
geprüften Ablehnungen sinkt in der direkten Sonde der
Threadallokationswert von 134’240’256 auf 14’336 Bytes pro Lauf.
Der Median der vier alternierenden Paare beträgt 34,24 ms
auf B und 22,61 ms auf dem Pilotstand. Die repräsentativen
CLI- und SDK-Replays liefern dieselben vollständigen Berichte
wie B und bereinigen ihre Stores.

| Pilotzelle | CLI-Zeitquotient R [95-%-KI] | CLI-Peak-RSS R [95-%-KI] | Aufnahmeallokation R [95-%-KI] |
| --- | --- | --- | --- |
| Gebäude SO / MVStore | 0,9891 [0,9725–1,0060] | 1,0081 [0,9395–1,0818] | 0,9874 [0,9839–0,9910] |
| Geologie SO / MVStore | 1,0098 [0,9705–1,0506] | 1,0185 [0,9916–1,0462] | 0,9851 [0,9790–0,9912] |
| Skalar 2.3 / Memory | 1,0157 [0,9766–1,0563] | 1,0173 [0,9880–1,0475] | 0,9961 [0,9936–0,9986] |

Die vier gewerteten CLI-Paare je Zelle folgen auf zwei
unbewertete Paare. Die vier Phasenpaare laufen separat. Die
Allokationsbefunde für SO entsprechen rund 103 MiB weniger auf
Gebäude und 47 MiB weniger auf Geologie an der Aufnahmegrenze.
Damit bleibt die Einsparung unter der P5.0-Erwartung von mehreren
hundert MiB für Gebäude. Beide verworfenen Varianten sollten
die temporäre BigInteger-Arbeit der Betragsprüfung selbst
vermeiden. Sie verursachten in der direkten Probe zusätzliche
Allokation und längere Laufzeit.
Die CLI-Stichprobe weist weder einen Laufzeitnachteil noch eine
Peak-RSS-Verbesserung nach. Die vollständigen Zeit- und RSS-Gates
bleiben der Gesamtkampagne vorbehalten. Die direkten Rohwerte,
aufgeschlüsselten Phasen, vollständigen Berichte, Mess-Diff und
exakten Artefaktzuordnungen liegen unter
`build/validator-benchmark/p5/p51-numeric/`.

### Referenz- und Assoziationsabschluss

`DatasetReferences` besucht für Referenzen relevante Werte und
Container. Primitive Blätter passieren die fachliche Prüfung bei
der Aufnahme. Im Abschluss benötigen sie weder Typlookups noch
Diagnosepfade. Ein gemeinsamer Pfadpuffer dient dem laufenden Scan.
Ein direkter Vergleich der übertragenen Slotreferenz vermeidet
mehrere Streams über die gleiche Deskriptorliste. Eingebettete
und beschädigte Referenzwerte, LIST/BAG und LINEATTR durchlaufen
weiterhin ihre fachlichen Zweige in Eingabereihenfolge.
Der Codec dekodiert jeden Slot über den Ordinalindex aus den
Symbolen desselben unveränderlichen Plangraphen. Ein ungültiger
Ordinal löst dort einen Dekodierfehler aus. Ein fehlendes Plansymbol
ist damit bereits an der Dekodiergrenze ausgeschlossen.

Der erste Pilot senkt auf beiden Skalarbeständen die Allokation im
Abschluss um rund 17 %. Die zweite Variante vereinfacht zusätzlich
`RelationProjector.embedded`. Für einen einzelnen Topic werden
die Kandidaten direkt aus dem vorhandenen Transferplan gelesen.
Zusätzliche Topics bilden wie bisher eine geordnete Menge. Die
Suche entscheidet über Eindeutigkeit, bevor sie einen zweiten
Link konstruieren müsste. Wire-Rollen verwenden die exakte
Symbolreferenz. Geerbte Enden verwenden die effektive Rollenposition,
und beide Endpunkte folgen der Deskriptorreihenfolge. Die
bestehenden Tests prüfen dabei unter anderem externe und fehlende
Referenzen, verschachtelte Pfade, beschädigte Werte, geordnete
Rollen, übertragene Endpunkte sowie Dataset-Scope und UNIQUE.

Zwei separate Methodenprofile zählen je Skalarversion 660’000
Aufrufe von `DatasetReferences.value` auf B und 180’000 auf dem
zweiten Pilotstand. Die Differenz von 480’000 bestätigt die
vorgeplante Arbeitsmenge. `RelationProjector.embedded` wird in
jeder Version und Spur 60’000-mal ausgeführt. Beide CLI-Berichte
bleiben bytegleich zum eingefrorenen Bericht der jeweiligen Zelle.
Die Methodenaufzeichnungen gehören zur Arbeitszählung.

| Zelle, zweiter Pilot | Allokation Abschluss R [95-%-KI] | Allokation Aufnahme und Abschluss R [95-%-KI] | CLI-Zeit R [95-%-KI] | CLI-Peak-RSS R [95-%-KI] |
| --- | --- | --- | --- | --- |
| Skalar 2.3 / Memory | 0,7644 [0,7610–0,7678] | 0,8410 [0,8387–0,8434] | 0,9390 [0,8755–1,0070] | 0,9735 [0,9402–1,0080] |
| Skalar 2.4 / Memory | 0,7657 [0,7580–0,7734] | 0,8471 [0,8437–0,8506] | 0,9030 [0,8399–0,9709] | 0,9723 [0,8433–1,1211] |
| P2-Referenzen / MVStore | 0,9445 [0,9349–0,9543] | 0,9625 [0,9558–0,9692] | 0,9860 [0,9559–1,0171] | 0,9976 [0,9637–1,0326] |

Die vier Phasen- und vier gewerteten CLI-Paare je Zelle haben jeweils
vollständige B/C-Reportparität und erfolgreiches Cleanup. Der
zweite Stand reduziert die Abschlussallokation auf beiden
Skalarbeständen auf rund 1,61 GB gegenüber rund 2,10 GB auf B.
Bei Aufnahme und Abschluss zusammen ergibt das rund 15–16 %
weniger temporäre Arbeit. Das endgültige S2-Intervall erfordert
die separate Abnahme des finalen Produktstands. Beide Pilotserien,
die vollständigen Berichte und die Rohzähler liegen unter
`build/validator-benchmark/p5/p51-references/`, die zweite Serie
unter `projector/`.

### Snapshot-Prüfung des Transferwertbaums

`TransferObject` prüft die Snapshotzugehörigkeit weiterhin iterativ
und behandelt geteilte Teilbäume mit einem Identitätsindex. Die
Startkapazitäten von Index und Arbeitsstapel berücksichtigen die
kleinen typischen Wertbäume. Eine leere Struktur braucht keinen
Arbeitsstapel. Linien ohne LINEATTR und leere Lochlisten brauchen
keinen Iterator für Kindwerte. Der Traversalpfad für vorhandene
LINEATTR, Löcher und beschädigte Teile bleibt erhalten.

Die direkte Sonde veröffentlicht jeden neu konstruierten
`TransferObject` und prüft den gelieferten Wertbaum mit
Reihenfolge, Kurve, LINEATTR und geteilten Referenzen. Die Werte
sind vor der Probe aufgebaut. B- und Kandidatenprobe werden
separat gegen ihre Distribution kompiliert. Vier alternierende
Paare je Form liefern folgende Werte.

| Wertbaum | Bytes je Konstruktion B | Bytes je Konstruktion Pilot | Zeitquotient R [95-%-KI] |
| --- | ---: | ---: | --- |
| Flache Skalare | 496 | 256 | 0,8540 [0,7159–1,0187] |
| Skalare, zwei Strukturen und Link | 640 | 400 | 1,0399 [0,9717–1,1128] |
| Ring, ohne LINEATTR und Löcher | 1’016 | 288 | 0,3740 [0,3430–0,4077] |
| 420 Ebenen | 46’392 | 46’464 | 0,9576 [0,8530–1,0751] |
| 256 Einträge mit geteilten Teilbäumen | 22’856 | 23’120 | 0,8885 [0,7682–1,0275] |

Bei tiefen und breit geteilten Graphen verursacht das Wachstum
der kleineren Arbeitsstrukturen zusätzlich 72 beziehungsweise
264 temporäre Bytes je Konstruktion. Die direkte Zeitmessung
weist für diese Formen keinen Laufzeitnachteil nach.
Der gekapselte Arbeitszustand hat die Lebensdauer eines
Konstruktoraufrufs. Die bestehende JVM-Prüfung deckt unter anderem
8’192 Wertebenen, verschiedene Snapshots, LINEATTR in
unterschiedlichen Geometriecontainern und die 420 SDK-Ebenen bis
zur verzögerten Hostfunktion ab. Alle drei gezielt ausgeführten
Testklassen beziehungsweise -methoden waren erfolgreich. Die
Rohdaten der direkten Sonde liegen unter
`build/validator-benchmark/p5/p51-snapshot/`.

### Gemeinsamer Produktstand vor dem Review

Der isolierte Messstand ist
`a70b9cbbb9c847a827f6ee8f8b62113d56a5d9ca` mit dem Tree
`bbaa1356f507461b7c554b11ca4be0967a9e9724`. Er enthält sämtliche
beschriebenen Produkteingriffe. Die Mess- und Phasenreihen verwenden
dieselbe Distribution. Die SHA-256 ihres Artefaktmanifests lautet
`84b7f93fd472aa62896bb8450c86fc112b097b899cee3bf37bffc2c3b8cadc77`.
Die Messstände liegen in getrennten Worktrees ohne Änderungen am
eingefrorenen B. Der SDK-Vertrag 0.15 beschreibt weiterhin dieselbe API
und dasselbe fachliche Verhalten.

| Zelle | Allokation Aufnahme und Abschluss R [95-%-KI] | CLI-Zeit R [95-%-KI] | CLI-Peak-RSS R [95-%-KI] |
| --- | --- | --- | --- |
| Gebäude SO / MVStore | 0,9776 [0,9683–0,9869] | 0,9867 [0,9683–1,0054] | 1,0456 [0,9734–1,1232] |
| Skalar 2.3 / Memory | 0,8266 [0,8206–0,8325] | 0,9046 [0,8514–0,9612] | 0,9750 [0,9658–0,9842] |
| Skalar 2.4 / Memory | 0,8311 [0,8287–0,8335] | 0,9394 [0,9005–0,9801] | 1,0069 [0,9802–1,0342] |
| FFF AG vollständig / MVStore | 0,9765 [0,9700–0,9830] | 1,0025 [0,9005–1,1162] | 0,9022 [0,7507–1,0844] |

Die vollständigen CLI- und SDK-Berichte bleiben in den
berücksichtigten Zellen gleich. In der Stichprobe sinken beide
Skalar-Laufzeiten messbar, während der Gebäude- und FFF-Zeitbefund
unentschieden bleibt. Die gezielten RSS-Schwellen sind in
dieser Pilotreihenfolge offen. Bei Gebäude/MVStore und Skalar
2.4/Memory liegt der RSS-Punktschätzer über 1. Die unteren
Intervallgrenzen liegen in beiden Zellen unter 1, daher ist
ein Anstieg der Peak-RSS hier messtechnisch nicht nachgewiesen.
Gebäude/MVStore hat rund 2,2 %
weniger Allokation in Aufnahme und Abschluss und liegt damit
weiter vom S2-Ziel entfernt. Die Statistik der verbindlichen
Abnahme folgt auf dem finalen Produktstand.

Die drei JVM-Module `interlis-transfer`, `interlis-validation`
und `interlis-validator-cli` liefern zusammen 338 bestandene Tests.
`validationBrowserSmoke` prüft den generierten WasmGC-Validator
mit Node 24.22.0 und Chromium. Der erste Start der Node-Prüfung
scheiterte an der im neuen Worktree fehlenden Playwright-Installation.
Nach `npm ci --offline` in diesem Worktree bestand der erneut
gestartete Smoke einen Test. Die Gradle- und npm-Protokolle sind
unter `p51-snapshot/` erhalten.

Die drei Fehlerreihen `damaged`, `p2-damaged` und
`p2-frequent-24` umfassen 20 B/C-Prozesse mit den erwarteten
Verletzungszahlen, vollen Berichten und bereinigten Stores. Dazu
gehören je 30’000 abgrenzbare Skalarwertfehler in beiden XTF-Fassungen.
Eine getrennte Split-Store-Gegenprobe bestätigt für die beiden
Skalar-Memory-Zellen, P2-Referenzen/MVStore und Gebäude/MVStore
die identischen Objektkopf-/Payload-Zugriffszähler, gelieferten
Bytes, logischen Bytes je Bereich, Cursor-Besuche und Checkpoints.
Die vollständigen SDK-Berichte stimmen auch in diesen Replays.
Die B-Spur der Store-Gegenprobe stammt aus
`profiles/<Zelle>/store/out.tsv`, die C-Spur aus
`p51-snapshot/store-parity/<Zelle>/out.tsv`. Die Rohwerte der
CLI- und Phasenläufe stehen unter `p51-snapshot/{cli,phase}`
und in den drei gleichnamigen Fehlerreihen.

## P5.2 – Dateibasierte Speicher

### Beide Disk-Backends auf demselben Produktstand

Der direkte Backendvergleich verwendet die geprüfte P5.1-Distribution
aus `a70b9cbb` mit den Produktquellen des Commitstands `1cfd7874`.
Für alle 13 Dataset-Workloads wurde auf derselben Installation je
Disk-Backend der vollständige CLI-Bericht geprüft. Das umfasst
die 21 bisherigen Disk-Rollen der Hauptmatrix und fünf zusätzliche
File-Pool-Vergleiche für die nur mit Memory und MVStore geführten
Workloads. Die zusätzlichen Messungen dienen der Backendentscheidung.
Die 31 historischen Rollen der Hauptmatrix behalten ihre Bedeutung.

Fünf Workloads wurden mit zwei ungewerteten und vier gewerteten
Paaren in alternierender Backendreihenfolge gemessen. Bei den
anderen acht Workloads belegt je ein Prozess pro Backend den
vollständigen Bericht und Cleanup. Alle 76 Prozesse entsprechen
bytegenau dem eingefrorenen Workload-Bericht, räumen den Store auf
und verwenden dieselben Parameter und Eingabepfade wie P5.0.

| Workload | Zeitmediane MVStore / File-Pool, s | Zeitquotient File-Pool/MVStore [95-%-KI] | RSS-Mediane MVStore / File-Pool, MiB | RSS-Quotient File-Pool/MVStore [95-%-KI] |
| --- | ---: | --- | ---: | --- |
| Skalar 2.4 | 2,09 / 2,74 | 1,2784 [1,1997–1,3621] | 476,9 / 397,4 | 0,8039 [0,6983–0,9254] |
| Gebäude SO | 4,76 / 4,52 | 0,9662 [0,8849–1,0549] | 676,3 / 448,4 | 0,6684 [0,6525–0,6847] |
| Geologie SO | 2,28 / 2,34 | 1,0238 [0,9735–1,0767] | 450,3 / 418,7 | 0,9899 [0,8314–1,1787] |
| P2-Referenzen | 1,07 / 1,14 | 1,0675 [1,0081–1,1305] | 298,2 / 290,4 | 0,9728 [0,9324–1,0149] |
| FFF AG vollständig | 4,43 / 4,51 | 1,0116 [0,9373–1,0918] | 859,9 / 867,3 | 1,0039 [0,9477–1,0635] |

Der Vergleich trennt die Ressourcenvorteile. File-Pool liefert
bei Gebäude deutlich weniger Peak-RSS. MVStore hat bei den
Skalaren 2.4 und der P2-Referenzprobe die niedrigere Laufzeit.
Die Quotienten 0,6684 für Gebäude sowie 0,7766 und 0,7825
für die Skalierung vergleichen File-Pool mit MVStore auf
demselben Produktstand. Das gezielte Gebäude-RSS-Gate bleibt
offen. Der bisherige Produktvergleich P5.1/B für die Rolle
Gebäude/MVStore ergab R = 1,0456 [0,9734–1,1232] bei einem
Ziel von R ≤ 0,80 und U ≤ 0,90. Der Lauf mit 64 MiB Cache und
8 MiB Dirty-Schwelle bleibt eine Diagnosevariante.
Das H2-MVStore-JAR in der Distribution belegt 354 KiB gerundet.
Die beiden eigenen Implementierungsdateien umfassen 490 und 391
Zeilen, hinzu kommen die jeweiligen Tests und Aufrufer. Der
Build-, Modul- und Wartungsaufwand eines Backends wäre mit
einem geeigneten Ersatzpfad reduzierbar. Die Rohwerte, Messbefehle,
Umgebung, Artefaktmanifest und vollständigen CLI-Berichte stehen
unter `build/validator-benchmark/p5/p52/same-product/`.
`report-cleanup.tsv` ordnet die Berichthashes und den überprüften
Tempdir-Zustand den 76 Prozessen zu. Die acht einfach gefahrenen
Workloads sind in `summary.tsv` mit null gewerteten Paaren und
als reine Coverage ausgewiesen.

### MVStore-Cache und Schreibschwelle

H2 2.4.240 trennt bei der verwendeten Single-File-Konfiguration
den zeitgesteuerten Commit von der Schwelle geschätzter ungespeicherter
Seiten. `autoCommitDisabled()` setzt das Zeitintervall auf null.
H2 kann weiterhin vor einem Schreibzugriff speichern, wenn die
ungespeicherte Seitenarbeit die mit `autoCommitBufferSize` gesetzte
Schwelle übersteigt. Die Schwelle begrenzt weder den Prozessheap
noch die Grösse des intern für die Serialisierung benutzten
Bytebuffers. Die expliziten Checkpoints für Laufaufbau, Aufnahme
und Abschluss gelten bei allen Varianten.

Auf der P5.1-Installation wurden der Ausgangswert 64 MiB Cache /
1’024 KiB Schreibschwelle, 32 / 1’024 und 64 / 8’192 verglichen.
Die getrennte I/O-Sonde hat je Variante und Fall einen vollständigen
Replay. Die phasenweisen H2-Zähler stehen in
`build/validator-benchmark/p5/p52/mv-options-io/observations.tsv`.
Die Werte der Tabelle reichen bis zur Finish-Grenze. Sie zählen
prozessinterne FileChannel-Zugriffe einschliesslich der vom
Dateisystemcache bedienten Leseoperationen.

| Workload | Cache / Schwelle | Lesen, Zugriffe / Bytes | Schreiben, Zugriffe / Bytes | Dateispitze, Bytes |
| --- | --- | ---: | ---: | ---: |
| so-buildings-mvstore | 64 / 1024 | 20’970 / 51’743’232 | 312 / 243’044’352 | 243’044’352 |
| so-buildings-mvstore | 32 / 1024 | 25’511 / 62’927’360 | 312 / 243’326’976 | 243’326’976 |
| so-buildings-mvstore | 64 / 8192 | 0 / 0 | 9 / 40’706’048 | 40’706’048 |
| fff-ag-complete-mvstore | 64 / 1024 | 0 / 0 | 64 / 64’704’512 | 64’704’512 |
| fff-ag-complete-mvstore | 32 / 1024 | 2’440 / 16’303’104 | 64 / 64’704’512 | 64’704’512 |
| fff-ag-complete-mvstore | 64 / 8192 | 0 / 0 | 8 / 47’579’136 | 47’579’136 |
| scale-250000 | 64 / 1024 | 12’622 / 84’889’344 | 120 / 154’353’664 | 154’353’664 |
| scale-250000 | 32 / 1024 | 21’582 / 146’628’608 | 120 / 154’345’472 | 154’345’472 |
| scale-250000 | 64 / 8192 | 5’939 / 50’613’248 | 18 / 149’114’880 | 149’114’880 |

Bei Gebäude sinken die internen Schreibvorgänge mit der höheren
Schwelle von 312 auf 9. Die Dateispitze fällt von 243’044’352
auf 40’706’048 Bytes bei unverändert 14’363’333 logischen Bytes.
Der kleinere Seitencache allein senkt die Dateispitze kaum
und erhöht die gelesenen Bytes in allen drei I/O-Proben.
Der Cachezähler erfasst von H2 geschätzte Seitengewichte.
Die Diagnose am Phasenende misst separat Dateilänge,
belegte und maximale Cachegewichte, Versionsstand und von
der Storage-Klasse gehaltene Cursor-Pins.

Die natürlichen Replays ergeben je vier gewertete Blöcke pro
Konfiguration und Workload, nach einem Aufwärmblock. Die SDK-
Prozesse verwenden P5.1 unverändert. Ausschliesslich die angegebene
Store-Konfiguration variiert. Alle vollständigen Berichte stimmen
mit der jeweiligen eingefrorenen Sollspur überein. Nach der ersten
Reihe wurde der Zwischenwert 64 / 4’096 als begrenzte Gegenprobe für
die bei 8’192 beobachtete RSS-Erhöhung bei payloadreichen Fällen
auf demselben Raster geprüft. Die Intervalle beschreiben die vier
gepaarten SDK-Diagnoseblöcke.

| Zelle | Cache / Schwelle | Zeit R [95-%-KI] | Peak-RSS R [95-%-KI] | Aufnahme + Abschluss Allokation R [95-%-KI] |
| --- | --- | --- | --- | --- |
| fff-ag-complete-mvstore | 32-1024 | 1,0145 [0,9680–1,0631] | 0,9767 [0,8490–1,1235] | 1,0037 [0,9994–1,0080] |
| fff-ag-complete-mvstore | 64-4096 | 1,0273 [0,9625–1,0965] | 1,0370 [0,8635–1,2453] | 1,0221 [1,0161–1,0282] |
| fff-ag-complete-mvstore | 64-8192 | 0,9738 [0,9138–1,0377] | 0,9530 [0,7680–1,1825] | 1,0204 [1,0098–1,0311] |
| scalar-24-mvstore | 32-1024 | 0,9938 [0,9288–1,0633] | 1,0121 [1,0017–1,0226] | 1,0066 [1,0052–1,0080] |
| scalar-24-mvstore | 64-4096 | 0,9990 [0,9748–1,0237] | 1,0212 [1,0105–1,0321] | 1,0241 [1,0176–1,0306] |
| scalar-24-mvstore | 64-8192 | 1,0094 [0,9410–1,0827] | 1,0749 [1,0553–1,0948] | 1,0413 [1,0382–1,0445] |
| scale-250000 | 32-1024 | 1,0050 [0,9466–1,0671] | 1,0195 [0,9328–1,1144] | 1,0166 [1,0059–1,0274] |
| scale-250000 | 64-4096 | 0,9810 [0,9262–1,0391] | 1,1443 [1,0995–1,1909] | 1,0373 [1,0334–1,0411] |
| scale-250000 | 64-8192 | 0,9766 [0,9350–1,0201] | 1,1597 [1,1280–1,1922] | 1,0487 [1,0448–1,0526] |
| so-buildings-mvstore | 32-1024 | 1,0050 [0,9620–1,0499] | 0,9210 [0,8886–0,9546] | 1,0035 [1,0008–1,0062] |
| so-buildings-mvstore | 64-4096 | 0,9838 [0,9323–1,0381] | 0,9015 [0,8652–0,9393] | 1,0262 [1,0210–1,0315] |
| so-buildings-mvstore | 64-8192 | 0,9211 [0,8967–0,9462] | 0,7882 [0,7743–0,8022] | 0,9904 [0,9827–0,9981] |
| so-geology-mvstore | 32-1024 | 0,9865 [0,9614–1,0122] | 0,9194 [0,7930–1,0660] | 0,9983 [0,9900–1,0067] |
| so-geology-mvstore | 64-4096 | 0,9887 [0,9566–1,0218] | 1,0431 [0,9157–1,1883] | 1,0005 [0,9977–1,0033] |
| so-geology-mvstore | 64-8192 | 0,9895 [0,9558–1,0243] | 0,9259 [0,7752–1,1060] | 1,0043 [0,9913–1,0175] |

Der höhere Schwellenwert senkt den Gebäude-Peak deutlich. Bei
Skalar 2.4 und 250’000 Objekten steigt der Peak gleichzeitig
reproduzierbar. 4’096 liefert einen kleineren Gebäudegewinn und
erneut einen nachgewiesenen Anstieg in diesen beiden payloadreichen
Fällen. 32 MiB Cache erhöht in den I/O-Replays die Zahl gelesener
Seiten. Skalar 2.4 steigt auch mit kleinerem Cache beim RSS. Damit
gewinnt keine Variante den geforderten Vergleich über die
unterschiedlichen Belastungen. Die CLI und der SDK-Standard
verwenden weiterhin 64 MiB und 1’024 KiB. Die getrennten Rohdaten
zur Zwischenprobe stehen unter `p52/mv-options-interim-{natural,io}/`.

In dieser separaten I/O-Reihe senkt 4’096 die Gebäude-Schreibzahl
von 312 auf 35 und die Dateispitze von 243’298’304 auf
106’999’808 Bytes. FFF geht von 64 auf 14 Schreibvorgänge und
64’704’512 auf 51’507’200 Bytes. Die Skalierungsprobe mit
250’000 Objekten geht von 120 auf 31 Schreibvorgänge und von
154’353’664 auf 149’803’008 Bytes. Die kleinere Datei geht in
dieser Zelle mit einem höheren gemessenen Prozess-RSS einher.

### Skalierung und Backendentscheidung

Die vollständige zusätzliche Serie verwendet die bisherige
Konfiguration auf demselben P5.1-Produktstand. Pro Grösse laufen
zwei ungewertete Paare und acht gewertete Paare in strikt
alternierender Reihenfolge. Für diese zusätzliche Serie gilt
das eingefrorene Limit von 1’200 Sekunden je Prozess.
Die 40 Prozesse liefern die vollständigen gültigen Reports
bytegleich zu P5.0 und bereinigen ihre Stores. Die gestreamten
SHA-256-Prüfungen an Anfang und Ende bestätigen die Eingaben.

| Objekte | Zeit MVStore / File-Pool, s | Zeitquotient File-Pool/MVStore [95-%-KI] | Peak-RSS MVStore / File-Pool, MiB | RSS-Quotient File-Pool/MVStore [95-%-KI] |
| ---: | --- | --- | --- | --- |
| 250’000 | 4,09 / 5,43 | 1,3440 [1,3123–1,3765] | 632,4 / 500,1 | 0,7766 [0,7575–0,7962] |
| 1’000’000 | 13,14 / 18,96 | 1,4591 [1,4196–1,4997] | 1’005,1 / 776,9 | 0,7825 [0,7451–0,8219] |

Beide Disk-Pfade verarbeiten die Million-Objekt-Variante unter
demselben 2-GiB-Heap vollständig. Die anschliessenden
Negativläufe liefern auf beiden Backends Exit 1, dieselben vier
späten Befunde wie auf B und einen vollständigen Bericht bis zum
letzten Objekt. Die Storezähler der Ausgangsprobe ordnen die
Befunde den echten Header-only-Objekten, Nutzlastzugriffen,
Key-only-Einträgen und Basketscope-Überschreibungen zu. Trotz
kleinerer Datei und geringerem Peak hält File-Pool seine
Schlüssel und Positionsrecords proportional zur Population im
Heap. MVStore zeigt bei beiden Grössen eine kürzere Laufzeit
und einen höheren Prozess-Peak-RSS.

| Variante | Entscheidungsgrund |
| --- | --- |
| A: Memory und MVStore | Der aktuelle MVStore-Pfad hat bei Gebäude einen deutlich höheren Peak als File-Pool. Keine getestete gemeinsame Konfiguration ergibt einen belastbaren RSS-Ersatz über die ergänzenden Lasten. |
| B: Memory und File-Pool | File-Pool braucht bei Skalar 2.4 und beiden Skalierungsgrössen nachweisbar mehr Zeit. Für einen Ersatz der MVStore-Rollen fehlt ein tragfähiger Nachweis. |
| C: Memory und beide Disk-Backends | Beide Disk-Pfade erfüllen die geprüften fachlichen und betrieblichen Anforderungen. Die gemessenen Zeit- und RSS-Vorteile betreffen unterschiedliche Anforderungen. Diese Backendmenge ist die kleinste durch die Gesamtprofile belegte Auswahl. |

C ist die P5.2-Entscheidung. `--storage memory` bleibt der
CLI-Standard und braucht kein privates Disk-Store-Verzeichnis.
Die bestehende Storage-SPI sowie CLI-Namen, Modulabhängigkeiten
und der SDK-Vertrag 0.15 gelten fort. Die 31 historischen
Rollen verwenden in der Gesamtkampagne jeweils ihren
gleichnamigen C-Backendpfad. Die Kapazitätsläufe belegen auf
beiden Disk-Pfaden die geforderte Verarbeitung. Damit liegt
der vorausgesetzte fundamentale Engpass für einen externen
Storage-Piloten in dieser Probe nicht vor.

Die gezielte Gradle-Auswahl im Modul `interlis-validation-mvstore`
lieferte 13 bestandene Tests, die separate Auswahl von
`FilePoolValidationStorageTest` weitere sieben. Sie decken geordnete
Scans, Checkpoint mit offenem Cursor, Besitz der Felder, Fehler bei
echtem Datei-I/O, Cleanup und fachliche Speicherparität ab.
Die Skalierungsdaten und Fehlerreports liegen unter
`p52/scale-same-product/` und `p52/scale-damaged-c/`, das
Gradle-Protokoll unter `p52/storage-tests.log` und
`p52/file-pool-tests.log`. Die Schlüssel `B` und `C` der lokalen
Skalierungsdateien bezeichnen die Backend-Reihenfolge; die explizite
Zuordnung steht in `backend-lanes.json`. Die endgültigen Produktgates
werden auf C beurteilt.

## P5.3 – Lokale Geometrie und XTF-Reader

### Exakte lokale Segmentkontakte

Die getrennte Diagnose auf dem P5.1-Produktstand misst drei
vollständige SDK-Replays je Workload. Die Berichte stimmen mit B
überein. Die Zählung umfasst alle Paarbesuche nach dem
räumlichen Index sowie die ursprünglichen Kosten des bestätigten
Sonderfalls. Die Threadallokation enthält keine Sampleschätzung.
Die Zeit der instrumentierten Aufrufe enthält Messaufwand.

| Workload, MVStore | Lokale Geometrieprüfungen | Lokale Segmentpaare | Zertifizierte Nachbarpaare | Lokale Geometrie MiB | Kosten der Nachbarpaare MiB / Anteil |
| --- | ---: | ---: | ---: | ---: | ---: |
| Gebäude SO | 112’210 | 1’242’878 | 1’203’743 | 3’326,56 | 1’568,06 / 47,1 % |
| Geologie SO | 9’642 | 737’250 | 723’479 | 1’924,61 | 954,72 / 49,6 % |
| FFF AG vollständig | 9’561 | 514’362 | 494’139 | 1’727,29 | 708,96 / 41,0 % |

Bei jedem zertifizierten Paar liefert der bisherige Schnittkern
genau einen erlaubten Kontakt. Die Messung grenzt auch die kleinere
Variante nach der Schnittklassifikation ein. Bei Gebäude entfallen
973,95 MiB auf diese anschliessende Verarbeitung. Die frühere
Entscheidung über den exakten Kontakt bietet dort rund 594 MiB
zusätzliches Einsparpotenzial. Die separat aufgenommenen JFR-Stapel
enthalten bei Gebäude 23 von 62 Geometrie-CPU-Stichproben im
lokalen Selbstschnitt. Bei Geologie sind es 13 von 38. Die
Stichproben zählen Selbstschnitt, seinen Geradenschnitt und die
Konfliktverarbeitung disjunkt.

Bei FFF fallen im späteren Coverage-Durchlauf separat
514’362 Paarprüfungen an. Darunter sind 494’139 zertifizierte
Nachbarpaare mit 692,58 MiB ursprünglicher Allokation. Der
lokale Anteil von 41,0 % bezieht sich auf die Aufnahme.

Zwei nicht kollineare Geraden durch denselben exakten Punkt können
sich nur in diesem Punkt treffen. Der Kurzpfad prüft die vorgesehenen
Enden benachbarter Segmente und den Ringschluss. Er verwendet den
vorhandenen Orientierungsfilter mit nach aussen gerundeten
Intervallen. Bei einem unentschiedenen Vorzeichen, kollinearen
Segmenten, Bögen und anderen Paaren entscheidet weiterhin der genaue
Schnittkern. Der Abbruchpunkt vor dem Paar bleibt erhalten.
Der vollständige Ringschluss prüft die gelieferten Z-Ordinaten
weiterhin vor dem Selbstschnitt.
Der Eingriff liegt in der Selbstschnittprüfung. Gemeinsame
Ränder verschiedener Flächen werden im eigenen Coverage-Pfad mit
ihrem gemeinsamen Ursprung, nativer Randidentität, Löchern,
Toleranzen und Zeugen weiter verarbeitet.

### Getrennte Vorbereitung für Dataset-Coverage

Die Store-Zählung über alle neun Rollen trennt den Durchlauf für
den exakten Ursprung vom späteren Coverage-Durchlauf. Die Werte
je Durchlauf sind über alle Sources desselben Typs summiert.

| Workload | Source-Öffnungen Ursprung / Coverage | Gelesene Köpfe je Durchlauf | Payloads / gelieferte Bytes je Durchlauf | Neue Randindizes Aufnahme / Abschluss |
| --- | ---: | ---: | ---: | ---: |
| FFF AG vollständig, je Disk-Backend | 2 / 2 | 19’123 | 9’561 / 31’701’101 | 747 / 16’690 |
| AREA XTF 2.3 | 1 / 1 | 1’315 | 1’315 / 6’414’746 | 35 / 6’042 |
| AREA/MULTIAREA XTF 2.4 | 2 / 2 | 2’654 | 1’327 / 6’467’572 | 35 / 6’042 |
| WithoutGaps XTF 2.4 | 1 / 1 | 1’315 | 1’315 / 6’414’746 | 35 / 6’042 |
| Gebäude SO, je Disk-Backend | 0 / 0 | 0 | 0 / 0 | 65 / 0 |
| Geologie SO, je Disk-Backend | 0 / 0 | 0 | 0 / 0 | 522 / 0 |

| Workload | Adapter-Aufrufe Aufnahme / Abschluss | Selbstschnitte Aufnahme / Abschluss | `within` im Abschluss | Fragmente im Abschluss | Ortsprüfungen am Ring im Abschluss |
| --- | ---: | ---: | ---: | ---: | ---: |
| FFF AG vollständig | 9’561 / 9’561 | 10’748 / 10’748 | 13’299 | 1’260’978 | 1’292’169 |
| AREA XTF 2.3 | 1’315 / 1’315 | 1’350 / 1’350 | 9’462 | 762’521 | 762’556 |
| AREA/MULTIAREA XTF 2.4 | 1’327 / 1’327 | 1’374 / 1’374 | 9’462 | 762’521 | 762’556 |
| WithoutGaps XTF 2.4 | 1’315 / 1’315 | 1’350 / 1’350 | 9’462 | 762’521 | 762’556 |
| Gebäude SO | 112’210 / 0 | 112’285 / 0 | 0 | 0 | 0 |
| Geologie SO | 9’642 / 0 | 6’209 / 0 | 0 | 0 | 0 |

Im instrumentierten FFF-MVStore-Abschluss beanspruchen die
`within`-Aufrufe insgesamt rund 622 ms inklusive der aufgerufenen
Prädikate. Bei Native AREA 2.3, 2.4 und WithoutGaps sind es
rund 1,40 s, 1,37 s und 1,42 s. Die Zeiten verschachtelter Methoden
überlappen sich. `p53/geometry-{reads,methods,samples}/` enthält
die vollständigen Aufrufzahlen, Phasen, Bytewerte und JFR-Rohdaten.

Der Ursprung wird über die gesamte fachliche Population gebildet.
Erst der nächste Durchlauf kann jede Quelle auf diesen Ursprung
projizieren und die Flächen zusammen prüfen. Bei FFF hat je ein
Cursor keine Geometrien. Die lokalen Prüfer arbeiten am einzelnen
gelieferten Wert mit dessen Modell- und Basketkontext. Eine
Wiederverwendung vorbereiteter lokaler Geometrien über die
Aufnahme hinaus würde einen Nachweis für Projektion, Toleranz,
Vollständigkeit, XTF-Randidentität und Diagnoseherkunft erfordern.
Beide Durchläufe bleiben erhalten.

Die Eingriffsgrenzen wurden vor dem Pilot unter `p53/criteria.txt`
fixiert. `p53/pair-attribution/` enthält Befehle, Rohdaten und die
Mediane. Der mathematische Nachweis und die Gegenfälle stehen in
`p53/straight-neighbour-proof.md`.

93 JVM-Geometrietests liefen auf dem Pilotstand mit null Fehlern
und null übersprungenen Tests. Eine gezielte Gegenprobe prüft bei
kollinear zurücklaufenden Segmenten den exakten ersten Zeugen
und beide Segmentpositionen. Die eingefrorene Direktsonde misst
die komplette lokale Prüfung eines Rings je Sprachvariante
in zwei ungewerteten und acht gewerteten Paaren. Status, Befunde,
Anzahl Besuche und die Abbruchprobe stimmen überein.

| Direktprobe | Median ns pro Prüfung, P5.1 / Pilot | Zeit R [95-%-KI] | Median Bytes pro Prüfung, P5.1 / Pilot | Allokation R [95-%-KI] |
| --- | ---: | --- | ---: | --- |
| INTERLIS 2.3, 10 Kanten | 4’304 / 2’528 | 0,6080 [0,5643–0,6552] | 20’824 / 11’076 | 0,5375 [0,5288–0,5463] |
| INTERLIS 2.4, 256 Kanten | 125’830 / 78’135 | 0,6230 [0,5966–0,6506] | 605’822 / 290’539 | 0,4795 [0,4793–0,4796] |

Die vollständigen Läufe und Artefakthashes stehen in
`p53/geometry-direct/`. Die Testbefehle und ihre Ergebnisse stehen
in `p53/pilot-build.command.txt`, `p53/pilot-build.log` und
`p53/pilot-jts-test-results/`.

Die vollständigen CLI-Prozesse vergleichen die eingefrorene
P5.1-Installation mit dem Geometriepilot `5deda517`. Sie verwenden
je zwei ungewertete und acht gewertete Paare in alternierender
Reihenfolge. Alle 60 Berichte sind bytegleich mit dem Soll. Die
Stores wurden je Prozess bereinigt. Das schliesst für FFF den
erwarteten Exit 5 und die offene Regel im Bericht ein.

| Workload, MVStore | Median Zeit s, P5.1 / Pilot | Zeit R [95-%-KI] | Median Peak-RSS MiB, P5.1 / Pilot | Peak-RSS R [95-%-KI] |
| --- | ---: | --- | ---: | --- |
| Gebäude SO | 4,58 / 4,30 | 0,9431 [0,8918–0,9974] | 698,7 / 642,7 | 0,9298 [0,9047–0,9556] |
| Geologie SO | 2,40 / 2,16 | 0,9081 [0,8762–0,9412] | 389,3 / 363,0 | 0,9107 [0,8653–0,9585] |
| FFF AG vollständig | 4,67 / 4,31 | 0,9095 [0,8677–0,9533] | 874,7 / 824,5 | 0,8920 [0,7796–1,0207] |

Die drei vollständigen Workloads erreichen das P5.3-Ziel für
Laufzeit. Gebäude und Geologie erreichen es auch für Peak-RSS.
Die Zeitwerte haben die native Auflösung von 0,01 s, die daraus
berechneten Paarquotienten gehen ungerundet in das Intervall ein.
Für Gebäude liegt das obere Zeitintervall nahe bei 1. Der
RSS-Nachweis erfüllt das Pilotziel für Gebäude eigenständig.
FFF hat beim RSS ein offenes Intervall. Die Nachbaroptimierung
bleibt im Produkt. Die hier gewertete Änderung ist der lokale
Geometrieschritt gegen P5.1. Die formalen Speicherziele, die
übrigen Zellen und die Gesamtfreigabe bleiben für B gegen C offen.
Die vollständigen Rohwerte und CLI-Berichte stehen in
`p53/geometry-cli/`.
Die fünf kalibrierten P4-Direktproben für Streifen, Kamm,
gemischten Rand, Multi-Komponenten und Gap/Inseln gehören zum
offenen S5-Nachweis in P5.4.
Die zusätzliche fachliche CLI-Probe bestätigt vollständige
Berichte und Cleanup für native AREA 2.3, AREA/MULTIAREA 2.4,
WithoutGaps, die vollständige FFF-Lieferung auf File-Pool und
den Geometriebestand mit FFF-Teillieferung auf Memory.
Die Einzelreplays liegen in `p53/geometry-coverage/`.

Die getrennte Live-Heap-Probe lief in je zwei alternierenden
Paaren mit expliziter GC an den Phasengrenzen. Nach Abschluss
liegen die beiden Stichproben bei Gebäude auf P5.1 bei
52,26–53,23 MiB und auf dem Pilot bei 51,59–51,85 MiB, bei
Geologie bei 13,75–13,79 bzw. 13,73–13,74 MiB und bei FFF bei
62,35–62,56 bzw. 62,38–62,44 MiB. Nach Close liegen die Werte
je Workload im gleichen engen Bereich. Alle logischen Store-Bytes
und Einträge stimmen auf beiden Ständen überein. Die Probe erfasst
einen vollständigen Lauf und isoliert den Live-Heap vom Prozesspeak.
`p53/geometry-live/` enthält die vollständigen Phasen und für
Gebäude auch die Klassenhistogramme.

### XML-Tokenisierung und typisierter Reader

Die Direktsonde verwendet dieselben eingefrorenen Bytes je Fall und
die produktive Header-, Modell- und Planauflösung aus lokalen
Repositories. Modellvorbereitung und Headerprobe werden separat
gezählt. Vier Messfenster beginnen beim Öffnen des Inputs. Sie messen
Dateizugriff, Ereignisse über den gesicherten XML-Eingang des Produkts,
typisierte Ereignisse bis EOF sowie Reader und lokale Prüfung mit der
JTS-Engine. Je Fall liefen drei natürliche Wiederholungen pro
Messfenster. Die JFR-Replays liefen separat.

| Fall | I/O / XML / typisiert / Reader + lokal, Median CPU-ms | XML / typisiert / Reader + lokal, allokierte MiB | Provider-Tokenisierung, CPU-Stichprobe in Reader + lokal |
| --- | --- | --- | ---: |
| Skalar XTF 2.3 | 6 / 111 / 342 / 534 | 1,08 / 403,84 / 808,99 | 3 / 29 |
| Skalar XTF 2.4 | 5 / 125 / 365 / 595 | 7,50 / 496,02 / 912,82 | 6 / 38 |
| Geologie SO XTF 2.3 | 10 / 228 / 452 / 1’528 | 0,17 / 513,52 / 3’119,55 | 14 / 103 |
| Native AREA XTF 2.4 | 3 / 91 / 139 / 1’396 | 0,24 / 52,91 / 4’229,17 | 4 / 91 |
| Reale DMAV-Kleinlieferung XTF 2.4 | 0,45 / 19,43 / 27,71 / 73,40 | 0,18 / 5,01 / 34,25 | 1 / 4 |
| 30’000 Wertfehler XTF 2.3 | 7 / 130 / 387 / 621 | 1,08 / 402,42 / 911,56 | 12 / 42 |
| 30’000 Wertfehler XTF 2.4 | 5 / 145 / 398 / 645 | 7,50 / 493,75 / 1’010,52 | 7 / 42 |

Das getrennte XML-Fenster umfasst mehr als die Tokenisierung des
Providers. Dazu gehören die XML-Eingangssicherung, Namespace- und
Textzugriffe sowie die Verarbeitung der Ereignisse in der Sonde.
Die JFR-Auswertung ordnet jeden Stapel genau einer Stelle zu. Sie
unterscheidet Dateizugriff, Tokenisierung, QName und Namespaces,
Modellslots, Lexeme und Dezimalzahlen, Geometrieaufbau,
Transferprotokoll und lokale Validierung. Die gewichteten
Allokationssamples streuen. Die exakten Threadbytes stammen aus den
natürlichen Messfenstern.

In den ersten Stichproben lag der Tokenisierungsanteil bei
den gültigen Skalaren 2.3 und 2.4 bei 10,3 % und 15,8 %, beim
beschädigten 2.3-Bestand bei 28,6 %. Je drei neue JFR-Replays
mit nachgewiesenem 2-ms-Intervall ergaben für die reine
Provider-Tokenisierung 106/442 (24,0 %) für die gültigen Skalare 2.3,
101/493 (20,5 %) für die gültigen Skalare 2.4 und 123/511 (24,1 %)
für die häufig beschädigten Skalare 2.3. Die vollständigen Reports
sind unverändert. Mit der höheren Auflösung liegt der Anteil
in diesen Skalarfällen bei oder über dem 20-%-Richtwert.
Bei XTF 2.4 liegt er knapp darüber. Bei unverändertem übrigen Aufwand
müsste allein die Tokenisierungszeit um etwa 42 bis 49 % sinken,
damit Reader plus lokale Prüfung 10 % Zeit einspart.
`p53/parser-jfr-2ms/` enthält die Rohaufnahmen und die effektiven
JFR-Einstellungen.

Alle fünf gültigen Proben schliessen fachlich ohne Verletzung ab.
Beide häufig beschädigten Bestände erreichen EOF nach je 60’036
Objekten und drei Baskets. Sie liefern je 30’000 Wertbefunde und
16 positionsgenaue Beispiele mit identischem Bericht über die
Wiederholungen. Die drei Lesevarianten lassen den geliehenen
Eingabestream dem Host. Der separate Negativtest bestätigt in
beiden XTF-Eingängen die Ablehnung einer DOCTYPE-Deklaration mit
externem `SYSTEM`-Ziel. Die Secure-Factory-Konfiguration schaltet
zusätzlich externe Entities ab und setzt einen ablehnenden Resolver.
Der Aufruf und sein Resultat stehen in `p53/parser-security.command.txt`
und `p53/parser-security.log`.

Die reale DMAV-Lieferung enthält acht Objekte in 430’937 Bytes.
Der erste Offline-Preflight stoppte wegen der fehlenden lokalen
Modellclosure. Mit den bereits vorhandenen Standardimporten lief
derselbe unveränderte Transfer vollständig und planidentisch durch
alle Messfenster. Alle Eingabe- und Modellhashes, Befehle und
JFR-Daten liegen unter `p53/parser-runs-v2/` und
`p53/parser-real-24/`.
Die erste Parser-Serie hält die damals ausgeführten Quellstände
in `sources-that-ran/` fest. Das geprüfte Manifest
`parser-runs-v2/replay-artifacts-and-inputs.sha256` verweist auf
diese Archivpfade. Das ursprüngliche Laufmanifest bleibt erhalten.

Untersucht wurde genau eine Alternative, Woodstox 7.3.0 mit
StAX2 4.3.1. Das Apache-2.0-Modul `com.ctc.wstx` liefert eine
`XMLInputFactory` und benötigt `org.codehaus.stax2`. Beide
Maven-Central-Artefakte enthalten JPMS-Deskriptoren. Woodstox
unterstützt `ACCESS_EXTERNAL_DTD` sowie eigene Tiefen-, Attribut-
und Textgrenzen. Die Property-Registrierung unterstützt die von
beiden XTF-Eingängen zwingend gesetzten `jdk.xml.*`-Grenzen nicht.
Für die im XTF-2.3-Parser wirksame Grenze von 1’024 Einheiten je
XML-Name bietet Woodstox an der Tokenisierungsgrenze keinen
gleichen Mechanismus. Der Namensscanner kann seine Puffer bereits
vor der nachgelagerten QName-Prüfung vergrössern.
[Woodstox-Property-Registrierung](https://github.com/FasterXML/woodstox/blob/b6ba67dee8ab4be808eaf0081264d91d752b8399/src/main/java/com/ctc/wstx/api/ReaderConfig.java#L275-L379),
[Property-Verarbeitung](https://github.com/FasterXML/woodstox/blob/b6ba67dee8ab4be808eaf0081264d91d752b8399/src/main/java/com/ctc/wstx/api/CommonConfig.java#L150-L167),
[Namensscanner](https://github.com/FasterXML/woodstox/blob/b6ba67dee8ab4be808eaf0081264d91d752b8399/src/main/java/com/ctc/wstx/sr/StreamScanner.java#L1843-L1872).

Woodstox liefert über StAX `getLocation()` den Anfang des
aktuellen Events. Der eingefrorene XTF-Befund verwendet die
Cursorposition nach dem Endtag. Die Gegenprobe ergibt in Zeile
19 für die beiden Syntaxvarianten Spalte 54 beziehungsweise 42
nach `</sample>`. Die Endtags beginnen in Spalte 45 und 33.
Die Reader übernehmen die Position an dieser Stelle direkt.
Ein Providerwechsel würde eine zweite Behandlung der Fehlerorte
und einen zusätzlichen Parsermechanismus für die Namensgrenze
erfordern. Daher bleibt der JDK-StAX-Provider im Produkt.
Die Quellenprüfung ergab bereits einen Vertragskonflikt. Ein
Woodstox-Lauf unter Java 25 oder ein Laufzeitvorteil wird nicht
beansprucht.
[Woodstox-Positionsvertrag](https://github.com/FasterXML/woodstox/blob/b6ba67dee8ab4be808eaf0081264d91d752b8399/src/main/java/com/ctc/wstx/sr/BasicStreamReader.java#L1658-L1687),
[Woodstox-Moduldeskriptor](https://github.com/FasterXML/woodstox/blob/b6ba67dee8ab4be808eaf0081264d91d752b8399/src/moditect/module-info.java#L8-L30).
`p53/woodstox-source-check.md` enthält die vollständigen
Artefakthashes und die zugehörigen Quellenbelege.
