# Compiler-Modellauflösung

**Gesamtabnahme offen.** Im historischen Vergleich erfüllt B6 die Laufzeitgrenze.
B1, B2, B3 und B7 überschreiten den Faktor 1,10. Bei Original-ARP
(B4, B4v, B5) unterscheiden sich die Compilerurteile.
Mit umbenannten ARP-Deklarationen erzielen beide Compiler dasselbe fachliche
Ergebnis. Der isolierte Fall B5 erreicht in dieser K13a-Kontrolle den Faktor
2,34 gegenüber ili2c. [Messbeleg K13a](../audits/compiler-correction/K13a.md)
Der volle Lauf mit Original-ARP erreicht die fachliche Prüfung mit fünf
vollständigen Parses und liefert dieselben sieben Diagnosen wie der
isolierte Lauf mit Original-ARP.

Die [Performanceanalyse des Compilerpfads](compiler-performance-analysis.md)
schlüsselt den verbleibenden Laufzeitabstand nach Prio 1 auf.

## Referenzen und Wiederholung

Die Baseline ist `228f0b49e7fc861a4e629309b5c1c447e45112e8` von
`origin/main`. Referenz ist ili2c 5.6.8
(`e6f7ab6dd5cdba29afc9b24866ecb98c057d82b2`, JAR-SHA-256
`db7ae9eaef3dda2d6b6a2dcbb33144d58f8cfd5989beee8fe1e55d8f1b0b9f42`).
Gemessen wird auf dem MacBook Air M1 (`MacBookAir10,1`, acht Kerne, 16 GiB,
macOS 15.8.1, Build 24H32) mit Temurin 25.0.3+9 auf ARM64.
Beide Programme verwenden dasselbe JDK und ihre regulären Startparameter.
Der Wrapper baut jede zu vergleichende Distribution vor der Messung.

```sh
export JAVA_HOME="$HOME/.sdkman/candidates/java/25.0.3-tem"
./gradlew :interlis-compiler-cli:installDist
mkdir -p build/model-resolution-benchmark/arp-source
cp -R interlis-compiler-cli/build/install/interlis-compiler build/model-resolution-benchmark/baseline
curl -fLsS https://codeload.github.com/sogis/sogis-interlis-repository/tar.gz/efcb4dca75d9e7fd90a09939a76b1a817db67560 |
  tar -xz -C build/model-resolution-benchmark/arp-source --strip-components=3 '*/models/ARP/*'
python3 tools/verification/model-resolution-benchmark.py \
  --java "$JAVA_HOME/bin/java" --reference "$HOME/apps/ili2c-5.6.8/ili2c.jar" \
  --baseline build/model-resolution-benchmark/baseline/bin/interlis-compiler \
  --arp build/model-resolution-benchmark/arp-source \
  --arp-modern "$HOME/.interlis-cache" --arp-reference "$HOME/.ilicache" \
  --out build/model-resolution-benchmark/baseline-runs
```

Für die Vergleichsreihe kommt `--current` mit dem Pfad zum neu installierten
Launcher hinzu. Verwende für jede Reihe ein neues Ausgabeverzeichnis.
Die ARP-Caches müssen die drei Indexdateien und die vier in der Closure
benötigten Modelldateien aus demselben Repositoryzustand enthalten. Das
Skript vergleicht deren SHA-256 über die beiden Cacheformate hinweg und
frischt die Versuchskopien auf. Jeder Launcher hat einen eigenen
beschreibbaren Cache. Der lokale Proxy erfasst ARP-Netzwerkversuche
und leitet sie nicht weiter.
Das ARP-Eingabemodell hat SHA-256
`ca064853cfb332295094b4c110fd33ed0cd7182a299e7f1d7f995c453fff702c`.

| Fall | Eingaben |
|---|---|
| B1 | Eigenständiges Modell der gewählten Edition (Standard 2.3). |
| B2 | Wurzel mit zwei direkten und einer gemeinsam transitiven lokalen Abhängigkeit. Eine Datei enthält zwei Modelle. |
| B3 | Zwei HTTP-Abhängigkeiten über Loopback. Der erste Vorlauf lädt Index und beide Modelle und schreibt beim Produkt den Lock. Alle Messläufe verwenden den gefüllten Cache. |
| B4 | `SO_ARP_SEin_Konfiguration_20250115.ili` im vollständigen ARP-Verzeichnis aus dem gepinnten Stand, mit 54 unmittelbaren Nachbarn und 38 Modelldateien in Unterverzeichnissen. |
| B4v | B4 mit der ausführlichen CLI-Ausgabe (`--verbose` bzw. `--trace`). |
| B5 | Byteidentische ARP-Eingabe, allein im Modellverzeichnis. |
| B6 | B2 mit 110 weiteren Dateien zu je 25 Klassen mit je 15 Attributen, darunter syntaktisch und semantisch fehlerhafte Nachbarn. |
| B6typed | Optionaler B6-Zwilling mit benanntem Attributtyp `Base.T.C.a → Base.D` und `TEXT*5`. |
| B7 | B3 mit leeren Cacheverzeichnissen vor jedem Aufruf. |

Die Standardreihe verwendet je Fall und teilnehmendem Launcher drei
vorbereitende und zehn gemessene Prozesse in zyklisch rotierender Reihenfolge.
Die regulären B-Fälle beziehen ili2c ein. Pin, Offline und Replay sowie die
zusätzlichen Diagnose- und Detailvarianten ausser B4v messen die
Produktlauncher. Für Original-ARP erwartet der Standardtreiber einen
Produktfehler. Die umbenannte ARP-Kontrolle mit Erfolg auf beiden Seiten
verwendet einen separaten Treiber und vergleicht den aktuellen Produktlauncher
mit ili2c. [Reproduktion K13a](../audits/compiler-correction/K13a.md#reproduktion-und-rohbelege)

Für die synthetische 2.4-Reihe z. B.
`--edition 2.4 --cases B1 B2 B3 B6 B6typed B7` verwenden. 2.4 verwendet
einen IliRepository20-Index, 2.3 IliRepository09.
B3 und die darauf aufbauenden warmen Fälle erfordern mindestens einen
Vorlauf. B7 beginnt auch mit `--warmups 0` bei jedem Prozess mit leerem Cache.
Die Wallzeit reicht vom Prozessstart bis zur Rückkehr von `wait4`. Der
Kindprozess liefert Userzeit, Systemzeit und Peak-RSS (Bytes auf macOS,
KiB auf Linux, im Rohlog einheitlich Bytes). Das Skript speichert alle Zeiten, Exits,
HTTP-Requests und Prozessausgaben im Ausgabeverzeichnis. Es protokolliert
Median, Minimum, Maximum, das 90. Perzentil nach Nearest Rank, den Median der
CPU-Zeit und das höchste Peak-RSS der Reihe. Die Fälle `pin`, `offline`
und `replay` verwenden den B3-Cache für den Vergleich der beiden
interlis-compiler-Stände. Die öffentliche Cacheablage bleibt intakt.

## Baseline und geplante Bereinigung

Die CLI parst den expliziten Eingang im Editorprofil, um fehlende Modelle zu
erkennen. Bei einem fehlenden Modell nimmt sie alle lesbaren Nachbarn in den
Workspace auf. `DefaultWorkspace.capture` verwendet akzeptierte Syntax als
Wiederverwendungshinweis. Im privaten Repository-Workspace gibt es keine
akzeptierte Analyse, deshalb parst jeder Capture erneut. Der Host erfasst den
vollen Bestand vor jeder Beschaffung und nach jedem Download zur Prüfung
des Indexeintrags. Der abschliessende CLI-Capture parst im Strict-Profil.
Der Compiler indiziert alle übergebenen Quellen. `GraphBuilder` verarbeitet
auch Deklarationen ausserhalb der angeforderten Modell-Closure, bevor die
Diagnosen für das Endergebnis ausgewählt werden.

Die JUnit-Fälle `unneededNeighboursDoNotSpendTheCompilationDiagnosticBudget`
und `unneededNeighboursDoNotSpendTheCompilationTokenBudget` sind bewusst
rote Zielregressionen im Baseline-Commit. Beide liefern auf unverändertem
Produktcode einen Ressourcenabbruch. Der erste Fall prüft zusätzlich
transitive Auswahl aus einer Datei mit mehreren Models und identische Locks.
Die Tests bleiben aktiv.

Die vorgesehene Bereinigung erfasst Kandidatenköpfe mit dem vorhandenen
Lexer, lässt die gemeinsame Auswahl auf diesen Köpfen arbeiten und parst
eine Datei vollständig erst nach ihrer Auswahl. Die erhaltenen
Syntax-Snapshots bleiben an Quelltext, Revision und Parseprofil gebunden.

| Fall | Gefundene Nachbarn | Benötigte Dateien | Captures | Parses EDITOR / STRICT | Quellen / Deklarationen im Binder |
|---|---:|---:|---:|---:|---:|
| B1 | 0 | 1 | 2 | 1 / 1 | 1 / 1 |
| B2 | 3 | 4 | 4 | 9 / 4 | 4 / 5 |
| B3 | 0 | 3 | 7 | 12 / 3 | 3 / 3 |
| B4 | 54 | 5 | 12 | 541 / 56 | 56 / 5 803 |
| B5 | 0 | 5 | 12 | 31 / 5 | 5 / 324 |
| B6 | 113 | 4 | 4 | 229 / 114 | 114 / 44 227 |

Drei der 54 unmittelbaren ARP-Nachbarn haben ungültiges UTF-8. Die 51
verbleibenden Nachbarn werden von der Baseline je zehnmal im Editorprofil
und einmal im Strict-Profil geparst. Die Wurzel wird elfmal im Editorprofil
und einmal im Strict-Profil geparst, die vier HTTP-Abhängigkeiten acht-,
sechs-, vier- und zweimal im Editorprofil und je einmal im Strict-Profil.
B4 erreicht den Binder, bricht dort mit Ressourcenlimit ab und liefert
Exit 4. Ein separater JFR-Lauf auf der Baseline zeichnet die Exception
`analysis budget exceeded: maxDiagnostics > 1000` auf.
B5 liefert Exit 1 und die sieben bereits bekannten
Namensraumkonflikte. Die Baseline von B6 meldet Erfolg, verarbeitet aber
alle 114 Quellen. Die Zahlen stammen aus separaten, temporär
instrumentierten Läufen. Die Zeitreihen stammen aus unveränderten
Distributionen. Die pro Quelle aufgeschlüsselten Instrumentierungslogs
liegen neben den Rohzeiten unter `build/model-resolution-benchmark/baseline-runs/`.

| Fall | ili2c Median [Min, Max, p90] s | Baseline Median [Min, Max, p90] s | CPU ili2c / Baseline s | Peak-RSS ili2c / Baseline MiB |
|---|---|---|---|---|
| B1 | 0.123 [0.120, 0.139, 0.125] | 0.274 [0.264, 0.301, 0.282] | 0.220 / 0.550 | 55.5 / 103.1 |
| B2 | 0.128 [0.123, 0.143, 0.140] | 0.326 [0.307, 0.433, 0.343] | 0.230 / 0.660 | 55.9 / 110.5 |
| B3 | 0.143 [0.141, 0.146, 0.145] | 0.344 [0.338, 0.375, 0.366] | 0.260 / 0.705 | 60.7 / 114.4 |
| B4 | 1.087 [1.043, 1.467, 1.382] | 8.957 [7.871, 13.211, 11.473] | 2.665 / 21.805 | 179.2 / 1 304.5 |
| B4v | 1.092 [1.074, 1.168, 1.168] | 8.093 [7.802, 8.646, 8.330] | 2.705 / 21.040 | 177.9 / 1 245.1 |
| B5 | 0.296 [0.287, 0.308, 0.303] | 0.943 [0.899, 1.026, 0.983] | 0.965 / 3.165 | 125.7 / 266.9 |
| B6 | 0.874 [0.854, 0.906, 0.899] | 4.592 [4.372, 4.982, 4.754] | 2.100 / 10.260 | 198.3 / 1 107.9 |
| B7 | 0.156 [0.153, 0.164, 0.162] | 0.451 [0.433, 0.502, 0.467] | 0.280 / 0.990 | 68.8 / 150.5 |
| Modellpin | | 0.332 [0.324, 0.361, 0.348] | 0.680 | 115.6 |
| Offline | | 0.326 [0.319, 0.356, 0.331] | 0.650 | 114.7 |
| Lock-Replay offline | | 0.323 [0.318, 0.338, 0.333] | 0.650 | 115.7 |

ili2c schliesst B1 bis B7 erfolgreich ab. Die Baseline liefert für B4
und B4v einen Ressourcenabbruch und für B5 ein anderes fachliches Ergebnis
als ili2c. In den gemessenen warmen HTTP-Fällen gab es keine Requests.
In jedem B7-Prozess wurden der Index und beide Modelle abgefragt.

OpenCode 2.0.28 hat die Baseline und den Entwurf mit
`deepseek/deepseek-flash` über die direkte DeepSeek-API lesend geprüft.
Das Review bestätigte die Ursachen und die beiden roten Zielregressionen.
Seine Abfragen begannen während der Baseline-Messreihe. Die damals noch
ausstehenden B6/B7-, Pin-, Offline- und Replay-Ergebnisse liegen inzwischen vor.
Die Wiederholungsbefehle prüfen zusätzlich ARP-Diagnosegleichheit, die
erwarteten Exits und HTTP-Zugriffe in allen lokalen und warmen Szenarien.
Die erste Baseline-Reihe instrumentierte HTTP bei B3, B4, B5 und B7 sowie
bei Pin, Offline und Replay. In B1, B2 und B6 war die Referenz auf das lokale
Verzeichnis begrenzt. Die Vergleichsreihe aktiviert die Proxysperre auch
für diese drei Fälle und misst beide Referenzen erneut.

Das Review forderte getrennte Kandidaten und echte Bindungen, genaue
Versions- und Ambiguitätsprüfung, explizite Syntax-Wiederverwendung und
unveränderte Budgetgrenzen. Kandidaten bleiben auch bei einem Lookup
sichtbar, für den der Workspace bereits eine mögliche Definition hat.
Eine reine Nachsuche nach offenen Modellnamen würde dabei bestehende
Mehrdeutigkeiten übersehen. Sie würde auch einen lokalen Treffer für eine
erst durch ein HTTP-Modell bekannt gewordene Abhängigkeit übergehen.
Der Lexer bleibt im Compiler-Modul. Kandidaten sind Hinweise zur
Quellenauswahl. Die fachliche Prüfung verwendet verifizierte Syntax.

## Kandidatensuche und Quellenabgrenzung (P1.2)

Der CLI-Host speichert lexikalische Modellköpfe und Digests für den
aktuellen Auflösungslauf. Der Compilerlexer überspringt Kommentare,
Zeichenketten und Erläuterungen als eigene Tokens. Das Dateiende eines
Modells folgt der lexikalischen Folge `END Name .`. Selektierte Quellen
werden mit ihrem Digest erneut gelesen und vollständig geparst. Bei
konkurrierenden Köpfen klärt der gemeinsame Resolver die Mehrdeutigkeit an
der tatsächlichen Syntax. Der private Staging-Workspace mit seinen
wiederholten Captures entfällt. Ein Syntax-Batch bereitet die hinzukommenden
Quellen vor und belastet ausgewählte Quellen weiterhin mit ihrem
tatsächlichen Token-, Knoten- und Recoverybedarf.
ili2c 5.6.8 verwendet für die Modellidentifikation ebenfalls einen Scan
ohne AST. [Modellscanner von ili2c 5.6.8](https://github.com/claeis/ili2c/blob/e6f7ab6dd5cdba29afc9b24866ecb98c057d82b2/ili2c-core/src/main/antlr/ch/interlis/ili2c/parser/modelscan.g)

Das P1.2-Review beanstandete fehlende Kandidatenidentität im Fingerprint
und Risiken bei fehlerhaften Köpfen. Die provisorische Auflösung bindet
die Köpfe kanonisch an ihren Lookup-Fingerprint. Vollständige Bindungen
verwenden die Revision und den Deklarationsoffset des Parsers. Eine
syntaktisch beschädigte lokale Quelldatei mit passendem Kopf bleibt
Compilerinput. Das Gate liefert die vorhandene Syntaxdiagnostik. Ein
HTTP-Modell muss weiterhin den publizierten Indexeintrag und dessen
Syntaxbedingungen erfüllen.

Das Textbudget für Compilerquellen zählt ausgewählte Dateien. Die Suche
behält die bisherige Byte-Grenze je Dateiladevorgang und die Grenze der
besuchten Verzeichniseinträge. Ein Gegenversuch prüft, dass dieselbe grosse
Datei als unbeteiligter Kandidat die Closure nicht belastet und als
ausgewählte Quelle den bestehenden Ressourcenabbruch auslöst. Eine
bereits vollständig aufgelöste explizite Eingabe löst wie auf der Baseline
keine Verzeichnissuche aus.

In der ersten P1.2-Reihe lagen die Mediane für B2 bei 0,361 s, B4 bei
1,137 s und B6 bei 0,477 s. B4 lieferte die sieben unveränderten
Namensraumkonflikte. B2 wies Ausreisser in der Baseline auf. Die
Vergleichsreihe wird für die Gesamtabnahme unter denselben aktualisierten
Versuchsbedingungen erneut ausgeführt.

Die Gegenprobe bestätigte den bisherigen Schutz des Ausgabeziels für
einen lesbaren Nachbarn im Suchbereich. Zwei weitere Fälle aus dem
Review wurden mit einer Kopie der Baseline reproduziert. Bei einer
bereits aufgelösten Eingabe findet keine Nachbarsuche statt, und bei
ungültigem UTF-8 überspringt die offene Suche die Datei. Ein explizit
angegebener Lockpfad konnte solche nicht berücksichtigten Dateien bereits
auf der Baseline ersetzen. Der Kollisionsschutz dieser Änderung erhält
den bisherigen Suchbereich.

## Wiederverwendung im CLI-Lauf (P1.3)

Der CLI-Host erfasst `check`, `compile` und `diagram` von Anfang an
mit `STRICT` und `analyze` mit `EDITOR`. Das Parseprofil bestimmt
weiterhin die Snapshotidentität. Beide Modi rufen gegenwärtig denselben
Parser auf. Die Gateentscheidung bleibt auf den angeforderten Modus
bezogen. Wenn der Workspace durch eine Beschaffung weitergeschaltet
wird, gibt der Host den exakten Syntaxstand als lauflokalen Hinweis in
den letzten Capture. Auch im Standardfall eines nicht gefundenen Modells
erhält er die inzwischen geladenen lokalen Quellen und deren Syntax.
Eine andere Revision oder ein anderes Profil erzwingt den regulären
Parsepfad. Weder Repositorylauf noch Capture committen Reusedaten.

| Fall | P1.2 Captures | P1.2 Parses EDITOR / STRICT | P1.3 Captures | P1.3 Parses EDITOR / STRICT | Quellen / Deklarationen im Binder nach P1.3 |
|---|---:|---:|---:|---:|---:|
| B1 | 2 | 1 / 1 | 1 | 0 / 1 | 1 / 1 |
| B2 | 2 | 4 / 4 | 2 | 0 / 4 | 4 / 5 |
| B3 | 2 | 3 / 3 | 2 | 0 / 3 | 3 / 3 |
| B4 | 2 | 5 / 5 | 2 | 0 / 5 | 5 / 324 |
| B5 | 2 | 5 / 5 | 2 | 0 / 5 | 5 / 324 |
| B6 | 2 | 4 / 4 | 2 | 0 / 4 | 4 / 5 |

Die Zähler stammen aus separaten, temporär instrumentierten Läufen.
Die `*.profile`-Dateien geben jeden Parse nach Quelle und Modus an.
Die regulären Messartefakte sind frei von Instrumentierung. Die P1.3
Vergleichsreihe für B1, B3 und B5 ergab 0,254 s, 0,384 s und 0,877 s
Median. Die abschliessende Vergleichsreihe wiederholt alle Fälle.

Die öffentlichen Änderungen betreffen die Java-SDK-API 0.12. Die
ergänzten Aufrufe lassen die vorhandenen Signaturen und Capture-Defaults
bestehen. Das Lockformat und die Diagnosekatalogversion sind unverändert.

## Funktionsprüfung

Der geprüfte Produktstand ist `a6fc322a`. Die Gradle-JVM-Prüfungen und
die installierten Prozessprüfungen waren erfolgreich.

| Prüfung | Ergebnis |
|---|---|
| `:interlis-compiler:test` | 899 bestanden |
| `:interlis-compiler-cli:test` | 159 bestanden |
| `:interlis-repository:test` | 117 bestanden |
| `:interlis-workspace:test` | 31 bestanden |
| `:interlis-lsp:test` | 100 bestanden |
| `packageTest` | 6 bestanden mit Node.js 24.22.0 |
| Codeberg-Konformität `88576ffc4cd491dd72d2375eb897ea9f3f55d2c3` | 574 PASS, 19 erwartete XFAIL, 0 neue Abweichungen |
| Installierte HTTP- und Cacheprozesse | 22 Cache-, 17 Netzwerk- und 11 Redirectfälle bestanden |
| Dokumentationshygiene im isolierten Checkout | 42 Dokumente und 542 lokale Links geprüft |

```sh
./gradlew :interlis-compiler:test :interlis-compiler-cli:test \
  :interlis-repository:test :interlis-workspace:test :interlis-lsp:test
./gradlew codebergConformance
INTERLIS_NODE=/absolute/node-v24.22.0/bin/node ./gradlew packageTest
```

Die drei Node-Prozessprüfungen verwenden den installierten Compiler.
[Direkte Befehle](../../tools/verification/README.md#installierte-prozesse)

Ein erster Paketlauf überschnitt sich mit dem Phase-3-Commit. Zwei
Pakettests erkannten den älteren Commit-Stempel im erzeugten ZIP.
Ein neuer Build vom feststehenden Commit und der anschliessende
Paketlauf bestanden. Die Compiler-Konformität prüfte dieselben
Produktquellen. Der Commit-Stempel beeinflusst die verglichenen
Diagnosen und Status nicht.

## Verbleibende Laufzeit

B1 enthält schon auf der Baseline eine einzige eigenständige Quelle.
Nach P1.3 wird sie genau einmal geparst und kompiliert. Die
Modellauflösung liest keine Nachbarn und lädt keine Repositories.
Fünf separate JVM-Startproben mit `-Xlog:startuptime` ergaben für
`Create VM` 62,0 ms Median beim modularen Compiler-Launcher und 13,9 ms
bei ili2c. Mit zusätzlichem Klassenladeprotokoll wurden 2 509 gegenüber
1 369 Klassenladeereignisse registriert. Diese Diagnoseproben fliessen
nicht in die CLI-Zeitreihen ein. Sie zeigen einen festen Anteil der
Laufzeitdifferenz bereits beim Start der JVM und beim Laden der
unterschiedlichen Compiler-Laufzeiten.

B4 und B5 prüfen nun dieselben fünf Quellen und 324 Deklarationen.
B5 hat keine Nachbarn. In B3 und B7 bleiben die zwei benötigten
Repositorymodelle und ihre Integritätsprüfung Teil jedes Laufs.
Der vollständige Compilerprozess enthält damit weiterhin unter
anderem Start-, Parser-, Bindungs- und Repositorykosten. Die
vorliegenden Messungen isolieren keine weitere entbehrliche
Modellbeschaffung in diesen Fällen.

## Abschliessende Vergleichsreihe

Gemessen wurden die installierten Distributionen von `a6fc322a`,
`228f0b49` und ili2c 5.6.8. Jede Tabellenreihe beruht auf drei
vorbereitenden und zehn gemessenen Prozessen je Compiler. Die
drei Compiler starteten in rotierender Reihenfolge auf demselben
M1-MacBook-Air am Netzteil. Die JVM-Ausgaben und Standardstreams
wurden gleichartig umgeleitet.

In B1 und B3 überschritt mindestens ein Maximum das 1,5-Fache des
Medians. Die erste vollständige Wiederholung traf einen Systemlastanstieg.
Für die Tabelle wurden beide Szenarien nochmals vollständig bei geringerer
Systemaktivität wiederholt. `acceptance-runs`, `acceptance-repeat` und
`acceptance-repeat-stable` enthalten sämtliche Einzelwerte, Ausgaben
und HTTP-Requests unter `build/model-resolution-benchmark/`.
`acceptance-reported.jsonl` enthält die vollständigen Reihen der Tabelle.

In den warmen Fällen wurden null HTTP-Requests registriert. In jedem
B7-Lauf wurden der Index und beide benötigten Modelle über Loopback
abgerufen. Beide Compiler akzeptierten B1, B2, B3, B6 und B7.
Bei B4, B4v und B5 kennzeichnet `*` unterschiedliche fachliche Ergebnisse.
ili2c liefert Exit 0. Der neue Compiler liefert Exit 1 mit denselben
sieben `ILI-SEM-0010`-Diagnosen und identischen Quellpositionen.
`†` kennzeichnet die auf der Baseline bis zum Ressourcenabbruch
gemessene Laufzeit für B4 und B4v.

| Szenario | ili2c s | Baseline s | Neu s | Neu / ili2c | Abnahme |
|---|---:|---:|---:|---:|---|
| B1 | 0.122 | 0.261 | 0.284 | 2.337 | Nein |
| B2 | 0.127 | 0.310 | 0.309 | 2.445 | Nein |
| B3 | 0.140 | 0.324 | 0.320 | 2.288 | Nein |
| B4 * | 1.307 | 9.577 † | 1.170 | 0.895 | Fachlich verschieden |
| B4v * | 1.206 | 8.988 † | 0.997 | 0.827 | Fachlich verschieden |
| B5 * | 0.302 | 0.917 | 0.796 | 2.634 | Fachlich verschieden |
| B6 | 0.927 | 4.638 | 0.394 | 0.425 | Ja |
| B7 | 0.177 | 0.526 | 0.509 | 2.871 | Nein |

| JVM-spezifischer Pfad | Baseline s | Neu s | Neu / Baseline |
|---|---:|---:|---:|
| Modellpin | 0.388 | 0.372 | 0.959 |
| Offline | 0.404 | 0.389 | 0.963 |
| Lock-Replay offline | 0.328 | 0.319 | 0.971 |

| Szenario | Compiler | Minimum s | Maximum s | p90 s | CPU-Median s | Höchstes Peak-RSS MiB |
|---|---|---:|---:|---:|---:|---:|
| B1 | ili2c | 0.117 | 0.129 | 0.128 | 0.205 | 55.7 |
| B1 | Baseline | 0.251 | 0.291 | 0.265 | 0.510 | 104.5 |
| B1 | Neu | 0.262 | 0.417 | 0.354 | 0.545 | 103.5 |
| B2 | ili2c | 0.122 | 0.155 | 0.129 | 0.220 | 56.8 |
| B2 | Baseline | 0.299 | 0.428 | 0.380 | 0.630 | 112.2 |
| B2 | Neu | 0.299 | 0.351 | 0.321 | 0.615 | 112.1 |
| B3 | ili2c | 0.136 | 0.150 | 0.144 | 0.250 | 61.0 |
| B3 | Baseline | 0.316 | 0.472 | 0.367 | 0.650 | 116.5 |
| B3 | Neu | 0.312 | 0.360 | 0.338 | 0.645 | 114.2 |
| B4 | ili2c | 1.223 | 1.642 | 1.360 | 3.345 | 189.1 |
| B4 | Baseline | 9.211 | 10.645 | 10.121 | 24.490 | 1273.0 |
| B4 | Neu | 1.009 | 1.330 | 1.249 | 3.770 | 300.8 |
| B4v | ili2c | 1.112 | 1.307 | 1.275 | 3.005 | 180.8 |
| B4v | Baseline | 8.014 | 12.102 | 9.728 | 23.250 | 1324.5 |
| B4v | Neu | 0.955 | 1.145 | 1.064 | 3.250 | 302.1 |
| B5 | ili2c | 0.292 | 0.319 | 0.310 | 0.990 | 130.1 |
| B5 | Baseline | 0.894 | 1.005 | 0.975 | 3.145 | 267.5 |
| B5 | Neu | 0.744 | 0.856 | 0.809 | 2.605 | 217.1 |
| B6 | ili2c | 0.853 | 1.205 | 1.144 | 2.185 | 216.3 |
| B6 | Baseline | 4.336 | 5.797 | 5.498 | 10.335 | 1102.5 |
| B6 | Neu | 0.373 | 0.481 | 0.479 | 0.970 | 137.3 |
| B7 | ili2c | 0.169 | 0.214 | 0.185 | 0.335 | 70.2 |
| B7 | Baseline | 0.499 | 0.612 | 0.595 | 1.180 | 152.4 |
| B7 | Neu | 0.489 | 0.625 | 0.544 | 1.160 | 152.6 |
| Modellpin | Baseline | 0.359 | 0.516 | 0.492 | 0.790 | 116.4 |
| Modellpin | Neu | 0.349 | 0.517 | 0.491 | 0.760 | 115.0 |
| Offline | Baseline | 0.327 | 0.495 | 0.457 | 0.820 | 117.0 |
| Offline | Neu | 0.348 | 0.472 | 0.469 | 0.795 | 116.0 |
| Lock-Replay offline | Baseline | 0.313 | 0.379 | 0.354 | 0.660 | 114.9 |
| Lock-Replay offline | Neu | 0.316 | 0.346 | 0.330 | 0.640 | 114.2 |

Die Pin-, Offline- und Replay-Mediane liegen unter den jeweiligen
Baseline-Medianen. Der Offline-p90 liegt 0,012 s darüber. Bei isolierter
Auswahl dieser drei Pfade bereitet das Skript Cache und Replay-Lock mit
einem separaten B3-Aufruf je Produktlauncher vor.

## Review und Commitübersicht

OpenCode 2.0.28 führte die unabhängigen Reviews über
`deepseek/deepseek-flash` beim direkten DeepSeek-Provider aus.
Die erneuten Quellreviews akzeptierten die Kandidatentrennung, die
Parse-Wiederverwendung und den geprüften Produktstand `a6fc322a`.
Das abschliessende Messreview bestätigte die Methode, alle einzelnen
Entscheidungen in der Tabelle und die offene Gesamtabnahme. Selbst der
schnellste neue Messlauf gegenüber dem langsamsten ili2c-Lauf liegt in
B1, B2, B3 und B7 über dem Faktor 1,10. Bei B5 unterscheiden sich auch
die fachlichen Ergebnisse.
Die zusätzlichen Prüfungen zu lexikalischer Identität, Mehrdeutigkeit,
Quelllängenbudget, Lock-Kollisionen sowie Revisions- und Moduswechseln
stehen in den direkten Vertragstests. Die erweiterte Prüfung von
Lock-Ausgabezielen ausserhalb des bisherigen Suchbereichs wurde
als separate Verhaltensänderung beurteilt.

Das exakte Namensmatching war bereits Teil von `ResolutionPolicy`.
Die frischen und wiederverwendeten Syntaxwege nutzen `SyntaxBatch`
einschliesslich der Identitäts-, Profil- und Budgetprüfungen. Die
Scan-Digests gelangen über `RepositoryResolveOptions` in den
gemeinsamen Repositorylauf. Die einmalige CLI-Kompilierung ruft den
gemeinsamen Compiler mit dem fertigen Capture auf und schliesst ihren
privaten Workspace anschliessend.

| Commit | Inhalt |
|---|---|
| `a0340e1e` | Baseline, reproduzierbare Szenarien und rote Zielregressionen |
| `5e4cf973` | Lexikalische Kandidaten, Quellenabgrenzung und gemeinsamer Repositorylauf |
| `a6fc322a` | Revisions- und profilgebundene Syntaxweitergabe bis zum CLI-Gate |
| Abnahmebericht | Messergebnisse, Gegenproben und Dokumentation des verbleibenden Performanceabstands |
