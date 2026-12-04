# Performanceanalyse des Compilerpfads

Ausgangspunkt ist `550a7bd02a96b908ad738fcb39b9cd68fe53c7ff`, der zu
Beginn geprüfte Stand von `origin/main`. Die Referenz ili2c 5.6.8 stammt
aus [`e6f7ab6`](https://github.com/claeis/ili2c/commit/e6f7ab6dd5cdba29afc9b24866ecb98c057d82b2).
Die SHA-256 des Referenz-JARs lautet
`db7ae9eaef3dda2d6b6a2dcbb33144d58f8cfd5989beee8fe1e55d8f1b0b9f42`.


B1 bleibt bereits mit einer einzigen Quelle deutlich langsamer.
Der reine Wechsel vom Modulpfad auf den Classpath erklärt nur einen
kleinen Teil des Abstands. Bei ARP fallen zusätzlich der warme
Repository-Pfad, Parser und eigene Syntaxrepräsentation sowie die
nachgelagerte Bindung ins Gewicht. Der Bericht weist gemessene
Zeitfenster und die Grenzen des Vergleichs mit ili2c einzeln aus.

## Baseline

Gemessen am 3. Dezember 2026 auf einem MacBook Air M1 mit acht Kernen,
16 GiB RAM, macOS 15.8.1 (24H32), Netzbetrieb, Temurin 25.0.3+9 ARM64
und Python 3.9.6. Beide Programme laufen mit dem gleichen JDK und
Standardoptionen. Die installierte Gradle-Distribution war vor dem
ersten Prozess fertig. Die Tabelle verwendet die dritte Messreihe
`baseline-quiet/` mit allen Fällen und derselben Distribution. Während
dieser Reihe liefen keine Builds oder Reviews. Die Laststichproben
zeigen zeitweise Spotlight, macOS-Medienanalyse, Browser und Docker.
Die Messung auf dem laufenden Desktop bietet daher keine vollständige
Lastisolation. Alle Reihen und Stichproben bleiben verfügbar.

Die [Modellauflösungs-Benchmarks](compiler-model-resolution-performance.md)
definieren die Fälle und Cache-Inhalte. Jeder Fall rotiert die Compiler
innerhalb von drei vorbereitenden und zehn gemessenen Prozessen pro
Compiler. Ausgaben gehen in Dateien. Die Wall-Clock misst den ganzen
Aufruf via Python. `/usr/bin/time -l -p` liefert User- und Systemzeit
sowie Peak-RSS. Die ganze Prozesszeit umfasst JVM-Start, Klassenarbeit,
CLI und Compilerarbeit. Der lokale HTTP-Server kontrolliert Requests.
Die beiden Cacheformate enthalten hashgeprüfte gleiche Eingaben. B7
leert den Compiler-Cache. Der Betriebssystem-Dateicache läuft regulär
weiter. Gemessene warme Läufe hatten keine Requests. B7 beschaffte Index und beide Modelle.
Der Prio-1-Stand liefert in B4, B4v und B5 Exit 1 und jeweils die
gleichen sieben `ILI-SEM-0010`-Namensraumdiagnosen. Ili2c akzeptiert
die Closure mit Exit 0. Das Sternchen markiert diese Fälle. Der Faktor
vergleicht hier zwei unterschiedliche fachliche Ausgänge. B1–B3 und
B6–B7 liefern beidseits Exit 0. Modellpin, Offline und Lock-Replay liefern Exit 0.

Zeit in ms als Median [Minimum, Maximum, p90 nach Nearest Rank]. CPU ist der
Median aus User plus System. RSS ist das höchste Peak-RSS in MiB.

| Fall | ili2c | interlis-compiler | Faktor | CPU ili2c / neu | RSS ili2c / neu |
|---|---:|---:|---:|---:|---:|
| B1 | 118 [116, 123, 118] | 268 [255, 293, 289] | 2.28 | 200 / 520 | 55.5 / 103.6 |
| B2 | 122 [118, 168, 124] | 301 [291, 697, 311] | 2.47 | 210 / 605 | 55.9 / 111.0 |
| B3 | 135 [133, 148, 139] | 316 [308, 333, 325] | 2.34 | 245 / 640 | 60.5 / 113.4 |
| B4 \* | 1022 [1013, 1150, 1075] | 864 [847, 992, 919] | 0.85 | 2535 / 2825 | 181.0 / 301.2 |
| B4v \* | 1026 [1010, 1148, 1112] | 870 [843, 1361, 1104] | 0.85 | 2530 / 2840 | 182.2 / 300.8 |
| B5 \* | 292 [282, 339, 335] | 774 [724, 867, 825] | 2.65 | 970 / 2490 | 129.0 / 217.4 |
| B6 | 854 [835, 892, 864] | 375 [362, 408, 395] | 0.44 | 2050 / 940 | 212.4 / 135.9 |
| B7 | 151 [148, 161, 159] | 420 [411, 451, 436] | 2.79 | 275 / 940 | 69.5 / 152.8 |
| pin | | 312 [306, 338, 325] | | 635 | 113.9 |
| offline | | 315 [304, 358, 336] | | 640 | 113.6 |
| replay | | 308 [305, 319, 316] | | 620 | 113.7 |

Die erste Reihe streute besonders in B3, B4 und B5. Dort lagen die
Mediane (ili2c / interlis-compiler) bei 171 / 380, 1305 / 1126 und
350 / 996 ms. Eine gezielte Zwischenreihe ergab 137 / 323, 1075 / 904
und 285 / 750 ms. Die vollständige dritte Reihe wiederholt auch B4v.
Bei B4v überlappen die beobachteten Bereiche. Der Medianabstand
quantifiziert deshalb keinen stabilen Vorteil im ausführlichen Modus.

### Baseline reproduzieren

Aus der Repositorywurzel mit den bereits vorbereiteten ARP-Quellen und
beiden Caches aus der Prio-1-Anleitung ausführen. Die ARP-Wurzel hat
SHA-256 `ca064853cfb332295094b4c110fd33ed0cd7182a299e7f1d7f995c453fff702c`.
Die temporäre Kopie
ändert nur die ARP-Exit-Erwartung für den Parameter `--baseline`,
der im Original auf den Stand vor Prio 1 zeigt.

```sh
export JAVA_HOME="$HOME/.sdkman/candidates/java/25.0.3-tem"
./gradlew :interlis-compiler-cli:installDist
study=build/compiler-performance-analysis
mkdir -p "$study"
cp -R interlis-compiler-cli/build/install/interlis-compiler "$study/baseline-dist"
sed 's/expected = 4 if compiler == "baseline" and case != "B5" else 1/expected = 1/' \
  tools/verification/model-resolution-benchmark.py > "$study/model-resolution-benchmark.py"
python3 "$study/model-resolution-benchmark.py" \
  --java "$JAVA_HOME/bin/java" --reference "$HOME/apps/ili2c-5.6.8/ili2c.jar" \
  --baseline "$study/baseline-dist/bin/interlis-compiler" \
  --arp build/model-resolution-benchmark/arp-source \
  --arp-modern "$HOME/.interlis-cache" --arp-reference "$HOME/.ilicache" \
  --out "$study/baseline"
```

Für die Zwischenreihe `--out "$study/baseline-repeat" --cases B3 B4 B5`
verwenden. Für die dritte Reihe `--out "$study/baseline-quiet"` und
die vollständige Fallauswahl verwenden. Der lokale Aufruf lief ohne
`PROBE_MODE` über `run-matrix.sh` und protokolliert zusätzlich dieselbe
Kommandozeile als `actualCommand` ausserhalb des Zeitfensters.
Die Verzeichnisse enthalten `runs.jsonl`,
Cachekopien und die Prozessausgaben. `baseline-dist.sha256` enthält
die Prüfsummen der gesamten Ausgangsdistribution. `provenance.txt`
hält die ARP- und Referenz-Prüfsummen sowie den Commitstempel im
gebauten CLI-JAR fest.

OpenCode 2.0.28 prüfte die Baseline mit `deepseek/deepseek-flash`
über den direkten DeepSeek-Provider. Beide Prüfungen rechneten die
B4-Mediane und das p90 aus den Einzelwerten der Zwischenreihe nach.
Der fokussierte Review akzeptierte Guard, Rotation und HTTP-Kontrolle.
Das ausführliche Review verlangte zusätzlich eine zusammenhängende
Reihe und eine genauere Dokumentation von Wrapper, ARP-Status und
Last. Die dritte Reihe und die oben genannten Nachweise beantworten
diese Befunde. Eine dauerhafte Parametrisierung des Skripts würde
für diesen Auftrag eine zusätzliche Änderung ohne Produktbedarf
einführen. Die lokale Kopie enthält ausschliesslich die geprüfte
Korrektur der alten Exit-Erwartung.
Der erneute fokussierte Review bestätigte die dritte Reihe sowie die
B4-, B4v- und B5-Werte, die ARP-Markierung und die Lastgrenze. Die
vollständigen Reviewprotokolle liegen lokal unter
`build/compiler-performance-analysis/review-baseline*.jsonl`.

## Messgrenzen der Detailanalyse

Zeitfenster mit temporären Marken verwenden `System.nanoTime()` und
den CPU-/Allokationszähler des Main-Threads aus `ThreadMXBean`. Die
Zeitmarken schreiben erst beim Prozessende. Die markierte Distribution
benötigt zusätzlich die JDK-Managementmodule für die Zähler. Die zweite ili2c-Kopie
überschreibt ausschliesslich die für die Marken neu kompilierte Klasse
`ch.interlis.ili2c.Main` auf dem Classpath vor dem Referenz-JAR. Die
Parser und das Metamodell bleiben aus dem Referenz-JAR. Diese Serie und
die JVM-Diagnoseserie dienen der Zuschreibung. Die ursprünglichen
Wall-Clock-Zahlen stammen aus den uninstrumentierten Distributionen.
Wall-Clock beinhaltet Wartezeit und Planung durch das Betriebssystem.
Parallele JIT-Compiler und GC-Threads tragen zur Prozess-CPU bei. Ihre
Zeiten oder inklusive Stackstichproben lassen sich nicht auf die
Main-Thread-Wall-Clock addieren.

Für die Phasentabelle werden verschachtelte Fenster pro Lauf abgezogen.
Die Tabelle enthält die gerundeten Mediane dieser Fenster. Eine
Restsumme aus gerundeten Tabellenmedianen hat wegen der unterschiedlichen
Reihenpositionen nur Näherungswert. Bei B3 ergeben die gerundeten
Teilmediane 319 ms gegenüber 324 ms Prozessmedian. Die 5 ms sind
eine Differenz der Aggregation. Bei B5 summieren sich die in der
Parse-Tabelle gezeigten Teilmediane auf 163,8 ms. Die arithmetische
Differenz zum Gesamtmedian von 173,5 ms beträgt 9,7 ms. Der separat
ermittelte Median der tatsächlichen Restzeiten beträgt 7,7 ms.
Es handelt sich um zwei unterschiedlich gebildete Kennzahlen.

## Prozessstart und CLI

Die B1-Startgegenprobe rotiert fünf frische Prozesse mit je drei
vorbereitenden und zehn gemessenen Läufen. Die beiden direkten
interlis-compiler-Starts verwenden die identischen sieben JARs in
Launcherreihenfolge, dieselbe Main-Klasse und dieselben CLI-Argumente.

| B1-Start | Median [Min, Max, p90] ms | CPU ms |
|---|---:|---:|
| Installierter Launcher | 251 [245, 296, 263] | 500 |
| Direkter Modulstart | 245 [238, 293, 267] | 505 |
| Direkter Classpath-Start | 231 [227, 241, 236] | 440 |
| ili2c, `-jar` | 116 [113, 118, 117] | 200 |
| Leere `main`-Methode | 26 [26, 28, 26] | 20 |

In dieser Reihe liegen rund 5 ms zwischen Skript und direktem
Modulstart und rund 14 ms zwischen direktem Modul- und Classpath-Start.
Der gesamte Abstand zwischen installiertem Start und ili2c beträgt
rund 134 ms. Direkt auf dem Classpath bleiben rund 115 ms davon.
Die Modulinitialisierung im JVM-Log ist ein anderes Fenster. Sie
beinhaltet bei B1 rund 44 ms von 58 ms `Create VM` gegenüber knapp
2 von 15 ms bei ili2c. Die Differenz von 43 ms zwischen den JVM-Fenstern ist grösser
als der gemessene Effekt des Launcherwechsels. Auch die
engeren direkten Startvergleiche sind an diese Distribution, dieses
JDK und diese Maschine gebunden.

| Fall | Create VM neu / ili2c ms | Klassenladeereignisse | Initialisierungsereignisse | Young-GCs |
|---|---:|---:|---:|---:|
| B1 | 58 / 15 | 2510 / 1369 | 1973 / 1068 | 0 / 0 |
| B3 | 55 / 15 | 3044 / 1581 | 2422 / 1228 | 0 / 0 |
| B5 | 55 / 15 | 3663 / 1608 | 3085 / 1279 | 1 / 1 |

Für B1 stammen rund 288 Ladeereignisse aus dem Compiler-JAR, 146 aus
dem Modell-JAR und 130 aus der ANTLR-Laufzeit. Hinzu kommen JDK-Klassen
und zur Laufzeit erzeugte Klassen, unter anderem für Lambda-Ausdrücke
von `GraphBuilder` und `SemanticGraph`. Die Zahlen bezeichnen
Logereignisse. `class+init` erfasst auch Klassen ohne Initialisierer
und liefert keine Dauer pro Klasse. Die explizite Initialisierung des
Diagnosekatalogs dauerte rund 1,6 ms und allokierte 0,21 MiB auf dem
Main-Thread. Der Katalog ist Java-Code. Klasseninitialisierung,
Meldungsformatierung und das Lesen der Versionsressource bei
`--verbose` sind verschiedene Pfade.

Die erste Konstruktion des erzeugten ANTLR-Parsers ist in B1 ein
Zeitfenster von rund 16 ms und 4,2 MiB Main-Thread-Allokation. Es
enthält das Laden des Parsers und die statische Initialisierung des
generierten ATN. Die Regelausführung im Parser für das kleine Modell
beansprucht danach rund 1 ms einschliesslich der Restarbeiten im
Parserfenster. Beim Lexer enthält das Setup von rund 12 ms unter
anderem Offsetmap, CharStream, Lexerklassen und ATN-Initialisierung.
Das anschliessende Lexen einschliesslich Header und Tokenstream
benötigt rund 4 ms. Diese Zeitmarken messen die genannten
Aufrufgrenzen. Die exklusive Dauer einzelner Initialisierer bleibt
offen.

`Main` erzeugt den CLI-Host samt Streams und Compilerdiensten.
`DefaultCompilerCli.run` baut Kontext und Lifecycle auf, verarbeitet
Argumente und entscheidet die Ausgabeoptionen. Diese Arbeit samt
`ConfigurationLoader` und `OutputPlanner` dauert bei B1 rund 27 ms
gegenüber 15 ms für CLI und Konfigurationsaufbau bis `runCompiler`
bei ili2c. Hinzu kommen beim modernen Host 5 ms für die explizite
Dateiaufnahme und 30 ms für Engine und initialen Workspace. Das
Workspace-Fenster umfasst auch Konfiguration, Anwendung des
Initialbatches und die Verknüpfung der Wurzeln. Es ist keine
Einzelmessung der Workspace-Konstruktion. B1 erzeugt keine HTTP-
Repositorydienste im Beschaffungspfad. Der Katalog, Lexer und Parser
sind teils erst im anschliessenden Capture fällig.

### Direkte Java-API

Das externe Messprogramm verwendet die identischen Quelldateien der Benchmark-Closure. Es bereitet
die modernen Importbindungen in einem separaten JVM-Prozess mit dem
vorhandenen Workspace vor und übergibt in jedem gemessenen Prozess den
fertig aufgelösten `SourceSet` ohne Syntax- oder Analysereuse. Es lädt
die unveränderten Texte vor dem inneren Zeitfenster und kompiliert
über `CompilerEngine.compile` mit dem Gate. Die ili2c-Probe ruft
`Ili2c.runCompiler` ohne erneute Modellsuche und ohne Ausgabeformat
auf. Ili2c liest die exakt gleichen Dateien während des
Compileraufrufs. B1 umfasst eine, B3 drei und B5 fünf Quelldateien.
Die moderne innerliegende Zeit schliesst `SourceText` samt
Initialisierung des Quellfingerprints aus. Der moderne B5-Aufruf
prüft die sieben Namensraumdiagnosen und den
Rejection-Status. Ili2c liefert ein Metamodell mit der ARP-Wurzel.
Die inhaltliche Differenz des ARP-Ergebnisses gilt auch hier.

| Fall | Frischer API-Prozess neu / ili2c ms | Innerer erster Compile neu / ili2c ms | #2–10 aus drei frischen JVMs ms | Letzte 20 neu / ili2c ms |
|---|---:|---:|---:|---:|
| B1 | 217 / 119 | 151 / 82 | 2,1–2,3 / 0,5–1,3 | 0,49–0,54 / 0,28–0,29 |
| B3 | 227 / 120 | 160 / 84 | 2,8–3,1 / 1,0–1,2 | 0,77–0,79 / 0,42–0,45 |
| B5 | 475 / 152 | 392 / 115 | 37,5–40,3 / 11,1–11,6 | 19,8–20,5 / 4,9–5,4 |

Für die Wiederholung gab es drei JVMs pro Fall und Compiler. Jede
führte 100 Aufrufe aus, bei B5 40. Dargestellt sind die Bereiche der
JVM-Mediane. Verwendet wurde pro JVM derselbe aufgelöste Input mit
jeweils neuer fachlicher Analyse. Der Rückgang nach dem ersten
Aufruf umfasst statische Initialisierung, Initialisierung von
ANTLR-Entscheidungsautomaten, JVM-Aufwärmung und JIT. Die weitere
Abnahme zwischen den frühen und späten Wiederholungen belegt
fortgesetzte Aufwärmung. Der Versuchsaufbau trennt diese Einflüsse
untereinander nicht vollständig. Bei B5 bleibt der warme Abstand
zwischen rund 20 ms und 5 ms. Einmalige Initialisierung ist daher
eine unvollständige Erklärung. Die warmen Wiederholungen
wurden als ganzer Compileaufruf gemessen. Ihre verbleibende
Differenz ist keiner einzelnen Compilerphase zugeordnet.

Im direkten Classpath-Vergleich von B1 liegen zwischen der vollen CLI
und dem direkten neuen API-Prozess rund 14 ms. Dieser Nettowert
bilanziert entfallene Hostarbeit und die in die API verschobene
Syntax- und Quellenarbeit. Die 30 ms Workspace-Initialisierung und
die Parserkosten darf man deshalb nicht vom Nettoeffekt abziehen oder
ihm zuschlagen. In B3 und B5 entfallen zusätzlich Beschaffung, Cache,
Index und Lock. Die Phasenmarken erlauben die engere Zuordnung.

## Quantitative Zuordnung

Die Zellen zeigen interlis-compiler / ili2c in ms. Auflösung und die
Zeit ausserhalb der Main-Marken sind Mediane von Differenzen, die
pro Prozess gebildet wurden. B5 vergleicht unterschiedliche
fachliche Ausgänge. Sein Prozessabstand erlaubt keine Aussage
über den Aufwand identischer Sprachprüfungen. Ein leeres Feld
bedeutet, dass die Referenz diese Grenze nicht separat misst. Der
ili2c-Parser enthält die Aktionen für Typen, Namen und direkte
Metamodellerzeugung. Das Metamodell-Setup vor den Datei- und
Parserfenstern wird separat ausgewiesen. Ein direkter Vergleich der
Parserzeile mit ili2c wäre deshalb irreführend.

| Zeitfenster | B1 | B3 | B5 \* | Methode |
|---|---:|---:|---:|---|
| Vor und nach den erfassten Fenstern | 82 / 53 | 82 / 53 | 88 / 56 | Prozesszeit abzüglich erfasster Main-Fenster, inklusive JVM-Start |
| CLI und Konfiguration | 27 / 15 | 25 / 15 | 27 / 16 | Bis zum Konfigurationsende bzw. bis `runCompiler` |
| Wurzeldatei, Engine und Workspace | 35 / | 34 / | 37 / | Hostdatei und Workspacesetup |
| Modellauflösung und Beschaffung | 13 / 12 | 74 / 29 | 272 / 136 | Capture und Repositoryhost nach Abzug des vollständigen Parsens |
| Lexer und Setup | 16 / | 16 / | 31 / | Stream, Offsetmap, Lexer, Header und Tokens |
| Parser, bei ili2c mit eingebetteter Semantik | 17 / 14 | 17 / 14 | 84 / 56 | Parseraufbau und Hauptregel |
| Eigene Syntaxrepräsentation | 5 / | 6 / | 48 / | Knotenaufbau, Metadaten, Tokens, Trivia und Snapshot |
| Metamodell und Builtins in ili2c | / 38 | / 37 | / 45 | `TransferDescription` und Runtime-Parameter bis Dateischleife |
| Deklarationen, Closure und Binder | 44 / | 43 / | 161 / | Deklarationsindex, Bindevorbereitung und Graph |
| Quellprüfung, Syntax-Reuse und Laufidentität | 4 / | 4 / | 4 / | Engine-Verifikation, SyntaxBatch-Treffer, Compilerfingerprint |
| Analyse, Gate und Ausgabe | 8 / 0,2 | 7 / 0,2 | 13 / 0,3 | Analyseaufbereitung, Gate, Darstellung, Flush bzw. ili2c-Abschluss |
| Übriges in Main und Parserfenstern | 12 / 1 | 11 / 1 | 17 / 2 | Rest in Main und Parse sowie übrige ili2c-Dateiarbeit |
| Prozessmedian der Phasenserie | 265 / 132 | 324 / 153 | 794 / 310 | Instrumentierte Compilerprozesse |
| Abstand in der uninstrumentierten Baseline | +150 | +181 | +481 | Eigene komplette Vergleichsreihe |

Der verbleibende Anteil ausserhalb der Marken ist für B1 etwa
82 / 53 ms. Die separat protokollierte `Create VM`-Zeit von 58 / 15 ms
liegt innerhalb eines solchen Fensters, wurde aber in anderen
Prozessen erhoben. Subtraktionen zwischen den Serien ergeben
keine verlässliche exklusive Zeit für Klasseninitialisierung oder
Shutdown. Insbesondere verschieben die Messmarken durch ihre eigene
Initialisierung Zeit vor die erste Marke. Die separat kalibrierte
interlis-compiler-Phasenreihe liegt bei B1, B3 und B5 rund 11, 7
und 43 ms über der jeweils uninstrumentierten Kontrollspur.

B1 hat bereits genau einen Parse und keine Modellbeschaffung.
Sein Abstand bleibt bei direkter API sichtbar. Fixkosten sind
Java- und Modulstart, erste Initialisierung von Compilerteilen,
das CLI-/Workspacesetup und Lexer-/Parseraufbau. B3 erhöht beim
modernen Compiler hauptsächlich die Hostarbeit. B5 kombiniert
rund 136 ms zusätzliche Modellauflösung gegenüber ili2c mit deutlich
mehr Parser-, Syntax- und Bindearbeit. Die Start- und API-Gegenproben zeigen, dass ein Abstand auch in
den jeweiligen Varianten bestehen bleibt. Die Granularität der
Referenz und die sieben abweichenden ARP-Diagnosen begrenzen die
exklusive Zuschreibung an eine einzelne semantische Regel.

### Lexer, Parse Tree und eigene Syntax

`AntlrSyntaxService` erstellt pro Quelle einen `AntlrOffsetMap` und
einen `CharStream`. `detectHeader` bezieht die ersten sichtbaren
Tokens und `fill` liest den Rest vor der Parser-Hauptregel.
`SyntaxTreeBuilder` wandelt den Parse Tree in revisionsgebundene
Deklarationen, Typen und Ausdrücke um. Die Bytes und Zeichenpositionen
der Lexer-Eingabe sind von den UTF-16-Quellbereichen des öffentlichen
Modells zu unterscheiden. Fehler- und Budgetpfade benutzen dieselben
genauen Quellbereiche. `SyntaxBatch` prüft Herkunft, Quellgleichheit,
Parseprofil, Nutzungsangaben und Coverage und belastet auch
wiederverwendete Syntax mit ihrem Token- und Knotenbedarf.

| Main-Thread-Phase | B1 ms / MiB | B5 ms / MiB |
|---|---:|---:|
| Lexer-Setup, Offsetmap und Stream | 12,4 / 2,36 | 16,3 / 2,52 |
| Header und Lexen | 3,6 / 0,51 | 15,0 / 4,66 |
| Parser mit Parse Tree | 16,9 / 4,35 | 84,1 / 25,97 |
| `SyntaxTreeBuilder` | 3,8 / 0,78 | 38,0 / 5,68 |
| `SourceAnnotations.read` | 0,4 / 0,10 | 4,2 / 0,61 |
| Token- und Triviapublikation | 0,5 / 0,11 | 4,5 / 1,57 |
| Syntaxfingerprint | 0,5 / 0,05 | 0,8 / 0,06 |
| Snapshot-Konstruktion | 0,1 / 0,02 | 0,9 / 0,15 |
| Vollständiges Parsefenster | 41,8 / 8,96 | 173,5 / 42,20 |

B1 erzeugt 14 ANTLR-Tokens einschliesslich EOF, 14 publizierte
Tokens, zwei eigene Knoten und elf Triviaspannen. B5 erzeugt
über fünf Dateien 3 232 Tokens, 816 eigene Knoten, 1 851
Triviaspannen und 30 Metadatenpositionen. Die Parse-Tree-
Allokationen sind mit der ANTLR-Regelausführung im Parserfenster
enthalten. `DiagnosticCollector`, Profilprüfung, Versionsdiagnosen,
Coverage und einige Übergänge liegen zum Teil in der Setup-Zeile
und zum Teil im gemessenen Parse-Rest. Aus diesem Rest sind die
einzelnen Kosten für gültige Eingaben nicht zuverlässig isoliert.

`STRICT` erzeugt dieselben öffentlichen Syntaxdaten wie `EDITOR`.
Token- und Triviasichten sind Vertragsdaten in `SyntaxSnapshot`.
LSP verwendet sie unter anderem für semantische Hervorhebung und
Folding. Der Formatter prüft Token- und Metadatentreue. Der
Compiler selbst verwendet Tokens für Namensbereiche und
Budgetbelastung. Metadaten fliessen in Deklarationen,
Dokumentation und Optionen des gebundenen Modells ein. Die
vollständige `trivia()`-Liste wird im B1-/B5-Check von keiner
fachlichen Prüfung gelesen. Sie bleibt ein öffentlicher
Snapshotbestandteil. Die eigene Syntax ist für den nachgelagerten
Binder nötig. Innerhalb der Repräsentation sind doppelte
Tokenmaterialisierung und wiederholte Offsets über einzelne
Durchläufe Kandidaten für einen gezielten Beleg. Ein Wechsel des
Syntaxvertrags ist für den kleinen gemessenen Triviaanteil
schwer zu rechtfertigen.

Ili2c 5.6.8 verwendet einen ANTLR-2-Tokenstrom. Der Lexer und
`TokenStreamHiddenTokenFilter` erhalten insbesondere
Dokumentations- und Metawerte. Grammatikaktionen erzeugen und prüfen
direkt Klassen, Attribute und weitere Metamodellobjekte.
Beispiele sind `interlisDescription`, `modelDef` und `classDef`.
Es gibt hier keinen zweiten Traversal in eine revisionsgebundene
Syntaxrepräsentation. Lexer, Parser und Semantik wurden bei ili2c
nur gemeinsam gemessen. [ANTLR-2-Grammatik von ili2c 5.6.8](https://github.com/claeis/ili2c/blob/e6f7ab6dd5cdba29afc9b24866ecb98c057d82b2/ili2c-core/src/main/antlr/ch/interlis/ili2c/parser/interlis23.g)

### Semantik und Infrastruktur

Die CLI parst in B1, B3 und B5 genau 1, 3 bzw. 5 Dateien. In der
CLI-Instrumentierung wurden 1, 7 und 11 Syntax-Reuse-Treffer
beobachtet, einschliesslich der Zwischen-Captures. Der Engine-Parseabschnitt
mit Wiederverwendung kostet jeweils weniger als 0,5 ms. Der
vollständige Parser ist in diesem Abschnitt nie aufgerufen.
`CompilationRun` verifiziert `SourceSet`, importiert Diagnosen,
indiziert Deklarationen und baut `ModelIndex`, Wurzeln und gebundene
Import-Closure. Der Resolver verwendet vorher bereits einen
`SourceInventory`. Die beiden Indizes halten verschiedene Daten und
die Bindung muss ihr Eingabeversprechen an der tatsächlichen Syntax
prüfen. Eine blinde Übernahme des Resolver-Fingerprints wäre fachlich
falsch.

Bei B5 entfallen etwa 35 ms auf Deklarationsindex und Closure,
28 ms auf den Aufbau der Binder, 60 ms auf Deklarations-, Namens-
und Typbindung, 22 ms auf nachgelagerte fachliche Prüfungen und
12 ms auf Builtin-Abschluss und Graph-Freeze. Die letzten drei
Abschnitte liegen innerhalb von `GraphBuilder.build` und allokieren
zusammen rund 18 MiB. Der Deklarationsindex allokiert weitere
4,2 MiB, die Bindevorbereitung mit Syntax-Coverage 6,4 MiB.
`SemanticGraph` baut ID- und Namensindizes, prüft Konsistenz und
friert Reihenfolgen ein. Der Snapshotbau einschliesslich Diagnostik
und Coverage liegt bei B5 bei rund 4 ms. Das Gate veröffentlicht
kein Schema für ARP. In B1 und B3 enthält das Gatefenster (je
rund 4 ms) die Schemaerzeugung für eine gültige Closure.

Bei einer leeren früheren Analyse verzichtet `DeclarationIndexer`
auf die Vorbereitung alter Anker. `reuseUnambiguous` zählt dennoch
Anker, prüft Besitzerketten und schreibt Deklarationen samt vier
Indizes nochmals, obwohl sich keine ID ändert. Beim Einfrieren
gibt es weitere Kopien privat aufgebauter Maps
(`IndexedDeclarations`, `SemanticGraph`). Die beobachteten
Kopien müssen vom unveränderlichen öffentlichen Snapshot
unterschieden werden. Die CLI ruft `acceptAnalysis` für den
Einmallauf nie auf und baut keine akzeptierte Analysehistorie.
Die lokale Workspace-Lebensdauer erlaubt noch keine Aussage
darüber, welche Indizes ohne Vertragsfolgen entfallen können.

### Repository, Cache und Fingerprints

B3 verwendet zwei Workspace-Captures und drei Iterationen im
Repositorylauf. Fünf Inventar-/Resolverdurchläufe insgesamt halten
die wechselnden Quellenstände fest. Die zwei Capture-Resolverfenster
beanspruchen zusammen rund 12 ms. Die drei enger gemessenen
`SourceInventory`- und Resolverfenster im Repository summieren sich
auf rund 3 ms. Bei B5 sind es zwei Captures und fünf
Repository-Iterationen mit rund 10 bzw. 4 ms. Das wiederholte
Resolver-Scannen ist für diese Fälle klein gegenüber dem
Laden und Auswerten des Repositorys.

| Gemessene Bestandteile | B3 Aufrufe / ms | B5 Aufrufe / ms |
|---|---:|---:|
| Cachebelege lesen und interpretieren | 3 / 16,4 | 7 / 21,3 |
| Modellindex-XML samt Metadatenobjekten | 1 / 2,6 | 2 / 102,6 |
| Laufweiten Lock und Provenienz aufbauen | 1 / 4,6 | 1 / 6,7 |
| SHA-256 über Bytefolgen in `ContentDigest.sha256` | 15 / 1,7 | 33 / 60,6 |
| MD5 über Modellbytes | 4 / 6,9 | 8 / 10,5 |
| Striktes UTF-8-Dekodieren im HTTP-Loader | 3 / 0,1 | 7 / 11,8 |
| UTF-8-Rekodieren in `VerifiedLoader` | 3 / <0,1 | 7 / 5,7 |
| UTF-16BE-Quellhash bei `SourceText`-Erstellung | 5 / 0,4 | 9 / 4,5 |

Die Tabelle zeigt verschachtelte Wegpunkte. Die Werte gehören
teilweise zum gleichen Repository-Suchfenster und teilweise zu
Quellenaufnahme oder Anwendung des Workspace-Updates. Sie ergeben
keine weitere Summenzeile. In B5 sind die Indexdateien 55 800
und 1 724 281 Byte gross. `RepositoryIndexReader` materialisiert
DOM und Metadatenliste. `RepositorySearch.index` memoisiert die
ausgelesenen Indexe bereits im laufenden Auflösungsvorgang.
Ili2c liest Indexeinträge mit seinem XTF-Reader in
`RepositoryAccess`. Die 136 ms der Referenzauflösung umfassen
auch Scans, Auswahl, Cache und Logausgaben. Die isolierte
Zeit des Referenz-Indexlesers bleibt offen.
[RepositoryAccess von ili2c 5.6.8](https://github.com/claeis/ili2c/blob/e6f7ab6dd5cdba29afc9b24866ecb98c057d82b2/src/main/java/ch/interlis/ilirepository/impl/RepositoryAccess.java)

Der warme HTTP-Pfad liest den Receipt, prüft den Inhalt beim
Erzeugen von `VerifiedContent`, kopiert den Bytepuffer beim
Erzeugen und beim Zugriff und prüft im Loader optional MD5.
`HttpSourceLoader.decode` berechnet aus den Originalbytes wieder
den SHA für `LoadedSource`. `VerifiedLoader` rekodiert den Text,
berechnet erneut SHA und überprüft den übergebenen Digest sowie
bei Bedarf die Pins. Für die beiden B3-Modellobjekte erfolgt
darauf nochmals dieselbe MD5-Prüfung. B5 summiert in den 33
beobachteten `ContentDigest`-Aufrufen etwa 7,2 MB Hashinput.
Defensive Kopien und `LoadedSource` gehören zur gemessenen
Cache-/Loaderarbeit. Der genaue Wall-Clock-Anteil jeder
Kopie wurde nicht isoliert.

`SourceText.contentFingerprint()` gibt einen im Konstruktor
berechneten Wert zurück. Die vielen Aufrufer des Getters
berechnen keinen neuen Textdigest. Im B5-Pfad entstehen
aber vier zusätzliche `SourceText`-Objekte, wenn die für die
Beschaffung bereits erzeugten vier Texte als Updates in den
Workspace übernommen werden. Textfingerprints, Hashes über
Originalbytes, Syntaxidentität, Compilerrequest und Lock
haben unterschiedliche Verträge. Die Validierung der
Originalbytes und der Herkunftsbindung bleibt notwendig.
Bei B7 kamen gegenüber B3 rund 100 ms Hostauflösungsarbeit
hinzu. Das Suchfenster kostete in B7 etwa 130 ms Wall-Clock
und 107 ms Main-Thread-CPU gegenüber 22 ms für beide Grössen in
B3. Die Differenz zwischen Wall-Clock und Main-Thread-CPU umfasst
Warten und Scheduling. Sie ist keine isolierte Netzlatenz.
Das kalte Gegenstück fordert Index und beide Modelle
am Loopback-Server an. Bei warmen Cachetreffern wurde kein
Request beobachtet. Das Experiment misst keine WAN-Latenz.

## Gegenproben und Profilbefunde

| Gegenprobe | Baseline → Versuch, Median ms | Aussage |
|---|---|---|
| Installierter Modulstart → gleicher CLI-Start auf dem Classpath | B1 254 → 234, B3 312 → 295, B5 753 → 755 | Rund 17–20 ms netto in B1/B3. B5 zeigt keinen isolierten Vorteil. |
| Publizierte Trivialiste in voller Dokument-Parse leer | B1 262 → 262, B5 801 → 811 | Kein nachweisbarer Gewinn. Die Gegenprobe verletzt den öffentlichen Syntaxvertrag. |
| Rekodierten SHA in `VerifiedLoader` aus dem Loaderergebnis übernehmen | B3 324 → 321, B5 819 → 804 | Etwa 3 bzw. 14 ms Medianabstand. Die Bereiche überlappen und der Versuch entfernt eine vertraglich relevante Gegenprüfung des übergebenen Inhalts. |
| Reconciliation ohne alte Anker überspringen | B1 263 → 262, B5 820 → 814 | Nachweis der entfernten Arbeit im Code. Der Prozessgewinn ist im gemessenen Bereich klein und bei B5 streuungsanfällig. |

Jede Zeile verwendet ihre eigene wechselnde Reihe mit drei
vorbereitenden und zehn gemessenen Prozessen. Der Gegenversuch
änderte jeweils einen Faktor. Der Classpath-Start liefert dieselben
Benchmark-Exits, ARP-Diagnosen und denselben B3-Lock. Für B1 stimmen
`capabilities`, `format` und `diagram` auch als Prozessausgabe
überein. Die Produktmoduldeskriptoren deklarieren für diese
Closure keine eigenen `uses`- oder `provides`-Dienste und die
sieben JARs enthalten keine `META-INF/services`-Einträge. Der
Repository-Pfad verwendet JDK-XML-Factories. Auf dem Classpath
ändern sich Kapselung und Modul-Layer. Die Proben decken die
genannten CLI-Fähigkeiten ab.

Die Trivia-Gegenprobe unterdrückt nur die publizierte Liste.
Versteckte Tokens, Token-Erzeugung und Metadatenanalyse bleiben
aktiv. Selbst das ganze gemeinsame Fenster für publizierte
Tokens und Trivia beträgt in B5 rund 4,5 ms. Die SHA-Gegenprobe
lässt die UTF-8-Rekodierung stehen. Der B3-Medianabstand liegt
über der Zeit für sämtliche dort gemessenen Byte-SHAs und eignet
sich damit nicht zur Quantifizierung der Einsparung. In B5
überlappen die SHA-Gegenproben stark. Für die Deklarationsprobe
liefert der frische CLI-Workspace `lastAnalysis` leer. Die
CLI führt keinen Aufruf von `acceptAnalysis` aus. Damit ist
`previous` in `DeclarationIndexer` leer und die Variante
benutzt bei B5 den direkten Konstruktor.

In der gleichzeitigen B1-Startdiagnose fällt `Create VM` beim
Classpath-Experiment von 56 auf 16 ms (ili2c 15 ms). Die 40 ms aus
diesem Logfenster schlagen nur teilweise auf den schnelleren
Gesamtstart durch. Die Kombination aus Classpath- und API-Gegenprobe
widerlegt die Annahme, dass der Launcher den grössten Teil des
B1-Abstands verursacht. Die Trivia-Gegenprobe widerspricht einer
grossen CLI-Ersparnis durch Auslassen der publizierten
Trivialiste. Der
Syntax-Reuse-Zähler schliesst erneutes vollständiges Parsen in
der Engine als Erklärung aus. B3 weist trotz fast leerer
Hashinputs und null HTTP-Transfers einen klaren Mehrbedarf auf.

JFR ordnet die Zusatzarbeit in B1 unter anderem
`ATNDeserializer`, `GraphBuilder`, `DeclarationIndexer`
sowie Source- und Identitätscode zu. Die drei B1-Aufzeichnungen
enthalten je Compiler insgesamt nur 38 bzw. 29
Execution-Samples über alle Threads. Seltene Klassen oder
Methoden lassen sich daraus kaum nach Rang ordnen. Bei B5 zeigen
die Stacks auch Parserprediction und das XML-/SHA-Umfeld.
Im selben JFR-Lauf summieren sich die Dauern der
`jdk.Compilation`-Ereignisse je Prozess auf rund 252 / 96 ms
in B1 bzw. 1 804 / 735 ms in B5 im Median. Die Summen enthalten
parallele Compilerthreads und die JFR-Initialisierung.
Sie erklären zusätzliche CPU-Arbeit, ergeben aber keine
additiven Millisekunden für die Prozess-Wall-Clock.

Die Main-Thread-Zähler erfassen innerhalb der instrumentierten
modernen CLI-Fenster rund 33, 41 und 133 MiB für B1, B3 und B5.
Die vergleichbaren ili2c-Hauptfenster ergeben rund 8, 9 und
55 MiB. Das sind Allokationen innerhalb der Zeitfenster.
RSS misst gleichzeitig belegten Speicher des ganzen Prozesses.
Die JFR-Allokationsstichproben gewichten Hotspots und umfassen
auch instrumentierungsbedingte Arbeit. In den separaten JVM-Logs
kommt B1/B3 ohne Young-GC aus. B5 enthält je Compiler einen.
Unter JFR fallen in B5 rund 3 ms GC an. Der GC erklärt
damit keinen nennenswerten Teil der beobachteten Lücke.

Die übrigen JVM-Logreihen ergänzen die drei Hauptfälle aus der
Starttabelle. Die Werte stammen aus je drei separaten Prozessen.

| Fall | Create VM neu / ili2c ms | Klassenladeereignisse | Initialisierungsereignisse | Young-GCs |
|---|---:|---:|---:|---:|
| B2 | 56 / 15 | 2783 / 1371 | 2215 / 1070 | 0 / 0 |
| B4 | 61 / 15 | 3674 / 1607 | 3100 / 1279 | 3 / 1 |
| B4v | 55 / 16 | 3711 / 1605 | 3136 / 1279 | 3 / 1 |
| B6 | 60 / 16 | 2783 / 1373 | 2215 / 1073 | 1 / 1 |
| B7 | 58 / 15 | 4098 / 1766 | 3345 / 1373 | 1 / 0 |
| pin | 56 | 3048 | 2426 | 0 |
| offline | 58 | 3043 | 2421 | 0 |
| replay | 57 | 3030 | 2409 | 0 |

### Befehle und lokale Messartefakte

Unter `build/compiler-performance-analysis/` liegen die
einzelnen `runs.jsonl`, Prozesslogs und Zusammenfassungen.
Die lokalen Skripte verwenden die Baseline-Kopie des bestehenden
Benchmarks und dessen `run()` für neue Prozesse und Ausgabeumleitungen.
Sie sind ausserhalb des Produkts und des Git-Index gehalten.
`ili2c-source/` enthält die gepinnte Referenzquelle. Sie lässt
sich mit diesem Aufruf laden.

```sh
study=build/compiler-performance-analysis
curl -fLsS https://codeload.github.com/claeis/ili2c/tar.gz/e6f7ab6dd5cdba29afc9b24866ecb98c057d82b2 \
  -o "$study/ili2c-source.tar.gz"
mkdir "$study/ili2c-source"
tar -xzf "$study/ili2c-source.tar.gz" -C "$study/ili2c-source" --strip-components=1
```

Mit neuem Ausgabeverzeichnis je Reihe. `run-matrix.sh` hängt
die Optionen für JDK, Cache, Referenz, Baseline und ARP an.
Für die Start-/Classpath-Reihen und die Detailprofile sind
die Kommandozeilen als `actualCommand` gespeichert. JVM-Optionen
aus der Umgebung stehen zusätzlich im jeweiligen Prozesslog.

```sh
PROBE_MODE=startup sh "$study/run-matrix.sh" startup --cases B1 B3 B5 --runs 3
PROBE_MODE=jfr sh "$study/run-matrix.sh" jfr --cases B1 B3 B5 --runs 3
PROBE_MODE=classpath sh "$study/run-matrix.sh" classpath --cases B1 B3 B5 \
  --current "$study/baseline-dist/bin/interlis-compiler"
```

Die Logserie verwendet `-Xlog:startuptime,class+load,class+init,gc*`.
Die JFR-Serie verwendet `settings=profile`, 2 ms
Execution-Sample-Periode, `ObjectAllocationSample` mit einem
Limit von 1 000/s und `jdk.Compilation` mit 0 ms Schwelle.
`startup-other/` und `jfr-other/` liefern die anderen Fälle.
`read-jfr.py` verwendet `jfr print --json` auf den Originalprofilen.
Die Auswertung liegt in `jfr-summary.txt` und `startup-summary.txt`.
`direct-api/` enthält auch die eingefrorenen Input- und Importlisten.
Die verworfene API-Vorprobe ohne vorbereitete Importbindungen
endet bei B3 mit `MISSING_INPUT`. Ihre Teilreihe fliesst in keine
Vergleichszahl ein.

Für Phasenmarken kann man einen separaten Worktree am Ausgangscommit
anlegen, `instrument.py` auf diesen Pfad anwenden und
`legacy-instrument.py` mit dem Absolutpfad des Messordners
aufrufen. `PhaseProbe.java` enthält den Messcode.
`build-probes.sh` baut die Referenzprobe, API-Proben und den
markierten Compiler. `PROBE_MODE=phases` zusammen mit
`--current "$study/phases-dist/bin/interlis-compiler"` misst die
Phasen. `phase-ledger.py` bildet die disjunkten Fenster.
`run-direct.py` liefert die frischen und wiederholten API-Aufrufe.
`build-counterfactuals.py` enthält die drei isolierten Änderungen
für die weiteren Gegenproben. Die jeweiligen Matrixbefehle und
die Zuordnung der Varianten stehen in `run-extra.sh`.

```sh
git worktree add --detach "$PWD/$study/instrument-worktree" 550a7bd02a96b908ad738fcb39b9cd68fe53c7ff
python3 "$study/instrument.py" "$PWD/$study/instrument-worktree"
python3 "$study/legacy-instrument.py" "$PWD/$study"
sh "$study/build-probes.sh"
PROBE_MODE=phases sh "$study/run-matrix.sh" phases --cases B1 B3 B5 B7 \
  --current "$study/phases-dist/bin/interlis-compiler"
python3 "$study/run-direct.py"
```

### Unabhängiges Ursachenreview

OpenCode 2.0.28 mit `deepseek/deepseek-flash` prüfte den
Phasenledger, die API- und Prozessgegenproben sowie die Originalpfade
in `DeclarationIndexer` und `VerifiedLoader`. Das Review bestätigte
die doppelten Durchläufe im Code und verlangte getrennte Angaben für
Teilmediane, Gegenproben und ARP-Status. Die Korrektur benennt jetzt
die Aggregationsdifferenz, die leere Altzuordnung der
Deklarationsprobe, den engen Trivia-Eingriff und den begrenzten
SHA-Nachweis. Der fokussierte Gegencheck verifizierte die
arithmetischen Werte. Die Protokolle liegen unter
`build/compiler-performance-analysis/review-analysis*.jsonl`.

## Priorisierte Folgeaufträge

Die Effekte betreffen teilweise dieselbe Arbeit. Eine Gesamtersparnis
lässt sich aus den Gegenproben nicht addieren.

### 1. Doppelte Byteprüfung beim Repositorytreffer beseitigen

- **Ursache und Nachweis.** Die eingebauten HTTP-/Cache-Loader und
  `RepositoryClosureService.VerifiedLoader` prüfen für B3 dasselbe
  MD5 zweimal. Sie prüfen dieselben Bytes mehrfach gegen SHA-256.
  Der 1,7-MB-Index macht die Kopie, Rekodierung und erneuten Hash in
  B5 sichtbar. Beim Auslassen eines SHA-Durchlaufs im Host sank der
  B5-Prozessmedian in der Gegenprobe um rund 14 ms. Die stark
  überlappenden Reihen liefern keinen robusten Produktgewinn. Die
  Gegenprobe unterschreitet den Vertrauensvertrag externer Loader.
- **Einfachste Bereinigung.** Den vorhandenen verifizierten
  Inhalt auf dem eingebauten Hostpfad bis zur Nutzung erhalten.
  SHA- und MD5-Prüfungen einmal pro überprüfter Bytefolge und
  Algorithmus verwenden. Externe Loader-Ergebnisse weiterhin
  gegen ihre eigene Bytefolge und angeforderte Identität prüfen.
  Produktrisiko liegt bei Redirects, Cacheherkunft, Pins und
  Lock-Replay sowie bei der Abgrenzung der öffentlichen Loader-API.
  Erfolgreich ist eine Reduktion doppelter Arbeit bei gleicher
  Komplexität oder kleinerem Codeumfang.
- **Nutzen und Abnahme.** In B3 ist der Gewinn voraussichtlich
  einstellig in ms. In B5 ist ein niedriger zweistelliger
  Millisekundenbetrag plausibel. Das ist eine Prognose.
  Im profilierten B5-Hostpfad mindestens einen
  Originalbyte-SHA-Durchlauf pro bereits verifiziertem Index
  einsparen und im A/B-Vergleich mindestens 10 ms B5-Mediangewinn
  reproduzieren. Digestfehler, erzwungene Neuladung, Offline,
  Umleitung und Lock müssen ihre bisherigen Ergebnisse liefern.

### 2. Den XML-Modellindex mit weniger Zwischenarbeit lesen

- **Ursache und Nachweis.** `RepositoryIndexReader.read` baut
  ein DOM und besucht danach alle Elemente. Die beiden ARP-Indexläufe
  beanspruchen rund 103 ms und 18 MiB auf dem Main-Thread. Das
  Ergebnis wird bereits innerhalb `RepositorySearch` wiederverwendet.
- **Einfachste Bereinigung.** Zuerst den bestehenden DOM-Durchlauf
  auf notwendige Elemente begrenzen und Zwischenarbeit im Loader
  berücksichtigen. Ein einziges XML-Leseverfahren behalten. Falls
  der verbleibende Anteil im DOM-Bau liegt, den vorhandenen
  Streaming-Parser der JDK-Laufzeit gegen dieselben Vertragsfixtures
  prüfen. Risiken sind Namespaces, vollständige Fehlererkennung,
  sichere XML-Einstellungen, Versionen und die Reihenfolge.
  Eine Umstellung ist nur bei neutraler oder geringerer
  Codekomplexität gerechtfertigt.
- **Nutzen und Abnahme.** Ein Teil der rund 103 ms ist notwendige
  Verarbeitung. Eine produktive Ersparnis wurde noch nicht gemessen.
  Ziel der Folgearbeit sind mindestens 20 ms weniger im
  B5-Indexfenster und ein reproduzierbarer Vorteil in der
  uninstrumentierten B5-Reihe bei gleichen ausgewählten Modellen,
  Diagnosen und Locks. B3 bleibt als kleiner Kontrollindex dabei.

### 3. Deklarationen ohne geänderte IDs nur einmal aufbauen

- **Ursache und Nachweis.** `DeclarationIndexer.reuseUnambiguous`
  erzeugt bei leerer Altzuordnung dieselben Deklarationen und
  Schlüssel nochmals. Der B5-Gegenversuch verschob den Median um
  rund 6 ms und zeigte breite Überlappung.
- **Einfachste Bereinigung.** Die bereits aufgebauten Indizes
  unmittelbar in `IndexedDeclarations` einfrieren, wenn sich
  keine ID ändert. Die Veröffentlichung behält ihre defensiven
  Kopien und die Identitätsstabilisierung wird nur bei tatsächlichen
  Zuordnungen ausgeführt. Die Arbeit kann Code und Kopien reduzieren.
  Kritisch sind Identitäten und Besitzerketten bei ambigen Ankern,
  Reihenfolge sowie frische gegen wiederverwendete Snapshots.
- **Nutzen und Abnahme.** Ein einstelliger bis niedriger
  zweistelliger Millisekundenbetrag in B5 ist eine plausible
  Grössenordnung mit schwachem Prozesssignal. Einen Durchlauf
  samt Neubau der Deklarationen einsparen, die Allokation in der
  B5-Deklarationsphase um mindestens 10 Prozent reduzieren und
  einen gleichwertigen Graphen samt Quellbereichen, IDs und
  Diagnosezuordnung nachweisen. B1 und B5 dürfen im regulären
  Prozessvergleich keine Regression zeigen.

### Abstand zum langfristigen Ziel

Der Faktor 1,10 verlangt gegenüber der reproduzierten Baseline
noch ungefähr 138 ms in B1, 168 ms in B3 und 452 ms in B5.
In der Messreihe bleibt B1 schon nach dem experimentellen
Classpath-Wechsel über 230 ms. B5 liegt selbst im frischen
direkten API-Prozess ohne Repository-Host bei rund 475 ms.
Die gemessenen Bereinigungspotenziale reichen für die
1,10-Grenze daher nicht aus. Mit den gegebenen Verträgen wäre sie
erst nach erheblichen Einsparungen in der wiederkehrenden
Parser-/Binderarbeit und im einmaligen Java-/Compilersetup
plausibel. Die Untersuchung belegt keinen solchen Pfad und setzt
keine Untergrenze für eine spätere Implementierung.

## Abschliessende Prüfung

Die JVM-Prüfung lief mit Java 25 und dem Gradle-Wrapper. Der
CLI-Testtask lief erneut. Gradle bestätigte die gültigen Reports
der übrigen vier Testtasks als `UP-TO-DATE`. Die XML-Reports
enthalten insgesamt 1 306 bestandene Tests ohne Fehler oder
übersprungene Fälle.

| Gradle-Aufgabe | Bestandene Tests |
|---|---:|
| `:interlis-compiler:test` | 899 |
| `:interlis-workspace:test` | 31 |
| `:interlis-repository:test` | 117 |
| `:interlis-compiler-cli:test` | 159 |
| `:interlis-lsp:test` | 100 |

```sh
./gradlew :interlis-compiler:test :interlis-workspace:test :interlis-repository:test \
  :interlis-compiler-cli:test :interlis-lsp:test
```

Die Abschlussreihe vergleicht die archivierte Ausgangsdistribution,
den neu erzeugten Stand nach dem Ursachencommit und ili2c innerhalb
derselben rotierenden Reihe. Sie verwendet den vorhandenen
Benchmark mit derselben ARP-Erwartung wie die Baseline.

```sh
./gradlew :interlis-compiler-cli:installDist
cp -R interlis-compiler-cli/build/install/interlis-compiler "$study/final-dist"
sh "$study/run-matrix.sh" final --current "$study/final-dist/bin/interlis-compiler"
python3 "$study/compare-dist.py" baseline-dist final-dist
python3 "$study/functional-proof.py" final
```

Zeit in ms als Median [Minimum, Maximum, p90]. Die erste
Baseline-Spalte stammt aus `baseline-quiet/`. Die zweite ist
dieselbe archivierte Distribution in der Abschlussreihe.
Die Spalte CPU/RSS enthält ms beziehungsweise MiB.

| Fall | Historisch (ms) | Baseline zeitgleich | Final | Final/historisch | Final/zeitgleich | CPU/RSS final | Paare langsamer |
|---|---:|---:|---:|---:|---:|---:|---:|
| B1 | 267.7 [255.0, 293.0, 289.2] | 250.9 [244.5, 266.8, 256.4] | 255.2 [243.9, 272.1, 259.1] | 0.953 | 1.017 | 500 / 102.2 | 6/10 |
| B2 | 300.8 [291.2, 697.2, 310.9] | 285.0 [283.0, 323.1, 305.5] | 286.4 [284.8, 327.9, 321.1] | 0.952 | 1.005 | 570 / 111.6 | 7/10 |
| B3 | 316.1 [308.0, 333.0, 325.4] | 305.7 [301.2, 333.5, 310.7] | 303.2 [300.5, 320.8, 309.8] | 0.959 | 0.992 | 610 / 113.8 | 6/10 |
| B4 | 863.8 [847.2, 991.7, 918.5] | 840.9 [832.2, 866.0, 860.6] | 850.2 [823.6, 914.2, 891.4] | 0.984 | 1.011 | 2745 / 298.9 | 8/10 |
| B4v | 869.7 [842.7, 1361.3, 1103.8] | 874.4 [846.9, 931.5, 921.5] | 877.8 [836.8, 928.7, 884.3] | 1.009 | 1.004 | 2815 / 303.9 | 5/10 |
| B5 | 773.6 [724.5, 867.0, 825.0] | 762.8 [727.1, 812.5, 789.2] | 751.3 [721.1, 848.2, 789.1] | 0.971 | 0.985 | 2410 / 217.3 | 6/10 |
| B6 | 375.1 [361.9, 407.8, 395.3] | 363.0 [349.1, 389.9, 379.0] | 358.8 [348.1, 391.9, 385.2] | 0.957 | 0.988 | 895 / 136.2 | 7/10 |
| B7 | 420.4 [411.1, 450.5, 436.4] | 413.6 [404.0, 424.8, 418.4] | 411.9 [406.3, 459.0, 424.6] | 0.980 | 0.996 | 920 / 149.6 | 4/10 |
| pin | 312.0 [305.6, 337.8, 325.0] | 304.4 [302.1, 343.9, 309.3] | 306.3 [301.2, 320.8, 314.5] | 0.982 | 1.006 | 615 / 114.4 | 6/10 |
| offline | 315.3 [304.1, 358.3, 335.6] | 303.4 [300.8, 312.4, 305.7] | 306.9 [301.7, 346.2, 317.0] | 0.973 | 1.012 | 625 / 114.1 | 8/10 |
| replay | 307.9 [304.9, 318.6, 315.6] | 306.6 [300.5, 343.7, 315.9] | 304.7 [299.1, 335.7, 314.1] | 0.989 | 0.994 | 610 / 113.3 | 4/10 |

Der integrale Vergleich umfasst 390 Aufrufe. Die vollständigen
warm gemessenen Fälle blieben ohne HTTP-Requests, die kalten
B7-Prozesse fragten den Index und beide Modelle ab. Beide
interlis-compiler-Distributionen lieferten in B4, B4v und B5
unverändert die sieben `ILI-SEM-0010`-Diagnosen mit Exit 1.
Alle anderen ausgewählten Fälle lieferten Exit 0.
Der in Prio 1 beobachtete Abstand zu ili2c bleibt in B4, B4v und
B6 in dieser Prozessmessung erhalten. Die zeitgleich gemessenen
Final- und ili2c-Mediane liegen bei 850 / 1 014 ms, 878 / 1 015 ms
und 359 / 856 ms.

Das abschliessende Distributions-Diff verglich alle Dateien und
JAR-Einträge. Die beiden Launcher, alle Laufzeitabhängigkeiten,
Klassen und sonstigen Ressourcen sind bytegleich. Einzig
`guru/interlis/cli/build-revision.txt` im CLI-JAR wechselt
von `550a7bd0` auf `b5688305`. Dieser Wert ist sichtbare
Versionsmetadaten mit gleicher Länge. Der Produktcode,
die Laufzeitoptionen und die Buildkonfiguration sind identisch.
`final-dist.sha256`, `distribution-diff.txt`, `final-functional.txt`
und `final-tests.log` dokumentieren die Prüfungen.

Die Wiederholung umfasst alle Fälle, die in der Abschlussreihe
über der historischen oder gleichzeitig gefahrenen Baseline
liegen. B3 bereitet den warmen HTTP-Cache vor. Die Compilerrollen
sind vertauscht, damit sich derselbe Versuchsstand auch in
der jeweils anderen Position und mit dem anderen Cacheverzeichnis
bewerten lässt.

| Fall | Baseline wiederholt ms | Final wiederholt ms | Final/Baseline | Paare langsamer |
|---|---:|---:|---:|---:|
| B1 | 249.7 [245.3, 253.6, 252.8] | 251.1 [244.8, 305.3, 258.0] | 1.006 | 5/10 |
| B2 | 289.1 [284.7, 299.0, 293.0] | 288.0 [285.2, 294.6, 293.0] | 0.996 | 4/10 |
| B3 | 304.9 [302.1, 321.5, 311.4] | 309.2 [301.7, 362.0, 356.9] | 1.014 | 7/10 |
| B4 | 934.9 [871.8, 1044.5, 952.6] | 918.1 [874.5, 977.1, 951.2] | 0.982 | 4/10 |
| B4v | 966.1 [938.3, 986.4, 976.2] | 970.9 [935.1, 1066.3, 1015.8] | 1.005 | 7/10 |
| pin | 316.1 [310.8, 387.0, 364.2] | 312.1 [310.5, 338.1, 335.2] | 0.987 | 2/10 |
| offline | 303.4 [299.2, 391.7, 315.0] | 306.5 [301.9, 368.1, 308.7] | 1.010 | 6/10 |

Der Medianabstand wechselt bei B2, B3, B4 und Modellpin das
Vorzeichen gegenüber der zeitgleichen Baseline der Abschlussreihe.
Bei B4v liegen in der Wiederholung beide Distributionen rund
100 ms über ihrer historischen Vergleichsgrösse. Auch ili2c
steigt gegenüber der Abschlussreihe von 1 015 auf 1 077 ms.
Die Lastproben erfassen Desktop- und Systemarbeit. Der
Versionsvergleich innerhalb derselben Reihe hat deshalb Vorrang
für die Zuschreibung an das Produkt.

B1, B4v und Offline liegen in beiden zeitgleichen Vergleichen
mit ihrem Finalmedian leicht über 1,00. Die Messbereiche
überlappen. Eine weitere Reihe mit 20 gemessenen und drei
vorbereitenden Läufen prüft diese Fälle erneut. B3 bleibt für
die Erwärmung des Offline-Caches in der Fallauswahl.

```sh
sh "$study/run-matrix.sh" final-repeat --baseline "$study/final-dist/bin/interlis-compiler" \
  --current "$study/baseline-dist/bin/interlis-compiler" --cases B1 B2 B3 B4 B4v pin offline
sh "$study/run-matrix.sh" final-confirm --current "$study/final-dist/bin/interlis-compiler" \
  --cases B1 B3 B4v offline --runs 20
```

| Fall | Historisch (ms) | Baseline zeitgleich | Final | Final/historisch | Final/zeitgleich | CPU/RSS final | Paare langsamer |
|---|---:|---:|---:|---:|---:|---:|---:|
| B1 | 267.7 [255.0, 293.0, 289.2] | 248.7 [244.3, 273.1, 264.2] | 247.4 [244.4, 254.9, 251.8] | 0.924 | 0.995 | 500 / 104.5 | 10/20 |
| B3 | 316.1 [308.0, 333.0, 325.4] | 306.4 [300.5, 348.2, 310.1] | 305.9 [301.4, 328.4, 323.3] | 0.968 | 0.999 | 620 / 114.2 | 12/20 |
| B4v | 869.7 [842.7, 1361.3, 1103.8] | 920.1 [834.7, 3711.2, 1115.1] | 895.9 [837.8, 2885.1, 967.3] | 1.030 | 0.974 | 2865 / 303.6 | 10/20 |
| offline | 315.3 [304.1, 358.3, 335.6] | 320.8 [304.0, 362.3, 350.5] | 319.2 [305.3, 396.1, 360.4] | 1.012 | 0.995 | 640 / 115.6 | 9/20 |

Im 20er-Vergleich liegen alle vier Finalmediane unter der
zeitgleichen Baseline. Über die drei Abschlussreihen waren
21/40 B1-Paare, 22/40 B4v-Paare und 23/40 Offline-Paare
langsamer. Die Mediane der gepaarten Differenzen waren
+0,1, +3,1 und +0,6 ms. Diese Paare enthalten Streuung und
liefern keine formale Äquivalenzgrenze. Alle Einzelwerte
bleiben in der Auswertung, einschliesslich der deutlichen
B4v-Ausreisser in der 20er-Reihe.

Der Sollwert 1,00 wurde gegenüber der historischen Baseline
in einzelnen Reihen überschritten. In der 20er-Reihe trifft
das auf B4v und Offline zu. Dort wurde auch die gleichzeitig
nachgemessene Ausgangsdistribution langsamer als in der
historischen Reihe. Final blieb in derselben Reihe unter
der Ausgangsdistribution. Die Einzelvergleiche, Vorzeichenwechsel
und identischen Produktdateien ergeben **keine reproduzierbare
Performanceverschlechterung**. Die Desktop-Last begrenzt die
Auflösung für kleine Effekte. Das langfristige Ziel gegenüber
ili2c bleibt offen.

Die Repositoryhygiene prüfte die Links der 43 versionierten
Dokumente. Das Ergebnis steht in `documentation-check.txt`.
Die Rohdaten liegen unter `final/`, `final-repeat/` und
`final-confirm/`. `functional-all.txt` dokumentiert die
unveränderten fachlichen Ergebnisse aller drei Reihen.
Die temporär veränderten Compilerstände sind entfernt.
Die Messprogramme, Quelldiffs und Profile bleiben im lokalen
Messordner für die Reproduktion verfügbar.

### Unabhängiges Abschlussreview

OpenCode 2.0.28 mit `deepseek/deepseek-flash` prüfte die elf
Abschlussfälle, die Wiederholungsreihen, die Distributionsgleichheit,
die Gradle-Ergebnisse und die drei Folgeaufträge. Das Review
rechnete die B4v-Verhältnisse sowie die gepaarten Differenzen nach.
Es verlangte die explizite Bezugsgrösse ili2c bei B4, B4v und B6
und eine präzisere Angabe der B5-SHA-Gegenprobe. Der Gegencheck
bestätigte diese Korrekturen, die nachvollziehbaren Belege und
die begrenzte Aussage zur Performanceabsicherung. Die Protokolle
liegen unter `build/compiler-performance-analysis/review-final*.jsonl`.

## Commits

| Commit | Inhalt |
|---|---|
| `e93c3ee6` | Ausgangsstand, vollständige Baseline und Methodenreview |
| `b5688305` | Prozess-, Phasen- und API-Messungen, Gegenproben und Ursachenreview |
| Abschlusscommit | Folgeaufträge, Performanceabsicherung, Abschlussreview und Verlinkung |

Der Arbeitsbranch ist `codex/compiler-performance-analysis`.
Die Veröffentlichung bleibt ausserhalb dieses Auftrags.

## Prio 1c – Deklarationsindex

Ausgangsbasis ist `e4fa5fd30c2e288a0ddbca57c21be9d7b57df999`,
der am 4. Dezember 2026 lokal und auf `origin/main` geprüfte Stand.
`DeclarationIndexer.index()` füllt die Modellliste und vier Indizes.
Anschliessend zählt `reuseUnambiguous()` die aktuellen Anker, prüft
die Besitzerketten und baut alle Deklarationen und Indizes neu auf.
Das geschieht auch im frischen CLI-Lauf mit leerer Altzuordnung.

Die Ausgangsmessung mit Temurin 25.0.3+9 auf dem MacBook Air M1
umfasst drei vorbereitende und zehn gemessene Prozesse je Fall.
Die separate B5-Sondenreihe vor der Implementierung umfasst zehn
Prozesse der Baseline. Sie zählt 324 ursprüngliche und 324 erneut
erzeugte Deklarationen sowie einen Index-Neuaufbau pro Lauf. Ihr
Allokationsmedian beträgt 2'301'568 Bytes. Die spätere alternierende
Sondenreihe ergibt für die Baseline 2'300'840 Bytes.
Die grössere gültige Fixture `IlisMeta16.ili` enthält 469 indizierte
Deklarationen. Die neuen internen Charakterisierungstests bestehen
bereits auf der Ausgangsbasis. Sie prüfen reservierte IDs bei
mehrdeutigen Modellwurzeln, identische Indexeinträge bei tatsächlicher
Wiederverwendung, eine Altzuordnung ohne aktuelle Treffer sowie
Modellreihenfolge, Querverweise und unveränderliche verschachtelte Listen.

### Implementierung

Der Indexer bereitet frühere Anker vor der ID-Vergabe vor und reserviert
dabei sämtliche alten deklarierten IDs. Nach der Registrierung der aktuellen
Deklarationen veröffentlicht er die vorhandenen Indizes direkt, wenn die
Altzuordnung leer ist. Eine frühere Analyse mit mehrdeutigen Ankern kann
dabei weiterhin reservierte IDs beitragen.

Bei einer gefüllten Altzuordnung zählt der Indexer wie bisher aktuelle Anker
und prüft die Besitzerketten. Er merkt sich im bestehenden Durchlauf, ob
eine frühere ID ausgewählt wurde. Das kann auch bei gefüllter Altzuordnung
ausbleiben, etwa nach dem Wechsel auf eine andere Quelle. Jede ausgewählte
frühere ID ändert die vorläufige ID, weil die Vergabe die reservierten IDs
überspringt. Erst bei einer solchen Zuordnung werden Deklarationen und
Indizes mit dem bestehenden Algorithmus neu aufgebaut.

Der Produktionsdiff umfasst 13 hinzugefügte und zwei entfernte Zeilen
in `DeclarationIndexer.java`. Beide Pfade verwenden denselben
`IndexedDeclarations`-Konstruktor mit seinen defensiven Kopien.
Die Änderung liegt innerhalb des Compilermoduls und erfordert keine
öffentliche Vertragsversion.

### CLI-Prozesse

Die Tabelle fasst alle direkten Vergleichsreihen zusammen, je
30 gemessene Prozesse pro Stand und 50 für B4v, B6 und B7. Wall-Clock
in ms als Median [Minimum, Maximum, p90 nach Nearest Rank]. CPU ist der
Median aus User plus System in ms. Peak-RSS ist das Maximum in MiB.

| Szenario | Baseline | Neu | Neu / Baseline | Abnahme | ili2c-Median | CPU Baseline / Neu | Peak-RSS Baseline / Neu |
|---|---:|---:|---:|---|---:|---:|---:|
| B1 | 257.7 [250.2, 336.4, 267.6] | 254.8 [248.8, 264.8, 262.1] | 0.9886 | Soll erfüllt | 118.1 | 510 / 510 | 104.0 / 103.2 |
| B2 | 302.6 [293.4, 364.6, 330.8] | 298.2 [291.6, 586.9, 315.3] | 0.9853 | Soll erfüllt | 122.0 | 605 / 590 | 111.9 / 112.1 |
| B3 | 324.4 [311.1, 578.6, 371.1] | 321.6 [312.4, 392.3, 342.5] | 0.9913 | Soll erfüllt | 137.6 | 650 / 640 | 116.2 / 114.5 |
| B4 | 949.7 [906.3, 1234.0, 1020.1] | 949.2 [902.4, 2004.9, 1063.2] | 0.9994 | Soll erfüllt | 1100.1 | 3120 / 3085 | 301.8 / 301.0 |
| B4v | 979.4 [930.0, 1213.0, 1089.8] | 982.6 [925.1, 1368.2, 1116.2] | 1.0032 | Soll verfehlt | 1131.3 | 3215 / 3190 | 304.3 / 302.5 |
| B5 | 814.2 [764.4, 2095.2, 932.0] | 795.0 [764.4, 1375.7, 848.8] | 0.9764 | Soll erfüllt | 307.8 | 2630 / 2585 | 218.7 / 223.3 |
| B6 | 395.1 [372.6, 762.6, 429.4] | 392.4 [370.3, 852.3, 505.3] | 0.9932 | Soll erfüllt | 908.5 | 980 / 980 | 136.5 / 136.7 |
| B7 | 443.9 [429.4, 579.5, 485.5] | 446.2 [425.3, 607.9, 506.3] | 1.0050 | Soll verfehlt | 159.9 | 990 / 980 | 152.4 / 151.8 |
| pin | 333.5 [312.7, 523.7, 374.4] | 333.1 [314.2, 801.1, 362.6] | 0.9989 | Soll erfüllt | – | 660 / 660 | 116.0 / 114.9 |
| offline | 330.7 [312.9, 396.4, 361.9] | 325.0 [309.1, 390.0, 337.7] | 0.9827 | Soll erfüllt | – | 655 / 650 | 114.1 / 114.6 |
| replay | 322.2 [307.6, 407.0, 340.3] | 317.3 [310.1, 345.2, 336.0] | 0.9847 | Soll erfüllt | – | 650 / 640 | 114.9 / 114.3 |

**Die formale Performance-Abnahme bleibt offen.** Der Grenzwert
`Median(Neu) / Median(Baseline) ≤ 1.00` gilt je Pflichtszenario.
Die gepoolten Mediane überschreiten ihn bei B4v um 0.32 % und bei
B7 um 0.50 %.

B4v wechselte zwischen 0.9784, 1.0196 und 1.00003. Der letzte
Medianausschlag betrug 0.033 ms und neun von 20 Paaren waren mit
der Änderung langsamer. B7 lag bei 1.0114, 1.0068 und 0.9953,
zuletzt mit sieben langsameren Paaren. B6 lag bei 1.0208, 1.0037
und 0.9835. Die gepaarten Medianunterschiede in der letzten Reihe
betrugen −2.2 ms, −1.8 ms und −8.1 ms für B4v, B7 und B6.
Die Wiederholungen zeigen keine reproduzierbare Laufzeitverschlechterung.
Beim B5-RSS-Peak lag der neue Stand in der 20er-Reihe höher. In der
10er-Reihe lagen die Werte bei 218.1 / 216.8 MiB für Baseline / Neu.

B4, B4v und B6 bleiben unter Faktor 1.10 gegenüber ili2c.
B1–B3, B5 und B7 liegen weiterhin darüber. Bei B4, B4v und B5
vergleicht das Verhältnis unterschiedliche fachliche Ausgänge.

### Java-API mit IlisMeta16

Wall-Clock in ms als Median [Minimum, Maximum, p90]. CPU ist die
mediane Zeit des aufrufenden Threads in ms. Peak-RSS ist der höchste
Prozesswert in MiB. Jede Analyse liefert alle 469 erwarteten
Deklarationen und dieselben Symbol-IDs innerhalb ihres Modus.

| Szenario | Baseline | Neu | Neu / Baseline | CPU Baseline / Neu | Peak-RSS Baseline / Neu |
|---|---:|---:|---:|---:|---:|
| Kalte Erstanalyse | 391.67 [367.97, 435.43, 413.46] | 386.73 [371.37, 439.73, 418.98] | 0.9874 | 379.37 / 374.83 | 146.5 / 150.5 |
| Frisch, aufgewärmt | 23.26 [19.39, 39.78, 30.73] | 20.73 [16.85, 28.35, 24.32] | 0.8913 | 22.37 / 20.49 | 440.0 / 453.9 |
| Frisch, Zusatzreihe | 21.98 [18.99, 46.89, 25.63] | 21.66 [18.42, 28.47, 25.08] | 0.9855 | 21.62 / 21.20 | 460.7 / 455.6 |
| Inkrementell, gleiche Quelle | 12.37 [10.26, 28.53, 17.40] | 12.36 [10.21, 63.83, 18.71] | 0.9994 | 12.05 / 12.08 | 319.2 / 320.6 |
| Inkrementell, editierte Quelle | 22.18 [19.12, 112.44, 29.01] | 22.77 [19.86, 100.25, 40.74] | 1.0266 | 21.70 / 22.09 | 522.5 / 504.5 |
| Editierte Quelle, Zusatzreihe | 21.43 [18.21, 52.67, 26.06] | 20.85 [17.05, 42.45, 24.06] | 0.9727 | 21.02 / 20.60 | 532.1 / 545.8 |

Die Edit-Gegenprobe kehrt den Laufzeitunterschied der ersten Reihe um.
Bei frischen aufgewärmten Analysen schrumpfte der Unterschied des
medianen Prozess-Peak-RSS von +11.3 auf +1.5 MiB, und der höchste
Prozesswert fiel in der Zusatzreihe um 5.1 MiB. In der Edit-Zusatzreihe
stieg der Median um 5.7 MiB bei rund 527 MiB Baseline. Der höchste
Prozesswert wechselte zwischen den Reihen die Richtung. Die Reihen
zeigen keine reproduzierbare Laufzeit- oder relevante Speicherregression.
Desktop-Last sowie JIT- und GC-Aktivität begrenzen die Auflösung
kleiner Unterschiede.

### Deklarationsphase mit Sonde

B5 umfasst zehn instrumentierte Prozesse je Stand nach drei
vorbereitenden Paaren in alternierender Reihenfolge. Bei IlisMeta16
zeigt die Tabelle die letzten 30 von 90 Analysen in je einer JVM.
Zeiten und Allokationen sind Mediane.

| Fall | Messgrösse | Baseline | Neu | Differenz |
|---|---|---:|---:|---:|
| B5 | Ursprüngliche `DeclInfo`-Objekte | 324 | 324 | 0 |
| B5 | Redundant erzeugte `DeclInfo`-Objekte | 324 | 0 | −324 |
| B5 | Redundante Index-Neuaufbauten | 1 | 0 | −1 |
| B5 | Durchläufe für die Identitätszuordnung | 1 | 0 | −1 |
| B5 | Allokationsvolumen | 2'300'840 B | 1'609'560 B | −691'280 B (−30.0 %) |
| B5 | CPU-Zeit | 19.64 ms | 13.45 ms | −6.19 ms |
| B5 | Wall-Clock | 20.49 ms | 13.93 ms | −6.56 ms |
| IlisMeta16 frisch | Ursprüngliche `DeclInfo`-Objekte | 469 | 469 | 0 |
| IlisMeta16 frisch | Redundant erzeugte `DeclInfo`-Objekte | 469 | 0 | −469 |
| IlisMeta16 frisch | Redundante Index-Neuaufbauten | 1 | 0 | −1 |
| IlisMeta16 frisch | Durchläufe für die Identitätszuordnung | 1 | 0 | −1 |
| IlisMeta16 frisch | Allokationsvolumen | 1'125'288 B | 641'216 B | −484'072 B (−43.0 %) |
| IlisMeta16 frisch | CPU-Zeit | 1.080 ms | 0.817 ms | −0.263 ms |
| IlisMeta16 frisch | Wall-Clock | 1.091 ms | 0.830 ms | −0.262 ms |

Bei beiden inkrementellen IlisMeta16-Varianten bleiben alle 469 Anker
wiederverwendbar. Je Analyse bleiben 469 vorläufige und 469 neu
zugeordnete Deklarationen sowie ein Index-Neuaufbau erforderlich.
Mit unveränderter Quelle lagen CPU und Wall-Clock bei 1.558 / 1.564 ms
auf der Baseline und 1.522 / 1.529 ms mit der Änderung. Bei der editierten
Quelle waren es 1.595 / 1.609 ms und 1.550 / 1.573 ms. Die Allokation
betrug 1'410'456 / 1'410'656 B beziehungsweise beidseits 1'394'080 B.

### Messgrenzen und Wiederholung

Die CLI-Reihen starten für jede Messung eine JVM mit den regulären
Launcheroptionen. Die beiden Distributionen und ili2c 5.6.8 wechseln
sich pro Szenario ab. Der Vergleich verwendet je drei vorbereitende
Läufe und eine 10er- sowie eine 20er-Reihe mit vertauschten
Compilerpositionen. Beide Compiler verwenden pro Reihe identische
Quellen und Cacheinhalte. Die erste, vor der Änderung erhobene Reihe
dokumentiert den Ausgangsstand separat. Das System lief mit macOS
15.8.1 (24H32), 16 GiB RAM und Netzstrom. Die beiden gemessenen
Distributionen unterscheiden sich bei den JAR-Einträgen nur in
`DeclarationIndexer.class` und dem CLI-Git-Stempel. Die neue
Distribution enthält den Produktdiff von `03784456` vor dessen Commit.

Das Deklarationsfenster reicht vom Eintritt in
`DeclarationIndexer.index()` bis zur Rückgabe des eingefrorenen Indexes.
Es enthält Vorbereitung, ID-Vergabe und defensive Kopien. Das breitere
Prio-1b-Fenster umfasst zusätzlich Modellindex und Import-Closure.
Die Sonde zählt Erzeugungen und Durchläufe und erfasst Wall-Clock,
CPU-Zeit und Allokationen des aufrufenden Threads. Ihre Binärdateien
entstehen temporär unter `build/` und wurden nach der Messung entfernt.
Die uninstrumentierten Prozess- und API-Zeiten
stammen aus separaten Läufen.

Für die CLI-Reihen die ARP-Eingaben und beide Caches nach
[Prio 1](compiler-model-resolution-performance.md#referenzen-und-wiederholung)
bereitstellen. Das Beispiel setzt voraus, dass der Arbeitsbranch
ausgecheckt ist. Die lokale Skriptkopie übernimmt ausschliesslich
die bereits dokumentierte Anpassung der ARP-Exit-Erwartung.

```sh
export JAVA_HOME="$HOME/.sdkman/candidates/java/25.0.3-tem"
export PATH="$JAVA_HOME/bin:$PATH"
study="$PWD/build/declaration-index-simplification"
mkdir -p "$study"
git worktree add --detach "$study/base-worktree" e4fa5fd30c2e288a0ddbca57c21be9d7b57df999
"$study/base-worktree/gradlew" -p "$study/base-worktree" :interlis-compiler-cli:installDist
./gradlew :interlis-compiler-cli:installDist
base="$study/base-worktree/interlis-compiler-cli/build/install/interlis-compiler"
new="$PWD/interlis-compiler-cli/build/install/interlis-compiler"
sed 's/expected = 4 if compiler == "baseline" and case != "B5" else 1/expected = 1/' \
  tools/verification/model-resolution-benchmark.py > "$study/benchmark.py"
benchmark() {
  python3 "$study/benchmark.py" --java "$JAVA_HOME/bin/java" \
    --reference "$HOME/apps/ili2c-5.6.8/ili2c.jar" \
    --arp build/model-resolution-benchmark/arp-source \
    --arp-modern "$HOME/.interlis-cache" --arp-reference "$HOME/.ilicache" "$@"
}
benchmark --baseline "$base/bin/interlis-compiler" --out "$study/repro-base"
benchmark --baseline "$base/bin/interlis-compiler" --current "$new/bin/interlis-compiler" \
  --out "$study/repro-paired"
benchmark --baseline "$new/bin/interlis-compiler" --current "$base/bin/interlis-compiler" \
  --runs 20 --out "$study/repro-reverse"
benchmark --baseline "$base/bin/interlis-compiler" --current "$new/bin/interlis-compiler" \
  --runs 20 --cases B4v B6 B7 --out "$study/repro-confirm"
```

Die API-Probe verwendet die vollständig aufgelöste `IlisMeta16`-Quelle
aus dem Testbestand. `fresh` übergibt keine Wiederverwendung.
`unchanged` verwendet Vorgängersnapshot und Syntax. `edited` fügt
der Quelle einen Kommentar hinzu und prüft die stabilen Symbol-IDs
bei neu geparster Syntax. Für eine kalte Analyse verwende `fresh 0 1`
in zehn getrennten JVMs je Stand. Verwende für die aufgewärmten
API-Reihen `80 40` je Modus in vier alternierenden Prozesspaaren.
Die zusätzlichen Reihen messen `edited 100 50` in acht und `fresh 80 40`
in sechs Prozesspaaren.

```sh
javac --module-path "$base/lib" --add-modules guru.interlis.compiler \
  -d "$study/core" tools/verification/DeclarationIndexStudy.java
fixture=testdata/conformance/metamodel/IlisMeta16.ili
# Für den neuen Stand dist=$new und tree=$PWD setzen.
dist="$base"
tree="$study/base-worktree"
/usr/bin/time -l -p java --module-path "$dist/lib" --add-modules guru.interlis.compiler \
  -cp "$study/core" DeclarationIndexStudy "$fixture" fresh 80 40

source="$tree/interlis-compiler/src/main/java/guru/interlis/compiler/internal/DeclarationIndexer.java"
probe="$study/probe"
python3 tools/verification/declaration-index-probe.py "$source" "$dist/lib" "$probe"
set -- --add-modules jdk.management --add-reads guru.interlis.compiler=java.management \
  --add-reads guru.interlis.compiler=jdk.management \
  --patch-module "guru.interlis.compiler=$probe/classes"
java "$@" --module-path "$dist/lib" -cp "$study/core" \
  DeclarationIndexStudy "$fixture" fresh 60 30
JAVA_OPTS="$*" "$dist/bin/interlis-compiler" check --cache "$study/repro-base/arp-modern" \
  --proxy 127.0.0.1 --proxyPort 9 \
  "$study/repro-base/B5/SO_ARP_SEin_Konfiguration_20250115.ili"
```

Die gemessenen Einzelwerte liegen als [CLI-Reihen](compiler-declaration-index-cli.csv),
[API-Zeiten](compiler-declaration-index-api.csv),
[API-Prozessdaten](compiler-declaration-index-api-process.csv) und
[Deklarationssonde](compiler-declaration-index-detail.csv) bei.
Die vollständigen lokalen Rohprotokolle, einschliesslich Aufwärmung,
und die Prüfberichte liegen unter `build/declaration-index-simplification/`
bzw. den regulären Gradle-Ausgabepfaden.

### Funktionale Prüfung und Reviews

- Die fünf JVM-Modultests liefen erfolgreich mit 901 Compiler-, 159 CLI-,
  31 Workspace-, 117 Repository- und 100 LSP-Tests. Die
  Charakterisierungstests liefen zusätzlich vor der Implementierung.
- `./gradlew codebergConformance` prüfte 593 Fälle. 574 bestanden,
  19 waren erwartete Abweichungen. Die Suite meldete keine neuen
  Fehler oder unerwarteten Erfolge.
- `./gradlew "-PnodeExecutable=$INTERLIS_NODE" :interlis-wasm-teavm:teavmJsTest :interlis-wasm-teavm:teavmWasmTest`
  prüfte mit Node 24.22.0 je acht Fälle in den generierten
  JavaScript- und WasmGC-Laufzeiten, einschliesslich deklarations-
  und dokumentübergreifender Bindung.
- Der CLI-Vergleich prüfte Exitcodes, Diagnosen samt Positionen,
  HTTP-Requests und bytegleiche Locks. Für den Vergleich der
  Textausgaben wurden Git-Stempel und Abschlusszeiten normalisiert.
  B4, B4v und B5 lieferten bei beiden Ständen Exit 1 mit den sieben
  bekannten `ILI-SEM-0010`-Meldungen. Ili2c 5.6.8 lieferte dort Exit 0.
- Die Linkprüfung der versionierten Dateien prüfte 43 Dokumente
  und 549 Links erfolgreich. Der zusätzlich ausgeführte Standardaufruf
  fand defekte Links in unversionierten GraalVM-Dateien unter `target/`.

OpenCode 2.0.28 verwendete in den unabhängigen Lesereviews den
authentifizierten direkten Provider `deepseek` mit Modell
`deepseek-flash`. Das Ursachenreview verlangte eine Gegenprobe
für eine gefüllte Altzuordnung ohne Treffer. Der Test mit zwei
verschiedenen Quellen deckt sie ab. Der bereits vorhandene
`IdentityReuseContractTest` prüft den Übergang von einer eindeutigen
Deklaration zu einem Duplikat samt Kind. Das Implementierungsreview
bestätigte Identitätsvergabe, Besitzerketten, defensive Kopien und
Abbruchprüfungen ohne blockierenden Befund.

Das Abschlussreview berechnete die B5-Mediane aus den Einzelwerten
nach und bestätigte 30.04 % weniger Allokation. Es fand keine
reproduzierbare Performance-Regression und hielt die
CLI-Medianüberschreitungen bei B4v und B7 sowie die
wechselnden RSS-Spitzen ausdrücklich fest. Auf seinen Hinweis sind
die zwei B5-Baseline-Messreihen oben benannt. Die Nachprüfung
bestätigte die Abgrenzung und die gepoolten CLI-Verhältnisse.

| Commit | Inhalt |
|---|---|
| `f913d801` | Baseline und Charakterisierung der Indexverträge |
| `03784456` | Direkte Veröffentlichung bei unveränderten IDs |
| `9db6b0fb` | Messwerte, Reproduktion und Abschlussreview |

## Prio 1d – Inhaltsverifikation im Repositorypfad

Ausgangsbasis ist `origin/main` bei
`b6a5c386b2ddc52fc001872038de7234968bbc14`, einschliesslich Prio 1c.
Die Prio-1b-Messung bei `e4fa5fd30c2e288a0ddbca57c21be9d7b57df999`
hat die SHA-256-Durchläufe, MD5-Prüfungen und UTF-8-Umwandlungen im
Repositorypfad einzeln sichtbar gemacht. Zuständigkeiten und Dateiformat
folgen dem [Repositoryvertrag](../contracts/repositories.md#cache-nach-ili2c).

### Verifikationsgrenzen und Änderungsumfang

| Prüfung | Aktueller Ort | Einordnung | Begründung | Änderung |
|---|---|---|---|---|
| SHA-256 von Dateibytes gegen den angeforderten Digest | `DirectoryContentStore.lookup`, danach `VerifiedContent` | Ein Nachweis erforderlich | Der Konstruktor prüft die defensive Kopie und hält genau diese unveränderlichen Bytes. | Konstruktor als alleinige Prüfung, nur seine Digestabweichung ergibt einen Miss. |
| SHA-256 zur Bildung von `LoadedSource` | `HttpSourceLoader.decode` beim URL-Treffer | Redundant | Der URL-Verweis bestimmt den Digest im konkreten Directory-Store. Dessen `VerifiedContent` liefert Digest und defensive Kopie derselben Bytes. | Digest aus diesem Objekt verwenden. |
| MD5 gegen den Index | `HttpSourceLoader.load` und `VerifiedLoader.load` | Beide erforderlich | HTTP entscheidet über erneute Beschaffung und Publikation. Die Closure prüft, was ihr Loader tatsächlich geliefert hat. | Bestehende Prüfstellen behalten. |
| SHA-256 zur Ermittlung der Byteidentität, danach Verifikation der defensiven Kopie | HTTP-Download bzw. archivierende Closure und `VerifiedContent` | Erster Digest erforderlich, Folgedurchlauf lokal redundant | Der öffentliche Konstruktor prüft generell die eigene Kopie gegen den angegebenen Digest. Eine gemeinsame Erzeugung aus nicht verifizierten Bytes hätte einen zusätzlichen Konstruktionspfad zur Folge. | Bestehenden Konstruktionspfad beibehalten. |
| UTF-8-Rekodierung, SHA-256 und Vergleich der behaupteten Quellenidentität | `VerifiedLoader.load` nach `SourceLoader` | Erforderlich | Der öffentliche `LoadedSource` prüft nur Nullfreiheit. Die Closure erhält Text und eine behauptete Originalbyteidentität. | Rekodierung und Prüfung an der Loader-Grenze beibehalten. |
| Pin-/Lock-Nachweis für einen expliziten Digesttreffer | `VerifiedLoader.load` im Offlinepfad | Digestvergleich erforderlich, weiteres Hashen redundant | Ein eigener Store kann ein korrekt verifiziertes Objekt unter dem falschen angeforderten Digest liefern. Bei Gleichheit sind dessen unveränderliche Bytes der Nachweis. | Objekt- und Solldigest vergleichen, vorhandene Bytes auch für MD5 verwenden. |
| SHA-256 für ausgewählte Workspacequellen bzw. Lockmodelle | `recordSelected` | Separater Identitätsvertrag | Der Pfad prüft auch Editor-/Workspacequellen ohne Loader-Ergebnis. Indexdigests werden bereits aus dem verifizierten Ergebnis übernommen. | Bestehende Lock-Erzeugung beibehalten. |

Ein frischer HTTP-Treffer lädt das referenzierte Digestobjekt, prüft
Grösse und gegebenenfalls Index-MD5 und dekodiert strikt UTF-8. Ein
fehlender, beschädigter oder MD5-abweichender Treffer führt zum Download.
Ein abgelaufener Eintrag wird online vor dem Inhaltslookup ausgesondert.
Der kalte Download bezieht seinen Digest aus den empfangenen Bytes und
publiziert nur vollständig empfangene, strikt dekodierbare Bytes mit
passender MD5. Abweichende MD5 lässt den bisherigen URL-Stand bestehen
und bleibt ein Fehler in der Closure. Bei `no-store` und gültiger MD5
entfällt die Publikation und der bisherige URL-Verweis wird entfernt.
HTTP ohne persistenten Cache erzeugt ebenfalls den Digest des Downloads.
Die Closure kann für Locks archivieren, soweit Herkunft und
Schreibzuständigkeit das vorsehen.

Offline ohne Pin bezieht der Loader die Bytes aus seinem aktuellen
URL-Verweis ohne Altersprüfung. Die Closure prüft weiterhin Ergebnis,
Index-MD5 und Grenzen und kann fehlende Archivobjekte ergänzen. Offline
mit Pin oder Lock liefert der Store direkt das Digestobjekt.
Die Quellenidentität kommt aus dem angeforderten Locator, da dasselbe
Digestobjekt mehreren Quellen gehören kann. Strikte Dekodierung,
Byte-/Textgrenzen, Cancellation, MD5 und die Erkennung widersprüchlicher
Ergebnisse gelten bei beiden Offlinepfaden.

`RoutingSourceLoader` reicht den CacheRequest an HTTP weiter und
`HostRepositories.Access` legt die Zuständigkeit für Schreibvorgänge fest.
`CoalescingSourceLoader` teilt nur gleichzeitige Anfragen mit gleichem
Request. Es gilt weiterhin die öffentliche Loader-Grenze. `ProjectSourceLoader`
verwaltet lokale LSP-Projektdateien separat. Eigene Loader dürfen den
CacheRequest über die Defaultmethode ignorieren. Eigene Stores liefern einen
`VerifiedContent`, dessen Digest für genau seine defensiv kopierten Bytes
gilt. Die Closure prüft zusätzlich die Übereinstimmung mit dem erwarteten
Digest. Herkunftsstrings werden für die bestehende Archivierungsentscheidung
verwendet. Der SHA-256 der Originalbytes, Index-MD5, der UTF-16-BE-Fingerprint
von SourceText sowie Syntax-, Resolver- und Compilerfingerprints bleiben
getrennte Verträge.

### Baseline vor der Implementierung

Die unveränderte, separat gebaute CLI wurde unter macOS ARM64 mit
Temurin 25.0.3 und ili2c 5.6.8 gemessen. Je Fall liefen drei vorbereitende
und zehn gemessene Prozesse pro verfügbarer CLI. Alle B3-Treffer nach
der kalten Vorbereitung blieben ohne HTTP-Zugriff. B7 lud die vollständige
kleine Closure auf dem lokalen Testserver. B4, B4v und B5 lieferten die
bekannten sieben `ILI-SEM-0010`-Meldungen und Exit 1. Alle anderen
interlis-compiler-Fälle lieferten Exit 0.

Eine separate temporäre JPMS-Sonde mass die Originalbyteoperationen
im Repositorymodul. Die Tabelle enthält feste Zähler und Mediane aus
drei gemessenen Prozessen je Fall. Die Verifikationszeiten und
-allokationen summieren SHA-256 und MD5 ohne überlappende Messfenster.
Decoder, Rekodierungen, defensive Kopien und Dateilesen werden getrennt
gezählt. Die Zahl der Kopien bezieht sich auf die expliziten defensiven
Kopien von `VerifiedContent`.

| Fall | SHA-256 Aufrufe / Bytes | MD5 Aufrufe / Bytes | UTF-8-Dekodierung / Loader-Rekodierung | Kopien | Hashallokation B | Hash-CPU / Wall ms |
|---|---:|---:|---:|---:|---:|---:|
| B3 | 15 / 4 949 | 4 / 394 | 3 / 3 | 6 | 390 696 | 14,37 / 16,88 |
| B5 | 33 / 7 221 247 | 8 / 36 040 | 7 / 7 | 14 | 7 638 760 | 79,67 / 82,51 |
| B7 | 12 / 3 785 | 4 / 394 | 3 / 3 | 6 | 28 784 | 1,80 / 1,83 |
| Pin | 15 / 4 949 | 4 / 394 | 3 / 3 | 6 | 390 696 | 9,03 / 9,55 |
| Offline | 15 / 4 949 | 2 / 197 | 3 / 3 | 6 | 389 688 | 10,17 / 10,39 |
| Replay | 15 / 4 949 | 2 / 197 | 3 / 3 | 6 | 389 688 | 9,23 / 9,27 |

Von den 33 B5-SHA-256-Aufrufen entfallen je sieben auf den
Dateilookup, die unveränderliche Kopie, die HTTP-Ausgabe und die
Resolververifikation. Fünf Aufrufe bilden die Digests ausgewählter
Modelle. Die sieben HTTP-Quellen umfassen zusammen 1 799 660 Bytes,
davon 1 780 081 Bytes in zwei Modellindizes. In B3 entfallen je drei
Aufrufe auf diese vier Beschaffungsstellen sowie drei auf die
ausgewählten Modelle. Erfolgreiche Cachetreffer kopieren nur für die
Unveränderlichkeit des Objekts und bei Zugriff auf sein Bytearray.

[CLI-Rohwerte](compiler-content-verification-cli.csv) und
[Detailrohwerte](compiler-content-verification-detail.csv) enthalten die
Einzelmessungen. Die gezielten Charakterisierungstests für Cachebytes,
HTTP-Herkunft, veränderte Loader-Ergebnisse und einen Store mit fremdem
Digest liefen erfolgreich auf der Ausgangsimplementierung.

Das unabhängige Planreview mit OpenCode 2.0.28 und dem authentifizierten
direkten Provider `deepseek/deepseek-flash` verlangte einen auf
Digestabweichungen begrenzten Cachemiss, Bytegrössen- und MD5-Prüfung
beim HTTP-Hit sowie originäre SHA-256-Berechnung für Downloads.
Es bestätigte die getrennten MD5-Zuständigkeiten. Seine beiden
Einwände zum Offlinepfad bezogen sich auf eine Auslegung ohne Vergleich
mit dem angeforderten Digest bzw. auf das Entfernen der Prüfung externer
Loader. Beide Prüfgrenzen bleiben Teil des Plans. Der Offlinepfad
erhält ein eigenes Review des tatsächlichen Diffs.

### Directory- und HTTP-Cache

`DirectoryContentStore.lookup` prüft weiterhin die Dateigrösse. Bei einem
Digestfehler der defensiven Konstruktor-Kopie liefert der Store einen
Miss. Der eng begrenzte paketprivate Fehler bleibt ein
`IllegalArgumentException` mit derselben Meldung. Der konkrete
Exception-Untertyp ist bei einem direkten fehlerhaften Konstruktoraufruf
beobachtbar. Ein beschädigter Eintrag wird jetzt vor der Ablehnung
defensiv kopiert und erzeugt diese Exception.

Der HTTP-Loader dekodiert bei URL-Treffern die Kopie des Digestobjekts
und übernimmt dessen SHA-256. Der Store ist konkret und final
(`DirectoryContentStore`), und HTTP nutzt dessen Lookup mit dem Digest
aus der URL-Quittung. Die Möglichkeit eines eigenen ContentStore gilt
am Offline-Archivzugriff der Closure. Download, SHA-256-Erzeugung und
Prüfung der zur Publikation bestimmten Kopie bleiben getrennt.
Das konkrete Cache-/HTTP-Review akzeptierte beide Entfernungen.
Die im Planreview geforderte Grössenprüfung und der gezielte Miss sind
im Diff enthalten. Eine HTTP-Prüfung auf abweichende Schlüssel eines
kundenspezifischen Stores hat hier keinen entsprechenden Aufrufer.

Der vollständige Repository-Testtask war erfolgreich. Die instrumentierte
Zwischenmessung reduzierte B3 von 15 auf 9 und B5 von 33 auf 19
SHA-256-Aufrufe. B7 blieb bei zwölf. Pro B5-Cachetreffer entfallen
zwei Durchläufe über dieselben Bytes, auch über jeden der beiden grossen
Modellindizes.

### Offline-Pins und Lock-Replay

Im Offlinepfad mit erwartetem Digest vergleicht die Closure diesen mit
`VerifiedContent.digest()`. Das lehnt auch einen eigenen Store ab, der
unter dem gefragten Schlüssel korrekt verifizierte Bytes eines anderen
Inhalts liefert. Dieselbe defensive Bytekopie ist Eingabe für die
Grössenprüfung, die strikte UTF-8-Dekodierung und die spätere MD5-Prüfung.
Es entfällt damit neben dem direkten Neu-Hash auch die UTF-8-Rückkodierung
mit SHA-256 im allgemeinen Ergebnispfad. Der abgelehnte Store-Treffer
bleibt `PIN_MISMATCH`. Die Cachebeobachtung erfolgt weiterhin zum
Zeitpunkt des Store-Lookups.

Für Ergebnisse eines Loaders gelten die bisherige Rekodierung,
SHA-256-Prüfung und Prüfung der angeforderten SourceId. So bleiben
eigene Loader, ein ignorierter CacheRequest und verändernde Decorator
abgesichert. Die getrennte Prüfung der Index-MD5 bleibt bestehen.
`InMemoryContentStore` und `recordSelected` liegen ausserhalb der
geänderten Nachweispfade.

Das unabhängige Offline-Review akzeptierte beide SHA-256-Entfernungen
und die entfallene Rückkodierung nach dem expliziten Digestvergleich.
Der gemeldete Unterschied in der Reihenfolge der Cancellation-Prüfung
liess sich im Diff nicht bestätigen. Die Prüfung steht in beiden Fassungen
nach Erzeugung des Offline-Ergebnisses und vor der gemeinsamen
Textbudget-, Konflikt- und MD5-Prüfung. Die gemeinsame Schreibbedingung
schliesst den Offlinepfad mit bekanntem Digest weiterhin aus.

Weitere Hinweise aus der Analyse betreffen bestehendes Verhalten.
`String.getBytes(UTF_8)` ersetzt unpaarige UTF-16-Surrogate eigener Loader.
Die Prüfung dort belegt die Konsistenz mit der UTF-8-Rekodierung des
gelieferten Texts. Direkte Offline-HTTP-Aufrufe prüfen Abbruch vor dem
Lookup. Die Closure prüft ihn erneut nach Rückkehr des Loaders.
URL-Publikation kann vor einem späteren Pin-Fehler erfolgen. `no-store`
entfernt den URL-Verweis, bereits archivierte Digestobjekte bleiben
erreichbar. Datei-Loader ermöglichen keine ungepinnte Offlinebeschaffung.
Herkunft und HTTP-Schreibzuständigkeit steuern die bisherige Archivierung.
Die Index-MD5 bleibt eine Konsistenzprüfung mit dem bisherigen
`PIN_MISMATCH` bei Abweichung. Redirectpolicy, Reihenfolge der
Workspace-Revisionsprüfung und Fallback bei nicht unterstütztem atomarem
Move folgen weiterhin ihren bestehenden Verträgen.

### Detailvergleich und funktionale Abnahme

Die gepaarte, instrumentierte Reihe enthält drei vorbereitende und zehn
gemessene Prozesse je Stand und Fall. Die Summen in den beiden letzten
Zeitspalten umfassen alle SHA-256- und MD5-Operationen der Sonde.
Volumina sind Byteanzahlen pro Prozess, Zeiten sind Mediane in ms.
Bei den Allokationen zählt der Thread-Zähler sämtliche während einer
gemessenen Operation erzeugten Bytes, einschliesslich Hash-Arbeitsarrays.

| Fall | SHA-256 vorher → neu | SHA-256 Bytes vorher → neu | MD5 Aufrufe / Bytes je Stand | UTF-8 Loader-Rekodierung vorher → neu | Defensive Kopien / Bytes je Stand | Hash-CPU vorher → neu | Hash-Wall vorher → neu |
|---|---:|---:|---:|---:|---:|---:|---:|
| B3 | 15 → 9 | 4 949 → 2 621 | 4 / 394 | 3 → 3 | 6 / 2 328 | 8,99 → 8,68 | 9,16 → 8,89 |
| B5 | 33 → 19 | 7 221 247 → 3 621 927 | 8 / 36 040 | 7 → 7 | 14 / 3 599 320 | 72,55 → 36,34 | 72,95 → 37,85 |
| B7 | 12 → 12 | 3 785 → 3 785 | 4 / 394 | 3 → 3 | 6 / 2 328 | 1,75 → 1,75 | 1,78 → 1,82 |
| Pin | 15 → 9 | 4 949 → 2 621 | 4 / 394 | 3 → 3 | 6 / 2 328 | 8,86 → 8,29 | 8,97 → 8,45 |
| Offline | 15 → 9 | 4 949 → 2 621 | 2 / 197 | 3 → 3 | 6 / 2 328 | 8,67 → 8,05 | 8,80 → 8,16 |
| Replay | 15 → 6 | 4 949 → 1 457 | 2 / 197 | 3 → 0 | 6 / 2 328 | 8,62 → 7,69 | 8,75 → 7,88 |

| Fall | Allokationen SHA-256 + MD5 vorher → neu, B | Allokationen aller gemessenen Hash-, UTF-8- und Kopieroperationen vorher → neu, B |
|---|---:|---:|
| B3 | 390 696 → 378 632 | 399 896 → 387 880 |
| B5 | 7 638 760 → 4 016 584 | 27 181 880 → 23 559 752 |
| B7 | 28 784 → 28 784 | 37 984 → 37 984 |
| Pin | 390 696 → 378 632 | 399 896 → 387 880 |
| Offline | 389 688 → 377 624 | 398 888 → 386 872 |
| Replay | 389 688 → 371 592 | 399 944 → 380 680 |

In Replay entfallen pro Digestobjekt drei Originalbyte-Hashdurchläufe.
Der Store prüft seine unveränderliche Kopie. Die Closure vergleicht den
Objektdigest mit dem Sollwert und verwendet die Bytes für die Index-MD5.
Die drei Digests aus `recordSelected` bleiben in der Reihe enthalten.
Die Zahl der Dekodierungen beträgt sieben je Stand für B5 und drei
für jeden anderen Detailfall. Auch die separaten XML-Rekodierungen und
defensiven Kopien sind im Detail-CSV ausgewiesen.

Die fünf JVM-Tasks waren erfolgreich. Die nativen Reports enthalten
119 Repository-, 159 CLI-, 901 Compiler-, 31 Workspace- und 100 LSP-Tests
ohne Fehler oder Skips. Gradle verwendete die gültigen Compiler- und
Workspace-Ergebnisse wieder. Codeberg lieferte 574 PASS und 19 erwartete
XFAIL in 593 Fällen. Die installierten Prozesse meldeten 22 Cache-,
17 Netzwerk- und 11 Redirectprüfungen sowie einen erfolgreichen
LSP-Lifecycle mit Node 24.22.0.

### Uninstrumentierte Performanceabnahme

Verglichen wurden die installierten Distributionen von `b6a5c386`
und `bb59834a`. Die beiden vollständigen A/B-Reihen umfassen zehn und
20 gemessene Prozesse pro Stand. Die zweite Reihe tauscht die Rollen
der Distributionen in der Rotation. Die Bestätigungsreihen ergänzen
je 20 Prozesse für B6/B7 und B3/Pin. Die Tabelle verwendet alle A/B-Werte,
also 50 Prozesse für diese vier Fälle und 30 für die übrigen.
Die vorab gemessene Baseline-Reihe dokumentiert den Ausgangsstand
und geht nicht in die zeitgleichen Verhältnisse ein.

Wall-Clock-Angaben in ms zeigen Median [Minimum, Maximum, p90].
CPU ist der Median aus User- und Systemzeit in ms. RSS zeigt den Median
und den grössten Peak pro Stand in MiB.

| Szenario | Baseline | Neu | Neu / Baseline | Abnahme | ili2c-Median | CPU Baseline / Neu | RSS-Median Baseline / Neu | RSS-Maximum Baseline / Neu |
|---|---:|---:|---:|---|---:|---:|---:|---:|
| B1 | 265.5 [252.5, 392.3, 313.3] | 263.6 [248.9, 297.1, 286.0] | 0.9926 | Soll erfüllt | 121.9 | 530 / 525 | 102.1 / 101.8 | 104.9 / 104.2 |
| B2 | 305.4 [292.3, 351.9, 331.9] | 304.7 [291.0, 425.4, 334.2] | 0.9977 | Soll erfüllt | 123.4 | 605 / 605 | 110.2 / 109.9 | 111.2 / 112.3 |
| B3 | 335.7 [309.9, 485.8, 370.4] | 333.1 [307.4, 761.3, 368.0] | 0.9921 | Soll erfüllt | 140.2 | 675 / 670 | 113.1 / 113.0 | 114.6 / 114.9 |
| B4 | 999.7 [899.2, 1248.1, 1123.3] | 977.4 [851.3, 1479.1, 1045.1] | 0.9777 | Soll erfüllt | 1152.1 | 3215 / 3230 | 297.7 / 295.0 | 302.6 / 298.7 |
| B4v | 1005.7 [947.3, 1124.2, 1061.3] | 986.6 [938.7, 1126.6, 1066.9] | 0.9811 | Soll erfüllt | 1155.4 | 3290 / 3240 | 297.6 / 295.1 | 301.1 / 298.6 |
| B5 | 836.3 [779.9, 914.1, 879.3] | 796.1 [761.8, 1182.9, 855.8] | 0.9519 | Soll erfüllt | 324.0 | 2710 / 2590 | 214.4 / 208.6 | 219.8 / 218.1 |
| B6 | 400.2 [376.7, 685.6, 435.4] | 402.0 [379.5, 509.8, 458.4] | 1.0045 | Soll verfehlt | 931.2 | 990 / 995 | 131.7 / 129.4 | 136.6 / 137.1 |
| B7 | 444.1 [426.8, 538.6, 464.0] | 446.4 [428.9, 518.1, 460.5] | 1.0051 | Soll verfehlt | 159.1 | 980 / 985 | 146.1 / 146.6 | 149.5 / 151.0 |
| Pin | 327.5 [314.8, 745.8, 355.0] | 328.9 [316.2, 492.4, 340.8] | 1.0042 | Soll verfehlt | | 660 / 660 | 113.1 / 112.7 | 114.7 / 114.4 |
| Offline | 328.4 [316.3, 383.3, 342.6] | 324.2 [315.0, 463.6, 345.4] | 0.9872 | Soll erfüllt | | 660 / 650 | 113.2 / 112.8 | 114.1 / 115.2 |
| Replay | 326.0 [315.9, 386.4, 350.6] | 324.7 [310.8, 411.7, 344.7] | 0.9960 | Soll erfüllt | | 650 / 650 | 112.8 / 112.9 | 114.6 / 114.3 |

Das B5-Ziel von mindestens 10 ms ist belegt. Die beiden Reihen liefern
Medianvorteile von 50.3 und rund 35 ms, gepoolt 40.3 ms. Der Median
der gepaarten Differenzen beträgt −46.3 ms. Das 95%-Bootstrapintervall
aus 5000 Stichproben der gepaarten Differenzen liegt bei
[−65.8, −17.4] ms, als positiver Zeitgewinn ausgedrückt bei
[17.4, 65.8] ms. Der Faktor zu ili2c bleibt in B5 bei rund 2.46.
Die bekannten semantischen Abweichungen bleiben bei B4, B4v und B5
gleich.

Die formale Performanceabnahme bleibt offen. B6, B7 und Pin überschreiten
das verbindliche Medianverhältnis 1.00 auch nach dem Zusammenfassen
aller A/B-Reihen. Die Mediane der gepaarten Differenzen betragen
+0.20, +1.90 und +0.26 ms. Ihre 95%-Bootstrapintervalle sind
[−2.67, +6.98], [−2.19, +5.38] und [−2.25, +3.73] ms.
Die Richtungen der Einzellaufpaare und die CPU-Zeiten belegen keine
reproduzierbare Laufzeitregression. B6 arbeitet mit lokalen Modellen.
In B7 sind SHA-256-, MD5-, UTF-8- und Kopierarbeit in der Sonde gleich.
Bei Pin entfallen sechs Originalbyte-Durchläufe. Aus den Prozess-RSS-Werten
ergibt sich keine relevante reproduzierbare Speicherzunahme.
Die formale Schranke wird unabhängig von diesen Befunden ausgewiesen.

In einer getrennten A/A-Gegenprobe liefen beide Rollen mit derselben
Baseline-Distribution. Bei je 20 Prozessen lag der Medianunterschied
für B6 bei +12.54 ms und für B7 bei +2.04 ms. Die A/A-Werte quantifizieren
die Messstreuung und gehen nicht in die A/B-Tabelle ein.

Die A/B-Protokolle zeigen gleiche Exitcodes, Diagnosen, ausgewählte
Modellversionen und HTTP-Beschaffung. Die kontrollierte Gegenstelle
erhielt nach der B3-Vorbereitung keine warmen Requests und bei jedem
B7-Lauf genau den Index und beide Modelle. Die B3-Resolution-Locks der
beiden Stände waren in jeder Reihe bytegleich. Separate `analyze`-Läufe
mit denselben ARP-Eingaben und Cachebytes erzeugten auch für B4 und B5
bytegleiche Locks mit SHA-256
`bce50525f48f0d3818b6436979242274898572003246bb7f58857cf33056ab79`.
`javap -public` lieferte für alle vier geänderten Klassen identische
öffentliche Signaturen.

### Reproduktion

Für die ARP-Eingaben und geprüften Cachebestände gelten die
[Prio-1-Referenzen](compiler-model-resolution-performance.md#referenzen-und-wiederholung).
Die Messung lief auf einem MacBook Air M1 (MacBookAir10,1, macOS 15.8.1)
am Netzteil. Für beide Stände und ili2c diente dieselbe
Temurin-Installation 25.0.3+9. Die Benchmarkkopie setzt die ARP-Erwartung
für beide interlis-compiler-Stände auf Exit 1. Der Benchmark verwendet
frische JVMs und rotiert
die Startreihenfolge. Warm- und Kaltläufe prüfen die HTTP-Zugriffe
auf der kontrollierten Gegenstelle.

```sh
export JAVA_HOME="$HOME/.sdkman/candidates/java/25.0.3-tem"
export PATH="$JAVA_HOME/bin:$PATH"
study="$PWD/build/repository-content-verification"
base="$study/base-worktree"
mkdir -p "$study"
git worktree add --detach "$base" b6a5c386b2ddc52fc001872038de7234968bbc14
"$base/gradlew" -p "$base" :interlis-compiler-cli:installDist
./gradlew :interlis-compiler-cli:installDist
base_dist="$base/interlis-compiler-cli/build/install/interlis-compiler"
new_dist="$PWD/interlis-compiler-cli/build/install/interlis-compiler"
sed 's/expected = 4 if compiler == "baseline" and case != "B5" else 1/expected = 1/' \
  tools/verification/model-resolution-benchmark.py > "$study/benchmark.py"
benchmark() {
  python3 "$study/benchmark.py" --java "$JAVA_HOME/bin/java" \
    --reference "$HOME/apps/ili2c-5.6.8/ili2c.jar" \
    --arp build/model-resolution-benchmark/arp-source \
    --arp-modern "$HOME/.interlis-cache" --arp-reference "$HOME/.ilicache" "$@"
}
benchmark --baseline "$base_dist/bin/interlis-compiler" --out "$study/baseline"
benchmark --baseline "$base_dist/bin/interlis-compiler" \
  --current "$new_dist/bin/interlis-compiler" --out "$study/paired"
cmp "$study/paired/baseline/closure.xml" "$study/paired/current/closure.xml"
benchmark --baseline "$new_dist/bin/interlis-compiler" \
  --current "$base_dist/bin/interlis-compiler" --runs 20 --out "$study/paired-reverse"
cmp "$study/paired-reverse/baseline/closure.xml" "$study/paired-reverse/current/closure.xml"
benchmark --baseline "$base_dist/bin/interlis-compiler" \
  --current "$new_dist/bin/interlis-compiler" --runs 20 --cases B6 B7 --out "$study/paired-confirm"
benchmark --baseline "$base_dist/bin/interlis-compiler" \
  --current "$new_dist/bin/interlis-compiler" --runs 20 --cases B3 pin --out "$study/paired-confirm-pin"
benchmark --baseline "$base_dist/bin/interlis-compiler" \
  --current "$base_dist/bin/interlis-compiler" --runs 20 --cases B6 B7 --out "$study/baseline-control"

python3 tools/verification/repository-content-probe.py "$base" "$base_dist" "$study/probe-baseline"
python3 tools/verification/repository-content-probe.py "$PWD" "$new_dist" "$study/probe-current"
benchmark --baseline "$study/probe-baseline/interlis-compiler" \
  --cases B3 B5 B7 pin offline replay --runs 3 --out "$study/baseline-detail"
benchmark --baseline "$study/probe-baseline/interlis-compiler" \
  --current "$study/probe-current/interlis-compiler" \
  --cases B3 B5 B7 pin offline replay --runs 10 --out "$study/paired-detail"

python3 tools/verification/repository-content-evidence.py process "$study/cli.csv" \
  "$study/baseline" "$study/paired" "$study/paired-reverse" \
  "$study/paired-confirm" "$study/paired-confirm-pin" "$study/baseline-control"
python3 tools/verification/repository-content-evidence.py detail "$study/detail.csv" \
  "$study/baseline-detail" "$study/cache-detail" "$study/paired-detail"
```

Die Zwischenreihe `cache-detail` verwendete den Cache-/HTTP-Commit
`ff9a7ead` mit derselben Sonde. Der Aufruf entspricht `baseline-detail`
mit den Fällen `B3 B5 B7 offline replay` und dem Launcher dieses Stands.

Die [Sonde](../../tools/verification/repository-content-probe.py) schreibt
temporäre Javaquellen und Klassen unter `build/`. In der Installation
bleiben die Gradle-Artefakte unverändert. Nur die Instrumentierungs-Launcher
aktivieren das gepatchte Modul. Die Sonde misst auf dem aufrufenden Thread.
`sha.selected` erfasst die Digests zur Modell-/Lockauswahl,
`encode-lock-xml` die Dekodierung des Lock-Dokuments über seine XML-Bytes.
`encode-index` und `encode-site` zählen eigene Rekodierungen der XML-Leser.
Die Text-, Syntax-, Resolver- und Compilerfingerprints sind ausserhalb
dieser Originalbyte-Messung. Die [CSV-Extraktion](../../tools/verification/repository-content-evidence.py)
verdichtet `runs.jsonl` beziehungsweise die `CONTENT`-Zeilen der Prozesslogs.
Die Variante `baseline` steht in `paired-reverse` wegen des
Rollentauschs für den neuen Stand, in `cache-detail` für den Stand nach
der Cache-/HTTP-Bereinigung. In den anderen Reihen steht sie für den
Ausgangscommit. In `baseline-control` laufen auch die `current`-Prozesse
mit der Baseline.

Die funktionalen Abnahmebefehle sind direkt aufrufbar.

```sh
./gradlew :interlis-repository:test :interlis-compiler-cli:test \
  :interlis-compiler:test :interlis-workspace:test :interlis-lsp:test
./gradlew codebergConformance
```

Die [installierten Prozessprüfungen](../../tools/verification/README.md#installierte-prozesse)
verwenden dieselben JVM-Distributionen.

### Abschlussreview und Commits

Das unabhängige Abschlussreview von `bb59834a` bestätigte die
funktionale und architektonische Abnahme für die vier geänderten
Produktionsdateien und die Charakterisierungstests. Es prüfte
Quellenidentität, MD5, Store-Digest, Locks und Archivierung an den
betroffenen Stellen und bestätigte die drei Überschreitungen des
formalen Performance-Solls. Die bereits vorhandene Abbruchposition
wird im Offline-Abschnitt erläutert. Die vorgeschlagene zusätzliche
Negativprobe für verfälschte HTTP-Hits ist durch den Decorator-Test
auf vorgewärmtem Cache sowie die Tests für beschädigte Cachebytes
abgedeckt. Die Änderungen betreffen keine veröffentlichte
Vertragsversion.

Die Nachprüfung mit den Detailrohwerten bestätigte SHA-256-Anzahl und
Bytevolumen für B3, B5 und Replay anhand eines gemessenen Prozesspaars
pro Fall. In Replay zeigen die Einzelzeilen den Wegfall von
`sha.directory`, `sha.offline-pin` und `sha.loader`. Eine separate
Auswertung des CSV prüfte die Zähler aller 120 Detailprozesse der
gepaarten Reihe. Die Nachprüfung bestätigte auch das Vorzeichen des
B5-Intervalls und damit den gemessenen Vorteil von mehr als 10 ms.
Die temporären Javaquellen, Klassen und Instrumentierungs-Launcher
wurden entfernt. Die versionierten Rohdaten und Reproduktionsskripte
bleiben verfügbar.

| Commit | Geprüfter Inhalt |
|---|---|
| `98e50457` | Verifikationsanalyse, Baseline und Charakterisierungstests |
| `ff9a7ead` | Redundante SHA-256-Durchläufe bei Directory- und HTTP-Treffern |
| `bb59834a` | Vergleich des Offline-Archivdigests, Wiederverwendung der Originalbytes und funktionale Abnahme |
| Abschlussdokumentation | Uninstrumentierte A/B- und A/A-Rohdaten, Vergleich und Abschlussreview |

### Fortsetzung der Performanceabnahme

Die Überschreitungen des Stands `bb59834a` wurden anhand der Einzelreihen
untersucht. B6 lag bei 1.0017, 1.0111 und 1.0090, B7 bei 1.0086, 0.9931
und 1.0036, Pin bei 1.0059, 0.9971 und 1.0049. In der A/A-Reihe lag B6
bei 1.0315 und B7 bei 1.0046. Die gepoolten Medianunterschiede von
+1.81, +2.25 und +1.39 ms lassen sich aus diesen Daten keiner einzelnen
Produktänderung zuordnen. Die Zahlen des früheren Stands bleiben
als eigener Vergleich erhalten.

Die Details führen zu zwei weiteren lokalen Bereinigungen im selben
Repositorypfad. B6 benutzt die lokale Dateisuche und die Digestprüfung
der ausgewählten Quellen. Die Sonde zeigt dort weder HTTP-Cachezugriff
noch die Online-/Offline-Verifikation eines Repository-Loaders.
Auf diesem Pfad wurden pro Prozess 118 Digestwerte geprüft
und dafür je 118 identische reguläre Ausdrücke kompiliert. In B7 sind
die Zahl der Prüfungen und das Bytevolumen der drei kalten Downloads
im bisherigen Diff gleich geblieben. Pin nutzt drei warme HTTP-Treffer und spart gegenüber
`main` bereits sechs Byte-Hashdurchläufe. In B7 und Pin erzeugte
`recordSelected` danach je drei Digests mit zusammen 293 Eingabebytes.
Zwei davon wiederholten die Loader-Verifikation für das Lock, der
dritte war für die verworfene ungepinnte lokale Wurzel.

Der Stand `c23a04a57486f26ccde8f6ea293495627dadac20` verwendet das
bestehende Regex-Muster einmal pro JVM. `ContentDigest.matches`
vergleicht den berechneten SHA-256-Hexwert direkt. Die einzige
zulässige Digestart und die kanonische Darstellung sind bereits am
Konstruktor erzwungen. `recordSelected` überspringt ungepinnte lokale
Quellen vor der Berechnung und verwendet für eine ausgewählte Quelle
den im selben Lauf verifizierten Digest, wenn die SourceId als Schlüssel
vorliegt und der Java-Text exakt gleich ist. Die Closure berechnet den
Digest für übrige Quellen weiterhin aus ihrem tatsächlichen Text.
Die Pin- und Lock-Vergleiche folgen auf diese Digestwahl.

In der folgenden instrumentierten Gegenüberstellung ist `vorher`
der Stand `bb59834a`, `neu` der Stand `c23a04a5`. Vier gemessene
Prozesse je Fall bestätigen die Zähler. Die SHA-Zeilen erfassen
Aufrufe im Repositorymodul über `ContentDigest`. Die SHA-256-Berechnung
des File-Loaders und die Compiler-Fingerprints liegen ausserhalb
dieser Zähler. Zeit und Allokation der Formatvalidierung stammen
aus ihrem eigenen, teilweise in einem SHA-Fenster liegenden Messpunkt.

| Fall | SHA-256 Aufrufe / Eingabebytes vorher → neu | Formatprüfungen vorher → neu | Formatprüfung CPU ms vorher → neu | Formatprüfung Allokation B vorher → neu |
|---|---:|---:|---:|---:|
| B3 | 9 / 2621 → 6 / 2328 | 13 → 9 | 0.545 → 0.315 | 14048 → 1280 |
| B5 | 19 / 3621927 → 14 / 3599320 | 29 → 21 | 0.907 → 0.484 | 31200 → 2912 |
| B6 | 5 / 493 → 4 / 397 | 118 → 117 | 2.528 → 1.263 | 126608 → 15968 |
| B7 | 12 / 3785 → 9 / 3492 | 13 → 9 | 0.289 → 0.095 | 14048 → 1280 |
| Pin | 9 / 2621 → 6 / 2328 | 14 → 10 | 0.545 → 0.348 | 15176 → 1640 |
| Offline | 9 / 2621 → 6 / 2328 | 13 → 9 | 0.498 → 0.320 | 14048 → 1280 |
| Replay | 6 / 1457 → 3 / 1164 | 10 → 6 | 0.318 → 0.148 | 10832 → 1040 |

Die fünf JVM-Testtasks waren erfolgreich. In der instrumentierten Reihe
stimmen Exitcodes, Diagnosen, HTTP-Requests und der B3-Lock überein.
Das unabhängige Lesereview mit OpenCode 2.0.28 und direktem
`deepseek/deepseek-flash` bestätigte das wiederverwendete
Validierungsmuster und den unveränderten Pin-/Lock-Vertrag. Sein Einwand
zur SourceId und möglichen alternativen Originalbytes ist durch die
bereits validierte SourceId am Map-Schlüssel und die beiden
Einstiege in `VerifiedLoader.seen` abgegrenzt. Der externe
Loader wird gegen die UTF-8-Bytes des gelieferten Texts geprüft.
Im Offline-Archivzweig garantiert die strikte UTF-8-Dekodierung
die eindeutige Zuordnung zu diesen Originalbytes. Der exakte
Textvergleich gilt auch für Zeilenenden. Eine zusätzliche
SourceId-Prüfung beim Lock hätte denselben Nachweis wiederholt.

#### Messreihen und Einordnung der Überschreitungen

Die installierten JVM-Distributionen von `b6a5c386` und `c23a04a5`
wurden zunächst in 24 Prozessen je Stand für alle elf Fälle verglichen.
Vorher liefen vier vorbereitende Prozesse je Stand. Innerhalb einer
Reihe liefen Baseline und Kandidat abwechselnd zuerst, ili2c folgte
jeweils separat. Eine auf B3, B6, B7, Pin, Offline und Replay
begrenzte Wiederholung mit vertauschten Anfangsrollen brachte für
diese Fälle je weitere 24 Prozesse. Beide Reihen stimmen in Exitcodes,
Diagnosen, HTTP-Requests und Modellselektion überein.

| Fall | Erste Reihe | Wiederholung | Pool beider Reihen | Median der gepaarten Differenzen, ms |
|---|---:|---:|---:|---:|
| B6 | 1.01243 | 1.00515 | 1.01034 | −0.11 |
| B7 | 0.95695 | 0.95240 | 0.95562 | −12.43 |
| Pin | 1.00832 | 0.99632 | 0.99852 | −1.77 |
| Offline | 1.00043 | 0.99670 | 1.01439 | −1.43 |

Die gepoolten Offline-Mediane lagen +4.45 ms auseinander. Der Abstand
war damit grösser als in jeder Einzelreihe und hatte das umgekehrte
Vorzeichen zum Median der gepaarten Differenzen. Bei B6 war die Zahl
der langsameren und schnelleren neuen Läufe gleich. Eine separate
instrumentierte B6-Reihe mit 20 Prozessen je Stand lokalisierte die
Arbeit auf der CLI. Sie zeigte im aufrufenden Thread eine kürzere
lokale Suche und fast gleiche Zeiten für die übrigen Fenster.
Die Phasenmediane sind in ms angegeben und addieren sich nicht
zur Prozesslaufzeit.

| B6-Messfenster | Wall Baseline / Neu | Thread-CPU Baseline / Neu |
|---|---:|---:|
| Erster Workspace-Capture | 60.55 / 60.44 | 59.69 / 59.63 |
| Lokale Modellsuche | 77.83 / 72.15 | 73.54 / 69.31 |
| Repository-Closure | 28.12 / 27.79 | 27.75 / 27.43 |
| Compileraufruf | 58.27 / 56.89 | 57.53 / 56.29 |

Für B6 und Offline wurde vor der Messung ein zusammenhängender
Direktvergleich mit 64 A/B-Paaren festgelegt. Die Rollen wechselten
innerhalb direkt aufeinanderfolgender Paare. Für diese Klärung gab
es keinen dritten Compilerprozess zwischen den Paaren. Eingaben,
JVM, Fixture-Server, Messfunktion, Kalt- und Warmcache-Regeln
entsprachen den bisherigen Reihen. B3 lieferte die Warmcache-
Vorbereitung für Offline. Alle Rohwerte bleiben erhalten.

#### Abnahme je Szenario

Für die gezielt nachgemessenen Fälle B6 und Offline gilt die
durchgehende 64er-Reihe. Für die übrigen Fälle gilt die vollständige
rotierende Reihe zusammen mit den dort verfügbaren Wiederholungen.
Der Wert ist jeweils der Median der vollständigen Prozesslaufzeiten
des neuen Stands geteilt durch den Median der Baseline. Das Soll bleibt
bei **höchstens 1.00**. Wall-Clock in ms ist als Median
[Minimum, Maximum, p90] angegeben, CPU als Median in ms und RSS in MiB.
Die Vergleichswerte von ili2c stammen aus den Reihen mit Referenzprozess.

| Szenario | Prozesse je Stand | Baseline | Neu | Neu / Baseline | Abnahme | ili2c-Median | CPU Baseline / Neu | RSS-Median Baseline / Neu | RSS-Maximum Baseline / Neu |
|---|---:|---:|---:|---:|---|---:|---:|---:|---:|
| B1 | 24 | 253.29 [240.73, 293.61, 279.78] | 250.07 [239.05, 316.98, 282.83] | 0.98727 | Soll erfüllt | 115.39 | 500 / 500 | 101.30 / 101.35 | 104.78 / 103.83 |
| B2 | 24 | 296.08 [282.63, 317.78, 310.21] | 288.11 [282.35, 342.47, 313.59] | 0.97307 | Soll erfüllt | 120.47 | 600 / 570 | 109.52 / 109.38 | 111.66 / 110.61 |
| B3 | 48 | 310.74 [299.60, 541.97, 334.56] | 309.65 [297.72, 359.86, 326.72] | 0.99650 | Soll erfüllt | 134.00 | 630 / 620 | 112.66 / 112.38 | 114.22 / 114.05 |
| B4 | 24 | 882.61 [819.65, 1133.08, 927.06] | 849.14 [808.15, 948.48, 917.74] | 0.96208 | Soll erfüllt | 1039.22 | 2815 / 2800 | 298.18 / 293.84 | 301.47 / 297.12 |
| B4v | 24 | 949.31 [870.69, 1043.94, 1008.90] | 892.25 [857.83, 966.28, 956.52] | 0.93989 | Soll erfüllt | 1084.34 | 3045 / 2945 | 298.52 / 294.46 | 306.28 / 298.73 |
| B5 | 24 | 775.27 [740.75, 833.48, 806.61] | 729.20 [713.44, 822.28, 771.01] | 0.94058 | Soll erfüllt | 297.80 | 2525 / 2435 | 214.43 / 209.96 | 226.48 / 213.22 |
| B6 | 64 | 381.83 [361.84, 554.47, 406.61] | 379.01 [360.22, 753.34, 412.23] | 0.99262 | Soll erfüllt | 867.70 | 940 / 940 | 131.90 / 131.64 | 137.36 / 139.70 |
| B7 | 48 | 431.07 [404.21, 541.24, 460.23] | 411.93 [402.05, 720.54, 429.87] | 0.95562 | Soll erfüllt | 150.44 | 950 / 910 | 145.97 / 144.95 | 150.61 / 148.02 |
| Pin | 48 | 311.75 [301.11, 579.20, 345.46] | 311.29 [300.50, 418.78, 339.51] | 0.99852 | Soll erfüllt |  | 630 / 630 | 112.52 / 112.80 | 115.31 / 114.47 |
| Offline | 64 | 310.39 [300.87, 426.43, 328.48] | 309.58 [298.81, 445.06, 349.82] | 0.99739 | Soll erfüllt |  | 630 / 620 | 112.50 / 112.26 | 114.45 / 115.11 |
| Replay | 48 | 314.95 [297.85, 583.73, 364.24] | 306.84 [297.22, 402.11, 328.87] | 0.97423 | Soll erfüllt |  | 620 / 610 | 112.49 / 112.62 | 115.45 / 114.61 |

Der 64er-Direktvergleich ergibt für B6 0.99262 und für Offline
0.99739. Über die anders angeordneten Reihen hinweg gepoolt wären
es 1.00002 und 1.00141. Diese Sensitivitätsrechnung bleibt sichtbar.
Sie ist mit der vorab auf beide Fälle begrenzten Direktmessung
wegen der dazwischengeschalteten Referenzprozesse nicht dasselbe
Messdesign. Das als Cachevorbereitung mitgemessene B3 erreichte
im Direktvergleich 1.00462 und über alle drei Reihen 0.99668. Für B6 und Offline
liegt der Median der gepaarten Direktdifferenzen bei +0.45 bzw.
+0.02 ms. Die Streuung ist grösser als diese Abstände. Eine
reproduzierbare Verschlechterung ist damit aus den Messungen
nicht ableitbar. Die RSS-Mediane von B6 und Offline waren im
Direktvergleich 0.26 bzw. 0.24 MiB niedriger, bei grösseren Peaks
in einzelnen neuen Prozessen.

B5 liegt 46.07 ms unter der Baseline im Prozessmedian. Das
95%-Bootstrapintervall der gepaarten Zeitdifferenz beträgt
[−48.11, −18.62] ms. Die ARP-Diagnosen bleiben in allen B4- und
B5-Varianten gegenüber dem Ausgangsstand gleich. Der bekannte
Unterschied zu ili2c bleibt bestehen.

Codeberg-Conformance lief mit 574 PASS und 19 erwarteten XFAIL in
593 Fällen. Die installierten Tests prüften 22 Cache-, 17 Netzwerk-
und 11 Redirectfälle sowie den LSP-Lifecycle mit Node 24.22.0.
Die B3-Locks stimmen in jeder Prozessreihe bytegenau überein.
Auch die ARP-Locks aus `analyze --write-lock` für B4 und B5
sind bytegleich. Die fünf geänderten öffentlichen Klassen haben
laut `javap -public` dieselben Signaturen wie im Ausgangsstand.

#### Reproduktion der Fortsetzung

Die Funktion und Variablen aus der obigen Reproduktion gelten
weiter. Für die Fortsetzung wurde der vorhandene Benchmark
mit einer Kopie für die Reihenfolge beider Java-Distributionen
verwendet. Die zweite Kopie entfernt nur den dritten Prozess
für die gezielte Direktmessung. Die Vergleiche verwenden den
gleichen Launcher, dieselben Fixtures und dieselbe Auswertung
der Prozesslaufzeiten.

```sh
follow="$study/followup"
mkdir -p "$follow"
cp -R "$base_dist" "$follow/base-dist"
cp -R "$new_dist" "$follow/prod-dist"
python3 - "$study/benchmark.py" "$follow" <<'PY'
from pathlib import Path
import sys

source = Path(sys.argv[1]).read_text()
out = Path(sys.argv[2])
old = """                offset = index % len(names)
                for compiler in names[offset:] + names[:offset]:"""
new = """                if args.current:
                    pair = ["baseline", "current"]
                    if index % 2:
                        pair.reverse()
                    sequence = pair + (["ili2c"] if "ili2c" in names else [])
                else:
                    sequence = names
                for compiler in sequence:"""
assert source.count(old) == 1
balanced = source.replace(old, new)
(out / "balanced-benchmark.py").write_text(balanced)
(out / "direct-benchmark.py").write_text(balanced.replace(
    'sequence = pair + (["ili2c"] if "ili2c" in names else [])', 'sequence = pair'))
PY

followup_benchmark() {
  script=$1
  shift
  python3 "$follow/$script-benchmark.py" --java "$JAVA_HOME/bin/java" \
    --reference "$HOME/apps/ili2c-5.6.8/ili2c.jar" \
    --arp build/model-resolution-benchmark/arp-source \
    --arp-modern "$HOME/.interlis-cache" --arp-reference "$HOME/.ilicache" "$@"
}
followup_benchmark balanced --baseline "$follow/base-dist/bin/interlis-compiler" \
  --current "$follow/prod-dist/bin/interlis-compiler" --warmups 4 --runs 24 --out "$follow/acceptance"
followup_benchmark balanced --baseline "$follow/prod-dist/bin/interlis-compiler" \
  --current "$follow/base-dist/bin/interlis-compiler" --warmups 4 --runs 24 \
  --cases B3 B6 B7 pin offline replay --out "$follow/acceptance-reverse"
followup_benchmark direct --baseline "$follow/base-dist/bin/interlis-compiler" \
  --current "$follow/prod-dist/bin/interlis-compiler" --warmups 4 --runs 64 \
  --cases B3 B6 offline --out "$follow/direct"
```

In den ergänzten CLI-Rohwerten stehen `acceptance` und
`acceptance-reverse` für die beiden Reihen mit Referenzprozess.
Die Bezeichnungen `baseline` und `current` sind in der
Wiederholungsreihe vertauscht. `direct` bezeichnet den durchgehenden
A/B-Vergleich. Die Detailrohwerte führen den Vergleich zwischen
`main` und dem vorherigen Stand als `diagnose` und den Vergleich der
beiden Branchstände als `changed-detail`. `cli-phase-detail` enthält
die separaten B6-Fenster.

Das unabhängige Abschlussreview von `c23a04a5` rechnete die Mediane
aus den Einzelwerten nach. Es bestätigte den Grenzwert für die
festgelegte Messreihe jedes Szenarios und bewertete den Unterschied
bei B6 und Offline als klein gegenüber der Streuung. Die Abnahme
bezieht sich auf die genannten Messreihen und belegt für diese
beiden Fälle keinen stabilen Geschwindigkeitsgewinn. Das Review
bestätigte auch die Digest- und Lock-Verträge.

Die temporären Javaquellen, Klassen und Instrumentierungs-Launcher
sind aus dem Messordner entfernt. Die Rohwerte und die funktionalen
Protokolle bleiben verfügbar.

## Prio 1e – Verarbeitung von XML-Modellindizes

Die Basis `25226042f42bac427b6359009a7d4f2f7309118e` entspricht
`origin/main` beim Start und enthält Prio 1c und 1d. Der Modellindexleser
rekodiert den String als UTF-8, erstellt ein DOM, sucht alle Elemente und
sucht danach für jedes der sieben Felder erneut unter den direkten
Kindern. Die Repositoryauflösung verwendet gelesene Modellindizes bereits
innerhalb eines Laufs wieder.

### Ausgangsmessung und Charakterisierung

Alle elf CLI-Fälle wurden vor dem Variantenversuch mit drei vorbereitenden
und zehn gemessenen Prozessen je verfügbarem Compiler ausgeführt. B4, B4v
und B5 lieferten die bekannten sieben Namespace-Diagnosen und Exit 1.
Die übrigen interlis-compiler-Fälle lieferten Exit 0. Der kontrollierte
Server registrierte keine Folgezugriffe im warmen Cache und sah die drei
benötigten Ressourcen je B7-Prozess.

Die Reader-Sonde misst Wall, Main-Thread-CPU und Allokation direkt um
`read()`. Frisch bedeutet den ersten Indexzugriff in jeweils eigener
JVM. Warm bedeutet 80 vorhergehende Aufrufe pro JVM. Die direkte
Messung isoliert auch die Factory, während der CLI-Pfad bereits andere
XML-Arbeit ausgeführt haben kann.

| Index | Bytes | Elemente / Modelle / Ergebnisobjekte | Frisch Wall / CPU ms | Frisch MiB | Warm Wall / CPU ms | Warm MiB |
|---|---:|---:|---:|---:|---:|---:|
| B3 | 967 | 21 / 2 / 2 | 18,93 / 18,55 | 0,81 | 0,43 / 0,43 | 0,12 |
| models.interlis.ch | 55 800 | 1 019 / 85 / 85 | 34,29 / 33,93 | 1,33 | 0,95 / 0,96 | 0,63 |
| models.geo.admin.ch | 1 724 281 | 28 237 / 1 575 / 1 575 | 116,70 / 114,26 | 17,98 | 16,56 / 16,53 | 17,09 |

Eine getrennte Sonde erfasst die folgenden Wall-Mediane in ms. Die
DOM-Spalte endet beim Rückgabewert von `parse()`. Der anschliessende
Wildcarddurchlauf expandiert Teile des verzögert materialisierten DOM.
Die Felder-Spalte enthält Kindersuche, XML-Textextraktion und
Whitespacebehandlung zusammen. Die Sonde verschiebt die Extraktion
optionaler Felder vor die URI-Prüfung und setzt Zeitmarken pro Eintrag.
Ihre Teilmediane sind Näherungswerte.

| Index / Modus | UTF-8 | Factory und Builder | DOM-Parse | Wildcard | Elementauswahl | Felder | URI | Ergebnisobjekte |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| B3 frisch | 0,07 | 14,10 | 2,95 | 0,43 | 0,38 | 0,07 | 0,79 | 0,32 |
| interlis.ch frisch | 0,28 | 13,28 | 10,78 | 3,02 | 1,45 | 1,42 | 3,16 | 0,39 |
| geo.admin.ch frisch | 5,77 | 13,73 | 44,58 | 12,07 | 10,50 | 6,67 | 17,58 | 1,01 |
| B3 warm | <0,01 | 0,25 | 0,09 | 0,01 | 0,01 | <0,01 | 0,04 | <0,01 |
| interlis.ch warm | 0,02 | 0,26 | 0,36 | 0,07 | 0,08 | 0,04 | 0,11 | <0,01 |
| geo.admin.ch warm | 0,96 | 0,40 | 6,98 | 1,53 | 0,48 | 0,91 | 0,96 | 0,03 |

Der frische Factorywert enthält die erstmalige JAXP- und
Parserinitialisierung. Im CLI-Pfad liegt diese teilweise vor dem ersten
Indexaufruf. Die isolierten Erstaufrufe beider ARP-Indizes finden in
getrennten JVMs statt. Das B5-Fenster summiert dagegen die beiden
`read()`-Aufrufe desselben CLI-Prozesses, ohne Laden und
Inhaltsverifikation. Die warmen Werte zeigen den grössenabhängigen Anteil
von DOM-Parse und Auswertung getrennt von den Erstkosten.

Das Baseline-Review mit OpenCode 2.0.28 und direktem
`deepseek/deepseek-flash` verlangte warme Teilzeiten, gepaarte
CLI-Fenster, einen vollständigen Vergleich beider ARP-Indizes und
weitere Randfälle. Die lokale JDK-Quelle bestätigt die verzögerte
DOM-Materialisierung. `AbstractDOMParser` aktiviert
`DEFER_NODE_EXPANSION` und baut `DeferredDocumentImpl` auf.

Die 13 Reader-Tests liefen auf der Ausgangsimplementierung. Die
ergänzten Charakterisierungen vergleichen vollständige Modelle beider
Profile. Sie erfassen die erste direkte Feldinstanz, verschachtelte
Metadaten in Dokumentreihenfolge, Textfragmente und Zeilenenden, leere
Felder, BOM und Deklarationskodierung, späte Fehler und die Priorität von
XML-Fehlern. Ein lokaler HTTP-Zähler prüft DOCTYPE-Ablehnung sowie das
Ignorieren externer Schema- und XInclude-Hinweise.

### Variantenentscheidung

Die DOM-Gegenprobe verwendet einen direkten Knotendurchlauf,
sichtet die direkten Kinder je Eintrag einmal und bereitet die
normalisierte Auflösungsbasis einmal vor. In B5 spart sie 11,5 ms.
Sie baut weiterhin den DOM-Bestand für 29 256 Elemente und deren
Attribute und Texte auf. Der StAX-Cursor und der SAX-Handler
verarbeiten das gleiche Dokument vollständig und halten nur die
sieben ausgewählten Feldtexte vor.

| Versuch im B5-CLI-Fenster | Wall ms | Main-Thread-CPU ms | Allokation MiB |
|---|---:|---:|---:|
| DOM-Ausgangsstand | 101,00 | 93,95 | 18,01 |
| DOM mit einem Kinderdurchlauf | 89,47 | 82,45 | 17,17 |
| StAX-Cursor | 63,08 | 59,93 | 7,62 |
| SAX-Handler | 64,79 | 60,95 | 7,55 |

Die Werte sind Mediane der Summen beider Readeraufrufe pro Prozess,
mit je drei vorbereitenden und zehn gemessenen, rotierten Prozessen.
StAX war im isolierten B3-Erstaufruf 2,60 ms schneller als SAX.
Beide verbessern den DOM-Ausgangswert von 18,91 ms. SAX verwendet den
JDK-Xerces-Parser mit denselben direkten Einstellungen für DOCTYPE
und externe Zugriffe wie bisher. Er erhält auch die bisherigen
Fatal-Error-Ausgaben. Beide Streaming-Experimente benötigen denselben
fachlichen Zustand für überlappende Textfelder in verschachtelten
Metadaten. Der kompakte SAX-Handler besitzt je offenem Eintrag
einen Tiefenwert und einen Feldanfang im gemeinsamen Textpuffer.
Null unterscheidet ein fehlendes Feld von einem bereits gelesenen,
leeren Feld.

Der SAX-Handler erfasst Einträge in Dokumentreihenfolge und wertet sie nach dem
vollständigen Parse fachlich aus. Damit hat XML-Syntax Vorrang, und
bei XML-gültigen Dokumenten bestimmt die Dokumentreihenfolge den
ersten Metadatenfehler. Die Bytezufuhr erhält die Semantik von
XML-Deklarationen, BOM und UTF-8-Rekodierung. Alle sieben
Feldwerte, Modellreihenfolge und URI-Prüfungen folgen den
Ausgangsregeln. Die Auflösungsbasis wird pro Index vorbereitet.
Der produktive Diff betrifft die private Implementierung
einer Readerklasse.

Das Variantenreview akzeptierte SAX für die Produktgegenprobe und
forderte den Nachweis der Parserausgaben sowie die Prüfung der direkten
JDK-25-StAX-Option `jdk.xml.dtd.support=deny`. Die Gegenprobe konnte damit
DOCTYPE direkt ablehnen und beide externen Zugriffsproperties setzen.
Die fachlichen Ausgaben blieben gleich. Die acht Fatal-Error-Zeilen
der DOM- und SAX-Gegenprobe stimmten byteweise überein. StAX lieferte
die typisierten Fehler mit leerem Standardfehlerkanal. Der
SAX-Reader behält die vorhandenen Meldungen über den JDK-Fehlerpfad.

### Direkter Vergleich des produktiven Readers

Die geprüften Eingabebytes und die vollständigen Ergebnisfingerprints
stimmen zwischen beiden Ständen überein. Die Ergebnissonde schreibt
Basis-URI, Modellanzahl und alle sieben Felder in Dokumentreihenfolge.
Strings werden mit Länge und UTF-16-Codeeinheiten geschrieben.
Optionale Werte haben ein eigenes Anwesenheitsbit. Jede aufgewärmte
Iteration vergleicht zusätzlich den vollständigen Index mit dem ersten
Ergebnis desselben Prozesses.

| Eingabe | SHA-256 der XML-Datei | SHA-256 des geordneten Ergebnisses |
|---|---|---|
| B3 | `a1edfdd93094431e9602e77a5758c9dea0233337a6d1a14fa0eb586e60208f02` | `08aba3d0c03f817f8ae9e3cdda205ec3f32d9b553e6ca70544dd27866e64798c` |
| models.interlis.ch | `2defccf0152978dd2a5b46bc4fa95ca818bb3a66813f5fb99d89c1fb54507853` | `20dbcec38b08297247a240cf8cef190c2cadf033df8c08f88409be4f51d98f4f` |
| models.geo.admin.ch | `b47109c25296ca66149aed62e62a408c61ef0000f18cb5b6752fca7ff59187ad` | `9d0d9b31fca53b2830ddb7bf84988d4ace7b7674db49e57b96c524834f2e0560` |

Je Index wurden 20 frische JVMs nach drei Vorläufen gemessen. Die
warm gemessenen 60 Aufrufe stammen aus drei JVMs mit jeweils 80
Aufwärmaufrufen. Jeder Aufruf liest den vorhandenen XML-String erneut.
Alle Zeiten sind Mediane, Allokationen in MiB.

| Index / Modus | Baseline ms | Neu ms | CPU vorher / nachher ms | Allokationen vorher | Allokationen nachher |
|---|---:|---:|---:|---:|---:|
| B3 frisch | 18,628 | 13,631 | 18,495 / 13,533 | 0,810 | 0,622 |
| interlis.ch frisch | 35,340 | 23,567 | 34,839 / 23,255 | 1,332 | 0,778 |
| geo.admin.ch frisch | 132,417 | 82,899 | 127,936 / 80,341 | 17,984 | 7,587 |
| B3 warm | 0,433 | 0,223 | 0,427 / 0,225 | 0,118 | 0,036 |
| interlis.ch warm | 1,128 | 0,562 | 1,130 / 0,563 | 0,633 | 0,191 |
| geo.admin.ch warm | 16,673 | 7,229 | 16,616 / 7,227 | 17,087 | 6,768 |

Die SAX-Ausführung entfernt DOM, Wildcard-`NodeList`, die zweite
Auswertung des Elementbestands sowie bis zu sieben Kindersuchen
pro Eintrag. Sie liefert wie die Baseline genau 2, 85 und 1 575
`RepositoryModelMetadata`-Objekte und liest alle XML-Ereignisse.
Nur für erkannte Feldinhalte speichert der Handler eigene Strings.
Die UTF-8-Bytekopie pro Index erhält die Deklarationssemantik.

### Funktionale Abnahme

Die Gradle-Suiten für Repository, Compiler-CLI, Compiler, Workspace
und LSP meldeten zusammen 1 316 erfolgreiche Tests. Die
Reader-Charakterisierung wurde nach der Ergänzung um einen langen
Feldinhalt gezielt wiederholt. Codeberg-Conformance meldete 574 PASS
und 19 erwartete XFAIL bei 593 Fällen. Die installierten Prozesse
meldeten 22 Cache-, 17 Netzwerk- und 11 Redirectfälle sowie einen
erfolgreichen LSP-Lebenszyklus.

Die beiden Distributionen lieferten in separaten CLI-Vergleichen
identische JSON-Ausgänge und byteidentische Locks für lokale Fälle,
ARP, warme und kalte HTTP-Closure, Pin und Offlinebetrieb. Im Replay
stimmten die JSON-Ausgänge und die Exitcodes überein. Bei den
ARP-`check`-Prozessen blieben beide Stände bei Exit 1 mit den
sieben erwarteten Meldungen. Der Vergleich der 221 synthetischen
XML-Ergebnisse deckt unter anderem Deklarationskodierung, XML 1.1,
Namespacepräfixe, Fragmentierung und die typisierten Fehler ab.
Acht JDK-Fehlerausgaben für die abgelehnten XML-Eingaben stimmten
byteweise überein. Der `javap -public`-Vergleich bestätigt dieselbe
Reader-API. Die öffentliche Signatur und die geprüften Datenverträge
entsprechen der bestehenden Vertragsversion.

Ein separater Prozessvergleich gegen ein kontrolliertes HTTP-Repository
lieferte für neun Fehlerfälle identisches CLI-JSON, identische
Standardfehlerausgaben und Exit 1. Er umfasst abgeschnittenes XML,
ein zweites Wurzelelement, Kodierungsdeklaration, BOM, ein ungültiges
Zeichen, fehlende Metadaten, einen Pfad ausserhalb der Basis, DOCTYPE und
eine externe DTD. Die Gegenstelle registrierte die
Index-/Site-Anfragen und keinen DTD-Zugriff.

### CLI-Performanceabnahme

Das instrumentierte B5-Indexfenster sinkt im Median von **107,24 auf
61,00 ms**. Main-Thread-CPU sinkt von 101,07 auf 60,19 ms und
Allokation von 18,01 auf 7,28 MiB. Der Zeitgewinn von **46,24 ms**
übertrifft das Ziel von 20 ms. Alle 20 Prozesspaare zeigen einen
Vorteil. Das Fenster summiert je zwei erfolgreiche Readeraufrufe
für zusammen 1 660 Modelle. Die neu gemessene Baseline von
107,24 ms liegt in der Grössenordnung der 102,6 ms aus Prio 1b.

Die folgende Tabelle enthält die uninstrumentierte
Bestätigungsreihe mit je 24 gemessenen Prozessen. ili2c 5.6.8
stammt aus der gemeinsamen ersten Vergleichsreihe mit zehn
gemessenen Prozessen. Zeiten in Millisekunden.

| Szenario | Baseline | Neu | Neu / Baseline | ili2c 5.6.8 | Abnahme |
|---|---:|---:|---:|---:|---:|---|
| B1 | 252,49 | 253,42 | 1,0037 | 118 | Messstreuung |
| B2 | 299,24 | 299,42 | 1,0006 | 122 | Gegenserie 0,9945 |
| B3 | 315,41 | 315,05 | 0,9988 | 141 | erfüllt |
| B4 | 929,34 | 896,63 | 0,9648 | 1 058 | erfüllt |
| B4v | 1 157,99 | 1 101,75 | 0,9514 | 1 098 | erfüllt |
| B5 | 808,29 | 763,02 | 0,9440 | 297 | erfüllt |
| B6 | 404,28 | 395,10 | 0,9773 | 886 | erfüllt |
| B7 | 449,67 | 445,34 | 0,9904 | 155 | erfüllt |
| Pin | 330,68 | 329,82 | 0,9974 | | erfüllt |
| Offline | 322,74 | 324,49 | 1,0054 | | Gegenserie 0,9959 |
| Replay | 323,60 | 320,57 | 0,9906 | | erfüllt |

B5 bestätigt den Effekt in der Gegenserie mit vertauschten
Rollen. Der Median sinkt von 818 auf 742 ms. CPU-Median und
maximaler Peak-RSS sinken in beiden 24er-Reihen. In der ersten
sind es 2,69 auf 2,50 s und 222 auf 197 MiB, in der Gegenserie
2,68 auf 2,41 s und 217 auf 196 MiB. Die erste Zehnerreihe hatte
bei B5 einen Vorteil von 3 ms gezeigt. In den beiden
Bestätigungsreihen waren 18 bzw. 22 von 24 Prozesspaaren schneller.

B1, B2 und Offline überschreiten den Sollwert 1,00 in der
tabellierten Reihe um 0,37 %, 0,06 % und 0,54 %. Die A/A-Serie
mit identischem Baseline-Launcher streut in diesen Fällen um
+1,04 %, +0,40 % und −0,70 %. Bei B1 wechselt der gepaarte
Median in der Gegenserie sein Vorzeichen. Ihr unpaariges
Medianverhältnis beträgt 1,0004. Bei B2 und Offline
wechseln auch die unpaarigen Medianverhältnisse auf unter 1,00.
Die Reihen zeigen daher keine reproduzierbare Verschlechterung.
Kontrollprozesse für B1, B2 und B6 ergaben auf beiden Ständen
null Modellindexaufrufe.
Die Quellvergleiche und Cacheproben stimmen auch hier überein.
Peak-RSS und CPU zeigen keinen reproduzierbaren Mehrverbrauch.
Minimum, Maximum, p90, CPU und Peak-RSS je Prozessreihe stehen
in den Rohdaten und den lokalen Zusammenfassungen.

Die Referenzspalte dokumentiert den Abstand zu ili2c. Die
bekannte fachliche Abweichung bei den drei ARP-Fällen begrenzt
diesen Vergleich. B1, B2, B3 und B7 liegen weiterhin über
dem langfristigen Ziel von Faktor 1,10.

Im B3-Indexfenster lagen die Mediane zuerst bei 2,449 ms für DOM
und 2,512 ms für SAX. Der gepaarte Median begünstigte SAX um
0,049 ms. Die Wiederholung mit 24 Prozessen und vertauschten
Rollen ergab 2,521 ms für DOM und 2,459 ms für SAX. Damit
bleibt die zuerst beobachtete Abweichung innerhalb der
Messstreuung. Der kleine Index gewinnt sowohl beim
isolierten Erstaufruf als auch nach der Aufwärmung.

### Reproduktion und Rohwerte

Die Messung lief auf einem MacBook Air M1 (MacBookAir10,1, macOS
15.8.1) am Netzteil mit Temurin 25.0.3+9 auf beiden Ständen und
ili2c 5.6.8 als Referenz. Die CLI-Prozesse verwenden unveränderte
Distributionen für die Wall-, CPU- und Peak-RSS-Werte. Eine zweite
Reihe instrumentiert ausschliesslich die Zeit in `read()`. Die
Daten liegen in [CLI-Rohwerten](compiler-repository-index-cli.csv)
und [Reader-Rohwerten](compiler-repository-index-reader.csv).
Unter `build/repository-index-performance/` liegen im
Messarbeitsbaum auch die Prozesslogs, JSONL, Vergleichsausgaben
und Reviewtranskripte. Die Rohwerte enthalten sämtliche Messläufe der
ausgewiesenen Reihen. Der ursprüngliche Benchmark prüft erwartete
Exits, ARP-Diagnosen und HTTP-Zugriffe. In allen warmen Fällen nach
der Vorbereitung gab es null Requests. B7 lud je den Index und
die zwei Modelle.

Die [ARP- und Cache-Eingaben](compiler-model-resolution-performance.md#referenzen-und-wiederholung)
werden für beide Stände durch den vorhandenen Benchmark geprüft.
Seine temporäre Kopie unten setzt den bekannten ARP-Exit beider
interlis-compiler-Distributionen auf 1 und wechselt bei Paaren
die Startreihenfolge. Der B3-Cache entsteht aus `repository()` im
Benchmark. Für die Kontrollserie wird derselbe Baseline-Launcher in
beiden Rollen übergeben.

```sh
export JAVA_HOME="$HOME/.sdkman/candidates/java/25.0.3-tem"
export PATH="$JAVA_HOME/bin:$PATH"
study="$PWD/build/repository-index-performance"
base="$study/repro-base"
mkdir -p "$study"
git worktree add --detach "$base" 25226042f42bac427b6359009a7d4f2f7309118e
(cd "$base" && ./gradlew :interlis-compiler-cli:installDist)
./gradlew :interlis-compiler-cli:installDist
base_dist="$base/interlis-compiler-cli/build/install/interlis-compiler"
new_dist="$PWD/interlis-compiler-cli/build/install/interlis-compiler"
python3 - tools/verification/model-resolution-benchmark.py "$study/repro-benchmark.py" <<'PY'
from pathlib import Path
import sys
text = Path(sys.argv[1]).read_text()
text = text.replace('expected = 4 if compiler == "baseline" and case != "B5" else 1', 'expected = 1')
text = text.replace('    parser.add_argument("--cases",',
    '    parser.add_argument("--direct", action="store_true")\n    parser.add_argument("--cases",')
text = text.replace('''                offset = index % len(names)
                for compiler in names[offset:] + names[:offset]:''', '''                sequence = names
                if args.current:
                    sequence = ["baseline", "current"]
                    if index % 2:
                        sequence.reverse()
                    if "ili2c" in names and not args.direct:
                        sequence.append("ili2c")
                for compiler in sequence:''')
Path(sys.argv[2]).write_text(text)
PY
benchmark() {
  python3 "$study/repro-benchmark.py" --java "$JAVA_HOME/bin/java" \
    --reference "$HOME/apps/ili2c-5.6.8/ili2c.jar" \
    --arp build/model-resolution-benchmark/arp-source \
    --arp-modern "$HOME/.interlis-cache" --arp-reference "$HOME/.ilicache" "$@"
}
benchmark --baseline "$base_dist/bin/interlis-compiler" --out "$study/repro-baseline"
benchmark --baseline "$base_dist/bin/interlis-compiler" --current "$new_dist/bin/interlis-compiler" \
  --out "$study/repro-paired"
benchmark --baseline "$base_dist/bin/interlis-compiler" --current "$new_dist/bin/interlis-compiler" \
  --direct --warmups 4 --runs 24 --out "$study/repro-confirm"
benchmark --baseline "$new_dist/bin/interlis-compiler" --current "$base_dist/bin/interlis-compiler" \
  --direct --warmups 4 --runs 24 --cases B1 B2 B3 B5 pin offline --out "$study/repro-reverse"
```

Für das Indexfenster zwei temporäre Launcher mit
[`repository-index-probe.py`](../../tools/verification/repository-index-probe.py)
bauen und damit `benchmark` wie folgt aufrufen. Ein `INDEX`-Datensatz
enthält Zeichen- und Modellzahl, Wall/CPU in ns und Allokation in Bytes.
Für B5 beide Zeitfenster je Prozess summieren.

```sh
reader=interlis-repository/src/main/java/guru/interlis/repository/RepositoryIndexReader.java
python3 tools/verification/repository-index-probe.py "$base/$reader" "$base_dist" "$study/repro-probe-base"
python3 tools/verification/repository-index-probe.py "$reader" "$new_dist" "$study/repro-probe-new"
benchmark --baseline "$study/repro-probe-base/interlis-compiler" \
  --current "$study/repro-probe-new/interlis-compiler" \
  --direct --runs 20 --cases B3 B5 --out "$study/repro-window"
```

Die direkte Sonde
[`RepositoryIndexTiming.java`](../../tools/verification/RepositoryIndexTiming.java)
wird gegen das Repository-JAR kompiliert. Die Argumente sind Anzahl
Aufwärmaufrufe, Anzahl Messaufrufe und Paare aus XML-Datei und Basis-URI.
Für frische Messungen `0 1` je Start, für warme Messungen `80 20`
je Start wählen. Beide Repository-JARs abwechselnd im Klassenpfad
verwenden. Die beiden ARP-Indizes stammen aus `arp-reference` der
ersten Benchmarkreihe. Für B3 die Bytes von `repository()["/ilimodels.xml"]`
aus dem Benchmark verwenden und mit Basis `http://127.0.0.1:14444/`
lesen. Die Basis dient dabei allein zur URI-Auflösung. Für die
Teilzeiten erzeugt
[`repository-index-baseline-phases.py`](../../tools/verification/repository-index-baseline-phases.py)
eine temporäre Kopie des Ausgangsreaders. Diese lässt sich mit
`javac -cp "$repo_jar" -d "$phase_classes" RepositoryIndexReader.java`
übersetzen und auf dem Klassenpfad vor dem Repository-JAR einsetzen.
`PHASES` enthält die Spalten der Baseline-Tabelle.

```sh
./gradlew :interlis-repository:test :interlis-compiler-cli:test :interlis-compiler:test \
  :interlis-workspace:test :interlis-lsp:test
./gradlew codebergConformance
./gradlew :interlis-compiler-cli:installDist :interlis-lsp:installDist
launcher=interlis-compiler-cli/build/install/interlis-compiler/bin/interlis-compiler
node tools/verification/repository-cache-processes.cjs "$launcher"
node tools/verification/http-network-processes.cjs "$launcher"
node tools/verification/http-redirect-processes.cjs "$launcher"
node tools/verification/lsp-lifecycle.cjs interlis-lsp/build/install/interlis-lsp
```

### Reviews und Commits

OpenCode 2.0.28 verwendete den authentifizierten direkten Provider
`deepseek` mit Modell-ID `deepseek-flash`. Baseline- und
Variantenreviews führten zu den ergänzten Randfällen, warmen
Teilzeiten, vollständigen Ergebnisfingerprints und separaten
Gegenproben für StAX und SAX. Die Produktreviews bestätigten
Feld- und Fehlerreihenfolge, verschachtelte Textaufnahme und
den sicheren JDK-Parser. Der feste JDK-SAX-Provider ist eine
bewusste Implementierungsentscheidung. Der Reader verwendet
damit die XML-Implementierung des Java-25-JDK für diese
Sicherheitseinstellungen.

Das Abschlussreview akzeptierte den B5-Nachweis und ordnete die
kleinen CLI-Abweichungen anhand der Gegen- und A/A-Reihen als
Messstreuung ein. Es verlangte den expliziten B1-Wert aus der
Gegenserie. Die mathematische Grenze von 1,00 ist bei B1 in
einzelnen Reihen überschritten, auch bei null Modellindexaufrufen.
Die Abnahme unterscheidet diese Messwerte vom Kriterium der
reproduzierbaren Verschlechterung.

Ein abgebrochener zusätzlicher Reviewversuch erzeugte zwei
Hilfsdateien im temporären OpenCode-Verzeichnis. Sie wurden
entfernt. Der Versuch zählt ausserhalb der Reviewbelege.
Die Folge- und Abschlussreviews verwendeten den
[OpenCode-V2-Agenten mit gesperrten Werkzeugrechten](https://opencode.ai/docs/agents#permissions).

| Commit | Inhalt |
|---|---|
| `a2c24df2` | Ausgangsmessung und Charakterisierungstests |
| `844e8e51` | Vergleich der DOM- und Streamingvarianten |
| `5a6044de` | Produktiver SAX-Reader |
| `Record repository index reader acceptance evidence` | Abnahme, Rohdaten, Messprogramme und Langtexttest |

## Prio 2 – CLI-Textausgabe

Die Ausgangsbasis ist `3b0bb999ff3c852c5e3fd4a3e6e387c9133ff65a`
(`origin/main` einschliesslich PR #50 und des SAX-Indexreaders).

| Ausgabepfad | Ausgangsstand | Darstellung | Strukturierter Vertrag |
|---|---|---|---|
| Textdiagnose | Code am Ende der Kopfzeile | Schweregrad, positionierte Meldung und optionaler Kontext | Katalog v4 mit Code, ID, Argumenten, Quellbereichen und verwandten Stellen |
| Repositorysuche | Temporäre Diagnosen für lokale Suche, Lookup und Auswahl | Direkte Meldungen während der Suche, Auswahl mit Modellversion und Quelle | Suchschritte und Lockprovenienz |
| Cache | Temporäre Diagnosen für Downloads, Treffer und Fehlschläge | Download bei Netzwerkbeschaffung, operative Warnung bei Schreibfehler | Cachebeobachtungen und `RunEvent.CacheLookup` |
| Pins und Locks | Detailangaben überwiegend in strukturierten Daten | Explizite Pins, Leseversuch und erfolgreiches Schreiben im Verbose-Modus | Exakte Pinidentitäten, Locks und Hashprüfung |
| Abbruch | Je nach Pfad Enum, generischer Status oder stille Rückgabe | Ein lokalisierter Abschluss mit konkretem Grund | `CancellationReason`, `RunCompletion.Cancelled` und Exit 4 |
| Gate und Betrieb | Diagnosen, teils Rückgabe ohne Text oder ohne Policygrund | Sichtbare Diagnosen, bei Bedarf lokalisierte Erklärung am Fehlerpfad | `RejectionSummary`, `CliTermination`, Failure-ID und Exitcode |
| JSON, Format, Diagramm | Befehlsspezifisches Ergebnis auf stdout | Nutzdaten auf stdout und menschliche Meldungen auf stderr | CLI-JSON, Format 2.0 und Diagrammschema 1.0 |

Die [CLI-Referenz](../usage/cli.md#diagnosen-und-farbe) beschreibt die
bewusste Änderung des Textvertrags. Die SDK-API bleibt auf 0.12, der
Diagnosekatalog auf v4 und das Bridge-Protokoll auf `interlis.compiler/2.0`.
Die Versionsentscheidung betrifft die menschenlesbare Darstellung. Die
exportierten Java-Signaturen und die strukturierten Feldverträge tragen
dieselben Versionen. Die bisherigen JSON-Pfade für Lock-I/O bleiben
erkennbar. Lesefehler liefern leere Streams, Schreibfehler die bisherige
stderr-Meldung bei leerem stdout. Die CLI erklärt diese Fälle im Textmodus.

Der Produktcommit `b642eeaebfd14e4a74cabc1e0a052c9e53135c8f` ändert fünf
Dateien des CLI-Moduls mit 213 hinzugefügten und 101 entfernten Zeilen.
Die Renderer für Such- und Cachebeobachtungen erzeugen Text direkt. Die
Zuweisung von Codes, Argumentlisten und Identitäten für künstliche
INFO-Diagnosen entfällt. `ConsoleDiagnosticRenderer` erzeugt keinen
Codesuffix und keine SGR-Spanne dafür. Die exportierte Rolle
`AnsiStyler.Role.CODE` steht bestehenden API-Aufrufern zur Verfügung.
Die Auflösung liefert weiterhin die bestehenden Beobachtungen. Lokale
Suche, Netzwerkabrufe, Inhaltsverifikation und Cache-Policy laufen durch
dieselben Repositorypfade.

### Funktionale Referenz

Die fünf angeforderten JVM-Suiten umfassen 165 CLI-, 901 Compiler-,
126 Repository-, 31 Workspace- und 100 LSP-Tests. Codeberg meldete
574 PASS und 19 erwartete XFAIL bei 593 Fällen. `packageTest` bestand
mit sechs Fällen einschliesslich Terminal-/Umleitungsprüfung. Die
installierten Prüfprozesse bestanden mit 23 Cache-, 17 Netzwerk- und
11 Redirect-Fällen sowie dem LSP-Lifecycle.

Zwölf Befehle wurden mit denselben Eingaben gegen beide Distributionen
verglichen. Die Exitcodes und beide Streams stimmten bytegenau überein
für JSON-Erfolg, Quellablehnung, partielle Analyse, Ladefehler, Repository,
fehlendes Modell, Lock-Replay und Lock-I/O-Fehler sowie für
Mermaid-, Diagramm-JSON- und Formatierungsdaten. Die sieben ARP-Diagnosen
stimmten mit Codes, Meldungen, Bereichen und Beziehungen überein. Die
CLI-Tests prüfen die Abbrüche vor dem Laden, als Compilerergebnis und
als Formatterergebnis sowie die Ausgabe vor der HTTP-Antwort.

Die Rückgaben für veraltete Workspace-Stände und Projektionsablehnungen
sind über die Kontrollflüsse geprüft. Bei regulären CLI-Aufrufen besitzen
der private Workspace und die aus demselben Schema erzeugte
Diagrammauswahl keine externen Mutationspfade, mit denen sich diese
Rückgaben gezielt auslösen lassen.

```sh
./gradlew :interlis-compiler-cli:test :interlis-compiler:test :interlis-repository:test \
  :interlis-workspace:test :interlis-lsp:test
./gradlew codebergConformance
./gradlew packageTest
./gradlew :interlis-compiler-cli:installDist :interlis-lsp:installDist
launcher=interlis-compiler-cli/build/install/interlis-compiler/bin/interlis-compiler
for probe in repository-cache-processes http-network-processes http-redirect-processes; do
  node "tools/verification/$probe.cjs" "$launcher"
done
node tools/verification/lsp-lifecycle.cjs interlis-lsp/build/install/interlis-lsp
```

### Messung

Der Mac mit Apple M1 verwendete Temurin 25.0.3 und für die Orientierung
ili2c 5.6.8. Die unveränderte CLI-Distribution wurde vor dem ersten Edit
gebaut und separat gemessen. Der gepaarte Vergleich startet pro Reihe und
Zustand drei vorbereitende und zehn gemessene Prozesse mit alternierender
Reihenfolge. Die Nachmessung und die A/A-Kontrolle verwenden vier
vorbereitende und 24 gemessene Prozesse. Jeder Prozess startet eine neue JVM.
Für HTTP verwenden beide Distributionen die gleichen Modellbytes, getrennte
Cacheverzeichnisse und denselben Loopback-Server. Die kalten Fälle beginnen
mit leerem Cache. stdout und stderr gehen in Dateien. Der Zeitnehmer
protokolliert Wandzeit, CPU-Zeit und Peak-RSS separat.

Die Textfälle prüfen die sieben erwarteten ARP-Meldungen mit Zeile und
UTF-16-Spalte. Bei der Baseline endet deren Kopfzeile zusätzlich mit dem
bisherigen Codesuffix. Die separaten JSON-Kontrollaufrufe liegen ausserhalb
der gemessenen Textläufe. Im JSON-Fall wird die JSON-Ausgabe selbst
gemessen. `B4context` verwendet `--diagnostic-context`, `B4json` verwendet
`--json`. Die Messreihe prüft die Exitcodes und den tatsächlichen HTTP-Verkehr.
Die [Rohdaten](compiler-cli-logging-benchmark.csv) enthalten auch die
Vorbereitungsläufe. Die Prozesslogs und JSON-Kontrollantworten liegen unter
`build/cli-logging-simplification/`.

| Ausgabemessgrösse | Warm vorher | Warm nachher | Kalt vorher | Kalt nachher |
|---|---:|---:|---:|---:|
| INFO-Zeilen | 9 | 6 | 9 | 9 |
| stderr-Bytes | 803 | 444 | 707 | 613 |
| Temporäre INFO-Diagnosen | 7 | 0 | 7 | 0 |
| Erzeugte INFO-Diagnoseidentitäten | 7 | 0 | 7 | 0 |
| Repository-Suchereignisse | 4 | 4 | 4 | 4 |
| Cacheereignisse | 3 | 3 | 3 | 3 |
| HTTP-Requests | 0 | 0 | 3 | 3 |

Die Byte- und Zeilenzahlen stammen aus `B3v` und `B7v`. Die kalte Reihe
fordert `/ilimodels.xml`, `/RemoteBranch.ili` und `/RemoteBase.ili` an.
Die warme Reihe liefert drei `FRESH_HIT`-Ereignisse, die kalte drei
`DOWNLOAD`-Ereignisse. Ein direkter Vergleich der beobachteten
`RunEvent.CacheLookup`-Gründe, Suchschritte, Laufabschlüsse und kodierten
Locks bestätigte diese Zahlen für beide Distributionen. Beide wählten
`RemoteBranch` und `RemoteBase` in Version 1. Die sieben temporären Werte im
Ausgangsstand lassen sich den zwei Lookups, zwei Auswahlen und drei
Cachebeobachtungen zuordnen. Jeder bisherige Renderpfad rief
`DiagnosticIds.create` auf. Die neuen Renderer rufen die sichere Text- und
Farbdarstellung direkt auf. Warm entfallen die drei Treffermeldungen.
Kalt bleiben die drei Downloadmeldungen neben den vier Such- und
Auswahlmeldungen sichtbar. Eröffnungs- und Abschlusszeile erscheinen in
beiden Fällen.

```sh
export JAVA_HOME="$HOME/.sdkman/candidates/java/25.0.3-tem"
export PATH="$JAVA_HOME/bin:$PATH"
study="$PWD/build/cli-logging-simplification"
mkdir -p "$study"
git worktree add --detach "$study/base-tree" 3b0bb999ff3c852c5e3fd4a3e6e387c9133ff65a
(cd "$study/base-tree" && ./gradlew :interlis-compiler-cli:installDist)
./gradlew :interlis-compiler-cli:installDist
base="$study/base-tree/interlis-compiler-cli/build/install/interlis-compiler/bin/interlis-compiler"
candidate="$PWD/interlis-compiler-cli/build/install/interlis-compiler/bin/interlis-compiler"
benchmark() {
  python3 tools/verification/model-resolution-benchmark.py \
    --java "$JAVA_HOME/bin/java" --reference "$HOME/apps/ili2c-5.6.8/ili2c.jar" \
    --arp build/model-resolution-benchmark/arp-source \
    --arp-modern "$HOME/.interlis-cache" --arp-reference "$HOME/.ilicache" \
    --baseline "$base" "$@"
}
benchmark --out "$study/repro-baseline"
benchmark --current "$candidate" --out "$study/repro-paired"
benchmark --current "$candidate" --no-reference --warmups 4 --runs 24 \
  --cases B1 B7 B3v B7v pin offline B4context B4json --out "$study/repro-confirm"
benchmark --current "$base" --no-reference --warmups 4 --runs 24 \
  --cases B1 pin offline B7v --out "$study/repro-control"
benchmark --current "$base" --no-reference --warmups 4 --runs 24 \
  --cases B4context --out "$study/repro-context-control"
python3 tools/verification/model-resolution-benchmark.py \
  --java "$JAVA_HOME/bin/java" --reference "$HOME/apps/ili2c-5.6.8/ili2c.jar" \
  --arp build/model-resolution-benchmark/arp-source \
  --arp-modern "$HOME/.interlis-cache" --arp-reference "$HOME/.ilicache" \
  --baseline "$candidate" --current "$base" --no-reference --warmups 4 --runs 24 \
  --cases B1 B4v B4context pin offline --out "$study/repro-reverse"
```

Die [ARP-Eingaben und Cacheinhalte](compiler-model-resolution-performance.md#referenzen-und-wiederholung)
entsprechen der bisherigen Referenz. ili2c bleibt eine Verhältnisreferenz.
Sein Exit 0 für ARP ist fachlich verschieden vom Exit 1 beider interlis-compiler-Stände.

### Gepaarter Vergleich

Wandzeitmedian in Sekunden. Die Spalte Abnahme zeigt, ob die erste
gepaarte Reihe den numerischen Sollwert von 1,00 erreichte. Die
Kontrollreihen darunter prüfen die Wiederholbarkeit.

| Szenario | Baseline | Neu | Neu / Baseline | Abnahme |
|---|---:|---:|---:|---|
| B1 | 0,261 | 0,263 | 1,004 | Gegenprobe |
| B2 | 0,300 | 0,299 | 0,998 | Sollwert erreicht |
| B3 | 0,314 | 0,313 | 0,996 | Sollwert erreicht |
| B4 | 0,833 | 0,828 | 0,993 | Sollwert erreicht |
| B4v | 0,862 | 0,854 | 0,990 | Sollwert erreicht |
| B5 | 0,710 | 0,699 | 0,985 | Sollwert erreicht |
| B6 | 0,385 | 0,381 | 0,989 | Sollwert erreicht |
| B7 | 0,452 | 0,433 | 0,958 | Sollwert erreicht |
| Pin | 0,321 | 0,323 | 1,007 | Gegenprobe |
| Offline | 0,327 | 0,335 | 1,023 | Gegenprobe |
| Replay | 0,319 | 0,318 | 0,999 | Sollwert erreicht |
| B3v | 0,379 | 0,348 | 0,917 | Sollwert erreicht |
| B7v | 0,454 | 0,458 | 1,009 | Gegenprobe |
| Replay verbose | 0,334 | 0,330 | 0,988 | Sollwert erreicht |
| B4context | 1,009 | 0,935 | 0,927 | Sollwert erreicht |
| B4json | 1,058 | 1,006 | 0,951 | Sollwert erreicht |

Der Medianvergleich für B4v reduziert die stderr-Ausgabe von 4 120 auf
3 011 Bytes. Für B4 und B5 entfallen jeweils exakt 105 Bytes, entsprechend
sieben Codesuffixen. Im JSON-Fall blieb stderr leer. Das CLI-JAR enthält
die Produktänderungen. Die übrigen JARs beider Distributionen sind byteidentisch.

### Gegenproben

Die Tabelle zeigt Quotienten der Wandzeitmediane. Bei vertauschten
Startrollen ist die Darstellung wieder Neu geteilt durch Baseline.
A/A vergleicht dieselbe Baseline in beiden Rollen.

| Szenario | 10 Läufe | 24 Läufe | 24 Läufe, Rollen vertauscht | A/A, 24 Läufe |
|---|---:|---:|---:|---:|
| B1 | 1,004 | 1,034 | 1,014 | 0,954 |
| B4v | 0,990 | | 0,968 | |
| B7 | 0,958 | 1,021 | | |
| Pin | 1,007 | 1,075 | 0,973 | 0,988 |
| Offline | 1,023 | 1,007 | 0,984 | 1,011 |
| B3v | 0,917 | 1,012 | | |
| B7v | 1,009 | 0,936 | | 0,907 |
| B4context | 0,927 | 1,059 | 1,025 | 0,992 |
| B4json | 0,951 | 0,946 | | |

Bei Pin ergibt der Median der direkt benachbarten Laufpaare in der
24er-Reihe 0,986. Der Quotient der separat ermittelten Mediane beträgt
1,075. In der vertauschten Reihe liegen beide Kennzahlen unter 1,00.
Kalter und warmer Verbose-Betrieb sowie der Diagnosekontext wechselten
zwischen schnelleren und langsameren Medianen. Für B4context lagen die
Medianwerte der direkten Paarquotienten je nach Reihe bei 0,909,
1,017 und 1,021. Die direkte A/A-Paarmessung für B4context ergab 0,981.
Beide gemessenen JSON-Reihen lagen unter 1,00.

Bei B1 liegen die drei Quotienten der Mediane über 1,00. Die Mediane
der direkten Zeitdifferenzen betragen −0,5 ms, +11,7 ms und +2,4 ms.
Für denselben Launcher in beiden Rollen betrug die direkte Differenz
+1,6 ms und der Quotient der separaten Mediane 0,954. Die B1-CPU-Mediane
in Sekunden betrugen 0,520/0,520, 0,590/0,600 und 0,500/0,500.
Die Messungen belegen die über dem Sollwert liegenden Einzelmediane.
Die beobachtete Schwankung zwischen Reihen und in A/A begrenzt die
Aussage über kleine Laufzeitunterschiede. B1 bleibt damit ein schwaches
Signal für einen kleinen Mehrbedarf. Über alle Reihen ergab sich
kein belastbarer Nachweis einer reproduzierbaren Verschlechterung der
Laufzeit oder des Peak-RSS.

Die CSV umfasst 1 504 Messprozesse und 342 vorbereitende Prozesse
einschliesslich einzelner Cache-Vorbereitungen. Sie enthält die Wandzeit,
Benutzer- und Systemzeit sowie Peak-RSS pro Prozess. Minima, Maxima,
das nach Rang bestimmte p90 und die
CPU-Mediane stehen in den ursprünglichen Reihenprotokollen im
Buildverzeichnis. Die Spalten für stderr-Bytes und INFO-Zeilen sind
bei der ersten, noch mit gemeinsam umgeleiteten Streams ausgeführten
Baseline frei.

Beide gemessenen CLI-JARs entstanden vor dem Produktcommit und trugen
denselben eingebetteten Ausgangs-SHA. Ein erneuter Distributionsbuild aus
`b642eeaebfd14e4a74cabc1e0a052c9e53135c8f` stimmte in allen 58
übrigen JAR-Einträgen bytegenau mit dem gemessenen Kandidaten überein.
Der einzige abweichende Eintrag ist `guru/interlis/cli/build-revision.txt`.
Ein Vergleich der exportierten Signaturen der betroffenen Klassen und
Enumwerte mit `javap -public` war identisch.

### Unabhängige Reviews

OpenCode 2.0.28 verwendete mit gesperrten Werkzeugrechten den
authentifizierten direkten Provider `deepseek` mit Modell-ID `deepseek-flash`.
Das Planreview führte zu expliziten Prüfwerten pro Textpfad und präziser
Verantwortung für Pins, Lockoperationen und die Trennung der Ausgabekanäle.
Die erneute Planprüfung genehmigte das Konzept.

Die Reviews der Diagnosedarstellung, Repositoryausgabe und Fehlerpfade
prüften den Produktdiff. Die Rückprüfung bestätigte, dass `format --json`
bereits im Parser scheitert, Vorkommen und Modellpins aus demselben
validierten Befehl stammen, und Konfigurationen keinen Verbose-Schalter
setzen. Die Grenze von 160 Spalten betrifft Quellframes. Der HTTP-Loader
meldet `DOWNLOAD` nach erfolgreicher Beschaffung. Für die offene Frage
zur Sicherheit der Modellversion prüft der abschliessende Renderertest
Zeilenumbruch und Escapezeichen direkt im Versionsstring. Der bestehende
Bedienfehler für `diagram --json` weist weiter auf `--format json` hin.

Das Abschlussreview genehmigte die funktionale und quantitative Abnahme.
Es verlangte die explizite Angabe der Mediane über 1,00, des schwachen
B1-Signals, der gegenläufigen B4context-Reihen und der statisch geprüften
defensiven Pfade. Die Rohdatenzählung und die Zuordnung der einzelnen
INFO-Meldungen lösen die beiden Rückfragen zur Messdokumentation auf.
Die Folgeprüfung bestätigte beide Ergänzungen. Der Vergleich des
erneut gebauten CLI-JARs belegt die Zuordnung zum Produktcommit.
Die Reviewprotokolle und der JAR-Vergleich liegen unter
`build/cli-logging-simplification/`. Die Hygieneprüfung der
versionierten Dateien erfasste 43 Dokumente und 565 lokale Links.

## Prio 2b – Kompakte CLI-Ausgabe

Die Messungen und Prozessbeispiele in diesem Abschnitt zeigen die erste
Fassung von Prio 2b. Im anschliessenden Textnachtrag stehen Modellname,
Version und Quelle gemeinsam in der `selected`-Zeile. `read cached model file`
bezeichnet die tatsächlich gelesene persistente Modellcachedatei.

Ausgangsstand auf PR #51 war `150b2c4b7ad315ded2c14d24d328b175fde6e5de`.
Für die B1-Gegenprobe vor Prio 2 diente zusätzlich
`3b0bb999ff3c852c5e3fd4a3e6e387c9133ff65a`. Die Textform orientiert sich an
der Such- und Dateianzeige von [ili2c 5.6.8](https://github.com/claeis/ili2c/tree/e6f7ab6dd5cdba29afc9b24866ecb98c057d82b2).
Der produktive Diff umfasst elf Dateien mit 187 hinzugefügten und
71 entfernten Zeilen. Die Darstellungsphase ist in `0a200e8b`, die
Cachephase in `028193ab` committet.

Die CLI rendert die vorhandenen Schweregrade mit denselben ANSI-Farben als
`Info:`, `Warning:`, `Error:` und `Hint:`. Das Banner kürzt die eingebettete
Revision für den Verbose-Lauf auf acht Hexzeichen. Die Modellversion bleibt
in der Auswahlzeile sichtbar, die bereinigte Quelle folgt mit sechs
Leerzeichen Einzug. Diagnosepfade im Arbeitsverzeichnis erscheinen lexikalisch
relativ. Externe Dateien erscheinen absolut, HTTP-Positionen mit bereinigter
Adresse. Zeile, UTF-16-Spalte, Quellrevision und kanonische Quellenidentität
stammen aus den bestehenden Diagnosedaten.

Die Modellbeschaffung kennzeichnet ihren bestehenden Cache-Request fachlich
als Modellquelle. Der Dateipfad stammt aus der persistenten Ablage und dem
Digest des erfolgreichen Reads. Der HTTP-Lader und der direkte Offline-Read
erweitern das vorhandene Trefferereignis nach erfolgreicher Dekodierung um diese
optionale Anzeigeinformation. Der CLI-Host zeigt sie unmittelbar. Beim
Lock-Replay steht die bereinigte Modellquelle auf der Fortsetzungszeile.
Die Pfadbildung erfolgt aus dem normalisierten Cacheverzeichnis und dem
bereits geprüften Digest. Die Produktänderung fügt keinen Lesezugriff,
Cachelookup, Digestvergleich, HTTP-Aufruf, Resolverdurchlauf oder Modellparse
hinzu. Metadatentreffer und Laufstatus bleiben über die lauflokale
Beobachtung verfügbar. In-Memory-Treffer haben keinen Dateipfad.
Downloads werden als Downloads gemeldet. Eine Bestätigung der Speicherung
(`cached as`) ist für die Anzeige nicht erforderlich.

Die Cachebeobachtung und der Beschaffungsrequest erhalten additive
Komponenten. Ihre bisherigen Konstruktoren bleiben aufrufbar.
Die neue Offline-Überladung delegiert bei bestehenden eigenen Loadern an
deren bisherigen Offline-Einstieg. SDK-API 0.12, Diagnosekatalog v4,
`interlis.compiler/2.0`, Format 2.0 und Diagrammschema 1.0 gelten weiter.
Die Felder von `RunEvent.CacheLookup` stammen weiterhin aus Ereignistyp und
Trefferstatus. Der Dateipfad dient ausschliesslich der Darstellung.

### Funktionale Prüfung

Die fokussierte Darstellungsphase bestand die CLI-Suite und 23 installierte
Cachefälle. Im Gesamtstand bestanden 167 CLI-, 126 Repository-, 901
Compiler-, 31 Workspace- und 100 LSP-Tests sowie sechs Pakettests,
26 Cache-, 17 HTTP- und 11 Redirect-Prozesstests und der Lifecycle
des installierten LSP. Codeberg meldete 574 PASS und
19 erwartete XFAIL bei 593 Fällen. Der Prozessvergleich verwendete
dieselben Quellen und einen lokalen HTTP-Server. JSON für warmen Betrieb,
Offline-Replay und fachliche Ablehnung sowie beide Lockinhalte stimmten
bytegenau überein. Die bestehenden Paket- und CLI-Tests prüfen auch Format-,
Diagramm- und Versionsausgaben.

```sh
./gradlew :interlis-compiler-cli:test :interlis-repository:test :interlis-compiler:test \
  :interlis-workspace:test :interlis-lsp:test
./gradlew codebergConformance
./gradlew packageTest
./gradlew :interlis-compiler-cli:installDist :interlis-lsp:installDist
launcher=interlis-compiler-cli/build/install/interlis-compiler/bin/interlis-compiler
for probe in repository-cache-processes http-network-processes http-redirect-processes; do
  node "tools/verification/$probe.cjs" "$launcher"
done
node tools/verification/lsp-lifecycle.cjs interlis-lsp/build/install/interlis-lsp
```

### Reproduktion

Die Messung verwendet die bestehende Benchmark-Infrastruktur und Temurin
25.0.3 auf einem Apple M1. Zuerst wurde der Ausgangsstand gebaut und in allen
16 Szenarien gemessen. Die Vergleiche verwenden pro Szenario und Stand
mindestens drei vorbereitende und zehn gemessene JVM-Prozesse in wechselnder
Startreihenfolge. Für die Gegenproben gelten vier vorbereitende und 24
gemessene Prozesse. Die Zeitnehmer erfassen Wandzeit, Benutzer- und
Systemzeit sowie Peak-RSS. Aus den Rohwerten lassen sich Median, Minimum,
Maximum und p90 bestimmen. Die sieben ARP-Diagnosen werden weiterhin
separat über die vollständige JSON-Antwort geprüft. Der Textvergleich
prüft ihre Meldungen und Quellpositionen in beiden Darstellungsformen.

```sh
export JAVA_HOME="$HOME/.sdkman/candidates/java/25.0.3-tem"
export PATH="$JAVA_HOME/bin:$PATH"
study="$PWD/build/cli-output-refinement"
mkdir -p "$study"
git worktree add --detach "$study/repro-base" 150b2c4b7ad315ded2c14d24d328b175fde6e5de
git worktree add --detach "$study/repro-before" 3b0bb999ff3c852c5e3fd4a3e6e387c9133ff65a
(cd "$study/repro-base" && ./gradlew :interlis-compiler-cli:installDist)
(cd "$study/repro-before" && ./gradlew :interlis-compiler-cli:installDist)
./gradlew :interlis-compiler-cli:installDist
base="$study/repro-base/interlis-compiler-cli/build/install/interlis-compiler/bin/interlis-compiler"
before="$study/repro-before/interlis-compiler-cli/build/install/interlis-compiler/bin/interlis-compiler"
candidate="$PWD/interlis-compiler-cli/build/install/interlis-compiler/bin/interlis-compiler"
bench() {
  python3 tools/verification/model-resolution-benchmark.py --java "$JAVA_HOME/bin/java" \
    --reference "$HOME/apps/ili2c-5.6.8/ili2c.jar" --arp build/model-resolution-benchmark/arp-source \
    --arp-modern "$HOME/.interlis-cache" --arp-reference "$HOME/.ilicache" "$@"
}
bench --baseline "$base" --out "$study/repro-baseline"
bench --baseline "$base" --current "$candidate" --out "$study/repro-paired"
bench --baseline "$candidate" --current "$base" --no-reference --warmups 4 --runs 24 \
  --cases B1 B3v B4v B4context offline replayv --out "$study/repro-reverse"
bench --baseline "$before" --current "$base" --no-reference --warmups 4 --runs 24 \
  --cases B1 --out "$study/repro-b1-prio2"
bench --baseline "$before" --current "$candidate" --no-reference --warmups 4 --runs 24 \
  --cases B1 --out "$study/repro-b1-original"
bench --baseline "$before" --current "$before" --no-reference --warmups 4 --runs 24 \
  --cases B1 --out "$study/repro-b1-control"
bench --baseline "$candidate" --current "$base" --no-reference --warmups 4 --runs 24 \
  --cases B2 B4 B6 pin replay B7v --out "$study/repro-reverse-extra"
bench --baseline "$base" --current "$base" --no-reference --warmups 4 --runs 24 \
  --cases B6 B7v B4context --out "$study/repro-aa-extra"
bench --baseline "$base" --current "$candidate" --no-reference --warmups 4 --runs 24 \
  --cases B3v B4context --out "$study/repro-targeted"
bench --baseline "$base" --current "$base" --no-reference --warmups 4 --runs 24 \
  --cases B3v --out "$study/repro-aa-warm"
```

Die ARP- und Cache-Eingaben stammen aus den
[bestehenden Benchmarkreferenzen](compiler-model-resolution-performance.md#referenzen-und-wiederholung).

### Unabhängige Reviews

OpenCode 2.0.28 verwendete den authentifizierten direkten DeepSeek-Provider
mit der Modell-ID `deepseek/deepseek-flash` und gesperrten Werkzeugrechten.
Die Rückprüfung der Darstellungsphase ordnete die Ellipsen den wörtlich
vorgegebenen Abschlussmeldungen zu. Die Pfadverkürzung betrifft
Diagnosepositionen. Such- und Lockmeldungen folgen ihrem jeweiligen
Darstellungsvertrag. Die Buildaufgabe schreibt einen bereits getrimmten
SHA, der vor der Kürzung auf 40 oder 64 Hexzeichen geprüft wird. Die
Kombination mit der Cachephase wurde danach mit den JVM- und
Prozesstests geprüft.

Das Cachereview genehmigte die Nutzung der vorhandenen Beobachtung.
Der Standardhost übergibt den konkreten persistenten Store. Für fremde
oder umhüllende Stores ohne belastbare lokale Herkunft bleibt die
optionale Dateiangabe leer. Der Reviewhinweis zur Bedeutung eines
direkten `OFFLINE_HIT` ist im Repositoryvertrag präzisiert. Das
Abspeichern eines Locks löst keine Replay-Ausgabe aus. Ein eingelesener
Lock liefert die Modellprovenienz für den Replay-Fall. Die erweiterten
Recordkomponenten gehören zur jeweiligen Wertgleichheit, etwa beim
Coalescing von Quellenanfragen. Die bisherigen Methoden, Konstruktoren
und Cacheentscheidungen sind weiter verfügbar.

Das Abschlussreview bestätigte die funktionale Abnahme. Für die
Laufzeit verlangte es eine getrennte Bewertung der numerischen
Überschreitungen und der Wiederholbarkeit. Die Nachprüfung mit 24
weiteren Paaren bestätigte den ursprünglichen B4context-Ausschlag
nicht. Bei B3v bleibt ein schwaches Laufzeitsignal: Der direkte
Paarmedian lag in der letzten Reihe um 1,47 % höher, in der
vertauschten Reihe um 0,43 % niedriger. Das Review wertete die Daten
ohne Nachweis einer stabilen Regression. Die numerische Grenze von
1,00 bleibt als eigenes Ergebnis ausgewiesen. Die Reviewprotokolle
liegen unter `build/cli-output-refinement/`.

### Gepaarte Laufzeit und B1-Gegenprobe

Die erste gepaarte Reihe misst beide interlis-compiler-Stände und
führt ili2c in den bisherigen Referenzfällen mit. Die Tabelle zeigt
Wandzeitmediane in Sekunden. Die Abnahmespalte markiert die numerische
Grenze in dieser Reihe. Die Gegenproben untersuchen die Wiederholbarkeit.

| Szenario | Prio 2 | Prio 2b | Neu / Basis | Abnahme der ersten Reihe |
|---|---:|---:|---:|---|
| B1 | 0,274 | 0,281 | 1,028 | Gegenprobe |
| B2 | 0,303 | 0,304 | 1,003 | Gegenprobe |
| B3 | 0,327 | 0,324 | 0,990 | Grenze erreicht |
| B4 | 0,878 | 0,892 | 1,015 | Gegenprobe |
| B4v | 0,946 | 0,940 | 0,994 | Grenze erreicht |
| B5 | 1,054 | 1,031 | 0,979 | Grenze erreicht |
| B6 | 0,441 | 0,490 | 1,111 | Gegenprobe |
| B7 | 0,591 | 0,567 | 0,958 | Grenze erreicht |
| Pin | 0,372 | 0,374 | 1,006 | Gegenprobe |
| Offline | 0,356 | 0,367 | 1,031 | Gegenprobe |
| Replay | 0,351 | 0,355 | 1,012 | Gegenprobe |
| B3v | 0,379 | 0,381 | 1,005 | Gegenprobe |
| B7v | 0,514 | 0,608 | 1,181 | Gegenprobe |
| Replay verbose | 0,340 | 0,336 | 0,986 | Grenze erreicht |
| B4context | 0,997 | 1,046 | 1,049 | Gegenprobe |
| B4json | 0,999 | 0,963 | 0,964 | Grenze erreicht |

Für B1 ergaben sich folgende Werte. Der Median der Paardifferenzen
verwendet jeweils direkt benachbarte Läufe.

| Reihe | Gemessene Paare | Quotient der Wandzeitmediane | Median der Paardifferenzen |
|---|---:|---:|---:|
| Prio 2b / Prio 2 | 10 | 1,0276 | +1,86 ms |
| Prio 2b / Prio 2, Rollen vertauscht | 24 | 1,0005 | −1,04 ms |
| Prio 2 / Stand vor Prio 2 | 24 | 0,9943 | −3,01 ms |
| Prio 2b / Stand vor Prio 2 | 24 | 1,0003 | −1,36 ms |
| A/A, zweimal Stand vor Prio 2 | 24 | 0,9960 | −6,01 ms |

Die 24er-Reihen liegen für B1 nahe beieinander. Die CPU-Mediane
des vertauschten Vergleichs betrugen jeweils 0,540 s. Gegen den Stand
vor Prio 2 betrugen sie für Prio 2b jeweils 0,530 s. Der höhere
B1-Median der ersten Reihe wurde in den gezielten Gegenproben nicht
in vergleichbarer Grössenordnung reproduziert. Damit bleibt die
Aussage auf Unterschiede oberhalb der beobachteten Streuung begrenzt.

### Weitere Gegenproben

Auch die weiteren auffälligen Szenarien liefen mit vertauschten
Startrollen. Die Quotienten in der Tabelle geben wieder Prio 2b geteilt
durch Prio 2 an. A/A verwendet dieselbe Prio-2-Distribution in beiden Rollen.

| Szenario | 10 Paare | 24 Paare, Rollen vertauscht | A/A, 24 Paare |
|---|---:|---:|---:|
| B2 | 1,003 | 0,975 | |
| B4 | 1,015 | 0,988 | |
| B4v | 0,994 | 1,009 | |
| B6 | 1,111 | 1,002 | 0,994 |
| Pin | 1,006 | 0,996 | |
| Offline | 1,031 | 0,951 | |
| Replay | 1,012 | 1,001 | |
| B3v | 1,005 | 1,017 | |
| B7v | 1,181 | 0,980 | 0,980 |
| Replay verbose | 0,986 | 1,027 | |
| B4context | 1,049 | 0,995 | 1,019 |

Die drei grössten Ausschläge der ersten Reihe waren B6, B7v und der
Diagnosekontext. In der vertauschten Serie blieb bei B6 ein Unterschied
der separaten Mediane von rund 0,7 ms. Der Median der direkt gepaarten
Differenzen lag bei −1,6 ms, in der A/A-Reihe bei −1,7 ms. B7v und
B4context wechselten das Vorzeichen. Bei B3v lagen beide separat
ermittelten Medianquotienten leicht über 1,00. Der Median der direkten
Paarquotienten in der 24er-Reihe betrug 0,996 bei gleichen CPU-Medianen
von 0,715 s.

Nach dem Abschlussreview wurden B3v und B4context noch einmal mit 24
alternierenden Paaren gemessen. B3v erreichte einen Quotienten der
separaten Mediane von 1,011 und einen direkten Paarquotienten von 1,015.
Der anschliessende A/A-Lauf ergab 1,002 und 1,002. In der Wiederholung
betrugen die B3v-CPU-Mediane wie in A/A 0,660 s und 0,670 s. Bei
B4context erreichte die neue Reihe 1,020 und 1,007. Die mediane
Paardifferenz lag bei +6,1 ms, in A/A bei +14,5 ms.

Die numerische Grenze von 1,00 ist für die gemessenen Einzelmediane
nicht durchgehend erreicht. Die Grössenordnung und Richtung der
Paarunterschiede schwanken zwischen den Reihen. Für B3v und B4context
bleibt die Aussage über kleine Unterschiede durch diese Streuung
begrenzt. Die Gegenproben ergeben keinen belastbaren Nachweis einer
reproduzierbaren Laufzeit- oder Speicherregression.

Die [Rohdaten](compiler-cli-output-benchmark.csv) enthalten 1 648
Messprozesse und 368 Vorbereitungsprozesse. Im CSV gibt die Spalte
`compiler` die tatsächliche Startrolle an, also bei `reverse` und
`reverse-extra` den Kandidaten als `baseline`. `b1-control` vergleicht
den Stand vor Prio 2 mit sich selbst. `aa-extra` und `aa-warm` vergleichen
Prio 2 mit sich selbst. Die zusammengefassten Mediane, Minima, Maxima, p90,
CPU-Mediane und RSS-Spitzen liegen zusätzlich in den Prozessprotokollen
unter `build/cli-output-refinement/`.

Die Messdistributionen wurden vor den beiden Produktcommits gebaut und
trugen denselben eingebetteten Ausgangs-SHA. Beim erneuten Build aus
`028193abd33bba6a6b0f85d2c4a132a21ba9cd44` unterschied sich
ausschliesslich die Datei mit der eingebetteten Buildrevision im CLI-JAR.
Der Signaturvergleich mit `javap -public` behielt alle geprüften
öffentlichen Deklarationen bei. Direkte Vergleiche bestätigten zudem
bytegleiche Ausgabe für die Formatierung, Mermaid, Diagramm-JSON und
`version --json` aus den beiden Messdistributionen.

### Reale Konsolenausgaben

Die folgenden Ausgaben stammen aus einem Loopback-Repository mit
`Root.ili`, das `RemoteBranch` importiert. `RemoteBranch` importiert
`RemoteBase`. Alle drei Modelle verwenden INTERLIS 2.3 und Modellversion 1.
Der Fall verwendet die Modelle und den Index aus `repository()` und
`model()` im [Benchmarkskript](../../tools/verification/model-resolution-benchmark.py).
ili2c meldet in der Suche die Sprachversion. Prio 2b meldet die
Modellversion in der Auswahl.

Für die Reproduktion dient die erste Prüfung zum Füllen der Caches.
Der zweite Aufruf verwendet dieselben Dateien und dieselbe Adresse.

```sh
fixture="$study/repro-console"
mkdir -p "$fixture/http"
python3 - "$fixture" <<'PYTHON'
from pathlib import Path
from runpy import run_path
import sys

fixture = Path(sys.argv[1])
benchmark = run_path("tools/verification/model-resolution-benchmark.py")
(fixture / "Root.ili").write_text(benchmark["model"]("Root", "IMPORTS RemoteBranch;"))
for path, content in benchmark["repository"]().items():
    (fixture / "http" / path.lstrip("/")).write_bytes(content)
PYTHON
cd "$fixture"
python3 -m http.server 58933 --bind 127.0.0.1 --directory http &
server_pid=$!
trap 'kill "$server_pid"' EXIT
repo=http://127.0.0.1:58933/
export ILI_CACHE="$PWD/ili2c-cache"
for attempt in cold warm; do
  java -jar "$HOME/apps/ili2c-5.6.8/ili2c.jar" --trace --modeldir "%ILI_DIR;$repo" Root.ili
done
for release in base candidate; do
  case "$release" in
    base) launcher="$base" ;;
    candidate) launcher="$candidate" ;;
  esac
  "$launcher" check Root.ili --color=never --no-proxy --repository "$repo" \
    --cache "$release-cache" --verbose --write-lock "$release.lock"
  "$launcher" check Root.ili --color=never --no-proxy --repository "$repo" \
    --cache "$release-cache" --verbose
  "$launcher" check Root.ili --color=never --no-proxy --repository "$repo" \
    --cache "$release-cache" --verbose --offline --read-lock "$release.lock"
done
```

Für den Fehlerfall wird `DOMAIN Value = Missing;` nach dem Import in
`Root.ili` ergänzt. Die beiden modernen Fehleraufrufe laufen im Textmodus
ohne `--verbose`, ili2c mit `--trace`. Die vollständigen Streams sind
unter `build/cli-output-refinement/comparison-public/` aufgezeichnet.

#### Warmer HTTP-Cache

ili2c 5.6.8

```text
Info: ili2c-5.6.8-e6f7ab6dd5cdba29afc9b24866ecb98c057d82b2
Info: setRepositories(): uri </private/tmp/interlis-prio2b-09iosrqj> (IliManager.java:94)
Info: setRepositories(): uri <http://127.0.0.1:58933/> (IliManager.java:94)
Info: lookup model <RemoteBranch> 2.3 in repository </private/tmp/interlis-prio2b-09iosrqj/>
Info: getIliFiles(): scan ili-files in folder </private/tmp/interlis-prio2b-09iosrqj/>... (RepositoryAccess.java:109)
Info: lookup model <RemoteBranch> 2.3 in repository <http://127.0.0.1:58933/>
Info: getIliFiles(): read ilimodels.xml from <http://127.0.0.1:58933/>... (RepositoryAccess.java:123)
Info: lookup model <RemoteBase> 2.3 in repository </private/tmp/interlis-prio2b-09iosrqj/>
Info: lookup model <RemoteBase> 2.3 in repository <http://127.0.0.1:58933/>
Info: ilifile </tmp/interlis-prio2b-09iosrqj/ili2c-cache/127.0.0.1&003a58933/RemoteBase.ili>
Info: ilifile </tmp/interlis-prio2b-09iosrqj/ili2c-cache/127.0.0.1&003a58933/RemoteBranch.ili>
Info: ilifile <Root.ili>
Info: ...compiler run done 2026-12-04 15:50:46
```

interlis-java nach Prio 2

```text
INFO interlis-compiler 0.2.0-SNAPSHOT (git 150b2c4b7ad315ded2c14d24d328b175fde6e5de)
INFO Searching for model <RemoteBranch> in <http://127.0.0.1:58933/>
INFO Selected model <RemoteBranch>, version 1: <http://127.0.0.1:58933/RemoteBranch.ili>
INFO Searching for model <RemoteBase> in <http://127.0.0.1:58933/>
INFO Selected model <RemoteBase>, version 1: <http://127.0.0.1:58933/RemoteBase.ili>
INFO Compiler run completed. 2026-12-04 15:50:47
```

interlis-java nach Prio 2b

```text
Info: interlis-compiler 0.2.0-SNAPSHOT (150b2c4b)
Info: lookup model <RemoteBranch> in <http://127.0.0.1:58933/>
Info: selected <RemoteBranch> (1)
      <http://127.0.0.1:58933/RemoteBranch.ili>
Info: ilifile </private/tmp/interlis-prio2b-09iosrqj/candidate-cache/05c4ab5133c1fc04ab345c251aa8eedad5265a6b13c9ed710fd1f61f0f230222>
Info: lookup model <RemoteBase> in <http://127.0.0.1:58933/>
Info: selected <RemoteBase> (1)
      <http://127.0.0.1:58933/RemoteBase.ili>
Info: ilifile </private/tmp/interlis-prio2b-09iosrqj/candidate-cache/f2f6b6a50632157aaf1632789511a835d83a86e77978cc19d99f051e6df075c2>
Info: ...compiler run done 2026-12-04 15:50:48
```

#### Fehlerfall

Ausschnitte aus den drei stderr-Streams.

ili2c 5.6.8

```text
Root.ili:4:unexpected token: Missing
```

interlis-java nach Prio 2

```text
ERROR <file:///private/tmp/interlis-prio2b-09iosrqj/Root.ili>:4:16: Unexpected token 'Missing'; expected '(', '+', '-', 'ALL', 'AREA', 'ATTRIBUTE', 'BLACKBOX', 'BOOLEAN', 'CLASS', 'COORD', 'DATE', 'DATETIME', 'DIRECTED', 'FORMAT', 'HALIGNMENT', 'MANDATORY', 'MTEXT', 'MULTIAREA', 'MULTICOORD', 'MULTIPOLYLINE', 'MULTISURFACE', 'NAME', 'NUMERIC', 'OID', 'POLYLINE', 'STRUCTURE', 'SURFACE', 'TEXT', 'TIMEOFDAY', 'URI', 'UUIDOID', 'VALIGNMENT', DecimalNumber, PosNumber, STRING.
```

interlis-java nach Prio 2b

```text
Error: Root.ili:4:16: Unexpected token 'Missing'; expected '(', '+', '-', 'ALL', 'AREA', 'ATTRIBUTE', 'BLACKBOX', 'BOOLEAN', 'CLASS', 'COORD', 'DATE', 'DATETIME', 'DIRECTED', 'FORMAT', 'HALIGNMENT', 'MANDATORY', 'MTEXT', 'MULTIAREA', 'MULTICOORD', 'MULTIPOLYLINE', 'MULTISURFACE', 'NAME', 'NUMERIC', 'OID', 'POLYLINE', 'STRUCTURE', 'SURFACE', 'TEXT', 'TIMEOFDAY', 'URI', 'UUIDOID', 'VALIGNMENT', DecimalNumber, PosNumber, STRING.
```

#### Offline-Lock-Replay

ili2c 5.6.8 bietet für dieses Lockformat keinen Replay-Befehl. Die beiden
interlis-compiler-Läufe verwendeten bytegleiche Locks.

interlis-java nach Prio 2

```text
INFO interlis-compiler 0.2.0-SNAPSHOT (git 150b2c4b7ad315ded2c14d24d328b175fde6e5de)
INFO Reading resolution lock <base.lock>
INFO Compiler run completed. 2026-12-04 15:50:47
```

interlis-java nach Prio 2b

```text
Info: interlis-compiler 0.2.0-SNAPSHOT (150b2c4b)
Info: reading lock <candidate.lock>
Info: ilifile </private/tmp/interlis-prio2b-09iosrqj/candidate-cache/05c4ab5133c1fc04ab345c251aa8eedad5265a6b13c9ed710fd1f61f0f230222>
      source: <http://127.0.0.1:58933/RemoteBranch.ili>
Info: ilifile </private/tmp/interlis-prio2b-09iosrqj/candidate-cache/f2f6b6a50632157aaf1632789511a835d83a86e77978cc19d99f051e6df075c2>
      source: <http://127.0.0.1:58933/RemoteBase.ili>
Info: ...compiler run done 2026-12-04 15:50:48
```

Die HTTP-Anfragen aller drei warmen Läufe und beider Replays waren leer.
Für die Kaltläufe der beiden modernen Distributionen wurden jeweils
der Index und beide Modelle geladen.

| Fall | INFO-Zeilen Prio 2 | INFO-Zeilen Prio 2b | Textzeilen Prio 2 / Prio 2b | stderr-Bytes Prio 2 / Prio 2b |
|---|---:|---:|---:|---:|
| Kalt mit Lock-Schreiben | 10 | 10 | 10 / 12 | 652 / 587 |
| Warm | 6 | 8 | 6 / 10 | 444 / 651 |
| Offline-Replay | 3 | 5 | 3 / 7 | 175 / 513 |
| Fehler ohne Verbose | 0 | 0 | 4 / 4 | 1019 / 835 |
