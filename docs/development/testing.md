# Tests

Wähle Prüfungen anhand der betroffenen [Anforderungen](../contracts/requirements.md),
Verbraucher und Risiken. Ein JVM-Test belegt weder einen Browserlauf noch einen
CLI-Prozess. Ein erfolgreicher Parserlauf belegt keine vollständige semantische
Abdeckung. Wiederverwendbare Belege brauchen identische relevante Eingaben,
ausgeführte Prozesse, Rohberichte und bekannte Skips.

## Direkte Prüfungen

Führe JVM-Tests mit einem normalen Benutzerkonto aus. Die Dateirechtetests
prüfen tatsächliche Schreibverbote des Betriebssystems.

- `./gradlew test` oder `./gradlew check` führt die regulären JVM-Tests aus.
- `./gradlew :interlis-compiler:test --tests '*SyntaxContractTest'` wählt eine
  JUnit-Klasse. `--tests '*SyntaxContractTest.rejectsTrailingContentAndUnsupportedVersion'`
  wählt eine Methode.
- `./gradlew packageTest` prüft die entpackten CLI- und SDK-Pakete, die
  SDK-Beispiele und den installierten LSP-Prozess. Der LSP-Check braucht Node.
- `./gradlew codebergConformance` prüft den gepinnten Codeberg-Stand für
  INTERLIS 2.3 und 2.4. Der Build prüft die SHA-256 des Archivs vom GitHub-Spiegel.
  `-PcodebergFilter='^ili23\.Class23Test\.classComplete$'` wählt einen Fall.
  Die [Baseline](../../testdata/conformance/baseline.json) enthält die fachlichen
  Abweichungen. Der Runner speichert die Antwort jedes Originalfalls im nativen
  Report. Der gepinnte Runner fragt die Version mit `-version` ab. Für die
  Identifikation eines Laufs verwende den Launcher aus `run-config.json`,
  seine Ausgabe von `version --json`, das verwendete JDK sowie die SHA-256
  des Launchers und seiner JARs. Die [direkten JVM-Tests](../../interlis-compiler-cli/src/test/java/guru/interlis/cli/LanguageDecisionTest.java)
  prüfen die konkreten Diagnosen und Kontrollen. Die Berichte liegen unter
  `build/conformance/codeberg/`.
- `./gradlew swisstopoConformance -PswisstopoSuiteDir=../suite-interlis` prüft
  die Originaltests gegen die modulare Validator-Installation. Gradle gibt den Commit
  des Suite-Checkouts aus. Die Ergebnisse liegen unter
  `build/conformance/swisstopo/` und `build/test-results/swisstopoAdapterTest/`.
- `./gradlew guiImageTest` prüft das GUI-Laufzeitimage. `guiShellTest` und
  `:interlis-compiler-gui:guiProbe -PguiProbe=compile` benötigen einen Desktop.
  Weitere Profile sind `diagnostics`, `dependencies`, `repositories` und
  `lifecycle`. `guiAppTest` prüft das macOS-ARM64-Paket mit echten Fenstern.

- Die [Buildanleitung](build.md#portable-backends) zeigt die Node-Smokes für die
  erzeugten JS-/WasmGC-Artefakte. Der Portable-CI-Job führt `browserSmoke`
  und `validationBrowserSmoke` mit Chromium aus. Die Validatorprobe
  kompiliert ihr Modell und prüft neutrale Transferwerte im WasmGC-Artefakt.

## Testinhalte

Quelltexttests decken exakte Revisionen, UTF-16, astrale Zeichen, CR/LF,
Kommentare, Recovery und vollständigen Dateiverbrauch ab. Compilerprüfungen
unterscheiden gültige Closure, partielle Analyse, fehlende Eingaben,
abgelehnte Warnungen, Abbruch und interne Fehler. Semantische Goldens halten
Typen, Referenzen, effektive Reihenfolge, Übersetzungen, Rollen und Projektionen
fest. Nur Akzeptanz oder Exitcode genügen dafür nicht.

Der Compiler-Regressionstest verwendet [IlisMeta16, Version 2022-10-10](../../testdata/conformance/metamodel/IlisMeta16.ili)
aus dem [INTERLIS-Modellrepository](https://models.interlis.ch/core/IlisMeta16.ili)
bytegetreu (SHA-256 `a6aecc507b8000f3cead3ae593200491153540ae4c74e033a4af4af8e3935dda`).
Derselbe Modelltext liegt mit LF-Zeilenenden im
[ili2c-Quellstand b93884b](https://github.com/claeis/ili2c/blob/b93884b2a12ce294e563738c7e901f800e3719b5/standard/IlisMeta16.ili).
Die [LGPL 2.1](../../testdata/conformance/metamodel/LICENSE.lgpl) liegt bei der Fixture.
Der Test prüft die Bindung von `BASKET OID AS` an die Modelldomäne und
die Rollen der gleichnamigen Topic-Assoziation.

Workspace- und Editorprüfungen vergleichen frische und wiederverwendete
Analyse, späte Abhängigkeiten, Unicode-Deltas, Abbruch, stale Resultate,
Cachegrenzen und dokumentübergreifende Edits. Projektionsprüfungen kontrollieren
Identitäten, Filter, Budgetgrenzen und getrennte Layout-/Navigationseffekte.
Diagnosetests prüfen stabile Codes, strukturierte Argumente, Quellbereiche und
unterschiedliche Renderer. Laufbeobachtung muss deterministisch und isoliert
bleiben, auch bei einer fehlerhaften Senke.

Repositoryprüfungen verwenden lokale HTTP-Gegenstellen und feste Uhren.
Wichtige Gegenproben betreffen selektierte Version, negativen Treffer,
MD5-/SHA-Integrität, Fristgrenze, Offlinecache, Proxy, Redirect und Fehler.
CLI- und LSP-Verträge prüfen tatsächliche Streams, Status, Prozessabschluss,
Ausgabeatomizität, Revisionen und veröffentlichte Diagnosen.

Differentialtests unterscheiden normativ bestätigte Abweichungen,
Implementierungsunterschiede und Defekte der Referenzwerkzeuge. Die
[Sprachentscheidungen und ihre Normquellen](../contracts/norm-decisions.md)
geben den Massstab.
Robustheitsläufe brauchen begrenzte Eingaben, Zeit- und Ressourcenbudgets,
reproduzierbare Seeds sowie explizite Grenzen für Exits und Skips.

## Prüfergebnisse

JUnit-XML und Prozesslogs liegen in den Buildausgaben. Halte für eine Prüfung
Toolchain, Plattform, relevante Eingaben, Commit, Befehle, Exits und Skips fest.
Die [Freigabeprüfung](release.md) beschreibt die Auslieferungsprüfungen.
Die [Compiler-Modellauflösung](compiler-model-resolution-performance.md)
dokumentiert die Benchmarks für lokale Kandidaten und Repositorybeschaffung.

## Performance-Regressionen im Validator

| Stufe | Wann | Prüfung |
| --- | --- | --- |
| A | Relevante Validator-Änderung | Bestehende JUnit-, Integrations- und Konformitätsregressionen gemäss Testanleitung und AGENTS.md. Bei geänderten Algorithmen fachliche Ergebnisse und deterministische Arbeitsmengen prüfen, etwa Headerzugriffe ohne Payload, gemeinsam ausgeführte UNIQUE-Regeln oder die kontaktfreie Kammprobe. Geteilte CI-Runner verwenden keine absoluten Zeit- oder RSS-Gates. |
| B | Änderung an Reader, lokaler Prüfung, Datensatzregeln, Storage oder Geometrie | Einen betroffenen repräsentativen Fall und zwei unbetroffene Kontrollen vor der Messung wählen. Vier gewertete Paare dienen der Orientierung. Eine Geschwindigkeitsaussage oder Freigabe einer auffälligen Änderung braucht 20 gewertete Paare sowie die einschlägige direkte Strukturprobe auf geeignetem Host. |
| C | Grössere Architektur- oder Algorithmusänderung oder gezielte Freigabe | Eingefrorene 33-Zellen-Matrix mit `p6-main` gegen einen ausdrücklich akzeptierten Produktstand ausführen. Kapazitäts- und Fehlerfälle nach Bedarf ergänzen. |

Baue B und C mit `./gradlew :interlis-validator-cli:installDist` und
demselben Java-25-JDK in getrennten sauberen Worktrees. Verwende hashgeprüfte
Eingaben in einem gemeinsamen absoluten `VALIDATOR_BENCHMARK_ROOT`. Die
folgende Auswahl prüft beispielsweise eine Geometrieänderung.

```sh
B=/absolute/path/to/baseline-worktree
C=/absolute/path/to/candidate-worktree
export VALIDATOR_BENCHMARK_ROOT=/absolute/path/to/evidence
tools/benchmark-validator.sh targeted "$B" "$C" geometry-screen 4 \
  so-geology/mvstore scalar-24/memory unique-four-23/memory
tools/benchmark-validator.sh targeted "$B" "$C" geometry-check 20 \
  so-geology/mvstore scalar-24/memory unique-four-23/memory
tools/benchmark-validator.sh p6-main "$B" "$C" full-check
```

`targeted` verwendet vorhandene `WORKLOAD/BACKEND`-Zellen der Hauptmatrix.
Wähle beispielsweise gemischte Skalare (`scalar-23`, `scalar-24`),
`unique-four-23`, `unique-composite-24`, `p2-reference-24`,
`so-buildings`, `so-geology` oder `fff-ag-complete` auf einem für
die Zelle vorgesehenen Backend. Der Modus misst bei vier Paaren ein
ungewertetes Paar, bei 20 Paaren zwei. B→C und C→B wechseln sich ab.
Jeder Lauf startet eine frische JVM und einen frischen Store. Halte
Plattform, JDK, Ressourcengrenzen und Temp-Dateisystem konstant. Pausiere
andere Builds, Reviews und Downloads während der Messung.

`cells.txt` hält die Auswahl fest. `timing.tsv`, `runs.tsv` und die
Berichte enthalten die Einzelmessungen. `results.md` zeigt für Zeit und
RSS pro Stand Median und Spannweite sowie den geometrischen C/B-Quotienten
`R` und das zweiseitige 95-%-t-Intervall `[L,U]` über die Logquotienten.
GNU time liefert Peak-RSS auf Linux in KiB, Darwin time in
Bytes. Der Runner normalisiert `rss_bytes`, die Auswertung zeigt MiB.
Cgroup-Speicher gehört getrennt in den Betriebsbefund.

Für Stufe B belegt `U_time ≤ 1,02` die Nichtunterlegenheit einer
unbetroffenen Kontrolle. Für betroffene Fälle ohne Verbesserungsziel
gilt zusätzlich `R_time ≤ 1`. Bei einem Verbesserungsziel lege den
gewünschten Quotienten vor der Messung fest und verlange `U_time ≤ 1`.
Beurteile Prozess-RSS nach M1, mit `R_RSS ≤ 1,02` und `U_RSS ≤ 1,05`
für die gewöhnlichen Kontrollen. Verwende für vorgängig festgelegte
primäre Speicherziele `R_RSS ≤ 1`. Sichtbare RSS-Anstiege sowie
Retention, Storebytes und Threadallokation separat ausweisen. Erhalte
die zuletzt bewusst akzeptierte Linux-Referenz mit Eingabe- und
Artefaktmanifesten. Werte anderer Hardware, Betriebssysteme oder JDKs
bleiben getrennt. Grössere Rohdaten liegen unter
`build/validator-benchmark/` oder im autorisierten Artefaktspeicher.
Für die P6-Evidenz stellt das externe Messarchiv die Eingaben, die
Sollberichte und das Linux-ARM64-Image bereit. Die Werkzeuge für Python ab 3.9
unter `tools/verification/validator-benchmark/` verwenden nur die
Standardbibliothek. Starte sie aus dem Checkout und setze
`VALIDATOR_BENCHMARK_ROOT` auf die Wurzel der entpackten Evidenz.
Die Auswertung archivierter Werte braucht weder Docker noch Java.

Für neue Messläufe im Gast lade das gesicherte Docker-Image und
aktiviere den vorhandenen Prozesswrapper. Gib externe B/C-Worktrees
als absolute, durch Doppelpunkt getrennte Pfade an. Bei einem
anderen Docker-Kontext setze `VALIDATOR_BENCHMARK_DOCKER_CONTEXT`.
Verwende neue Ausgabeordner, damit historische Dateien unverändert bleiben.

```sh
docker image load -i "$VALIDATOR_BENCHMARK_ROOT/p6/linux-env/image.tar"
export VALIDATOR_BENCHMARK_PROCESS="$PWD/tools/verification/validator-benchmark/run-process.sh"
export VALIDATOR_BENCHMARK_WORKTREES="$B:$C"
```

Die Linux-ARM64-Umgebung und ihre Messwerte gelten für P6. Verwende
bei einem anderen Image oder einer anderen Architektur passende Werte
für `VALIDATOR_BENCHMARK_IMAGE` und `VALIDATOR_BENCHMARK_PLATFORM`
und dokumentiere die neue Messumgebung.
Falls Docker den OCI-Index-Digest nach dem Laden nicht auflöst, verwende
die lokale ID des geladenen ARM64-Images als `VALIDATOR_BENCHMARK_IMAGE`.
[P6-Messbasis und Auswertung](validator-performance-summary.md#messbasis-für-p6)

## Validator-Laufzeitvergleich

Die folgenden Aufrufe reproduzieren die historischen Messreihen.

Baue die Vergleichsbasis und den Kandidaten in getrennten Worktrees mit
`./gradlew :interlis-validator-cli:installDist` und demselben Java-25-JDK.
Bereite die Eingaben im Worktree mit dem Benchmark-Runner einmal vor.

```sh
tools/prepare-validator-benchmark.sh
tools/benchmark-validator.sh prepare
tools/benchmark-validator.sh baseline /path/to/baseline /path/to/baseline baseline
tools/benchmark-validator.sh main /path/to/baseline /path/to/candidate comparison
tools/benchmark-validator.sh geology-rss /path/to/pre-recovery /path/to/candidate geology-rss
```

Der Runner misst vollständige Offline-Validierungen mit frischen JVMs und
Stores bei `-Xms256m -Xmx2g -XX:+UseG1GC` und einem Prozesslimit von 300 s.
`prepare` friert Modelle und Transfers mit einem SHA-256-Manifest ein.
`baseline` führt je Zelle einen Kontrolllauf und drei Wiederholungen aus.
Beim Vergleich folgen auf zwei ungewertete Paare 20 gewertete Paare mit
abwechselnder Reihenfolge. Jede Ausführung prüft Exitcode, Abschluss,
Objekt- und Verletzungszahl, Diagnosen, offene Prüfungen und Store-Cleanup.
Rohdaten und vollständige CLI-Berichte liegen unter
`build/validator-benchmark/`.

Die Auswertung zeigt Median und Spannweite pro Stand, den geometrischen
Mittelwert und das zweiseitige 95-%-t-Intervall der gepaarten Quotienten
für Zeit und RSS. Die reguläre Laufzeitabnahme verlangt einen Mittelwert
und eine obere Intervallgrenze von höchstens 1. Die Memory- und MVStore-Zellen
mit vier unabhängigen UNIQUE-Regeln verlangen 0,65 bzw. 0,75. Für
TEXT-UNIQUE und Composite/WHERE gelten auf denselben Backends 0,80 bzw. 0,90.
Die Geologie-RSS-Abnahme vergleicht den Kandidaten separat mit dem Stand vor
der Wertfehler-Recovery und verlangt beide RSS-Grenzen von höchstens 1.
Während der CLI-Messungen bleiben andere Builds, Reviews und Messungen
pausiert. `profile … cores`, `singlepass` und `damaged` liefern getrennte
Diagnosemessungen.

| Workload | Objekte | Backends |
| --- | ---: | --- |
| Gemischte Skalare, je XTF 2.3 und 2.4 | 60’036 je Version | Memory, MVStore, File-Pool |
| AREA/SURFACE mit FFF-Teillieferung | 2’005 | Memory, MVStore, File-Pool |
| Gebäude und Geologie SO, vollständige Transfers | 112’210 und 15’195 | MVStore, File-Pool |
| Vier globale UNIQUE-Regeln, XTF 2.3 | 50’000 | Memory, MVStore, File-Pool |
| TEXT-UNIQUE, XTF 2.3 | 50’000 | Memory, MVStore |
| Composite-, BASKET- und WHERE-UNIQUE, XTF 2.4 | 50’000 | Memory, MVStore |

Die 20 gültigen Zellen erwarten null Verstösse und null offene Prüfungen.
Der Vierfachfall prüft je Objekt TEXT, zwei Ganzzahlwerte und einen
Dezimalwert als getrennte Schlüssel. Composite/WHERE hat 40’000
Schlüsselträger und 10’000 Objekte ohne UNIQUE; die vier Regeln bilden
140’000 Schlüssel. Die WHERE-Bedingung gilt für 20’000 Schlüsselträger.
Die überzähligen Textfelder und Strukturlisten gehören ausschliesslich zur
lokalen Prüfung. Die Arbeitsmengenproben aus `prepare` vergleichen je
1’000 und 10’000 Objekte mit identischen Attributwerten und 1, 4 oder 8
unabhängigen Regeln.

Die Ausgangsmessung für die Dataset-Arbeit verwendet
`181a8655efa2475f23f34ebb66c73d08057f10e6` (Merge von PR #44).
Auf einem Apple M5 mit Temurin 25.0.5 liefen alle 20 Zellen vollständig.
Memory-Mediane lagen bei 2,53 s für vier UNIQUE-Regeln, 1,46 s für
TEXT-UNIQUE und 4,52 s für Composite/WHERE. Auf MVStore waren es
2,66 s, 1,58 s und 4,91 s. Mit 10’000 Objekten und acht Regeln
decodierte die Ausgangsversion 80’000 Nutzlasten in acht Scans.
Für Composite/WHERE behielt sie rund 168 MB Objektstore-Nutzdaten
und 184 MB über alle Storebereiche.

Bei Geologie/MVStore bestätigt die Paarmessung gegen den Stand vor
PR #44 (`101bfca9a569cd339848e13749f8acb09f25ef04`) einen
Peak-RSS-Quotienten von 1,0472 bei einem 95-%-Intervall
[1,0092; 1,0867]. Die Probe lokalisiert die Spitze nahe dem Ende
des Einlesens bei identischen logischen Storebytes und Dateigrössen.
Die Geologie-RSS-Abnahme bleibt offen. Messbericht, Befehle und
Rohdaten liegen lokal unter `build/validator-benchmark/`.

### P1-Abschlussnotiz

Der Auftraggeber hat P1 am 29. November 2026 für Produktstand
`683ae6430cda7004080f5c39d791bb89ae504336` mit den dokumentierten
RSS-Abweichungen abgenommen. Die gemessene Laufzeitverkürzung von 19,30 %
bei TEXT/MVStore ist als Zielabweichung akzeptiert. Statistisch
unentscheidbare Zellen behalten ihren ausgewiesenen Status.

| Vergleich | Peak-RSS-Änderung | 95-%-Intervall des Quotienten | Formales Gate |
| --- | ---: | ---: | --- |
| Geologie SO / MVStore (A/C) | +5,04 % | 1,0020–1,1011 | Offen |
| Skalar XTF 2.3 / File-Pool (B/C) | +4,76 % | 1,0082–1,0886 | Offen |

Der vollständige Abschlussbericht, der Diagnosenachtrag und die
Messartefakte liegen lokal unter `build/validator-benchmark/`.

### P2-Datensatzspeicher

Die P2-Messbasis fixiert den in PR #45 integrierten Produktstand, die
Eingaben und die zusätzlichen Strukturproben.
`prepare-p2` friert den zweiten Eingabebestand mit seinem eigenen Manifest
ein. Die drei Referenzzellen ergänzen die bisherigen 20 Zellen im Modus
`p2-main`. Verwende für die Abnahme zwei saubere Worktrees mit der
installierten CLI in `$B` und `$C`. Führe anschliessend den
SDK-Berichtvergleich und die Profile aus. Wähle für jeden Aufruf einen
neuen Ausgabeordner.

```sh
B=/absolute/path/to/baseline-worktree
C=/absolute/path/to/candidate-worktree
export VALIDATOR_BENCHMARK_ROOT="${VALIDATOR_BENCHMARK_ROOT:-$PWD/build/validator-benchmark}"
tools/benchmark-validator.sh p2-main "$B" "$C" p2-comparison
sh tools/verification/validator-coverage.sh "$B" "$C" \
  "$VALIDATOR_BENCHMARK_ROOT/p2-coverage" "$VALIDATOR_BENCHMARK_ROOT/p2-comparison/timing.tsv"
tools/benchmark-validator.sh profile "$B" "$C" p2-profile p2-all
tools/benchmark-validator.sh p2-damaged "$B" "$C" p2-reference-damaged
tools/benchmark-validator.sh p2-frequent-24 "$B" "$C" p2-scalar24-frequent
```

Der SDK-Vergleich verwendet die aufgezeichneten Aufrufe der Hauptkampagne.
`p2-main` verlangt in jeder Zelle einen Zeitquotienten und eine obere
Intervallgrenze von höchstens 1. Vierfach-UNIQUE, Composite/WHERE und
der Referenzfall verlangen auf Memory und MVStore zusätzlich höchstens
0,85 für den Quotienten und 0,95 für die obere Intervallgrenze. Prüfe
Peak-RSS, logische Bytes, Dateigrössen und Retention getrennt. Lies bei
Exit 1 die Gültigkeit der Läufe in `runs.tsv` und die Gates in
`results.md`. `main` und `geology-rss` dienen den historischen
Vergleichen.
[P2-Messbasis](validator-store-baseline.md)

## swisstopo-Validator-Konformität

Die Klasse `GebaeudeRegister` darf den Namen ihres Topics tragen.
Der Compiler akzeptiert diese Modellierung in 2.3 und 2.4 gemäss
[Entscheidung 09](../contracts/norm-decisions.md#decision-09).
Gradle kompiliert die unveränderten Originaltests zusammen mit dem
Validatoradapter. Die Suite prüft INTERLIS 2.3 und XTF 2.3 über den Launcher aus
dem entpackten Validator-ZIP. Bei `RHE.T05a/b` und `RSU.T17a/d` übergibt
der Adapter die Suite-Modelle explizit, damit der XTF-Reader den abweichenden
Modellnamen oder die Version im Header diagnostiziert. Für einen Einzelfall
verwende beispielsweise `-PswisstopoFilter='.*ConstraintTest\.RKo_T09a'`.

Die [Abweichungsliste](../../testdata/conformance/swisstopo-deviations.tsv)
dokumentiert die erwarteten Befunde. Technische Fehler, unerwartete Failures,
ein inzwischen bestandener Baselinefall und eine leere Auswahl lassen die
Prüfung fehlschlagen.

Am Upstream-Stand `f307111` bestehen 222 von 223 Originaltests.
`RKo.T09a` prüft UNIQUE über Rollenpfade eingebetteter Beziehungen.
`RSU.T05a/b` prüfen Aussenrand und berührende Enklave in einem Randzug
(INTERLIS 2.3 §2.8.13.1, Figur 22).
`RPO.T02a/b` prüfen unzulässige Überlagerungen und Schnitte im
Segmentinneren. Bei `RPO.T02c` ist die Kreuzung zulässig, weil beide
Durchgänge dort einen Segmentendpunkt haben. Die
[Normauslegung](../contracts/norm-decisions.md#gemeinsame-segmentendpunkte-bei-linienzügen)
dokumentiert diese Kompatibilitätsregel.

`RSU.T18a–e` prüfen `INTERLIS_ext.areAreas2` pro Objekt und `RSU.T19a–e`
prüfen `INTERLIS_ext.areAreas3` über eine Objektmenge. Beide Reihen
verwenden den TEXT-Pfad `Geom->Geom1->Geom2`. `T18d` und `T19e` sind
die positiven Originalfälle. ilivalidator 1.15.1 bestätigt die zehn Erwartungen.

Bei `RSU.T16a` akzeptieren
der native Validator und ilivalidator 1.15.1 den gelieferten Kurvenrand,
für den das Original einen Fehler erwartet.
Die [Abweichungen im Detail](swisstopo-suite-deviations.md)
beschreiben die Originalerwartungen und die beobachteten Befunde.

`RAt.T09e/g` prüfen die numerische Bereichsprüfung nach Rundung auf
die Modellpräzision. `RAt.T11a/b` prüfen, dass der Validator ungültige BID und TID bei einem
wirksamen `UUIDOID`-Wertebereich auch in XTF 2.3 FULL ohne `OIDSPACES` meldet.
