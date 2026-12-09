# K4b · Collections, Elementtypen und Enum-Vererbung

Arbeitsbranch `codex/compiler-correction`, Paket-Ausgang
`d5a8393119c213f277717b1bd21ca4507b14b6fd`. Produktbasis
`9eca0c4218729e0ebf6970b605eaac4fddbde9f0`, Audit-Tip
`6c979afd3f384b89a8561785b9cd58c6c06d638f`. Arbeitsbaum und Index
waren zu Beginn sauber. Die auditierte Produktrevision ist Vorfahr der
Produktbasis. Gegenüber dem Audit-Tip hat die Produktbasis 33 eigene
Commits, der Auditbranch 21. Geprüfter Kandidatencommit ist
`1c252cba0957bcc0ecdc2090e5afc4317e08a102`.
Korrekturplan, Befundregister, Einzelentscheide, P5-Quelltext und beide
C4.5-Eingabearchive stimmen bytegleich mit dem Audit-Tip überein. Die
Verifikation hat auch die entpackten 40 und 240 P5-Eingabedateien mit den
Archiven verglichen und die SHA-256-Werte der gesicherten Distributionen
und der installierten Compiler-CLI geprüft.

## Einzelentscheide

| ID | Entscheid und Fachbeleg |
|---|---|
| **C4.3-05** | **BEHOBEN.** `CollectionTypeSyntax.explicitCardinality()` erhält die Auslassung durch den Syntaxaufbau. `TypeBindings` verwendet beim Override den effektiven Basistyp und erzeugt den Deskriptor direkt mit dessen Grenze. In beiden Editionen und für LIST und BAG ergibt die Auslassung `2..4`. Eine zweite Auslassung erbt auch die zuvor ausdrücklich verengte Grenze `2..3`. `2..5`, `{*}` und die Restriktion auf die fremde Struktur `Other` ergeben `SOURCE_ERRORS`. Bei einer neuen Collection gilt `0..*`. Die Revision der Kinddeklaration und die unveränderliche frühere Analyse wurden bei einem Basis-Edit von `2..4` auf `2..7` geprüft. 2.3 §§2.6.4, 2.7.3 S. 33, 36 und 2.4 §§3.6.4, 3.7.3 S. 41–42, 45. |
| **C4.5-03** | **BEREITS BEHOBEN** in K4a. Die bestehende Enum-Bindung erhält den effektiven Basiselementtyp. Die je eine unveränderte P5-Assertion für LIST und BAG liest in 2.4 die Präordnung `sun, sun.pale, sun.dark, moon`. Die Blätter sind `sun.pale, sun.dark, moon`. Der K4a-Test für die geschlossene Ebene prüft `ENUM_FINAL`. 2.4 §§3.6.1, 3.8.2 S. 40, 49–51. |
| **C4.5-01, R-C4.5-02** | **BEREITS BEHOBEN** durch K1a, mit den K4a-Kontrollen. Die drei unveränderten P5-Methoden liefern den gebundenen Referenztyp mit Ziel `Target` und Restriktion `Child`, akzeptieren die gültige BOOLEAN-Collection in 2.4 und weisen die Fremdrestriktion sowie den skalaren Umgehungsversuch in 2.3 mit `SOURCE_ERRORS` ab. 2.3 §§2.6.1, 2.6.3–4 S. 32–33 und 2.4 §§3.6.1, 3.6.3–4 S. 40–42. |
| **C4.5-04** | **BEHOBEN** für die auditierten Ausdrücke und konkret typisierten Aufrufe. `#OTHERS` und `#warm.OTHERS` binden typisiert an die offene Ebene. Das Enum veröffentlicht seine echten Werte in unveränderter Reihenfolge. Geschlossene Ebenen, Fremdpräfixe, ein Präfix ohne Teilaufzählung und die konkrete Attributzuweisung ergeben `SOURCE_ERRORS`. Zirkuläre Aufzählungen können keine Erweiterungswerte erhalten. Der Übersetzungsvergleich unterscheidet Selektoren über die Position ihrer korrespondierenden Ebene. 2.3 §2.8.2 S. 39–40 und 2.4 §3.8.2 S. 49–51. |
| **R-C4.5-03** | **BEHOBEN.** Die lokale Doppelbelegung meldet einmal `ENUM_VALUE_UNIQUE` am zweiten geschriebenen Wert. Eine echte Wiederholung eines geerbten Blatts meldet weiterhin `extended enumeration repeats inherited value`. Gleichnamige Blätter unter verschiedenen Eltern bleiben gültig. |
| **R-C4.5-04** | **BEHOBEN** für P5. Die acht ursprünglichen JUnit-Methoden liefen aus der Auditkopie ohne Änderung der Assertions. Der Vorgänger hatte 7/8 mit falscher Vererbungsdiagnose bei der Primärdublette. Der Kandidat hat 8/8. |
| **C2-04** | **BEHOBEN.** Der Syntaxbaum erhält die inneren `MANDATORY`-Positionen. Der getypte Graph führt die effektive Pflicht pro Restriktionsalternative, auch über eine Pflichtdomäne. Der Funktionsbinder und `TypeRelations.canAssign` verwenden dieselbe Enthaltenseinsprüfung. `>>label` mit obligatorischem `TEXT*7` besteht. Optionales `TEXT*7` und obligatorisches `TEXT*8` werden mit `FUNCTION_ATTRIBUTE` abgewiesen. Eine unmarkierte BOOLEAN-Alternative und ein Attribut der Pflichtdomäne sind zulässig. Die Zuweisung von der obligatorischen zur optionalen TEXT-Alternative ergibt `ALLOWED`, die Gegenrichtung `DISALLOWED`. Das äussere Formal bleibt optional. Kontextualisierung, Übersetzungsvergleich, Dokumentationsprojektion und lokale Attributpfadprüfung erhalten die Pflichtpositionen. 2.3 §§2.6.1, 2.8.11 S. 32, 46–47 und 2.4 §§3.6.1, 3.8.11 S. 40, 59–60. |
| **C4.5-02, C4.5-05, C4.5-06, R-C4.5-05** | **BEREITS BEHOBEN** im Syntaxpaket K1a. `SyntaxBoundsContractTest` schützt fallende Grenzen als Quellfehler. Die beiden P5-Negativproben für reservierte Enum-Pfade behalten `SOURCE_ERRORS`. Die kleingeschriebene Kontrolle bleibt gültig. |
| **C4.5-10** | **OFFENE AUSLEGUNG** aus A2. Beide Handbücher schliessen die Erweiterung einer bereits zirkulären Basis aus. Für ein Kind einer offenen ungeordneten Basis stehen Zulassung mit neuem Zirkularitätsflag und Ablehnung mit `ENUM_ORDER` zur Wahl. `spez-kreis-neu` liefert in beiden Editionen am Vorgänger und Kandidaten `SOURCE_ERRORS/ENUM_ORDER`, bei ili2c Exit 0. Der bestehende Produktentscheid bleibt erhalten. 2.3 §2.8.2 S. 40 und 2.4 §3.8.2 S. 51. |

Die Normbelege stammen aus den gepinnten deutschen Ausgaben 2.3 vom
13.04.2006 und 2.4 vom 24.04.2024, eCH-0031 V2.1.0. Die PDF-SHA-256 sind
`8ab1c6b5815aa31f424389d7ffd7af95fe0480d95e24ed926366e8db75afbc52`
und `a8fa2679615ed4bd6939055f3adfd799e0e101afdf7c4cdea9ba85d177e75069`.
Die SHA-256 der zugehörigen Textauszüge stimmen jeweils mit den C9-Normprotokollen überein.
Das geprüfte ili2c-5.6.8-JAR hat SHA-256
`db7ae9eaef3dda2d6b6a2dcbb33144d58f8cfd5989beee8fe1e55d8f1b0b9f42`.
[Normen und Phasenbelege](../../../build/compiler-correction-reference/docs/audits/compiler-final/C4.5/final.md)
· [C4.3](../../../build/compiler-correction-reference/docs/audits/compiler-final/C4.3/final.md)
· [C4.6](../../../build/compiler-correction-reference/docs/audits/compiler-final/C4.6/final.md)
· [Einzelentscheide](../../../build/compiler-correction-reference/docs/audits/compiler-final/C9/evidence/final/einzelentscheide.md)

Der öffentliche Java-SDK-Vertrag steigt von **0.17 auf 0.18**. Drei
öffentliche Records erhalten je eine zusätzliche letzte Komponente.
Die bestehenden Konstruktoren und Accessors bleiben verfügbar. Java-Record-Patterns
müssen die neue Komponente beim Neukompilieren berücksichtigen. SDK-Anleitung,
Versionsmanifest und CLI-/Distributions-Vertragstests führen die neue Version.
Diagnosekatalog v4 und Bridge 3.0 behalten die bestehenden Signaturen und Wire-Formate.

## Prüfungen

JDK Temurin 25.0.3+9, Gradle-Wrapper 9.8.1. `build/k4b/gradle.sh` setzt
den vorbereiteten Gradle-Cache und den Projektcache unter `build/` und
ruft `./gradlew --offline --console=plain` auf.

| Befehl | Ergebnis und Rohbeleg unter `build/k4b/` |
|---|---|
| `:interlis-compiler-cli:installDist` am Paket-Ausgang | Exit 0, separat gesicherte Distribution. `baseline-build.log` |
| `:interlis-compiler:test --tests '*CollectionTypeContractTest' --tests '*EnumerationConstantContractTest' --tests '*AttributePathRestrictionContractTest'` am Ausgang | Exit 1, 9 Fälle, 4 fachliche Fehlschläge, 0 Skips. Die Collection- und OTHERS-Positivfälle werden abgelehnt. Der optionale Zielpfad wird akzeptiert und seine SDK-Zuweisung ergibt `ALLOWED`. `red.log`, `red-xml/` |
| `:interlis-compiler:test :interlis-model:test :interlis-projection:test :interlis-validation:test --tests '*ConstraintRuleTest' --tests '*LocalValueRuleTest' --tests '*FunctionBindingTest' :interlis-compiler-cli:test :interlis-compiler-cli:installDist :interlis-validator-cli:installDist` | Exit 0. Compiler 988, Modell 26, Projektion 34, Validator 23, Compiler-CLI 167. Insgesamt **1’238** Fälle, 0 Fehler, Fehlschläge und Skips. `final-modules.log`, native XML-Berichte in den Modul-Builds. |
| `sh build/k4b/p5.sh baseline` und `sh build/k4b/p5.sh candidate` | Exit 1 und 0. Vorgänger 7/8, Kandidat 8/8, je 0 übersprungen oder abgebrochen. Unveränderte Auditklasse mit separat extrahierten Eingaben und jeweils eigener Distribution. `p5-baseline.log`, `p5-candidate.log` |
| `python3 -B build/k4b/data.py` | Exit 0. Vier XTF-Paare aus den Auditmodellen `spez-erben` und `spez-bag-erben`. Die XTF-Auditwerte für `Holder` wurden auf `Kid` übertragen und auf ein bzw. zwei Elemente zugeschnitten. Alle acht Prozesse erreichen die abgeschlossene Validierung mit genau einem Objekt. Je zwei Elemente ergeben Exit 0 und keine Verstösse. Je ein Element ergibt Exit 1 und `CARDINALITY_VIOLATION [1,2,4]` an `Kid.items`. `data.log`, `data/` |
| `sh build/k4b/audit-cases.sh` | Treiber-Exit 0. Die ausgewählten Originalmodelle lesen die SDK-Zustände für beide Produktstände. ili2c 5.6.8 lehnt die vier gültigen Kardinalitätsauslassungen mit Exit 1 ab. In 2.4 publiziert `element-pflichtdomaene` die optionale `LIST[0..3]` mit dem obligatorischen Elementtyp `Sample.Needed → TEXT*8`. Die OTHERS-Positiva liefern `RESOLVED` mit dem Typ `Sample.Palette`, die drei Negativa `ERROR` mit `ILI-SEM-0005` am jeweiligen Literal. `audit-cases.log` |
| `python3 -B build/k4b/translation.py` | Treiber-Exit 0. Sechs Compiler-CLI-Prozesse. `warm.OTHERS → chaud.OTHERS` ergibt in beiden Editionen Exit 0. Der Wechsel zu `froid.OTHERS` oder zur Wurzel ergibt je Exit 1 und `SOURCE_ERRORS`. `translation.log` |
| `packageTest --tests '*DistributionChecks.compilerDistribution' --tests '*DistributionChecks.sdkDistribution'` | Erster Aufruf Exit 1 beim Loopback-HTTP-Schritt der SDK-Probe. Wiederholung mit `JAVA_OPTS=-Duser.home=<absoluter Pfad zu build/k4b/package-home>` ergibt Exit 0, 2/2 Fälle, 0 Skips. Der CLI-Cache liegt im isolierten Versuchspfad. `package-tests.log`, `package-first-xml/`, `package-tests-retry.log` |

Die native Validatorprobe akzeptiert ein konkretes Enumblatt und den Pfad auf
ein obligatorisches Attribut. Die Gegenprobe meldet `ENUM_VALUE_NOT_ALLOWED`
für den Datenwert `OTHERS` und `MODEL_VALUE_NOT_ALLOWED` für den Pfad auf das
optionale Attribut. Der Regelplan meldet den OTHERS-Ausdruck ausdrücklich als
`UNSUPPORTED_EXPRESSION`. Die vollständige Laufzeitauswertung solcher
Selektoren bleibt offen.

## Performanceguard B1, B2 und B6

`python3 -B build/k4b/measure.py 2.3 B1 B2 B6 B6typed` und derselbe
Aufruf für 2.4 liefen je mit Exit 0. Der Projektbenchmark verwendet den
Darwin-`wait4`-Timer, getrennte frische Prozesse, dieselbe JVM und
identische lokale Eingaben pro Fall. Die drei Launcher rotierten über
drei Vorläufe und zehn Messprozesse je Fall. Alle 312 Prozesse erreichten
Exit 0 mit null HTTP-Anfragen. Über die 60 Sekunden vor dem Start
betrug der CPU-Leerlauf **61,374 %** für 2.3 und **60,096 %** für 2.4.
Die Messreihen sind informativ. Rohdaten, Einzelprotokolle und
Hoststichproben liegen in `build/k4b/runs-2.3/`, `build/k4b/runs-2.4/`
und `build/k4b/host-*.tsv`.

| Edition | Fall | Launcher | Median s | Min–Max s | p90 s | CPU-Median s | Peak-RSS MiB |
|---|---|---|---:|---:|---:|---:|---:|
| 2.3 | B1 | Vorgänger | 0,269 | 0,240–0,282 | 0,279 | 0,548 | 104,9 |
| 2.3 | B1 | Kandidat | 0,268 | 0,247–0,282 | 0,275 | 0,545 | 104,6 |
| 2.3 | B1 | ili2c | 0,119 | 0,115–0,125 | 0,121 | 0,222 | 56,7 |
| 2.3 | B2 | Vorgänger | 0,312 | 0,302–0,334 | 0,327 | 0,634 | 111,8 |
| 2.3 | B2 | Kandidat | 0,314 | 0,285–0,333 | 0,323 | 0,636 | 112,2 |
| 2.3 | B2 | ili2c | 0,122 | 0,120–0,141 | 0,137 | 0,233 | 57,9 |
| 2.3 | B6 | Vorgänger | 0,404 | 0,357–0,436 | 0,430 | 0,970 | 136,6 |
| 2.3 | B6 | Kandidat | 0,410 | 0,389–0,421 | 0,420 | 1,049 | 137,1 |
| 2.3 | B6 | ili2c | 0,930 | 0,884–0,987 | 0,958 | 2,247 | 204,4 |
| 2.3 | B6typed | Vorgänger | 0,458 | 0,405–0,473 | 0,466 | 1,174 | 138,3 |
| 2.3 | B6typed | Kandidat | 0,463 | 0,414–0,475 | 0,474 | 1,172 | 137,3 |
| 2.3 | B6typed | ili2c | 0,952 | 0,890–1,127 | 1,010 | 2,372 | 213,2 |
| 2.4 | B1 | Vorgänger | 0,265 | 0,242–0,303 | 0,297 | 0,536 | 106,3 |
| 2.4 | B1 | Kandidat | 0,272 | 0,259–0,321 | 0,283 | 0,555 | 104,8 |
| 2.4 | B1 | ili2c | 0,118 | 0,112–0,123 | 0,122 | 0,223 | 56,8 |
| 2.4 | B2 | Vorgänger | 0,309 | 0,285–0,342 | 0,317 | 0,628 | 112,8 |
| 2.4 | B2 | Kandidat | 0,313 | 0,293–0,335 | 0,328 | 0,647 | 112,7 |
| 2.4 | B2 | ili2c | 0,126 | 0,120–0,129 | 0,128 | 0,238 | 57,6 |
| 2.4 | B6 | Vorgänger | 0,424 | 0,368–0,463 | 0,460 | 1,051 | 137,9 |
| 2.4 | B6 | Kandidat | 0,417 | 0,376–0,437 | 0,425 | 1,037 | 136,8 |
| 2.4 | B6 | ili2c | 0,945 | 0,863–0,964 | 0,958 | 2,306 | 218,0 |
| 2.4 | B6typed | Vorgänger | 0,459 | 0,440–0,482 | 0,480 | 1,177 | 140,0 |
| 2.4 | B6typed | Kandidat | 0,439 | 0,392–0,468 | 0,458 | 1,081 | 139,2 |
| 2.4 | B6typed | ili2c | 0,974 | 0,942–1,068 | 1,005 | 2,374 | 214,5 |

| Edition | Fall | Kandidat / Vorgänger | Kandidat / ili2c |
|---|---|---:|---:|
| 2.3 | B1 | 0,999 | 2,260 |
| 2.3 | B2 | 1,006 | 2,567 |
| 2.3 | B6 | 1,015 | 0,441 |
| 2.3 | B6typed | 1,012 | 0,487 |
| 2.4 | B1 | 1,028 | 2,307 |
| 2.4 | B2 | 1,012 | 2,485 |
| 2.4 | B6 | 0,984 | 0,441 |
| 2.4 | B6typed | 0,958 | 0,451 |

In der 2.3-B6-Wiederholung mit `K0_RUN_SUFFIX=-b6-repeat python3 -B
build/k4b/measure.py 2.3 B6` waren alle 114 Eingabedateien
bytegleich. Die 39 Prozesse lieferten Exit 0 mit null HTTP-Anfragen.
Bei 63,698 % CPU-Leerlauf vor dem Start lagen die Wall-Clock-Mediane
bei 0,397 s für beide Produktstände. Der CPU-Median ging von 0,969 auf
0,926 s. Die höhere CPU-Zeit aus der ersten Reihe reproduzierte sich
damit nicht. Peak-RSS lag bei 136,0 bzw. 138,4 MiB. ili2c erreichte
0,906 s Wall-Clock, 2,238 s CPU und 217,7 MiB Peak-RSS.
`measure-2.3-b6-repeat.log` enthält auch Min, Max und p90.

`python3 -B build/k4b/verify-perf.py` lieferte nach Anpassung des
Auswertungstreibers für B1 ohne `resolution`-Objekt Exit 0.
SDK und ili2c stimmen bei Modellen und Importkanten überein.
B1 enthält nur `Root@1`. B2, B6 und B6typed enthalten `Base@1`,
`Branch@1`, `Leaf@1` und `Root@1` mit vier identischen Importkanten.
In B6typed bindet `Base.T.C.a` im SDK beider Produktstände und im
ili2c-IMD16 an `Base.D` mit Textlänge 5. Beide Produktstände wählen
dieselben Versions- und Digestwerte. Die JDI-Zählung stimmt je Fall
und Edition überein. B1 hat einen Vollparse und eine Resolvervorbereitung.
B2 hat vier Vollparses, drei Header-Scans, sechs Resolvervorbereitungen
und einen Repository-Closure-Aufruf. B6 und B6typed haben je 113
Header-Scans bei gleichen übrigen Zählwerten. `verify-perf-retry.log`,
`benchmark-inputs.sha256` und `distributions.sha256` sichern die Belege.

Die Ausgangslücke zu ili2c bleibt bei B1 und B2 sichtbar. Die formale
Abnahme gegen das Ziel ≤ 1,10 bleibt für K13 offen.

## Unabhängiger Review und Verifikation

Der unabhängige Review ergab **PASS**. Die Verifikation hat die
Einzelentscheide am Kandidatendiff, den Bindern und den öffentlichen
SDK- und Validatorergebnissen nachvollzogen. Die Fallzahlen und Ausgänge
der JVM- und Paketprüfungen sind in den nativen XML-Berichten bestätigt.
Die neun zusätzlichen
SDK-Graphabfragen in `build/k4b/verify/p5-graphs.log` belegen die P2- und
P3-Kontrollen mit Ziel `Target`, Restriktion `Child`, erhaltenem
BOOLEAN-Typ, gültigem kleingeschriebenem Enumwert und den zugehörigen
Quellfehlern. Diese P2-/P3-Fälle stammen aus den P5-Eingaben.
`audit-cases.log` belegt die Originalmodelle aus C4.5.

Die sechs Beobachtungen des Reviews wurden einzeln geprüft. Der Aufruf
`python3 -B build/k4b/verify/probe.py` prüft nach Übersetzung von
`ReviewProbe.java` mit Java 25 gegen `build/k4b/candidate/lib/*`
26 SDK-Ergebnisse, 26 CLI-Ausgänge, 18 ili2c-Referenzläufe und vier
Validatorläufe. Der Treiber endet mit Exit 0. Modelle, XTF-Dateien,
Einzelausgänge und `probe.log` liegen unter `build/k4b/verify/`.

| Reviewbeobachtung | Ergebnis der Verifikation |
|---|---|
| **1. OTHERS am Blatt (C4.5-04)** | In 2.3 und 2.4 verlangt `ExpressionBindings.openEnumLevel` eine bereits vorhandene offene Teilaufzählung. `#moon.OTHERS` am Blatt ergibt im Vergleich und im konkret typisierten Argument `SOURCE_ERRORS/ILI-SEM-0005`. `#warm.OTHERS` am offenen Knoten und `#moon.OTHERS` nach der Verfeinerung zu `moon(bright)` ergeben in den jeweiligen Vergleichen `RESOLVED`. ili2c 5.6.8 weist alle drei Vergleiche ab, akzeptiert aber beide Argumente. Die Handbücher nennen in 2.3 §2.8.2 S. 40 und 2.4 §3.8.2 S. 50 sowohl spätere Teilaufzählungen unter Basisblättern als auch OTHERS für Erweiterungswerte. Ob der Selektor bereits am Basisblatt zulässig ist, bleibt offen. Der Kandidat verlangt die vorhandene Ebene. Eine weitergehende Auslegung würde `#moon.OTHERS` schon im Basistyp binden. |
| **2. Pflichtdomäne als Formalrestriktion (C2-04)** | `TypeBindings` übernimmt die Pflicht der Domäne `Required = MANDATORY TEXT*7` an Restriktionsposition 0. Das Formal selbst bleibt optional. `FunctionBindings` weist das optionale Ziel mit `FUNCTION_ATTRIBUTE` am Argument `>>label` ab. Mit obligatorischem Ziel oder optionaler Formalrestriktion `TEXT*7` entsteht in beiden Editionen ein Schema. |
| **3. Ausgelassene Grenze mit Inline-Enum-Override (C4.3-05, C4.5-03)** | Beide `TypeBindings`-Zweige greifen auf dieselbe Basiskante zu. Die SDK-Probe publiziert in 2.4 für LIST und BAG jeweils `1..3`, den verknüpften Basiselementtyp und die Reihenfolge `sun, sun.pale, sun.dark, moon`. ili2c setzt die ausgelassene Grenze auf `0..*` und lehnt beide Modelle ab. |
| **4. BAG → LIST bei ausgelassener Grenze (C4.3-05)** | In 2.3 und 2.4 publiziert das SDK `LIST[2..4]` der Struktur. Die Umkehrung LIST → BAG erbt im Teilgraphen zwar die Grenze, scheitert aber in `TypeCompatibility.extend` mit `collection-kind-differs`. Das entspricht 2.3 §2.6.4 S. 33 und 2.4 §3.6.4 S. 42. ili2c lehnt BAG → LIST mit ausgelassener Grenze wegen `0..*` ab. |
| **5. Ordnungsvergleich mit OTHERS (C4.5-04)** | Bei `ORDERED` bindet der Compiler `shade > #OTHERS` in beiden Editionen. Ohne `ORDERED` liefert die Vergleichsprüfung `SOURCE_ERRORS`. Die Handbücher beschränken Ordnungsvergleiche auf geordnete Aufzählungen (2.3 §2.13 S. 62 und 2.4 §3.13 S. 81), geben dem Selektor aber keine explizite Position für diesen Vergleich. Die Alternativen sind eine definierte Vergleichssemantik für die Erweiterungswerte oder ein Ausschluss des Selektors aus Ordnungsvergleichen. Die Bindung bleibt wie geprüft. `ExpressionCompiler` weist die Regel als `UNSUPPORTED_EXPRESSION` aus. Die XTF-Probe erreicht mit einem geprüften Objekt Exit 5 und null Verstösse. Die konkrete Kontrolle `shade > #warm.red` mit dem Wert `moon` ergibt Exit 0 ohne ungeprüfte Regel. ili2c weist den Selektor als unbekannten Enumwert ab. |
| **6. Umfang des Rotlaufs (R-C4.5-03, R-C4.5-04)** | Die XML-Berichte bestätigen 2 + 2 + 5 Methoden am Ausgang und 3 + 2 + 6 im Kandidaten für Collection-, Attributpfad- und Enumtests. Hinzu kamen die Wiederverwendungsprobe und die Duplikatkontrolle. Der Ausgangsbeleg für die falsche Duplikatdiagnose steht im separaten P5-Lauf mit 7/8. Die gepinnte P5-Klasse erreicht am Kandidaten 8/8. |

Die Performance-Rohdaten bestätigen die Rotation, drei Vorläufe und zehn
Messprozesse pro Fall und Launcher sowie Exit 0 bei null HTTP-Anfragen
für alle 351 Prozesse einschliesslich Wiederholung. Die SHA-256-Werte der
vorhandenen Benchmark-Eingaben und die 114 bytegleichen B6-Dateien der
Wiederholung wurden geprüft.

## Abgrenzung

Die Signaturzuweisung mit OTHERS ist in der Normabdeckung C4.7 zugeordnet.
`C4.5-07/-08/-09` betreffen öffentliche Quellbereiche und Navigation.
`R-C4.5-01` bleibt die dokumentierte XTF-Grenze zum leeren Wrapper.
`C4.2-05` und `C4.6-01` betreffen äussere Pflichtigkeit und
Plausibilitätsgrenzen und liegen ausserhalb K4b. Die Prüfungen der
Datenwerte liegen beim Validator.

SDK, JVM und die beiden XTF-Editionen sind in diesem Kandidaten geprüft.
Portable Laufzeiten und die vollständige Freigabematrix bleiben offen.
Der geprüfte Kandidat erfüllt die Abnahmepflichten von K4b. Für die
Verifikation wurde ausschliesslich dieser Bericht ergänzt.

ACCEPT

## Runner-Abnahme

Unabhängig geprüft: `1c252cba0957bcc0ecdc2090e5afc4317e08a102`. OpenCode: PASS. Angeforderte Modelle erfolgreicher CLI-Aufrufe: gpt-6.2-sol (xhigh), deepseek/deepseek-flash (Provider-Standard), gpt-6.2-sol (high)
