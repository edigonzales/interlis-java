# Compiler-Modellauflösung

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
frischt ausschliesslich die Versuchskopien auf. Der lokale Proxy erfasst
ARP-Netzwerkversuche und leitet sie nicht weiter.
Das ARP-Eingabemodell hat SHA-256
`ca064853cfb332295094b4c110fd33ed0cd7182a299e7f1d7f995c453fff702c`.

| Fall | Eingaben |
|---|---|
| B1 | Eigenständiges INTERLIS-2.3-Modell. |
| B2 | Wurzel mit zwei direkten und einer gemeinsam transitiven lokalen Abhängigkeit. Eine Datei enthält zwei Modelle. |
| B3 | Zwei HTTP-Abhängigkeiten über einen IliRepository09-Index auf Loopback. Der Cache nach dem ersten vorbereitenden Lauf gefüllt. |
| B4 | `SO_ARP_SEin_Konfiguration_20250115.ili` im vollständigen ARP-Verzeichnis aus dem gepinnten Stand, mit 54 unmittelbaren Nachbarn und 38 Modelldateien in Unterverzeichnissen. |
| B4v | B4 mit der ausführlichen CLI-Ausgabe (`--verbose` bzw. `--trace`). |
| B5 | Byteidentische ARP-Eingabe, allein im Modellverzeichnis. |
| B6 | B2 mit 110 weiteren Dateien zu je 25 Klassen mit je 15 Attributen, darunter syntaktisch und semantisch fehlerhafte Nachbarn. |
| B7 | B3 mit leeren Cacheverzeichnissen vor jedem Aufruf. |

Je Fall und Compiler gibt es drei vorbereitende und zehn gemessene Prozesse
in rotierender Reihenfolge. Das Skript speichert alle Zeiten, Exits,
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
Exit 4. B5 liefert Exit 1 und die sieben bereits bekannten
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
