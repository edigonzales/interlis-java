# K1b · Ungültige Grenzen und Recovery

Paket-Ausgang und HEAD zu Beginn der Implementierung `7d30a29a749534c644953560fc000fb79244c91b` auf
`codex/compiler-correction`. Produktbasis `9eca0c4218729e0ebf6970b605eaac4fddbde9f0`,
Audit-Tip `6c979afd3f384b89a8561785b9cd58c6c06d638f`, gemeinsamer Vorfahr
`42f09b1bb8aa81f9c0ab72a657a07c46960a4e70`. Produkt und Audit liegen 33 bzw.
21 Commits nach dem gemeinsamen Vorfahren. Der Arbeitsbaum und der Index
waren zu Beginn sauber. Der Runner übernimmt Kandidat, unabhängiges Review
und Statusfortschreibung.

Die verwendeten Auditakten kommen aus der gepinnten Kopie unter
`build/compiler-correction-reference/`. `build/k1b/audit-identity.log`
protokolliert den Bytevergleich mit dem Audit-Tip und die SHA-256 der
deutschen PDF-Originale, Textextrakte und des Referenz-JARs. Massgeblich
sind die Druckseiten 2.3 vom 13.04.2006 und 2.4 vom 24.04.2024. Das ili2c-5.6.8-JAR
hat SHA-256 `db7ae9eaef3dda2d6b6a2dcbb33144d58f8cfd5989beee8fe1e55d8f1b0b9f42`.
Der Verhaltensnachweis für die Defekte geht vom unmittelbaren Vorgänger aus.

## Einzelentscheide

| IDs | Entscheid, Norm und überprüfter Fachwert |
|---|---|
| C1-02, R-C1-01, R-C1-04 | **BEHOBEN.** In 2.3 §§2.5.1–3, 2.6.1 S. 27–32 und 2.4 §§3.5.1–3, 3.6.1 S. 33–40 gehört der Name nach `END` zum umgebenden Kopf und der Attributtyp zum Teil nach `:`. Die Tokenlöschung für `END` im beschädigten `AttributeDef` entfällt. `value: END Broken;` erhält in STRICT und EDITOR die Abschlussnamen `Broken`, `T`, `M`, mit und ohne nachfolgende Klasse. `value:TEXT*4;` publiziert den Typ. Frische und wiederverwendende Analyse finden die Nachbarklasse oder Domäne am selben Revisionsstand. Auditbeleg `C1/evidence/final/parser.log` und isolierte Gegenvariante. |
| C2-10 | **BEHOBEN.** `value: ;` und `value: END Broken;` liefern einen synthetischen `ErrorSyntax`-Typ mit Nullbreite und der ID der ursprünglichen Parserdiagnose am Semikolon bzw. `END`. `TypeBindings` verwendet die ID direkt im `ErrorType`. Die Regressionsprobe rekonstruiert die vollständige Quelle einschliesslich CRLF und Supplementärzeichen und prüft die Quellrevision am Fehlerknoten. Vertragsgrundlagen SYN-005–007 und DIAG-003/005/007. Auditbeleg `C2/evidence/audit/sdk-auszug.log`. |
| C2-08 | **BEHOBEN** für den verbleibenden beschädigten Exponenten und fehlende TEXT-Längen. 2.3 §2.2.4 S. 24, §2.8.1 S. 38–39 und 2.4 §3.2.4 S. 28, §3.8.1 S. 48–49 verlangen Exponentenziffern bzw. ein Längenliteral hinter `*`. `0.7e+..0.9e2` ergibt `SOURCE_ERRORS`, Primärbereich `0.7e+`, Domänen `D` und `Next`, keine Phantomdomäne `e`. `0.7e+1..0.9e2` bindet exakt 7 und 90. `TEXT*;` und `ATTRIBUTE RESTRICTION (MANDATORY TEXT*)` ergeben reguläre Quellfehler. Mit `*7` gelingt die Signatur. `DOMAIN D=;` erreicht die CLI auch bei implizit ermitteltem Import als `SOURCE_REJECTED` mit genau `ILI-SYN-0002`. K1a belegt das geschachtelte LIST/BAG. Auditbeleg `C2/evidence/audit/detail.log` und `C4.5/evidence/final/recovery.log`. |
| C4.1-07 | **BEREITS BEHOBEN** durch K1a für den ursprünglichen Ausnahmeweg. Nachprüfung über JVM-Syntax, Workspace und installierte CLI. 2.3 §2.8.12.3 S. 51 und 2.4 §3.8.12.3 S. 66 geben einen einfachen Linienstrukturnamen vor. `Curve: M.Seg` hat eine Syntaxdiagnose am Punkt. `Curve (ABSTRACT):Seg` und `Curve:ABSTRACT` ergeben ebenfalls `SOURCE_ERRORS`. `Curve:Seg` bindet im kontraktierten Modell an `Seg`, die Struktur mit Basis `INTERLIS.LineSegment`. `Next` bleibt navigierbar. Auditbelege `C4.1/evidence/audit/{schema.log,hosts.tsv}` und `C9/evidence/final/belegkontrolle.log`. |
| C4.2-01 | **BEHOBEN** für Überlauf und Fehlerzustand. 2.3 §2.8.1 S. 38–39 und 2.4 §3.8.1 S. 48–49 verlangen ein positives Maximum. TEXT und MTEXT publizieren jeweils exakt 1 bzw. 2’147’483’647. Null wird mit `TEXT_LENGTH` abgewiesen. Bei 2’147’483’648 zeigt `ILI-SYN-0002` auf das vollständige Längenliteral. Das ist die explizite Produktgrenze der vorhandenen `OptionalInt`-Felder in Syntax und Schema. ili2c meldete im Audit beim selben Überlauf einen internen Compilerfehler und Exit 1. Daraus folgt keine normative Längenbeschränkung. Auditbelege `C4.2/evidence/final/schema.log` und `C4.2/evidence/audit/ergebnisse.tsv`. |
| C4.5-02 | **BEHOBEN.** 2.3 §2.7.3 S. 36 und 2.4 §3.7.3 S. 45 definieren Minimum, Maximum und unbeschränkte Obergrenze. `{2..1}` liefert die Syntaxdiagnose auf `1` in Sammlung, Rolle und Assoziationskopf. `{2..3}` kompiliert und das Collection-Schema enthält den exakten Bereich. `{2..9223372036854775808}` publiziert denselben geschriebenen oberen Wert als `BigInteger`. Für ein beschädigtes Intervall wird kein ersatzweiser Zahlenbereich gebunden. Auditbelege `C4.5/evidence/final/{gegenprobe.log,hosts.log}`. |
| C4.7-12 | **BEHOBEN.** K1a beseitigte die leere Segmentliste beim ursprünglichen Auditpaar. Die zusätzliche Probe `VIEW V INSPECTION;` traf am Vorgänger der Nachprüfung noch eine Nullreferenz im Builder. 2.3 §§2.13, 2.15 S. 62–64, 67–70 und 2.4 §§3.13, 3.15 S. 80–84, 89–91 verlangen eine Basis und einen vollständigen Pfad für die Inlineform. `INSPECTION`, `INSPECTION OF A->` und `INSPECTION OF A->items->` ergeben Quellfehler. Unvollständige Pfade und Klammerqualifikatoren in Faktoren ergeben ebenfalls Quellfehler. Ein echter `INSPECTION OF …->items`-Pfad bindet auf das geschriebene Attribut. Der Editor erhält nachfolgende Deklarationen. Auditbeleg `C4.7/evidence/audit/fachwerte.log`. |
| C4.8-10 | **BEHOBEN.** 2.3 §§2.8.5, 2.8.8, 2.13 S. 41–45, 62–64 und 2.4 §§3.8.5, 3.8.8, 3.13 S. 52–57, 80–84 unterscheiden Referenz- und Koordinatenachsen von Listenpositionen. Achse `2147483648` in `ROTATION` und `<P[index]>` ergibt einen Quellfehler am Zahlentoken. `0` und `2147483647` werden bei den geprüften zweiachsigen Typen fachlich verworfen. `ROTATION 1->2` und `<P[2]>` publizieren Rotation, Ziel-ID und Achse 2. `items[2147483648]` publiziert genau diese Listenposition, wenn ihre deklarierte Obergrenze das erlaubt. Listenindex 0 sowie ein Index oberhalb der Obergrenze scheitern. Die bereits geltenden Limits für Ganzzahlziffern und Dezimalexponent melden Ressourcenabbruch vor der Materialisierung. Auditbelege `C4.8/evidence/audit/{fachwerte.txt,ergebnisse.tsv}`. |

Der P1-Plan enthält 36 IDs. 29 stehen in K1a und zehn in diesem Paket.
Die drei gemeinsamen IDs sind C2-08, C4.1-07 und C4.7-12. Damit sind alle
36 zugeordnet. Die übrigen K1a-Entscheide gelten gemäss dem [Paketbericht](K1a.md).

## Umsetzung und Verträge

Der AST-Adapter prüft geschriebene Zahlen vor der Umwandlung und emittiert
seine Diagnosen direkt in den vorhandenen Collector. `Cardinality` verlangt
weiterhin nichtnegative und geordnete Grenzen. Die semantischen Prüfungen für
Textlänge null und gebundene Achsenziele gelten weiter. Fehlerhafte
Kardinalitätstypen erhalten einen Fehlerknoten. Eine Rolle, deren explizite
Kardinalität fehlerhaft ist, bleibt im Originaltext und in der Diagnose
sichtbar und erhält im Teilgraphen keinen falschen Bereich. Eine beschädigte
Inspektion behält die erkennbare Basis. Ein fehlender oder unvollständiger
Pfad wird nicht gebunden. Der Lexer behält den zusammenhängenden Exponentenanfang
beim Literal, damit die bestehende Literalauswertung ihn am richtigen Ort meldet.
Der Syntaxfingerprint berücksichtigt die geänderte Grammatik.

`ErrorSyntax` ist ein Fall von `TypeSyntax` und `ExpressionSyntax`.
Erschöpfende Switches brauchen bei Migration einen weiteren Fall, deshalb
steigt der veröffentlichte Java-SDK-Vertrag von 0.16 auf 0.17. Die Tests der
CLI-Versionsausgabe und des Archivconsumers sowie die SDK-, Transfer- und
Syntaxverträge sind aktualisiert. Diagnosekatalog `interlis-diagnostics/v4`,
CLI-JSON-Struktur, Bridge `interlis.compiler/3.0`, Format-, Diagramm- und
Browserverträge behalten ihre Versionen. Die Diagnosen verwenden die
vorhandenen Codes und Argumentformen. Die Bereinigung von `INCOMPLETE_ANALYSIS`
zu `SOURCE_REJECTED` bei fehlendem Domänentyp betrifft das fachliche Ergebnis
an der bereits bestehenden öffentlichen Fehlergrenze.

## Prüfung

Temurin 25.0.3+9. Der Wrapper las Abhängigkeiten offline aus dem vorbereiteten
`build/compiler-correction-inputs/gradle-home`. Temporäre Dateien, Gradle-
Projektcache und Rohdaten liegen unter `build/`. `build/k1b/baseline/` enthält
separat die vor dem Produktedit installierte Vorgängerdistribution.

```sh
export JAVA_HOME="$HOME/.sdkman/candidates/java/25.0.3-tem"
export GRADLE_USER_HOME="$PWD/build/compiler-correction-inputs/gradle-home"
export TMPDIR="$PWD/build/k1b/tmp/"
./gradlew --offline --console=plain --project-cache-dir "$PWD/build/k1b/project-cache" \
  "-Djava.io.tmpdir=$TMPDIR" :interlis-compiler-cli:installDist
./gradlew --offline --console=plain --project-cache-dir "$PWD/build/k1b/project-cache" \
  "-Djava.io.tmpdir=$TMPDIR" :interlis-compiler:test :interlis-model:test \
  :interlis-workspace:test :interlis-compiler-cli:test :interlis-lsp:test \
  :interlis-compiler-cli:installDist :compilePackageTestJava
```

Der Baseline-Build und der abschliessende Modul-/Buildaufruf lieferten Exit
**0**. Die unveränderten Compiler-, Modell- und Workspace-Tests aus dem
vorangegangenen Modullauf waren im Schlusslauf `UP-TO-DATE`. CLI und LSP
liefen im Schlusslauf. Aus den nativen XML-Berichten ergeben sich insgesamt
**1’267** ausgeführte Tests ohne Fehler und Skips.

| Modul | Fälle | Fehler | Skips |
|---|---:|---:|---:|
| Compiler | 941 | 0 | 0 |
| Modell | 26 | 0 | 0 |
| Workspace | 32 | 0 | 0 |
| Compiler-CLI | 167 | 0 | 0 |
| LSP | 101 | 0 | 0 |

`SyntaxBoundsContractTest` prüft die exakten publizierten Typ- und Pfadwerte
sowie die fehlerhaften Grenzen. `EditorPartialStateContractTest` prüft
Diagnose-IDs, Abschlussnamen, Quelltreue und Navigation.
`InspectionFactorContractTest`, `GrammarContractTest` und
`WorkspaceCompilationTest` decken die beschädigten Formationen und ihre
Kontrollen ab. `CliApplicationTest` liest Exit, `SOURCE_ERRORS` und den
Originalbereich aus der JSON-Antwort auf das übergrosse TEXT-Maximum.

Die ursprüngliche Prozessprobe `python3 -B build/k1b/pairs.py before build/k1b/baseline`
lief in beiden Editionen. Der Probetreiber endete mit Exit **0** und
protokollierte unter anderem CLI-Exit **3** bei `TEXT*2147483648`, `TEXT*`,
`{2..1}`, zu grossem Rotationsindex und zu grosser Bezugsachse. Der Exponent
lieferte `SOURCE_ERRORS` plus `INCOMPLETE_SUPPORT`. `value: END Broken;`
führte zu falschen Folgefehlern. SDK-/STRICT- und EDITOR-Originalstapel
stehen in den oben genannten Auditakten. Die Zwischenläufe sind unter
`build/k1b/{target*,modules*}.log` archiviert. Zwei CLI-Tests erwarteten die
alte Supportklassifikation für `DOMAIN D=;`. Ihre neue Assertion prüft
`SOURCE_REJECTED`, genau eine Parserdiagnose und weiterhin den richtigen
Importpfad bzw. die unterbliebene Lock-Ausgabe. `LifecycleBoundaryContractTest`
belegt weiterhin `Failed / ILI-INF-0001` bei injiziertem internen Defekt.

`sh build/k1b/extra.sh` lieferte Exit **0**. Die Gegenprobe mit den
installierten JVM-Bibliotheken bestätigte im Vorgänger bei `TEXT*2147483648`,
`{2..1}` und dem alleinstehenden `INSPECTION`-Kopf in STRICT und EDITOR
jeweils eine Ausnahme und im SDK `Failed`. Der Kandidat liefert in beiden
Parse-Modi Syntaxsnapshots mit Diagnose und im SDK jeweils `Rejected` mit
`SOURCE_ERRORS`. Die CLI-Gegenprobe weist in beiden Editionen drei Achsen
als gültig und vier als Quellfehler aus. Die vierte Achse trägt keine
Supportkennung mehr. Rohbelege `build/k1b/{sdk-before,sdk-final,extra-verified}.log`.

Die installierte CLI wird mit `compile --json --offline --cache <Versuchsordner>`
geprüft. `build/k1b/cli-final.log` und `build/k1b/cli-candidate/` enthalten
Status, Diagnosen, JSON und stderr pro Eingabe. Der Aufruf von `guard.sh`
lieferte Exit **0**. Unter den **76** Prozessen waren **20** Erfolge, **54**
JSON-Quellfehler mit genau `SOURCE_ERRORS` und **2** Budgetabbrüche. Der Budgetfall bleibt als
CLI-Exit 4 mit `RESOURCE_LIMIT` unterscheidbar. Seine Darstellung auf stderr
gehört zur bestehenden Hostgrenze. Der produktive SDK-Einstieg liefert
`Cancelled(RESOURCE_LIMIT)`. `git diff --check` und `git diff --cached --check`
prüfen Arbeitsbaum und Index lesend.

## B1/B2-Guard

`build/k1b/guard.sh` verwendet die gespeicherte Vorgängerdistribution und
archiviert die Dateihashes beider Distributionen. Die Closure-Probe verwendet
die Java-Schemaabfrage und den ili2c-Metamodellexport. Eine getrennte JDI-Probe
zählt Dokumentparses, lexikalische Modellscans sowie Aufrufe von Resolver und
Repository-Closure.

Die ausgelesene B1-Closure enthält genau `Root@1`. In B2 publizieren beide
Editionen `Base@1`, `Branch@1`, `Leaf@1`, `Root@1` und die Importkanten
`Root → Branch`, `Root → Leaf`, `Branch → Base` und `Leaf → Base`. Das
Beifangmodell liegt ausserhalb der Closure. In beiden Distributionen und
Editionen hat B1 einen Dokumentparse und einen inneren Resolver-Prepare-Aufruf.
B2 hat vier Dokumentparses, drei lexikalische Modellscans, einen
Repository-Closurelauf und sechs innere Resolver-Prepare-Aufrufe.
Die acht instrumentierten Prozesse lieferten Exit **0**. Rohlog und
Dateihashes liegen in `build/k1b/guard.log` sowie `build/k1b/{baseline,candidate}.sha256`.

```sh
sh build/k1b/guard.sh
sh build/k1b/timing.sh
```

Beide Zeitreihen und der Auswerter lieferten Exit **0**. Der bestehende
Benchmark mass mit demselben JDK und identischen Eingabebytes. Je Launcher,
Fall und Edition gab es drei Vorläufe und zehn Messprozesse in nachweislich
rotierter Reihenfolge. Sämtliche **120** Messprozesse und **36** Vorläufe
lieferten Exit 0, gültige Darwin-`wait4`-RSS-Werte und null HTTP-Zugriffe.
B1 und B2 sind lokale Fälle in frischen JVMs. Die Tabelle zeigt Wall-Median
[Min, Max, p90] und CPU-Median in Sekunden sowie Peak-RSS in MiB.

| Edition | Fall | Vorgänger | Kandidat | ili2c | Kandidat/Vorgänger | Kandidat/ili2c |
|---|---|---:|---:|---:|---:|---:|
| 2.3 | B1 | 0.274 [0.265, 0.282, 0.281] · 0.563 · 104.9 | 0.268 [0.245, 0.288, 0.285] · 0.555 · 105.2 | 0.121 [0.114, 0.123, 0.122] · 0.225 · 56.7 | 0.978 | 2.218 |
| 2.3 | B2 | 0.318 [0.305, 0.339, 0.328] · 0.664 · 112.8 | 0.313 [0.293, 0.321, 0.315] · 0.642 · 112.7 | 0.123 [0.117, 0.131, 0.125] · 0.236 · 57.4 | 0.983 | 2.542 |
| 2.4 | B1 | 0.268 [0.244, 0.277, 0.274] · 0.553 · 105.4 | 0.263 [0.244, 0.282, 0.270] · 0.546 · 105.7 | 0.121 [0.119, 0.131, 0.124] · 0.226 · 57.4 | 0.982 | 2.179 |
| 2.4 | B2 | 0.315 [0.293, 0.325, 0.323] · 0.649 · 113.9 | 0.312 [0.293, 0.332, 0.325] · 0.645 · 112.7 | 0.125 [0.122, 0.132, 0.128] · 0.239 · 57.1 | 0.989 | 2.500 |

Der Leerlauf der vorherigen 60 Sekunden lag bei 60,379 % bzw. 59,981 %
und unterschritt damit 85 %. Die Reihe ist informativ. Wall- und CPU-Mediane
liegen in allen Fällen knapp unter dem Vorgänger, RSS-Differenzen zwischen
−1,2 und +0,3 MiB. Mit den identischen Parse- und Resolverzahlen ergibt sich
kein belastbarer Hinweis auf Mehrarbeit. Das Gesamtziel ≤1,10 gegenüber
ili2c bleibt in diesen vier Szenarien offen. Rohwerte stehen unter
`build/k1b/runs-{2.3,2.4}/runs.jsonl`, der Lastverlauf in `host-*.tsv`
und die Eingabe-Hashes in `guard-summary.log`.

## Reviewverifikation

Das unabhängige Review bewertet den Kandidaten
`527caf9658d2235d2eca91d2983e6e7a6585da43` mit **PASS**. Es prüfte den Code
und die vorhandenen Rohbelege lesend. Die Nachprüfung begann auf demselben
Commit mit sauberem Index und Arbeitsbaum. Die SHA-256 der beiden
installierten Distributionen, der Normdateien und des ili2c-5.6.8-JARs
stimmen mit den protokollierten Werten überein.

| Reviewbefund | Abgleich am Code und an Gegenproben |
|---|---|
| C1-02, R-C1-01, R-C1-04 | `AntlrSyntaxService.singleTokenDeletion` erhält das `END` im `AttributeDef`. `SyntaxTreeBuilder.buildAttribute` liefert den Fehlertyp. Die Nachprobe mit Kommentar und Supplementärzeichen vor `END` erhält `Broken`, `T` und `M` in beiden Modi. `EditorPartialStateContractTest` belegt auch den Fall mit Geschwisterklasse und die Navigation bei frischer und wiederverwendeter Analyse. |
| C2-10 | `missingSyntax` übernimmt die Diagnose am geschriebenen Token. `TypeBindings` und `ExpressionBindings` führen diese ID in die Fehlerknoten des Graphen. Vor `;` und `END` bestätigte die Nachprobe Nullbreite, Diagnose-ID, Revisionsbezug und verlustfreie CRLF-Rekonstruktion. |
| C2-08 | `InterlisLexer` und `decimal` erhalten und melden auch `0.7E-` als ganzes Literal. `0.7E-1..0.9e2` kompiliert. `SyntaxBoundsContractTest` prüft die exakten Werte 7 und 90 für die Audit-Reparatur und den Domänenbestand ohne Phantomdomäne. Die installierte CLI liefert für `DOMAIN D=;` genau `ILI-SYN-0002` und `SOURCE_ERRORS`. `RepositoryCliContractTest` bestätigt denselben Fehlerzustand bei implizitem Import. |
| C4.1-07 | Der Builder überspringt unvollständige Linienformköpfe. `Curve:M.Seg;` zeigt auf den Punkt und `Curve:ABSTRACT;` auf `ABSTRACT`. `Curve:Seg;` kompiliert mit der gültigen Segmentstruktur. |
| C4.2-01 | `textType` behandelt fehlende und übergrosse Längen an der Typstelle. Die Nachprobe bestätigt `MTEXT*0` als Quellablehnung, `MTEXT*2147483647` als Erfolg und die vollständige Zahl als Diagnosebereich für `MTEXT*2147483648`. Die nativen Tests prüfen die exakten Schemawerte für TEXT und MTEXT. Die dokumentierte Obergrenze entspricht den vorhandenen `OptionalInt`-Feldern. |
| C4.5-02 | `cardinality` vergleicht die Werte vor dem Konstruktor. Die Nachprobe trifft bei einer Rolle mit `{3..2}` die obere Grenze und bestätigt `{2..3}` als gültig. Der native Test deckt das absteigende Intervall auch in Sammlung und Assoziationskopf ab und liest die Obergrenze 9’223’372’036’854’775’808 exakt aus dem Schema. |
| C4.7-12 | `inspectionFormation` filtert synthetische Tokens und prüft die Anzahl der Pfeile. `ViewBuilder` prüft Basis und Pfad vor ihrem Zugriff. Die Nachprobe lehnt `INSPECTION`, `INSPECTION OF alias~A->p->`, den unvollständigen Inspektionsfaktor sowie `p[]` und `p->` ab und akzeptiert die reparierte Formation. Die nativen Tests prüfen den gebundenen Pfad. |
| C4.8-10 | `axis` fängt den Konvertierungsüberlauf lokal ab. Die Nachprobe trifft `2147483648` auch an der zweiten Rotationsachse und im Bezugsindex. Der native Test liest Rotation, Ziel-ID und Achse der Reparatur sowie die exakte Listenposition 2’147’483’648. Listenposition 0 und eine Position oberhalb der Grenze ergeben Quellablehnungen. |

Die Nachprobe lief mit Temurin 25 gegen die hashgeprüften Bibliotheken der
Kandidateninstallation.

```sh
"$JAVA_HOME/bin/java" -Djava.io.tmpdir="$PWD/build/k1b/verify/tmp" \
  -cp 'interlis-compiler-cli/build/install/interlis-compiler/lib/*' \
  build/k1b/verify/ReviewProbe.java
```

Exit **0** für **108** Syntaxsnapshots (STRICT und EDITOR) und **54** SDK-Aufträge.
Die **38** negativen Aufträge liefern ausschliesslich `Rejected / SOURCE_ERRORS`
und behalten die nachfolgende Domäne im Abfrageindex. Die **16** positiven
Aufträge liefern ein Schema. Rohbelege stehen unter `build/k1b/verify/sdk.log`.
Vier zusätzliche lokale Aufrufe von `compile --json --offline --no-cache`
bestätigen die Ablehnung des fehlenden Domänentyps und den Erfolg der
Reparatur in beiden Editionen.
`version --json` bestätigt Java-SDK 0.17, Diagnosekatalog v4, Bridge 3.0,
Format 2.0 und Diagramm 1.0. Das entspricht `VersionManifest`, den
Versionsassertions in CLI und Archivtests sowie den SDK- und Transferverträgen.
Rohbeleg ist `build/k1b/verify/cli.log`.

Die nativen XML-Berichte bestätigen 1’267 Fälle ohne Fehler und Skips.
`LifecycleBoundaryContractTest` hält den injizierten internen Fehler als
`Failed / ILI-INF-0001` unterscheidbar. Die 76 archivierten CLI-Ausgaben
bestätigen die Verteilung 20 Erfolge, 54 Quellablehnungen und zwei
Ressourcenabbrüche. Für den Modullauf ist `modules-verified.exit` mit **0**
massgeblich. `modules.exit` und `modules-final.exit` dokumentieren frühere
Fehlläufe. Der Abgleich von `guard.log` bestätigt die identischen B1/B2-Closures
und Parse-/Resolverzahlen. Die Zeitdaten bleiben wegen des CPU-Leerlaufs
informativ. Der Mengenvergleich mit dem Auditplan bestätigt alle 36 P1-IDs.

Die Gegenproben bestätigen das **PASS** für den geprüften Kandidaten.
Dieser Nachtrag schliesst die Paketabnahme ab. Produkt- und Testquellen
entsprechen dem geprüften Commit.

## Offene Nachweise

Die A2-Fragen zur Textabstraktheit, zu Formaten und Einheiten folgen den
bestehenden Auditentscheiden. Für das konkrete Textmaximum bleibt die
publizierte Grenze der SDK-Repräsentation massgeblich. Die beiden möglichen
Lesarten für die 2.4-Kurzzuweisung C4.7-09 und die Nullmantisse C4.2-12
sind im K1a-Bericht abgegrenzt. C4.2-09 bleibt **OFFENE AUSLEGUNG**. Eine
Abstraktheitspflicht nach dem allgemeinen Beispiel in 2.3 §2.8 S. 37 würde
`DOMAIN D=TEXT;` abweisen und `DOMAIN D (ABSTRACT)=TEXT;` zulassen. Die
spezielle Beschreibung in §2.8.1 S. 38 behandelt `TEXT` ohne Maximum als
unbeschränkt. Die bestehende Annahme beider Formen bleibt bestehen.
Die breite Konformität, `packageTest` mit den entpackten Artefakten und die
portablen Laufzeiten bleiben Integrationsnachweise. Der Archiv-Testcode wurde
kompiliert und die CLI-Distribution tatsächlich ausgeführt. Die allgemeine
Hostdarstellung bei Abbruch oder internem Fehler gehört zu K11. Die formale
Leistungsabnahme gegen ili2c bleibt ein eigener Integrationsnachweis.

ACCEPT

## Runner-Abnahme

Unabhängig geprüft: `527caf9658d2235d2eca91d2983e6e7a6585da43`. OpenCode: PASS. Angeforderte Modelle erfolgreicher CLI-Aufrufe: gpt-6.2-sol (xhigh), deepseek/deepseek-flash (Provider-Standard), gpt-6.2-sol (high)
