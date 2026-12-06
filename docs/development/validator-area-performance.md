# Validator-Performance für AREA

## P4.0 – Ausgangslage

B ist `a613a045ca8bbfecf18b5f8e7b243685e2cbcb1e` auf
`origin/codex/validator-performance-baseline`. Der P4-Arbeitsbranch
`codex/validator-performance-area` beginnt an derselben Revision. B wird im
separaten, unveränderten Worktree `build/validator-benchmark/worktrees/p4-b`
gebaut. Gegenüber dem vermessenen P3-Stand enthält B auch die
TeaVM-Korrektur. Die [P3-Abnahmeentscheidung](validator-local-performance.md#p3-abnahmeentscheidung-vom-1-dezember-2026)
gilt für die dort ausgewiesene Messung. Für B/C gelten die P4-Gates.
[P3-Integration](https://github.com/edigonzales/interlis-java/pull/47)

Temurin 25.0.5+8 LTS, der Gradle-Wrapper und Node 24.22.0 werden für die
Baseline-Prüfungen verwendet. `./gradlew check packageTest :interlis-validator-cli:installDist`
bestand auf B mit 2’041 JVM- und sechs Pakettests ohne Fehler oder Skips.
Die Benchmarks laufen auf Apple M5, macOS 27.0.1 (26A434), am Netz mit `-Xms256m -Xmx2g
-XX:+UseG1GC`, frischen Prozessen und Stores. Rohdaten liegen im lokalen
`build/validator-benchmark/p4`. Vorgehen und öffentliche Geometrieverträge
stehen in der [Testanleitung](testing.md), der [SDK-Anleitung](../usage/sdk.md#optionale-geometrieoperationen)
und den [Normentscheidungen](../contracts/norm-decisions.md#gemeinsame-kanten-nativer-area-transfers).

### Quellenstudium

ilivalidator 1.15.1 (`97d726a343d20eeb12c42f944156f68e8c168a04`)
reicht die Transferereignisse an den iox-ili-Validator weiter. Der
Build bindet iox-ili 1.24.6 (`31163d966981731ca7e82d9f80a10156bba34d7b`),
dieselbe JAR-Version liegt im eingefrorenen P3-Referenzrelease.
[Ereignispfad](https://github.com/claeis/ilivalidator/blob/97d726a343d20eeb12c42f944156f68e8c168a04/src/org/interlis2/validator/Validator.java#L504-L539) ·
[Abhängigkeit](https://github.com/claeis/ilivalidator/blob/97d726a343d20eeb12c42f944156f68e8c168a04/build.gradle#L27)

- Lokale Topologie und native AREA. `validateSurfaceTopology` ruft
  `ItfSurfaceLinetable2Polygon.validatePolygon` auf und verwendet bei Bedarf
  eine weitere Kurvenpolygon-Darstellung. Der lokale Noder filtert Polylinien
  und Segmente räumlich. Der moderne AREA-Pfad sammelt gültige Polygone je
  Attribut und prüft sie gemeinsam. Lokale Topologiefehler können die globale
  Referenzprüfung des Attributs unterdrücken. Auf B müssen unabhängige Befunde
  auch bei einer beschädigten Teilpopulation erhalten bleiben.
  [Attributprüfung](https://github.com/claeis/iox-ili/blob/31163d966981731ca7e82d9f80a10156bba34d7b/src/main/java/ch/interlis/iox_j/validator/Validator.java#L4619-L4660) ·
  [Lokaler Noder](https://github.com/claeis/iox-ili/blob/31163d966981731ca7e82d9f80a10156bba34d7b/jtsext/src/main/java/ch/interlis/iom_j/itf/impl/jtsext/noding/CompoundCurveNoder.java#L80-L172)
- Gemeinsame Ränder und Toleranz. `AreaValidator` erfasst Kanten und ihre
  Richtungen in Maps, merkt gültige Randteile und sucht Kandidaten über
  `STRtree`. Die Behandlung tolerierter Bogenkontakte nutzt die beiden
  Schnittpunkte und die Lage der gemeinsamen Stützpunkte. Eine Kante kann
  algorithmisch vorbereitet werden. Ob sie transferidentisch ist und ob
  eine Linse zulässig ist, entscheiden auf B weiterhin die eigenen exakten
  INTERLIS-Prädikate und die übertragene Provenienz.
  [Randklassifikation](https://github.com/claeis/iox-ili/blob/31163d966981731ca7e82d9f80a10156bba34d7b/jtsext/src/main/java/ch/interlis/iom_j/itf/impl/jtsext/noding/AreaValidator.java#L566-L650) ·
  [Toleranz](https://github.com/claeis/iox-ili/blob/31163d966981731ca7e82d9f80a10156bba34d7b/jtsext/src/main/java/ch/interlis/iom_j/itf/impl/jtsext/noding/AreaValidator.java#L801-L841)
- Populationsregeln und Lücken. `evaluateAreArea1` selektiert Halter im
  aktuellen Basket, extrahiert Flächen und bildet einen Polygonpool mit der
  grössten wirksamen Toleranz. `createGapExceptions` verfolgt freie Kanten
  über ausgehende Knoten und entscheidet per Kurvenorientierung über begrenzte
  Lücken. Die Wiederverwendung des Randzustands ist übertragbar. Gruppierung,
  Vollständigkeit und Inselprovenienz folgen den B-Verträgen.
  [Populationsprüfung](https://github.com/claeis/iox-ili/blob/31163d966981731ca7e82d9f80a10156bba34d7b/src/main/java/ch/interlis/iox_j/validator/Validator.java#L2694-L2769) ·
  [Lückenverfolgung](https://github.com/claeis/iox-ili/blob/31163d966981731ca7e82d9f80a10156bba34d7b/jtsext/src/main/java/ch/interlis/iom_j/itf/impl/jtsext/noding/AreaValidator.java#L323-L373)

Die neueste veröffentlichte LocationTech-JTS-Version ist 1.20.0
(`6e95fe82feb986a7aa657f4ffa406d8c290af509`), zugleich die Projektversion.
Der zusätzlich geprüfte Upstream-Stand ist
`90f031cda5a99172b5fc003a8ee3dd1f0b9942c0`.
[Release](https://github.com/locationtech/jts/releases/tag/1.20.0) ·
[Upstream](https://github.com/locationtech/jts/commit/90f031cda5a99172b5fc003a8ee3dd1f0b9942c0)

- `CoverageValidator` wählt Nachbarn über einen Flächenindex aus.
  `CoveragePolygonValidator` markiert identische gerichtete Kanten,
  durchsucht verbleibende Kandidaten mit Monotone Chains und begrenzt
  Punktabfragen durch Abschnittsenveloppen. Auf B gibt es bereits einen
  Flächenindex. Übertragbar sind die Filterung eine Ebene tiefer und die
  Wiederverwendung eines vorbereiteten Randes. Die lineare XY-Kantenmarkierung
  kann die INTERLIS-Identität von Bogenparameter, Z und ursprünglicher
  Teilung nicht belegen.
  [Flächenindex](https://github.com/locationtech/jts/blob/6e95fe82feb986a7aa657f4ffa406d8c290af509/modules/core/src/main/java/org/locationtech/jts/coverage/CoverageValidator.java#L139-L163) ·
  [Randabgleich und Kandidaten](https://github.com/locationtech/jts/blob/6e95fe82feb986a7aa657f4ffa406d8c290af509/modules/core/src/main/java/org/locationtech/jts/coverage/CoveragePolygonValidator.java#L156-L214)
- `MCIndexNoder` und `MCIndexSegmentSetMutualIntersector` gruppieren lineare
  Segmente zu Ketten, indizieren deren Enveloppen und verfeinern überlappende
  Ketten zu Segmentpaaren. Der gegenseitige Vergleich behält den Index der
  Basisseite. Die Wiederverwendung eignet sich für B. Die Kettenendpunkte
  begrenzen einen Bogen nur, wenn auch seine inneren Achsenextrema erfasst
  sind. B verwendet konservative Segmentenveloppen und kann diese vereinigen,
  ohne Kreisbögen zu teilen oder einen zweiten Noder einzuführen.
  [Noder](https://github.com/locationtech/jts/blob/6e95fe82feb986a7aa657f4ffa406d8c290af509/modules/core/src/main/java/org/locationtech/jts/noding/MCIndexNoder.java#L84-L126) ·
  [Wiederverwendete Basisseite](https://github.com/locationtech/jts/blob/6e95fe82feb986a7aa657f4ffa406d8c290af509/modules/core/src/main/java/org/locationtech/jts/noding/MCIndexSegmentSetMutualIntersector.java#L86-L156)
- `PolygonTopologyAnalyzer`, `IndexedNestedPolygonTester` und
  `IndexedNestedHoleTester` entscheiden nach der Schnittprüfung über
  Verschachtelung. Enveloppen liefern notwendige Einschlussbedingungen.
  Ein eindeutiger Schalenpunkt genügt bei kontaktfreier Lage, ein Randpunkt
  erfordert weitere Evidenz. Diese Invariante gilt auch für zusammenhängende
  gemischte Ränder, wenn sämtliche Randkontakte zertifiziert ausgeschlossen
  sind und beide Richtungen sowie alle relevanten Löcher berücksichtigt
  werden. Bei einer Verletzung bleibt die bisherige Zeugenauswahl erforderlich.
  [Topologie](https://github.com/locationtech/jts/blob/6e95fe82feb986a7aa657f4ffa406d8c290af509/modules/core/src/main/java/org/locationtech/jts/operation/valid/PolygonTopologyAnalyzer.java#L47-L114) ·
  [Schalen](https://github.com/locationtech/jts/blob/6e95fe82feb986a7aa657f4ffa406d8c290af509/modules/core/src/main/java/org/locationtech/jts/operation/valid/IndexedNestedPolygonTester.java#L84-L181) ·
  [Löcher](https://github.com/locationtech/jts/blob/6e95fe82feb986a7aa657f4ffa406d8c290af509/modules/core/src/main/java/org/locationtech/jts/operation/valid/IndexedNestedHoleTester.java#L62-L94)
- `IndexedPointInAreaLocator` baut den Y-Intervallindex bei der ersten
  Anfrage und gibt Kandidaten an den Strahlzähler weiter. Der aktuelle
  Upstream verwendet diesen Locator auch zur Schalenprüfung bei vielen
  Löchern. B besitzt bereits `PreparedRing` für exakte Punktabfragen.
  Wiederholte Gap-Abfragen können dieselbe Vorbereitung nutzen, sofern
  Kandidatenreihenfolge und numerische Unentscheidbarkeit erhalten bleiben.
  JTS `CoverageGapFinder` sucht schmale Lücken in einer linearen Union.
  Upstream beschleunigt den Breitenentscheid. INTERLIS braucht sämtliche
  begrenzten Lücken und ihre Teilnehmer, weshalb die Union und das
  Breitenkriterium hier ausscheiden.
  [Punktindex](https://github.com/locationtech/jts/blob/6e95fe82feb986a7aa657f4ffa406d8c290af509/modules/core/src/main/java/org/locationtech/jts/algorithm/locate/IndexedPointInAreaLocator.java#L78-L155) ·
  [Upstream-Schalenprüfung](https://github.com/locationtech/jts/blob/90f031cda5a99172b5fc003a8ee3dd1f0b9942c0/modules/core/src/main/java/org/locationtech/jts/operation/valid/IsValidOp.java) ·
  [Upstream-Lückenbreite](https://github.com/locationtech/jts/blob/90f031cda5a99172b5fc003a8ee3dd1f0b9942c0/modules/core/src/main/java/org/locationtech/jts/coverage/CoverageGapFinder.java#L70-L103)

### Sicherheitsbedingungen auf B

`CurveCoverage.coverageOrigin` bestimmt den exakten gemeinsamen Ursprung
über die gesamte brauchbare Auswahl. Die spätere Aufbereitung verwendet ihn
vor der Projektion für Enveloppen und danach für Zeugenausgabe. Zwei
Source-Pässe sind die Ausgangslage. Für eine Zusammenlegung müsste ein
ursprungsunabhängiges Zwischenresultat denselben Informationsgehalt liefern,
ohne einen kompletten zweiten Bestand im Speicher zu halten. Lokale Checks
und Coverage können Ergebnisse nur bei identischem Modell-, Geometrie- und
Prüfkontext teilen. Die aktive Coverage hält über `provenance` Datenorte und
Typkontext getrennt von Rohpayloads.

Eine konservative Box enthält das Randbild einschliesslich aller erreichten
Achsenextrema. Bei Bogenextrema schliessen exakte Intervalle die tatsächliche
Koordinate ein. Die Rundung nach aussen erhält diesen Einschluss. Disjunkte
Boxen schliessen folglich Randkontakt aus. Ohne sichere Box bleibt der
exakte Prüffall. Bei sicheren kontaktfreien Rändern kann ein durchgehender
Weg das Innen- oder Aussen-Gebiet eines anderen einfachen Rings nur durch
dessen Rand verlassen. Das setzt gültige, einfache und vollständig
normalisierte Ränder voraus. Partielle und beschädigte Werte, Kontakte,
Linsen und unentscheidbare Prädikate brauchen die bisherigen Prüfungen.

Die Arbeitshypothesen für die folgenden Schritte sind durch B getrennt
prüfbar. Die gemeinsame Projektion braucht vor der Adaptierung einen
exakten Ursprung aus der ganzen Auswahl. Eine erneute Validierung lokaler
Werte im Coverage-Kontext bleibt erforderlich, solange der identische
Prüfzustand dort nur über zusätzliche Bestandsretention verfügbar wäre.
Wiederholte Randindexaufbauten und Enveloppen desselben vorbereiteten Rings
können dagegen innerhalb des aktiven Vergleichs entfallen. Sichere
Kontaktfreiheit erlaubt, redundante Ortsabfragen auf einem zusammenhängenden
Rand wegzulassen. Ein bereits entschiedener Verstoss verwendet weiterhin
die bisherige Zeugenauswahl. Die Orientierung eines identischen
normalisierten Rings ist wiederverwendbar. Neu verfolgte Gap-Loops erhalten
eine eigene Orientierung.

### Eingefrorene Messfälle

Die 23 P3-Dataset-Zellen wurden mit je vier Prozessen reproduziert.
Beide Reader-plus-Local-Fälle lieferten in je vier Prozessen 60’036
Objekte, 1’740’108 lokale Regelanwendungen und null Verletzungen. Die
Prüfsummen der historischen Manifeste stimmen mit P3 überein.
Die neuen Daten und Modelle liegen unter `build/validator-benchmark/p4/inputs`.
Die SHA-256 des Manifests `p4/inputs.sha256` ist
`225e9213846b4407ba0e0c161510045375e89123c01b1154fa3582684f5d41a8`.
Alle CLI-Zellen behalten das externe Prozesslimit von 300 s. Die Befehle
verwenden Offline-Modellauflösung und 16 Diagnosebeispiele.

| Fall | Backends | Objekte | Flächen | Ringe | Segmente | Bögen | Exit auf B |
| --- | --- | ---: | ---: | ---: | ---: | ---: | --- |
| Native AREA XTF 2.3 | Memory, MVStore | 1’315 | 1’315 | 1’350 | 119’443 | 14’937 | 0 |
| Native AREA/MULTIAREA XTF 2.4 | Memory, MVStore | 1’327 | 1’339 | 1’374 | 120’403 | 15’055 | 0 |
| SURFACE mit `areAreasWithoutGaps` XTF 2.4 | Memory, MVStore | 1’315 | 1’315 | 1’350 | 119’443 | 14’937 | 0 |
| FFF Aargau vollständig | MVStore, File-Pool | 19’123 | 9’561 | 10’748 | 499’655 | 1’303 | 5, vollständig verarbeitet |

Der Generator bildet vier getrennte Gruppen mit örtlich dichten,
unterschiedlich unterteilten gemeinsamen Rändern und 35 gefüllten Enklaven.
Die AREA-2.4-Lieferung enthält zusätzlich zwölf Objekte mit je zwei Flächen.
Bei den beiden Gap-Gegenproben fehlt dieselbe Innenfläche im Transfer bzw.
in der `WHERE`-Auswahl. Beide liefern eine Verletzung `SET_CONSTRAINT_FALSE`
mit einem strukturierten `GEOMETRY_GAP`-Beleg und erreichen das Dateiende.

Die vollständige FFF-Aargau-Lieferung stammt aus dem im vorhandenen
Vorbereitungsskript benannten Geodienste-Archiv. Der Originaltransfer und
die aufgelöste Modellclosure bleiben unverändert. Das Attribut
`Fruchtfolgeflaechen_LV95_V1.Geobasisdaten.Fruchtfolgeflaeche.Geometrie`
verwendet die Domäne `Gebietseinteilung` vom Typ `AREA`. Beide
Backends lesen 19’123 Objekte bis EOF und räumen ihren Store auf. Das
instrumentierte Profil belegt 9’561 lokale Topologieprüfungen sowie
16’257 AREA-Flächenpaare nach der Kandidatenauswahl. Der CLI-Report enthält
null Verletzungen. Offen ist ausschliesslich die Eindeutigkeit von
`ILI23:METAOBJECT.NameUnique` im verfügbaren Scope. Der vollständige
Baseline-Lauf benötigte 5,15 s auf MVStore und 5,71 s auf File-Pool.
Der frühe SDK-Probelauf lehnte diese offene Prüfung ab. Der endgültige
SDK-Replay prüft exakt diesen erwarteten Eintrag für beide Backends.
[Originallieferung](https://geodienste.ch/downloads/interlis/fruchtfolgeflaechen/AG/fruchtfolgeflaechen_AG_lv95.zip)

```sh
b="$PWD/build/validator-benchmark/worktrees/p4-b"
tools/benchmark-validator.sh baseline "$b" "$b" p4/reproduced-dataset p2-all
tools/benchmark-validator.sh singlepass "$b" "$b" p4/reproduced-singlepass 4
tools/benchmark-validator.sh baseline "$b" "$b" p4/reproduced-area area
sh tools/verification/validator-coverage.sh --p4 "$b" "$b" \
  "$PWD/build/validator-benchmark/p4/reproduced-sdk" \
  build/validator-benchmark/p4/reproduced-dataset/timing.tsv \
  build/validator-benchmark/p4/reproduced-area/timing.tsv
```

`p4-main` verwendet zwei ungewertete und 20 gewertete alternierende Paare
je Zelle. Die acht neuen CLI-Zellen ergänzen die historischen Zellen.
Die SDK-Auswertung prüft die 31 vollständigen Berichte je Lane ausserhalb
der Zeitmessung. Auf B lief der Replay über alle 31 Zellen vollständig.
Die zwei Singlepass-Zellen bleiben separat. Der automatische Matrixnachweis
für Peak-RSS braucht `R ≤ 1` und `U ≤ 1`. Bei `R ≤ 1 < U` meldet die
Matrix den offenen Nachweis und verlangt die gesonderte Prüfung von
Retention und Allokation gemäss P4.

### Arbeitsmengen und Profile auf B

JFR-Stichproben mit GC-Logs und instrumentiertes `jdk.MethodTiming` wurden
in getrennten JVMs aufgenommen. Die Zeit je Methode schliesst Unteraufrufe
ein. Als disjunkte Summanden wären diese Zeiten doppelt gezählt.
Die folgenden Zähler erfassen Aufrufe der bezeichneten Methoden und
unterscheiden lokale Topologie, Dataset-Cursor sowie Payload-GETs.
Die beiden `checkTopology`-Überladungen gehören zum selben lokalen Check.

| Fall auf MVStore | Lokale Checks | Geometrie-Cursor | Root-Payload-GETs | Adaptierungen | Coverage-Flächenpaare | Fragmentproben | Gap-Randaufbereitungen |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Geologie SO | 9’642 | 0 | 0 | 9’642 | 0 | 0 | 0 |
| Gebäude SO | 112’210 | 0 | 0 | 112’210 | 0 | 0 | 0 |
| Historischer Geometriefall | 1’004 | 6 | 4’015 | 2’008 | 1’054 | 246’761 | 0 |
| FFF Aargau vollständig | 9’561 | 2 | 38’244 | 19’122 | 16’257 | 3’387’206 | 0 |
| Native AREA 2.3 | 1’315 | 2 | 2’630 | 2’630 | 4’731 | 762’521 | 0 |
| Native AREA/MULTIAREA 2.4 | 1’327 | 4 | 2’654 | 2’654 | 4’755 | 764’441 | 0 |
| SURFACE mit WithoutGaps 2.4 | 1’315 | 2 | 3’945 | 2’630 | 4’731 | 762’521 | 1’350 |

Ein separater Worktree baut B mit einer temporären Zähldifferenz. Die
Hauptmessungen verwenden den unveränderten B-Build. Die direkten Proben
zählen je Operation Cursor-Öffnungen, gelieferte Eingaben und `Control.visit`.
Die getrennte Arbeitsmenge zählt konkrete Schleifen in Adaptierung, Aufbau
und Eignung der Indizes, Quellsegment und Treffer der Randkandidatensuche
sowie Fragment- und Punktabfrage. Die Summe unten enthält die
Segmentbesuche dieser disjunkten Schleifen. Exakte Schnittprädikate,
Fragmentproben und `Control.visit` stehen separat.

Die S4-Summe verwendet die folgenden Zähler aus der Zähldifferenz.

```text
adapt-segment
+ self-index-segment + boundary-index-segment
+ point-index-eligibility-segment + point-index-segment
+ self-query-segment + boundary-query-segment + self-candidate + boundary-candidate
+ containment-segment + separation-segment + point-location-segment
```

Bei den kontaktfreien Kämmen bleiben `boundary-candidate` und
`separation-segment` null. Jeder Zähler gehört zur angegebenen Schleife.

| Zähne je Kamm | Segmentbesuche gesamt | Segmentbesuche in Ortsabfragen | Entscheidende Ortsabfragen | Exakte Schnittprädikate | `Control.visit` |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 8 | 976 | 256 | 72 | 72 | 1’428 |
| 16 | 2’384 | 1’024 | 136 | 136 | 3’220 |
| 32 | 6’736 | 4’096 | 264 | 264 | 8’340 |
| 64 | 21’584 | 16’384 | 520 | 520 | 24’724 |
| 128 | 75’856 | 65’536 | 1’032 | 1’032 | 82’068 |

Bei 1, 4 und 16 echten Nachbarn baut B insgesamt 5, 17 und 65
Randkontaktindizes, einschliesslich der lokalen Lochprüfungen und Kontakte
zwischen Nachbarn. Der grosse Rand selbst wird in den einzelnen Vergleichen
erneut indiziert. Bei 16, 64 und 256 disjunkten Multi-Komponenten durchläuft
B 120, 2’016 und 32’640 Flächenpaare. Ihre gegenseitigen Randindizes liefern
null Segmentkandidaten. In der Lückenprobe besucht B für 16, 64 und 256
Inseln 4’096, 16’384 und 65’536 Segmente in der Zuordnung zur Lücke. Die
erneute Orientierung der ursprünglichen Ringe erfolgt 18-, 66- und 258-mal.

Die repräsentativen Direktfälle verwenden mindestens acht alternierende
B/C-Paare. Die Java-Probe läuft in frischen JVMs, konsumiert das Prüfergebnis
und kontrolliert Status, Eingabemenge, Findings und die erwarteten Gap-Teilnehmer.
`ThreadMXBean` liefert Allokationsbytes des ausführenden Threads. JFR liefert
Stichprobengewichte und getrennte Informationen für Heap, GC und Hotspots.
Weder Profilzeiten noch Profil-RSS ersetzen die ungefilterten Zeitmessungen.

| Direktfall | Grösse | Warmup-Operationen | Messoperationen | Pilotzeit auf B in s |
| --- | ---: | ---: | ---: | ---: |
| Streifen | 1’024 Segmente je Fläche | 360 | 720 | 1,28 |
| Kämme | 128 Zähne je Fläche | 240 | 360 | 1,02 |
| Gemischter Rand mit Nachbarn | 16 Nachbarn | 600 | 2’200 | 1,69 |
| Lokale Multi-Komponenten | 256 Flächen | 90 | 90 | 3,15 |
| Lücke und Inseln | 256 Inseln | 160 | 240 | 2,97 |

Für die direkten Zeitgates werden dieselben Parameter pro Lane verwendet.
Die numerischen Kontrollen verwenden die regulären JVM-Tests
`CurvePointLocationTest`, `CurveValidityTest`, `TransferGeometryAdapterTest`
und `GeometryExpressionIntegrationTest`. Die direkten Kamm- und Gap-Proben
prüfen zusätzlich exakte Zeugenkoordinaten und die erwarteten Gap-Teilnehmer.

Die Speicherprobe misst Aufnahme und Abschluss in einer eigenen JVM.
Eine zweite JVM misst den Live-Heap nach erzwungener GC an denselben
Phasengrenzen. Store-Bytes sind logisch belegte Bytes. Die lauflokalen
`PreparedRing`- und Indexzustände gehören der jeweiligen Paar- oder
Gap-Arbeit. Die Direktproben weisen Aufbauten und indizierte Segmente aus.

| Fall auf MVStore | Profil-Peak-RSS MiB | Threadallokation Aufnahme / Abschluss MiB | Heap-used nach Abschluss MiB | Heap-committed MiB | Live-Heap nach GC MiB | Storebytes nach Abschluss |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Geologie SO | 441,2 | 3’416,2 / 1,7 | 42,5 | 310 | 13,3 | 1’945’383 |
| Gebäude SO | 661,7 | 8’190,5 / 1,7 | 406,1 | 505 | 48,9 | 14’363’333 |
| Historischer Geometriefall | 537,1 | 561,7 / 655,3 | 156,1 | 258 | 17,9 | 6’094’122 |
| Native AREA 2.3 | 744,2 | 4’314,7 / 11’233,0 | 410,4 | 575 | 13,7 | 6’510’184 |
| Native AREA/MULTIAREA 2.4 | 723,9 | 4’296,3 / 11’121,6 | 413,3 | 592 | 13,8 | 6’563’850 |
| SURFACE mit WithoutGaps 2.4 | 695,8 | 4’271,6 / 12’699,6 | 194,2 | 567 | 14,0 | 6’510’223 |
| FFF Aargau vollständig | 930,9 | 3’322,8 / 4’589,0 | 478,2 | 621 | 62,4 | 43’983’495 |

Die Protokolle, Befehle und Zähldifferenz liegen unter
`build/validator-benchmark/p4`. Die unabhängige Prüfung verwendet die
installierte OpenCode-Desktop-CLI 2.3.0 mit `deepseek/deepseek-flash`.
Das Read-only-Review akzeptierte P4.0 nach eigenen Gegenproben. Die
Präzisierungen aus dem Review stehen in den jeweiligen Abschnitten.
Review-Ereignisse und Modellbestätigung liegen im Unterverzeichnis `review`.

## P4.1 – Wiederverwendung und räumliche Kandidaten

Ein `PreparedRing` hält die konservative Ringbox und die Segmentboxen
des normalisierten Rands. Randkontakt und indizierte Ortsabfrage nutzen
denselben bedarfsweise gebauten `STRtree`. Die Einfügereihenfolge und die
JTS-Trefferreihenfolge für Randkontakt entsprechen B. Bei Ortsabfragen
auf gemischten Ringen sortiert die Engine die Treffer wie auf B nach der
ursprünglichen Ringposition. So bleibt ein frühes unentscheidbares
Bogenprädikat vor einem späteren Randtreffer sichtbar. Nicht endlich
projizierbare Boxen führen zurück zur vollständigen Kandidatenprüfung.
Die Vorbereitung veröffentlicht erst vollständig gebaute Boxen und
Indizes. Eine abgebrochene Probe kann denselben Ring erneut vorbereiten.

Bei disjunkten Ringboxen entfällt der Randkontakt. Die Einschlussprüfung
läuft im bisherigen Fachpfad weiter, auch für ein Loch ausserhalb seiner
Schale. Die lokale Lochprüfung teilt dieselbe vorbereitete Schale über
ihre Nachbarlöcher. Die Dataset-Coverage hält den aktiven ersten
Flächenlocator über seine Nachbarn. Der Locator des jeweils anderen
Paarelements wird nach dem Vergleich freigegeben. Die lokale Prüfung
eines Multi-Werts hält ihre Locator- und Indexzustände bis zum Ende der
aktuellen Multi-Prüfung.

Für lokale Multi-Komponenten prüft eine räumliche Auswahl die bereits
normalisierten, gültigen Komponenten in der bisherigen Paarreihenfolge.
Die Komponentenbox umfasst sämtliche Ringe. Bei exakten Geraden
beweist eine disjunkte Box auch, dass die Ortsabfrage weder einen
Einschluss noch ein unentscheidbares Prädikat liefern kann. Bei
Bögen genügt für diesen Ausschluss nur eine disjunkte Y-Projektion.
Ein horizontal getrennter Bogen kann bei überlappenden Y-Bereichen einen
fast tangentialen, numerisch unentscheidbaren Strahl erzeugen. Die
Gegenprobe hält diesen B-Status fest. Für fehlgeschlagene lokale Prüfungen
und nicht indexierbare Komponenten bleibt die vollständige Paarfolge
erhalten. Die Gegenprobe mit einem entwichenen Loch prüft dabei auch die
Reihenfolge und die exakten Zeugen der unabhängigen Kreuzungen.

Der Origin-Pass braucht die exakten Ordinaten der gesamten ausgewählten
Population vor der Projektion. B und C lesen die Auswahl einmal für den
Ursprung und einmal zur Adaptierung und Normalisierung. Der lokal geprüfte
Zustand entsteht in einem anderen Lebenszyklus und teilweise mit anderen
Randregeln. Eine zweite lokale Validierung im Coverage-Kontext erhält die
Auswahl brauchbarer Komponenten ohne zusätzliche Retention der
Rohwerte. Zwei Aufbereitungen über diese Kontextgrenze bleiben deshalb
zulässig. Innerhalb des aktiven Vergleichs teilen Indizes nur Boxen aus
demselben normalisierten Ring und derselben Projektion. Typ, Sprachfassung,
Toleranz, transferierte Randidentität und Provenienz bleiben in den
jeweiligen exakten Prädikaten. Der öffentliche SDK-Vertrag bleibt 0.15.

### Tests und gezielte Laufzeitkontrolle

Der saubere Messworktree verwendet den Produkt- und Teststand
`4983163e33f86fb141efc84ea04ffb91577fa35c`. `:interlis-validation-jts:test`
bestand mit 89 Tests und `:interlis-validator-cli:test --tests '*GeometryTest'`
mit 13 Tests. Der Validator-Launcher wurde mit `:interlis-validator-cli:installDist`
gebaut. Die CLI-Geometrietests enthalten die native 2D- und 3D-Randidentität
für beide Transferfassungen sowie die Radius- und Bogenfälle.

32 vollständige CLI-Läufe der acht AREA-Zellen, vier Läufe zum historischen
Geometriefall und zwölf Läufe mit beschädigten Eingaben lieferten die
erwarteten Ergebnisse. Die paarweisen CLI-Berichte stimmen einschliesslich
Diagnosereihenfolge, Datenorten und Zeugen überein. Das gilt auch für den
vollständigen FFF-Lauf mit dem erwarteten offenen Metadaten-Scope.
Die vollständigen SDK-Berichte stimmen in allen elf gezielten Zellen
überein. Das umfasst die acht neuen AREA-Zellen sowie den historischen
Geometriefall auf allen drei Backends.

Die gezielten Zeitproben enthalten sechs oder acht alternierende
Prozesspaare je zusammenhängender Messreihe und verwenden die eingefrorenen
Eingaben. Die separaten ersten zwei Paare unter `area-probe` und
`geometry-probe` bleiben als Funktions- und Orientierungsläufe erhalten.
Die nativen AREA-2.3- und AREA-2.4-Zellen auf Memory und MVStore sowie die
FFF-File-Pool-Zelle wurden in diesen Probeläufen mit je zwei Paaren
vollständig geprüft. Für sie wird hier kein Intervall angegeben.
Ein Intervall, das 1 einschliesst, lässt den Vergleich offen. Die
verbindliche Auswertung erfolgt in der vollständigen P4.4-Matrix.

| CLI-Zelle | Paare | Zeitquotient C/B [95-%-Intervall] | Peak-RSS-Quotient C/B [95-%-Intervall] |
| --- | ---: | ---: | ---: |
| WithoutGaps 2.4 / Memory | 6 | 0,960 [0,929–0,992] | 0,980 [0,923–1,040] |
| WithoutGaps 2.4 / MVStore | 6 | 0,997 [0,958–1,037] | 1,045 [0,945–1,157] |
| Geometriefall / Memory | 6 | 0,996 [0,949–1,045] | 0,977 [0,873–1,093] |
| Geologie SO / MVStore | 8 | 0,959 [0,928–0,991] | 1,067 [0,993–1,147] |
| Gebäude SO / MVStore | 8 | 0,988 [0,970–1,007] | 1,008 [0,967–1,051] |
| FFF vollständig / MVStore | 6 | 0,937 [0,907–0,969] | 0,963 [0,837–1,108] |

| Direktfall | Zeitquotient C/B [95-%-Intervall] | Threadallokationsquotient C/B [95-%-Intervall] |
| --- | ---: | ---: |
| Gemischter Rand mit 16 Nachbarn | 0,942 [0,902–0,983] | 0,900 [0,899–0,900] |
| 256 disjunkte lokale Multi-Komponenten | 0,026 [0,025–0,027] | 0,030 [0,030–0,030] |
| Kontaktfreie Kämme mit je 128 Zähnen | 1,007 [0,988–1,026] | 0,977 [0,977–0,977] |

### Direkte Arbeitszähler

Die Zählerbuilds messen B und C in getrennten instrumentierten Worktrees.
Die P4.1-Zähler unterscheiden mögliche Flächenpaare, geometrisch geprüfte
Flächenpaare, geprüfte Ringboxen, überlebende Ringpaare, Kandidaten
innerhalb dieser Ringpaare und einzelne exakte Randprädikate. Die
ursprünglichen Messfälle und die getrennten Messpunkte bleiben erhalten.

| Nachbarn des 67-Segment-Rands | B / C Indexaufbauten lokal | B / C Randindexaufbauten in Coverage | B / C separate Ortsindizes | B / C exakte Randprädikate |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 2 / 1 | 1 / 1 | 1 / 0 | 12 / 12 |
| 4 | 2 / 1 | 4 / 1 | 1 / 0 | 66 / 66 |
| 16 | 2 / 1 | 16 / 1 | 1 / 0 | 282 / 282 |

Der Coverage-Index in C wurde in allen drei Fällen tatsächlich für
Randkontakt und Ortsabfragen verwendet. Beim 16-Nachbarn-Fall entfallen
32 von 65 Ringpaaren vor dem Segmentindex. B baute für sie Indexe und
fragte diese ab. Exakte Schnittprädikate waren bei diesen disjunkten
Ringboxen bereits auf B null. Bei 16, 64 und 256
disjunkten lokalen Multi-Komponenten sinken die geometrisch geprüften
Flächenpaare von 120, 2’016 und 32’640 jeweils auf null. Die lokalen
Selbstprüfungen bleiben mit 64, 256 und 1’024 exakten Aufrufen gleich.
Bei der Kammprobe prüfen B und C je zwei Source-Pässe, vier gelieferte
Werte und 1’032 adaptierte Segmente. Die Zahl der dort ausgeführten
Ortsabfragen gehört zur Abnahme von P4.2.

### Speicher an den Phasengrenzen

Die SDK-Speicherproben verwenden getrennte Prozesse für Allokation und
Live-Heap nach einer erzwungenen GC. Die MVStore-B-Werte stammen aus
der passenden P4.0-Phasenmessung. Store-Einträge und logische Storebytes
sind in allen drei Vergleichen identisch. Die Phasenschnappschüsse für
Geologie zeigen bei C einen höheren belegten und committed Heap bei
nahezu gleichem Live-Heap. Die Differenz an dieser Phasengrenze ist
ungeklärt. Das dazugehörige Peak-RSS-Intervall bleibt unentschieden.
P4.4 prüft diese Phasengrenze und das RSS-Gate erneut.

| Zelle | B / C Threadallokation Aufnahme MiB | B / C Threadallokation Abschluss MiB | B / C Heap-used Abschluss MiB | B / C Heap-committed MiB | B / C Live-Heap MiB | Storebytes |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Geologie SO / MVStore | 3’416,20 / 3’293,06 | 1,73 / 1,73 | 42,53 / 163,48 | 310 / 381 | 13,25 / 13,32 | 1’945’383 |
| FFF vollständig / MVStore | 3’322,75 / 3’305,70 | 4’588,97 / 4’150,28 | 478,21 / 396,13 | 621 / 679 | 62,42 / 62,46 | 43’983’495 |
| WithoutGaps 2.4 / Memory | 4’255,15 / 4’259,69 | 12’622,46 / 12’569,81 | 120,07 / 125,13 | 567 / 567 | 11,82 / 11,78 | 6’499’703 |

Rohdaten, Eingabebefehle, Zähldifferenzen und Review-Ereignisse liegen in
`build/validator-benchmark/p4/p41`. Die unabhängige Prüfung verwendet
OpenCode 2.3.0 mit `deepseek/deepseek-flash`. Der Review hat P4.1 nach
eigenen Gegenproben akzeptiert. Die aufgeführten Intervalle verwenden
seither ausschliesslich zusammenhängende Messreihen.

## P4.2 – Kontaktfreier Einschluss

Die Randprüfung führt für jedes Flächenpaar einen Kontaktnachweis mit.
Er beruht auf den konservativen Ring- und Segmentboxen sowie den
vollständig ausgeführten exakten Randprädikaten. Nicht indexierbare
Ringe, unentscheidbare Prädikate, gemeinsame Kanten und jeder andere
erkannte Kontakt schliessen die Verkürzung aus. Eine erlaubte Linse
hat beispielsweise echte Schnittbefunde und bleibt im Fragmentpfad.
Ein Prädikat ohne Treffer braucht keine weiteren Kontaktobjekte.

Ist ein gültiges Paar zertifiziert kontaktfrei, liegt jeder
zusammenhängende normalisierte Rand in einer Komponente des Komplements
aller relevanten Containergrenzen. Die Lage gegenüber der gefüllten
Fläche ist deshalb entlang dieses Rands konstant. Die Engine prüft jede
Schale und jedes Loch in beiden Richtungen. Sie verwendet je Rand den
ersten exakten Anfangspunkt. Die übrigen Fragmentproben entfallen nur
für diejenige Richtung, in der sämtliche Repräsentanten `OUTSIDE` ergeben.
Jedes andere Ergebnis führt zur bisherigen Einschlussprüfung. Sie meldet
den gleichen ersten Verstoss mit der bisherigen Position und Provenienz.

Die Voraussetzung exakter Endpunkte gilt auf beiden Seiten. Der
Container muss aus Geraden bestehen. Seine exakten Ortsprädikate können
für diese Eingangspunkte keinen unentscheidbaren Strahl erzeugen. Der
untersuchte Rand darf Bögen enthalten, weil das Argument nur dessen
Zusammenhang und seine nachgewiesene Disjunktheit braucht. Bei einem
gekrümmten Container kann auch fern vom Rand ein nahezu tangentialer
Strahl unentscheidbar bleiben. Deshalb behält diese Richtung die
ursprüngliche Folge der exakten Proben. Ein vollständiges brauchbares
Flächenpaar in einer unvollständigen Population wird weiterhin geprüft.
Lückenschlüsse bleiben an die Vollständigkeit der Population gebunden.

Die vorhandene Ortsabfrage verarbeitet geordnete Indextreffer direkt.
In der exakten Geradenprüfung können zwei strikt auf derselben Seite
des horizontalen Strahls liegende Endpunkte weder Randlage noch einen
Strahlschnitt ergeben. Für diese Segmente entfällt die Orientierungsrechnung.
Gemischte Randfolgen behalten ihre Prüfreihenfolge. Die lokale Lochprüfung
teilt wie seit P4.1 die Randvorbereitung und behält ihre eigenen Regeln
für Lochlage, Kontaktzyklen und Ortszeugen.

Gezielte Tests sichern den ersten Zeugen einer Überlappung, die in der
ersten Richtung erst am Lochrand auffällt, und den Zeugen bei umgekehrter
Reihenfolge. Eine vollständig im Loch eingeschlossene Bogenfläche bleibt
in beiden Richtungen ausserhalb der gefüllten Fläche. Die Tests zu fast
tangentialen Strahlen, nativer Transferidentität und Teilgeometrien
decken den unveränderten Fragmentpfad ab.

### Gezielte Prüfungen und Messreihen

Die Mess-JARs und die Tests verwenden den sauberen Produktstand
`b320e6701d2c045f67dbc71844818021de83506e`. Alle 91 Tests des
Geometriemoduls und 13 CLI-Geometrietests liefen erfolgreich.
Die acht eingefrorenen AREA-Zellen und die beschädigten Eingaben wurden
mit vollständigen CLI-Berichten in beiden Lanes geprüft. Die beiden
zusätzlichen Tests sichern den Einschlusszeugen und den Lochfall mit
echtem Kreisbogen.
Die elf gezielten SDK-Berichte sind bytegleich mit B.

Die CLI-Stichprobe verwendet sechs aufeinanderfolgende alternierende
Paare je Zelle. Für die direkten Messungen gelten acht frische
Prozesspaare mit den in P4.0 festgelegten Parametern. Die vollständigen
Zeit- und Peak-RSS-Gates folgen mit 20 Paaren in P4.4.

| CLI-Zelle | Zeitquotient C/B [95-%-Intervall] | Peak-RSS-Quotient C/B [95-%-Intervall] | Stichprobenbefund |
| --- | ---: | ---: | --- |
| WithoutGaps 2.4 / Memory | 0,994 [0,962–1,027] | 0,992 [0,932–1,055] | Beide unentschieden |
| FFF vollständig / MVStore | 0,845 [0,813–0,879] | 0,999 [0,905–1,104] | Kürzere Zeit, Peak-RSS unentschieden |
| Geometriefall / Memory | 0,937 [0,845–1,038] | 0,951 [0,764–1,182] | Beide unentschieden |
| Geologie SO / MVStore | 0,965 [0,894–1,042] | 0,949 [0,854–1,054] | Beide unentschieden |

| Direktfall | Zeitquotient C/B [95-%-Intervall] | Threadallokationsquotient C/B [95-%-Intervall] |
| --- | ---: | ---: |
| Kämme mit je 128 Zähnen | 0,281 [0,275–0,287] | 0,708 [0,707–0,709] |
| Streifen mit je 1’024 Segmenten | 0,723 [0,715–0,732] | 0,919 [0,919–0,919] |
| Gemischter Rand mit 16 Nachbarn | 0,645 [0,625–0,665] | 0,733 [0,731–0,734] |

### S3 und S4

Die instrumentierten Worktrees verwenden dieselben zwölf disjunkten
S4-Zählpunkte wie P4.0. Der gemeinsam ausgeführte Box- und Eignungspass
in C zählt als ein Segmentbesuch je Segment. Die Auswahl eines
Repräsentanten wird separat gezählt. Die Eingabemengen, Status,
Cursor-Öffnungen und exakten Schnittaufrufe stimmen mit B überein.

| Zähne je Kamm | Segmentbesuche B / C | Ortsabfragen B / C | Segmentbesuche Ortsabfrage B / C | Exakte Schnitte B / C | Fragmentproben B / C | `Control.visit` B / C |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 8 | 976 / 612 | 72 / 2 | 256 / 0 | 72 / 72 | 72 / 0 | 1’428 / 925 |
| 16 | 2’384 / 1’156 | 136 / 2 | 1’024 / 0 | 136 / 136 | 136 / 0 | 3’220 / 1’725 |
| 32 | 6’736 / 2’244 | 264 / 2 | 4’096 / 0 | 264 / 264 | 264 / 0 | 8’340 / 3’325 |
| 64 | 21’584 / 4’420 | 520 / 2 | 16’384 / 0 | 520 / 520 | 520 / 0 | 24’724 / 6’525 |
| 128 | 75’856 / 8’772 | 1’032 / 2 | 65’536 / 0 | 1’032 / 1’032 | 1’032 / 0 | 82’068 / 12’925 |

C benutzt je Richtung eine Repräsentantenprobe. Die beiden
Eignungsprüfungen und ihre Ringzählungen sind getrennt im TSV erfasst.
Die Repräsentanten der eingefrorenen Kämme liegen ausserhalb der
jeweiligen Y-Bereiche der Gegenränder. Ihre beiden Ortsabfragen liefern
darum keine Segmentkandidaten. Die C-Summen der letzten zwei
Grössenverdoppelungen wachsen um Faktoren 1,970 und 1,985. Beim
Kontaktkamm bleiben alle 72 Fragmentproben erforderlich. Beim vollständig
enthaltenen Fall bestätigt die Repräsentantenprobe keinen Aussenbefund.
Die bisherige Fragmentprobe meldet denselben exakten Einschlusszeugen.

Das vor der Reviewkorrektur auf `c2e47ee4` erfasste JFR-Profil des
historischen Geometriefalls auf Memory enthält zehn GCs je Lane. Der
höchste nach einer GC beobachtete Heap
liegt bei 62,0 MB auf B und 62,4 MB auf C. Die geschätzten
Allokationsgewichte liegen bei 1,25 und 1,29 GB. Die exakten
Threadallokationen der Direktfälle stammen aus der separaten Tabelle.
Rohdaten, Prüfkommandos, Zähldiff und das Read-only-Review mit OpenCode
2.3.0 und `deepseek/deepseek-flash` liegen unter
`build/validator-benchmark/p4/p42`. `followup` enthält die erneuten Tests,
Proben und die korrigierten Instrumentierungsdaten. Das Review hat die fachliche Abkürzung
bestätigt und zwei Robustheits- und Messbefunde benannt. Ein noch nicht
vollständig vorbereiteter Ring kann die Eignung für die Abkürzung erst nach
erfolgreicher Aufbereitung bestätigen. Die Repräsentantenauswahl hat einen
eigenen Zähler ausserhalb der zwölf eingefrorenen S4-Kategorien. Die
unabhängige Nachmessung des aktivierten Pfads verwendet die S3-/S4-Sonde
und hält damit die fachlichen JUnit-Tests unabhängig von internen Pollingzahlen.

## P4.3 – Lückengrenzen und lokale Ortsabfragen

Die Lückenverfolgung übernimmt das Vorzeichen der Fläche aus der
lokalen Gültigkeitsprüfung. Die Identitätsmap verwendet denselben
normalisierten Ring wie die spätere Kantenauflösung. Nach der Aufteilung
und Aufhebung von Randspannen wird die Orientierung jeder neu verfolgten
Schleife weiterhin exakt berechnet. Nur vollständige, gültige
Populationen gelangen zur Lückenverfolgung.

Der vorhandene räumliche Index grenzt die Kandidaten für Inseln und
verschachtelte Lücken konservativ ein. Die Ortsabfragen behalten die
Reihenfolge der Stützpunkte und bei Kontakt die nachfolgenden
Mittelpunkte bei. Eine wiederholte geeignete Anfrage am selben langen
Rand kann den vorbereiteten Ring verwenden. Die Zuordnung einer Insel
und der Vergleich konkurrierender Lückengrenzen halten je höchstens einen
solchen Rand. Kurze Ränder und eingeschlossene Abfragepunkte verwenden
die direkte Ortsabfrage. Gemischte Randstücke behalten ihre exakte
Prüfreihenfolge einschliesslich unentscheidbarer Ergebnisse.

Die Profilierung von Geologie SO auf B zeigte 1’367 lokale Ortsabfragen
mit über 1,2 Millionen Geradenprädikaten und 6’209
Selbstschnittprüfungen. Bei Gebäude SO liefen 112’285
Selbstschnittprüfungen und 79 lokale Ortsabfragen. Eine lokale
Lochlagenabfrage verwendet den Index ihres Containerrings, wenn die
Randprüfung diesen bereits aufgebaut hat.
Beim Selbstschnitt teilen Einfügen und Abfragen dieselbe konservative
Segmentbox. Der `STRtree` prüft deren Schnitt auch am Blatt, bevor er
den Kandidaten liefert. Darauf folgt direkt das exakte Prädikat.
Ein bereits behandeltes unentscheidbares Ergebnis ohne Treffer braucht
keine Kontakt- und Diagnoseobjekte.

Die verschachtelte Lückenprobe behält beide Originalzeugen und die
genauen Pfade der beteiligten Objekte. Beide Lücken haben einen
unterteilten Rand. Ein separater Zähllauf bestätigt vorbereitete
Abfragen für die Inselzuordnung und den Vergleich der Lückengrenzen.
Die Quellenprobe bricht während der
Lückenverfolgung nach dem Schliessen beider Cursor ab und erwartet
keinen veröffentlichten Lückenbefund.

| Direktfall | Median B / C ms pro Operation | Median B / C Allokationsbytes pro Operation | Zeitquotient C/B [95-%-Intervall] | Threadallokationsquotient C/B [95-%-Intervall] |
| --- | ---: | ---: | ---: | ---: |
| Lücke mit 256 Inseln | 12,003 / 2,258 | 23’591’023 / 7’457’448 | 0,188 [0,182–0,194] | 0,316 [0,315–0,317] |
| 256 disjunkte lokale Multi-Komponenten | 35,378 / 0,866 | 120’572’944 / 3’569’223 | 0,025 [0,023–0,026] | 0,030 [0,030–0,030] |

Die Tabelle verwendet acht alternierende Paare und die vorab
kalibrierten Messfenster. Die Lückenprobe prüft zusätzlich zur exakten
Lage des Zeugen alle 256 Inseln als Teilnehmer.

### Vollständige CLI-Stichprobe

Sechs zusammenhängende alternierende Paare je Zelle verwenden den
Produktstand `ad4f8b3120ecf283319faacc78c94aa6e433f402`. Der Teststand
`1654db82` enthält den abschliessenden
verschachtelten Fall und die Cancellation-Gegenprobe bei identischem
Produktcode. Die Stichprobe belegt kürzere WithoutGaps-Zeiten in beiden
Backends. Die Zusatzschwelle von 15 % für die synthetischen Hauptfälle
ist in dieser Stichprobe offen. Die verbindlichen Zeit- und Peak-RSS-Gates
werden in P4.4 mit je 20 Paaren geprüft.

| CLI-Zelle | Zeitquotient C/B [95-%-Intervall] | Peak-RSS-Quotient C/B [95-%-Intervall] |
| --- | ---: | ---: |
| WithoutGaps 2.4 / Memory | 0,910 [0,867–0,955] | 1,006 [0,967–1,046] |
| WithoutGaps 2.4 / MVStore | 0,948 [0,909–0,988] | 1,008 [0,967–1,051] |
| Native AREA/MULTIAREA 2.4 / Memory | 0,993 [0,964–1,022] | 1,013 [0,972–1,055] |
| Geologie SO / MVStore | 0,961 [0,902–1,025] | 0,994 [0,959–1,030] |
| Gebäude SO / MVStore | 0,978 [0,953–1,004] | 0,994 [0,932–1,061] |

Die übrigen Zeitintervalle und alle fünf Peak-RSS-Intervalle schneiden
1. In drei der fünf Peak-RSS-Stichproben liegt der Punktschätzer über 1.

### Arbeit bei der Lückenverfolgung

| Inseln | Erneute Orientierungen normalisierter Ringe B / C | Orientierungen neuer Loops B / C | Ortsabfragen B / C | Besuchte Segmente in Ortsprädikaten B / C |
| ---: | ---: | ---: | ---: | ---: |
| 16 | 18 / 0 | 17 / 17 | 16 / 16 | 4’096 / 286 |
| 64 | 66 / 0 | 65 / 65 | 64 / 64 | 16’384 / 382 |
| 256 | 258 / 0 | 257 / 257 | 256 / 256 | 65’536 / 766 |

Je Lückenprobe verwendet C einen vorbereiteten Ring und baut einen
Index. Dafür werden separat 256 Segmente bei der Vorbereitung und
256 beim Indexieren besucht. Die erste Abfrage verwendet das direkte
Prädikat für 256 Segmente, die weiteren 255 Abfragen im grössten Fall
insgesamt 510 Kandidaten. Einschliesslich der Indexarbeit sinkt der
Aufwand am grössten Probeumfang von 65’536 auf 1’278 Segmentbesuche.
Die lückenfreie Variante orientiert weiterhin den neu entstandenen
Aussenrand. Die unvollständige Variante beginnt keine Lückenprüfung.
Beide Lanes öffnen in allen fünf Gap-Proben jeweils zwei Cursor.
Die separate lokale Probe mit 16 Nachbarn verwendet zwei vorbereitete
Lochlagenabfragen. Sie besucht zwei Segmente gegenüber 134 auf B.

### Speicher an den Phasengrenzen

Die gepaarten Profilprozesse messen Threadallokation und Storebytes
am Ende der jeweiligen Phase. Ein separater Prozess mit GC an den
Phasengrenzen erfasst die dort noch erreichbaren Objekte.

| Profilzelle | Threadallokation der betroffenen Phase B / C (Bytes) | Live-Heap nach Abschluss B / C (Bytes) | Storebytes am Abschluss B / C |
| --- | ---: | ---: | ---: |
| Geologie SO / MVStore, Aufnahme | 3’569’540’472 / 3’391’156’880 | 13’909’864 / 13’875’392 | 1’945’383 / 1’945’383 |
| Gebäude SO / MVStore, Aufnahme | 8’636’273’072 / 8’459’312’056 | 55’905’680 / 55’641’056 | 14’363’333 / 14’363’333 |
| WithoutGaps 2.4 / Memory, Abschluss | 13’300’152’728 / 11’745’720’896 | 12’392’696 / 12’374’520 | 6’499’703 / 6’499’703 |

Beim WithoutGaps-Abschluss standen im normalen Profil 249’019’872
beziehungsweise 436’173’208 Bytes Heap-used und 531’628’032
beziehungsweise 638’582’784 Bytes Heap-committed an. Der separat
beobachtete Live-Heap blieb nahezu gleich. Die vollständige Matrix
prüft Peak-RSS unabhängig davon.

Im Geometriemodul liefen 92 JUnit-Tests, dazu 13 CLI-Geometrietests.
Die vollständigen 32 AREA- und zwölf Fehler-CLI-Läufe lieferten jeweils
identische fachliche Berichte. Alle elf positiven SDK-Zellen und die
beiden WithoutGaps-Negativfälle auf allen drei Backends waren bytegleich.
Die Rohdaten unter `build/validator-benchmark/p4/p43` enthalten die
CLI- und SDK-Berichte, die Prüfkommandos, die instrumentierten Worktrees
und die OpenCode-2.3.0-Nachweise für `deepseek/deepseek-flash`.
Das Review hat die Sign- und Indexinvarianten bestätigt. Der
anschliessende gezielte Test belegt zusätzlich die Vorbereitung im
Elternvergleich. Der unveränderte Gültigkeitsvertrag schliesst fehlende
oder nullwertige Orientierungen für alle Ringe in der Lückenphase aus.
Der interne Schnittaufruf dokumentiert die bereits bestätigte
Überlappung seiner Enveloppen als Voraussetzung.

## P4.4 – Gesamtabnahme auf dem fixierten Produktstand

**P4 ist für den Produktstand `f4fd6cc6` mit den ausdrücklich akzeptierten
Ausnahmen abgenommen.** Die Hauptkampagne enthält alle 31 Dataset- und
zwei Singlepass-Zellen. Acht Zellen erfüllen alle für sie geltenden
Zeitkriterien. Fünf weitere erfüllen das allgemeine Zeitkriterium und
verfehlen das synthetische 15-%-Ziel. Die übrigen 20 Zeitbefunde bleiben
unentschieden, einschliesslich der sechsten synthetischen Zelle.
Von den 31 Peak-RSS-Gates bestehen fünf. In 16 Zellen liegt der
Punktschätzer über 1 und in zehn weiteren schneidet das Intervall bei einem
Punktschätzer von höchstens 1 die Schwelle. Keine Zeit- oder RSS-Zelle hat
eine untere Intervallgrenze über 1. Die
[endgültige Abnahmeentscheidung](#abschliessende-abnahmeentscheidung)
dokumentiert, welche Befunde als Ausnahmen gelten.

Die Zeit der vollständigen FFF-Lieferung sinkt auf MVStore um 16,4 % und
auf File-Pool um 18,1 %. Beide Zellen bestehen das allgemeine Zeitgate.
Das zusätzliche Entwicklungsziel von 20 % bleibt in beiden Zellen
verfehlt. Beide Lanes verarbeiten je Lauf 19’123 Objekte vollständig,
liefern null Verletzungen, bereinigen den Store und enden
mit Exitcode 5. Offen bleibt ausschliesslich die bekannte Prüfung von
`ILI23:METAOBJECT.NameUnique`. In den sechs synthetischen Zellen sind
die vollständigen Berichte gültig und deckungsgleich. Die drei
historischen Geometriezellen kommen auf Zeitquotienten von 0,915 bis
0,926. Geologie SO erreicht 0,922 auf MVStore und 0,923 auf File-Pool.
Gebäude SO erreicht 0,983 auf MVStore. Auf File-Pool bleibt der Befund
mit einer oberen Intervallgrenze von 1,000473 unentschieden.

### Revisionen und Wiederholung

| Rolle | Revision |
| --- | --- |
| Basis B und Stand von `origin/codex/validator-performance-baseline` | `a613a045ca8bbfecf18b5f8e7b243685e2cbcb1e` |
| P4.0, Messbasis | `c6c8b7ea` |
| P4.1, Ringindizes | `2cc2540d` |
| P4.2, zertifiziert kontaktfreier Einschluss | `8145826f` |
| P4.3 und gemessener Produktstand C | `f4fd6cc62351fd6778e89f7759f0e9ed88ad88d1` |

Arbeitsbranch ist `codex/validator-performance-area`. Die Produktquellen
von C stimmen mit dem in P4.3 geprüften Stand `ad4f8b31` überein, die
Tests mit dem im Nachreview geprüften Stand `1654db82`. Der Produktdiff
gegen B betrifft vier interne Geometriedateien mit 294 hinzugefügten
und 126 entfernten Zeilen. In der CLI-Distribution weicht ausschliesslich
der Hash des JTS-Validierungs-JARs ab. Der öffentliche Validierungsvertrag
der Version 0.15 bleibt gültig. Diagnosen, Witnesses, Eingabe-, Ausgabe-
und Modulverträge ändern sich fachlich nicht.
[Validierungsvertrag](../usage/sdk.md) · [Normentscheide](../contracts/norm-decisions.md)

Der Rechner verwendet macOS 27.0.1 auf einem Apple M5 mit Netzstrom,
Temurin 25.0.5+8, Gradle 9.8.1 und Node.js 24.22.0 für die Pakettests.
Der Build `check packageTest :interlis-validator-cli:installDist`
lief auf C vollständig durch. Die XML-Berichte der Gradle-Modultests
enthalten 2’047 JUnit-Tests ohne Fehler oder Auslassungen. Die Hauptmessung
startet pro Lauf eine frische JVM mit `-Xms256m -Xmx2g -XX:+UseG1GC` und einen
frischen Store. Die externe Prozessgrenze beträgt 300 s. Je Zelle
bleiben die ersten zwei alternierenden Paare ausser Wertung. Die
20 gewerteten Paare behalten die vollständigen Laufzeiten und Peak-RSS
einschliesslich normaler GC-, JIT- und I/O-Schwankungen.

```sh
b="$PWD/build/validator-benchmark/worktrees/p4-b"
c="$PWD/build/validator-benchmark/worktrees/p4-final-c"
out="$PWD/build/validator-benchmark/p4/p44"
(cd "$c" && fnm exec --using=24.22.0 -- ./gradlew --offline check packageTest :interlis-validator-cli:installDist)
sh tools/benchmark-validator.sh p4-main "$b" "$c" p4/p44/main
sh tools/verification/validator-coverage.sh --p4 "$b" "$c" "$out/sdk-all" "$out/main/timing.tsv"
```

Die SHA-256 des eingefrorenen P4-Inputmanifests ist
`225e9213846b4407ba0e0c161510045375e89123c01b1154fa3582684f5d41a8`.
Die Regel-, Artefakt- und geprüften Eingabehashes stehen in
`p44/main/environment.txt`, `artifacts-{B,C}.sha256` und
`{inputs,p2-inputs,p4-inputs}-check.txt`. Die drei vorhandenen
Inputprüfprotokolle haben die SHA-256
`54e463202b9fbcc4285f484a140518f105a688c784f96212282a3860f3c08da7`,
`d68207b50cb63f01cb38ff38fe99f69185260090fd52cf31c6e748895598468f` und
`47422118f0a249f0dda2dde1e122f943c5ae698f188f0ff842a3cd9223ac89ce`.

### Zeit und Peak-RSS

Die absoluten Werte zeigen Median und Spannweite. Die Intervalle
beruhen auf dem zweiseitigen gepaarten 95-%-t-Intervall der logarithmierten
Quotienten. Die Gates verwenden die aus den Rohwerten berechneten
Quotienten und Grenzen vor der Tabellenrundung. Die Dataset-Zeitwerte
aus `/usr/bin/time` haben eine Auflösung von 0,01 s. Bei Gebäude SO
auf File-Pool liegt die obere Grenze knapp über 1. Der Singlepass
erfasst die Zeiten in Nanosekunden. Die 15-%-Zusatzschwelle gilt
für die sechs synthetischen AREA- und
WithoutGaps-Zellen. Beim RSS steht «Offen» für einen Punktschätzer über 1,
«Unentschieden» für einen Punkt höchstens 1 mit oberer Grenze über 1.
Für die gesamte Matrix wurden 1’364 Dataset- und 88 Singlepass-Prozesse
ausgeführt, einschliesslich Warmups und ohne die getrennten Replays.

| Dataset / Backend | Zeit B, s | Zeit C, s | Zeit C/B [95-%-KI] | RSS B, MiB | RSS C, MiB | RSS C/B [95-%-KI] |
| --- | ---: | ---: | --- | ---: | ---: | --- |
| scalar-23 / memory | 2,29 [2,17–2,53] | 2,29 [2,19–2,64] | 1,011629 [0,991652–1,032009]<br>Unentschieden | 485,85 [476,20–551,55] | 489,07 [475,16–621,58] | 1,009620 [0,980769–1,039319]<br>Offen |
| scalar-24 / memory | 2,34 [2,30–2,48] | 2,35 [2,31–2,53] | 1,002699 [0,990920–1,014619]<br>Unentschieden | 486,06 [479,00–505,81] | 486,41 [479,86–548,70] | 1,005446 [0,988958–1,022209]<br>Offen |
| geometry / memory | 1,92 [1,79–2,10] | 1,78 [1,68–1,91] | 0,922163 [0,900309–0,944549]<br>Bestanden | 438,72 [400,02–552,25] | 395,27 [378,44–434,16] | 0,904126 [0,864923–0,945106]<br>Bestanden |
| scalar-23 / mvstore | 2,75 [2,66–3,01] | 2,76 [2,64–3,06] | 1,007008 [0,984751–1,029769]<br>Unentschieden | 472,58 [411,19–484,47] | 472,53 [419,92–482,59] | 1,015196 [0,981495–1,050055]<br>Offen |
| scalar-24 / mvstore | 2,73 [2,69–2,98] | 2,75 [2,69–2,93] | 1,002020 [0,987219–1,017044]<br>Unentschieden | 476,11 [464,38–556,66] | 476,52 [451,66–561,53] | 0,992067 [0,954674–1,030926]<br>Unentschieden |
| geometry / mvstore | 2,08 [1,97–2,69] | 1,92 [1,84–2,24] | 0,915347 [0,874154–0,958481]<br>Bestanden | 461,57 [400,61–583,36] | 409,66 [385,58–529,12] | 0,911315 [0,853681–0,972840]<br>Bestanden |
| scalar-23 / file-pool | 3,34 [3,25–3,50] | 3,31 [3,20–4,04] | 1,005443 [0,980782–1,030723]<br>Unentschieden | 404,86 [392,98–421,69] | 400,41 [389,75–464,95] | 0,994293 [0,978994–1,009831]<br>Unentschieden |
| scalar-24 / file-pool | 3,43 [3,29–3,68] | 3,41 [3,23–3,80] | 0,998091 [0,982167–1,014274]<br>Unentschieden | 401,41 [381,14–469,62] | 405,49 [384,61–465,56] | 1,008310 [0,967122–1,051253]<br>Offen |
| geometry / file-pool | 2,17 [2,03–2,47] | 2,00 [1,89–2,45] | 0,925540 [0,892996–0,959271]<br>Bestanden | 464,88 [405,42–604,97] | 373,55 [322,20–524,97] | 0,827294 [0,761388–0,898905]<br>Bestanden |
| so-buildings / mvstore | 5,47 [5,31–5,77] | 5,44 [5,19–5,70] | 0,983296 [0,968871–0,997936]<br>Bestanden | 666,97 [622,50–704,36] | 658,88 [610,36–716,64] | 1,006201 [0,982209–1,030779]<br>Offen |
| so-geology / mvstore | 3,06 [2,90–3,24] | 2,80 [2,69–2,99] | 0,922490 [0,906400–0,938867]<br>Bestanden | 390,93 [378,38–432,00] | 381,78 [372,36–395,95] | 0,967456 [0,951104–0,984089]<br>Bestanden |
| so-buildings / file-pool | 5,34 [5,10–5,57] | 5,26 [5,13–5,44] | 0,990248 [0,980128–1,000473]<br>Unentschieden | 467,95 [432,38–498,27] | 453,16 [428,25–467,72] | 0,963153 [0,942261–0,984507]<br>Bestanden |
| so-geology / file-pool | 3,06 [2,91–3,28] | 2,77 [2,69–3,21] | 0,922924 [0,901250–0,945119]<br>Bestanden | 395,20 [368,72–464,23] | 386,95 [373,69–445,86] | 0,997996 [0,942297–1,056986]<br>Unentschieden |
| unique-four-23 / memory | 1,26 [1,23–1,44] | 1,25 [1,21–1,36] | 0,983856 [0,961703–1,006520]<br>Unentschieden | 399,07 [389,45–404,75] | 397,12 [386,09–409,58] | 0,999060 [0,989853–1,008353]<br>Unentschieden |
| unique-four-23 / mvstore | 1,47 [1,43–1,55] | 1,47 [1,42–1,53] | 0,996074 [0,982736–1,009592]<br>Unentschieden | 380,62 [376,78–388,62] | 381,07 [367,25–385,55] | 0,995510 [0,989194–1,001866]<br>Unentschieden |
| unique-four-23 / file-pool | 1,77 [1,69–1,91] | 1,75 [1,70–1,84] | 0,988577 [0,971482–1,005973]<br>Unentschieden | 320,59 [317,95–324,64] | 320,45 [312,17–324,92] | 0,998348 [0,993746–1,002972]<br>Unentschieden |
| unique-text-23 / memory | 1,10 [1,06–1,16] | 1,11 [1,06–1,26] | 1,016580 [0,992144–1,041619]<br>Unentschieden | 314,26 [311,62–317,25] | 314,47 [311,56–316,83] | 0,999009 [0,995479–1,002551]<br>Unentschieden |
| unique-composite-24 / memory | 1,67 [1,60–2,12] | 1,65 [1,60–1,84] | 0,980875 [0,952645–1,009942]<br>Unentschieden | 381,24 [362,09–393,27] | 379,03 [356,88–383,19] | 0,991089 [0,977989–1,004364]<br>Unentschieden |
| unique-text-23 / mvstore | 1,24 [1,19–1,57] | 1,25 [1,19–1,33] | 0,984062 [0,954333–1,014716]<br>Unentschieden | 307,49 [302,41–312,09] | 308,15 [303,06–311,50] | 1,002438 [0,997185–1,007719]<br>Offen |
| unique-composite-24 / mvstore | 1,84 [1,77–2,02] | 1,85 [1,78–1,96] | 0,999369 [0,983253–1,015749]<br>Unentschieden | 377,48 [367,77–393,64] | 378,23 [374,45–381,12] | 1,000574 [0,993978–1,007214]<br>Offen |
| p2-reference-24 / memory | 1,22 [1,17–1,47] | 1,23 [1,18–1,32] | 1,007227 [0,984328–1,030659]<br>Unentschieden | 301,19 [293,00–309,66] | 303,81 [290,77–306,25] | 1,001298 [0,990938–1,011766]<br>Offen |
| p2-reference-24 / mvstore | 1,35 [1,29–1,48] | 1,40 [1,32–1,49] | 1,020075 [0,999095–1,041496]<br>Unentschieden | 296,83 [292,55–307,97] | 299,16 [288,80–309,89] | 1,001177 [0,993088–1,009333]<br>Offen |
| p2-reference-24 / file-pool | 1,42 [1,36–1,56] | 1,41 [1,35–1,47] | 0,990872 [0,972701–1,009383]<br>Unentschieden | 291,26 [284,77–299,03] | 291,95 [284,80–299,84] | 0,997894 [0,987439–1,008461]<br>Unentschieden |
| area-23 / memory | 5,45 [5,31–5,88] | 5,37 [5,19–5,54] | 0,975796 [0,961221–0,990591]<br>Ziel verfehlt | 700,16 [679,73–721,78] | 706,54 [654,67–733,17] | 1,003035 [0,989851–1,016394]<br>Offen |
| area-24 / memory | 5,43 [5,22–5,57] | 5,28 [5,15–5,51] | 0,978046 [0,965016–0,991251]<br>Ziel verfehlt | 701,77 [626,84–725,95] | 707,46 [673,33–722,45] | 1,010618 [0,992237–1,029339]<br>Offen |
| without-gaps-24 / memory | 5,78 [5,61–6,02] | 5,39 [5,24–5,62] | 0,930872 [0,918092–0,943831]<br>Ziel verfehlt | 663,87 [599,36–706,97] | 664,88 [619,44–703,22] | 1,003030 [0,978348–1,028334]<br>Offen |
| area-23 / mvstore | 5,46 [5,31–5,62] | 5,43 [5,18–5,95] | 0,994240 [0,980683–1,007983]<br>Unentschieden | 703,32 [680,31–738,30] | 710,24 [659,33–724,88] | 1,002381 [0,985893–1,019144]<br>Offen |
| area-24 / mvstore | 5,42 [5,24–5,61] | 5,30 [5,17–5,59] | 0,983497 [0,970246–0,996928]<br>Ziel verfehlt | 703,95 [667,75–732,23] | 709,95 [662,03–731,72] | 1,003559 [0,988511–1,018836]<br>Offen |
| without-gaps-24 / mvstore | 5,77 [5,59–6,34] | 5,46 [5,33–5,65] | 0,943021 [0,928592–0,957673]<br>Ziel verfehlt | 680,56 [620,48–745,45] | 683,56 [620,70–716,42] | 1,002740 [0,973086–1,033299]<br>Offen |
| fff-ag-complete / mvstore | 6,53 [6,08–6,93] | 5,50 [5,21–5,81] | 0,835723 [0,820148–0,851594]<br>Bestanden | 830,94 [722,91–1003,61] | 858,76 [722,52–1015,58] | 1,049963 [0,997052–1,105682]<br>Offen |
| fff-ag-complete / file-pool | 6,74 [6,30–7,45] | 5,45 [5,26–5,92] | 0,818867 [0,800002–0,838176]<br>Bestanden | 823,17 [764,14–931,53] | 813,98 [765,80–968,94] | 0,994181 [0,959051–1,030599]<br>Unentschieden |

| Singlepass | Zeit B, s | Zeit C, s | Zeit C/B [95-%-KI] |
| --- | ---: | ---: | --- |
| XTF 23 | 0,82 [0,78–1,02] | 0,81 [0,78–0,89] | 0,976292 [0,949202–1,004156]<br>Unentschieden |
| XTF 24 | 0,87 [0,83–1,00] | 0,87 [0,84–0,98] | 0,985697 [0,953068–1,019442]<br>Unentschieden |

### Fachliche Gates F1–F13

| Gate | Evidenz auf C |
| --- | --- |
| F1 | Native AREA in XTF 2.3, AREA/MULTIAREA in XTF 2.4 und SURFACE mit WithoutGaps in der Hauptmatrix. `GeometryExpressionIntegrationTest` prüft alle MULTISURFACE-Komponenten und berechnete Geometrie. |
| F2 | Direkte Streifen und verzahnte Kämme, eingeschlossener Gegenfall, gekrümmte Enklave im Loch sowie der erste Überlappungszeuge in beiden Richtungen in `CurveValidityTest`. |
| F3 | Gemeinsame und umgekehrte Bögen, übereinstimmender Kreis mit abweichender XTF-Randidentität, unterschiedliche native Randteilung, fehlender gemeinsamer Stützpunkt und Z-Ordinaten in beiden Formaten. `CurveCoverageTest` prüft den nächsten Nachbarn nach einer gemeinsamen Kante. |
| F4 | Exakte, nahe und tangentiale Bogenkontakte, explizite und implizite Radien, XTF-2.3-/2.4-Vorzeichen, implizites Track-Quantum sowie der exakte Grenzwert und die benachbarten Werte in `CurveValidityTest`, CLI `GeometryTest` und Issue-476-Regression. |
| F5 | Grosse Absolutkoordinaten, kollabierende Double-Projektionen und Arc-Extrema. Vorbereitete und direkte Ortsabfrage stimmen auch bei numerisch unentscheidbarem Strahl und auf eingeschlossenen Punkten überein. |
| F6 | Rotation, Umkehr, Reihenfolge, mehrere Eingaben und Nachbarn ab 67 Segmenten. Die Zusatzsonde prüft zwei geordnete exakte Schnittzeugen mit unterschiedlichen Quell-URIs trotz identischer BID und TID. |
| F7 | Entkommene und verschachtelte Löcher, Enklaven, trennende Kontaktzyklen, Degeneration und Selbstschnitt in `CurveValidityTest` und CLI `GeometryTest`. Die direkte Multi-Probe prüft alle 256 disjunkten Komponenten, die Swisstopo-Fälle RSU.T05a/b die 2.3-Enklaven. |
| F8 | Bounded Gap gegenüber Aussenseite, schmale gekrümmte Lücke, mehrere verschachtelte Loops mit genauen Teilnehmerpfaden, zulässige Linsen, gefüllte und unvollständige Gap-Probe. Die gerade dünne Lücke hat ein unabhängiges Polygonizer-Soll. |
| F9 | CLI `keepsMixedMalformedValuesAndAreaCoverageAcrossAllStorageBackends` für beide XTF-Versionen. `GeometryExpressionIntegrationTest` belegt nachweisbaren Overlap neben einer unlesbaren Fläche, intakte MULTIAREA-Komponenten und offene Gap-Aussage bei unvollständiger Lieferung. |
| F10 | Generische Domainauflösung und Rundung pro Basket, 2D/3D, LINEATTR, berechnete Geometrie und Funktionsselektionen in den Integrations- und Funktionstests. Die Zusatzsonde prüft die Sichtbarkeit von lokalen Meldungen, gemischte Quantums/Toleranzen in beiden Reihenfolgen und den nicht unterstützten Domainmix. Der Hostfunktions- und Auswahlpfad ist gegenüber B unverändert. |
| F11 | Leere und unvollständige Source, Scopewechsel und Wiederöffnung. Die Zusatzsonde löst Cursorfehler in beiden Passes sowie Abbruch während Origin und exaktem Bogenvergleich aus. `CurvePointLocationTest` und `CurveCoverageTest` decken Abbruch beim Indexaufbau und in der Lückenverfolgung ab. |
| F12 | Vollständige CLI-/SDK-Matrix und beschädigte Läufe auf allen drei Backends. Store-, Rundungs-, Header-/Payload- und Mehrfach-UNIQUE-Tests im regulären Check. Source-/Store-, UNIQUE- und lokale Skalarpfade ausserhalb von JTS sind gegenüber B unverändert. |
| F13 | Vollständige kanonisierte CLI-Berichte und bytegleiche SDK-Berichte, einschliesslich Reihenfolge, verwandter Orte, Argumente, Truncation, Witnesses und Coverage. Stützende Normentscheidungen und beide Konformitätssuites siehe unten. |

Die Zusatzsonde unter `p44/controls-extra` lief gegen die gebauten B- und
C-Distributionen. Beide vollständigen Ausgaben sind identisch. Der
reproduzierbare Java-Aufruf und der Sondenhash liegen bei den Ausgaben. Die
P4.3-Negativreplays der WithoutGaps-Fälle auf Memory, MVStore und File-Pool
verwenden dieselben Launcher- und JAR-Hashes wie die Hauptmatrix.
Die erwarteten Populationen erreichen das Ende und liefern je einen
`SET_CONSTRAINT_FALSE` mit `GEOMETRY_GAP` als geometrischem Beleg.

Die SDK-Replays vergleichen alle 31 Zellen vollständig. `controls`,
`damaged`, `p2-damaged` und `p2-frequent-24` erreichen die festgelegten
Exitcodes und Berichtssollwerte. Die Swisstopo-Suite
`f30711184d2374feacb81c5742382d35597164ca` meldet 222 von 223
erfolgreichen Fällen und ausschliesslich die dokumentierte Abweichung
`RSU.T16a`. Die gepinnte Codeberg-Suite
`88576ffc4cd491dd72d2375eb897ea9f3f55d2c3` meldet 574 PASS und
19 erwartete XFAIL, ohne neue Abweichung. Beide Gradle-Aufgaben und
der Swisstopo-Adaptertest waren erfolgreich.

### Strukturelle Gates auf C

- **S1.** Die 16-Nachbarprobe öffnet je einen Cursor für den gemeinsamen
  exakten Ursprung und die Coverage. Beide Lanes besuchen 208 Positionen
  zur Ursprungsbestimmung und adaptieren 17 vollständige Werte. Beide
  normalisieren und orientieren im Coverage-Kontext 19 Ringe mit 187
  Segmenten. In der 256-Inselprobe bleiben zwei Öffnungen, 1’546
  Ursprungspositionen, 257 Adaptierungen und 258 normalisierte Ringe.
  Die unabhängige lokale Prüfung behält ihre eigenen Eingabe- und
  Diagnosebedingungen. Bei der bestehenden gemeinsamen Projektion
  müsste ein einzelner Source-Pass die vollständigen Eingabewerte bis
  zum endgültigen Ursprung vorhalten.
- **S2.** Der 67-Segment-Rand wird bei 1, 4 und 16 echten Nachbarn von
  4, 7 und 19 auf jeweils zwei Indexaufbauten reduziert. Je einer
  bedient den lokalen Ring und den Coverage-Ring. Beide werden für
  Randkandidatenabfragen und Ortsabfragen verwendet. Bei 1, 4 und 16
  Nachbarn erreichen 5 / 3, 17 / 9 und 65 / 33 Ringpaare die
  Segmentprüfung. Sicher disjunkte Randboxen lösen in beiden Lanes
  null Schnittprädikate aus. Die exakten Coverage-Randschnitte
  bleiben bei 12, 66 und 282. Die lokale Multi-Probe
  reduziert bei 16, 64 und 256 disjunkten Komponenten die Zahl der
  Paarvergleiche von 120, 2’016 und 32’640 jeweils auf null.
- **S3/S4.** Der grösste kontaktfreie Kamm braucht weiterhin genau eine
  zertifizierte Ortsabfrage je Richtung. Die zwölf eingefrorenen
  Arbeitszähler ergeben 75’856 / 8’772 Segmentbesuche, in den
  Ortsprädikaten allein 65’536 / 0. Die letzten zwei C-Verdoppelungen
  ergeben 1,970 und 1,985. Die exakten Schnittprädikate bleiben bei
  1’032 / 1’032. Die Kontaktkontrolle behält 72 Fragmentproben. Im Einschlussfall
  bleibt der exakte Zeuge erhalten.
- **S5.** Bei 256 Inseln entfallen 258 wiederholte Orientierungen und alle
  257 frischen Schleifen werden weiterhin orientiert. Die
  Ortsprädikate besuchen 65’536 / 766 Segmente. Je 256 weitere
  C-Besuche bauen die Boxen und den Index auf. Zusammen sinkt die
  gezählte Arbeit in diesem Pfad von 65’536 auf 1’278 Segmentbesuche.
  Der verschachtelte Test prüft die exakten Zeugen und Teilnehmer
  beider Lücken. Ein
  separater Zähllauf belegt die Vorbereitung beider Loop-Arten.
- **S6.** In der Nachbarprobe sind bis zu vier vorbereitete Ringobjekte
  und ein Segmentindex im aktiven Coverage-Paar gehalten. In der
  grössten Gap-Probe sind es während der Paarprüfung bis zu drei
  vorbereitete Ringe und zwei Indizes. Die Lückenzuordnung hält einen
  Index für die 256 Inseln und ist im verschachtelten Fall durch zwei
  aktive Locator-Instanzen begrenzt. Die lokale Multi-Kandidatenauswahl
  hält für 256 Komponenten ebenso viele Ringvorbereitungen mit
  Boxen und in dieser Probe null Segmentindizes. Die Eigentümergrenzen
  zählen vorbereitete Randindizes getrennt vom Flächenindex und
  vorübergehenden Selbstschnittindizes. Keine Vorbereitung ist über
  die jeweilige Geometrieoperation hinaus verankert.

Die strukturellen Zähler sind separate instrumentierte Läufe auf B
und C. Die Hauptruntime läuft ohne Zähler. Dichte Schnittkandidaten,
gemischte Randstrahlen, Linsen und nicht entscheidbare Fälle behalten
die noch benötigte exakte Arbeit. Aus der Kammskalierung folgt keine
Komplexitätsgrenze für solche Fälle.

### Direkte Zeit und Allokation

Jede Direktprobe verwendet acht alternierende Paare frischer JVMs und
die eingefrorenen Warmup- und Operationszahlen. Die Werte zeigen
Mediane je vollständige Operation, der Quotient das 95-%-Intervall
der gepaarten Werte. Die Allokation stammt vom ausführenden Thread.

| Probe | Zeit B / C (ms) | Zeit C/B [95-%-KI] | Allokationsbytes B / C | Allokation C/B [95-%-KI] |
| --- | ---: | ---: | ---: | ---: |
| Streifen mit je 1’024 Segmenten | 1,676 / 1,218 | 0,726 [0,682–0,772] | 6’004’464 / 5’425’195 | 0,903 [0,900–0,905] |
| Kämme mit je 128 Zähnen | 3,006 / 0,995 | 0,324 [0,313–0,336] | 4’138’358 / 2’883’006 | 0,697 [0,696–0,697] |
| Gemischter Rand mit 16 Nachbarn | 0,776 / 0,562 | 0,696 [0,652–0,742] | 2’195’220 / 1’599’742 | 0,728 [0,726–0,730] |
| 256 disjunkte Multi-Komponenten | 35,902 / 1,054 | 0,028 [0,026–0,031] | 120’562’704 / 3’568’421 | 0,030 [0,029–0,030] |
| Lücke mit 256 Inseln | 12,563 / 2,933 | 0,235 [0,228–0,244] | 23’569’912 / 7’455’661 | 0,316 [0,316–0,317] |

Alle direkten Zeit- und Allokationsziele sind erreicht. Der grosse
gemischte Rand reduziert die Allokation um 27,2 %. Die vollständigen
Einzelproben stehen unter `p44/direct`, die separaten Zähler unter
`p44/counts`.


### Speicherdiagnose und verbleibende geometrische Arbeit

Die Profile verwenden separate frische JVMs. Die natürliche
Messung zählt exakte Threadallokation in Aufnahme und Abschluss.
Ein eigener Kontrollprozess misst an denselben Grenzen den Live-Heap
nach GC. Beide Messungen tragen zur Untersuchung der unentschiedenen
RSS-Zellen bei. Die folgende Auswahl enthält alle zehn Fälle mit
Punktschätzer höchstens 1 und oberer RSS-Grenze über 1. In allen
22 profilierten Zellen stimmen die logischen Storebytes und Einträge
an beiden Phasengrenzen überein.

| Profilzelle | Threadallokation gesamt B / C (MiB) | Live-Heap am Abschluss B / C (MiB) | Logische Storebytes am Abschluss je Lane |
| --- | ---: | ---: | ---: |
| scalar-24-mvstore | 3’771,06 / 3’776,74 | 66,02 / 66,11 | 35’080’851 |
| geometry-mvstore | 1’238,34 / 1’120,13 | 17,93 / 17,99 | 6’094’122 |
| scalar-23-file-pool | 3’010,42 / 3’006,47 | 53,54 / 53,47 | 34’600’899 |
| so-buildings-mvstore | 8’221,30 / 8’137,42 | 52,16 / 53,25 | 14’363’333 |
| so-geology-mvstore | 3’412,44 / 3’270,03 | 13,28 / 13,24 | 1’945’383 |
| so-buildings-file-pool | 7’827,76 / 7’724,52 | 29,93 / 29,95 | 14’363’333 |
| so-geology-file-pool | 3’379,38 / 3’195,52 | 10,17 / 10,21 | 1’945’383 |
| unique-four-23-memory | 856,10 / 862,55 | 51,17 / 51,15 | 22’759’672 |
| unique-four-23-mvstore | 1’228,83 / 1’226,44 | 46,15 / 46,39 | 23’159’672 |
| unique-four-23-file-pool | 833,10 / 848,64 | 38,03 / 38,06 | 22’759’672 |
| unique-text-23-memory | 538,50 / 539,55 | 26,66 / 26,55 | 9’044’877 |
| unique-composite-24-memory | 1’352,43 / 1’359,30 | 46,76 / 46,71 | 23’181’042 |
| p2-reference-24-file-pool | 533,98 / 531,00 | 7,59 / 7,54 | 6’196’714 |
| area-23-memory | 15’411,04 / 15’297,60 | 11,50 / 11,55 | 6’499’664 |
| area-24-memory | 15’471,09 / 15’242,29 | 11,60 / 11,62 | 6’553’234 |
| without-gaps-24-mvstore | 16’940,37 / 15’518,81 | 13,97 / 13,95 | 6’510’223 |
| fff-ag-complete-mvstore | 7’933,76 / 7’068,18 | 62,53 / 62,40 | 43’983’495 |
| fff-ag-complete-file-pool | 7’830,59 / 6’955,26 | 23,81 / 23,88 | 43’830’519 |

Bei Vierfach-UNIQUE auf Memory und File-Pool sowie Composite/WHERE
auf Memory zeigte die erste natürliche Abschlussmessung 10,55, 16,10
und 8,35 MiB mehr Threadallokation. Die zusätzlichen natürlichen Paare
mit demselben gegen beide Lanes kompilierten Sondenquelltext und
entgegengesetzter Reihenfolge zeigen für alle drei Zellen wechselnde
Richtungen der Gesamtallokation. Ihre Modelle erreichen keinen
geänderten Geometriepfad. Das Methodenprofil für Vierfach-UNIQUE auf
File-Pool weist null lokale Topologieaufrufe aus. Die Live-Werte und
die Storegrössen geben keinen Hinweis auf zusätzliche persistente
Geometrieobjekte. Die Stichproben lassen die formalen RSS-Gates offen.

Die JFR-Stichprobengewichte schätzen Allokationen. Sie sind getrennt
von den exakten Threadzählern ausgewiesen. Heapwerte stammen aus
beobachteten GC-Phasengrenzen.

| JFR-Zelle | GCs B / C | GC-Pausen B / C (ms) | Allokationsschätzung B / C (MiB) | Max. Heap-used B / C (MiB) | Max. Heap-committed B / C (MiB) | Höchster Heap-used nach GC B / C (MiB) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| area-23-memory | 59 / 59 | 135,59 / 134,85 | 15’186,16 / 15’119,90 | 432,01 / 433,93 | 567,00 / 567,00 | 93,48 / 95,40 |
| area-24-memory | 59 / 59 | 138,82 / 141,29 | 15’495,11 / 15’203,13 | 434,82 / 433,88 | 567,00 / 567,00 | 95,82 / 94,88 |
| fff-ag-complete-mvstore | 49 / 47 | 151,75 / 134,85 | 8’073,70 / 7’284,42 | 762,19 / 614,50 | 845,00 / 672,00 | 449,50 / 508,50 |
| so-geology-mvstore | 23 / 22 | 52,67 / 51,59 | 3’346,67 / 3’042,54 | 201,40 / 201,21 | 310,00 / 310,00 | 22,27 / 19,02 |
| unique-four-23-file-pool | 7 / 7 | 26,69 / 28,66 | 838,53 / 805,25 | 176,04 / 175,02 | 258,00 / 258,00 | 46,88 / 45,56 |
| without-gaps-24-mvstore | 64 / 59 | 148,06 / 133,15 | 16’931,57 / 15’445,71 | 422,44 / 422,60 | 567,00 / 567,00 | 83,88 / 84,12 |

Das FFF-Profil auf MVStore zeigt weniger Threadallokation und eine
niedrigere beobachtete Heap-Commit-Spitze auf C. Der höchste unmittelbar
nach einer gewöhnlichen GC gemessene Heap-used liegt dagegen höher.
Der unabhängig an der Abschlussgrenze gemessene Live-Heap sinkt von
62,53 auf 62,40 MiB. Die Profile liefern keinen Anhaltspunkt für eine zusätzliche
Dauerretention. Der Peak-RSS-Befund von 1,049963 bleibt offen.

Die getrennten Methodenprofile zeigen den Unterschied zwischen direkter
Geometrieprobe und Gesamtprozess. Bei Native AREA 2.3 finden 9’462
`within`-Aufrufe auf beiden Revisionen statt. Native AREA/MULTIAREA 2.4
geht von 9’510 auf 9’462. In beiden Profilen qualifiziert sich keine
Richtung für die kontaktfreie Verkürzung. Die vorbereiteten synthetischen
Ränder teilen viele echte Kontakte, deren Fragmente und Zeugen relevant
bleiben. Bei WithoutGaps fallen im instrumentierten MVStore-Profil
weiterhin 9’462 `within`-Aufrufe an. Die Gap-Phase allein sinkt von
0,325 auf 0,029 s. In der produktiven FFF-Lieferung fällt die Zahl
der `within`-Aufrufe von 32’514 auf 13’299. Inklusive Methodenlaufzeiten
sind technische Profile und die Phasenanteile überlappen.

Rohdaten stehen unter `p44/memory-phases`, `p44/memory-fff`,
`p44/geometry-profiles` und `p44/phase-allocation-{BC,CB}`.


### Historische Speicherbefunde

Die P3-Entscheidung gilt für den vermessenen Stand `7793e335` mit
sieben unentschiedenen Zeitgates und sechs belegten Peak-RSS-Zunahmen.
Gegen die P4-Basis B ergibt sich für dieselben sechs RSS-Zellen folgendes
Bild.

| Zelle | Peak-RSS C/B [95-%-KI] | P4-Befund |
| --- | ---: | --- |
| Gebäude SO / MVStore | 1,006201 [0,982209–1,030779] | Offen |
| Gebäude SO / File-Pool | 0,963153 [0,942261–0,984507] | Bestanden |
| Geologie SO / File-Pool | 0,997996 [0,942297–1,056986] | Unentschieden |
| Vierfach-UNIQUE / Memory | 0,999060 [0,989853–1,008353] | Unentschieden |
| TEXT-UNIQUE / Memory | 0,999009 [0,995479–1,002551] | Unentschieden |
| P2-Referenz / Memory | 1,001298 [0,990938–1,011766] | Offen |

Geologie SO auf MVStore ist gegenüber B schneller und benötigt weniger
Peak-RSS. Der separat wiederholte historische Vergleich mit dem
Vor-PR-44-Stand `101bfca9a569cd339848e13749f8acb09f25ef04` ergibt
3,39 / 2,81 s Median und den Zeitquotienten
0,834044 [0,804705–0,864453]. Peak-RSS liegt bei 361,69 / 384,85 MiB
Median und beim Quotienten 1,063347 [1,038002–1,089311]. Der historisch
höhere Speicherbedarf bleibt damit nachweisbar. Beide Lanes prüfen
15’195 Objekte vollständig mit gleichen Berichten. Der originale
Artefaktsatz wurde hashgeprüft. Rohdaten stehen unter
`p44/historical-geology`.

### Vergleich mit ilivalidator 1.15.1

Der Referenzlauf verwendet das eingefrorene Release aus P3 mit gleicher
Java-, Heap- und GC-Konfiguration. Die Release-ZIP hat SHA-256
`7e5d1f8461b1a53966e245690c75fdefffc0cd7d07645e6eae10a81174155a`,
das Haupt-JAR
`194f58e572f7ca532c7c547f5a8b351a7b28c3f5e41b4c837004aa852bfe3e1f`.
Die Vorprüfung umfasst 35 Fälle je Lane. Gemeinsame native Grenzen,
bewusste Überlappungen, Bogenstützpunkt und Z, Lochlage, Selbstschnitt
und die WHERE-Lücke unterscheiden ausgeführte Prüfumfänge.
Die Befehle, Hashprüfungen und vollständigen Ausgaben stehen unter
`p44/reference`.

| Geometriefall | Objekte / Exit C / Referenz | Zeit C / Ref. (s) | Peak-RSS C / Ref. (MiB) | Bedeutung der Vorprüfung |
| --- | --- | ---: | ---: | --- |
| Native AREA 2.3 | 1’315 / 0 / 1 | 8,18 / 1,55 | 699,1 / 416,0 | Die Referenz meldet 27 lokale Schnitte und überspringt die AREA-Topologie. |
| Native AREA/MULTIAREA 2.4 | 1’327 / 0 / 1 | 8,17 / 1,96 | 700,0 / 420,3 | 28 lokale Schnittmeldungen in der Referenz und übersprungene AREA-Topologie. Die Gegenproben belegen die unterschiedliche Behandlung von Bogenstützpunkt und Z. |
| SURFACE mit WithoutGaps | 1’315 / 0 / 1 | 7,96 / 2,26 | 641,1 / 503,7 | Die Referenz führt den Set-Constraint aus und findet die erwartete Loch- bzw. WHERE-Lücke. Im gültigen Hauptfall meldet sie 27 zusätzliche lokale Schnitte. |
| Vollständige FFF-Lieferung | 19’123 / 5 / 0 | 7,39 / 8,04 | 826,3 / 906,6 | AREA wird in beiden Lanes ausgeführt. Die Referenz meldet eine andere Coverage für `METAOBJECT.NameUnique`. Die Prüfungen der nativen Transferidentität unterscheiden sich. |

Die vier Zeilen stammen aus einmaligen ungewerteten Vorprüfungen. Für
diese unterschiedlichen Prüfumfänge ist kein Zeitgewinn belegt. Beide
vollständigen SO-Lieferungen enthalten ausschliesslich gerade Grenzen.
Geometrische Positiv- und Fehlerkontrollen mit ihren Originalmodellen
belegen eine vergleichbare lokale Prüfung. Beide Lanes verarbeiten
112’210 beziehungsweise 15’195 Objekte bis zum Ende mit Exitcode 0.

| SO-Lieferung | Zeit C / Referenz (s) | Zeitquotient [95-%-KI] | Peak-RSS C / Referenz (MiB) | RSS-Quotient [95-%-KI] |
| --- | ---: | ---: | ---: | ---: |
| Gebäude | 5,290 [4,990–5,600] / 9,105 [8,920–9,470] | 0,576105 [0,557040–0,595823] | 670,67 [627,58–707,72] / 368,88 [360,77–400,30] | 1,780830 [1,615939–1,962547] |
| Geologie | 2,795 [2,670–3,340] / 4,115 [3,960–4,230] | 0,693237 [0,625072–0,768836] | 382,22 [376,52–448,11] / 356,26 [350,58–375,45] | 1,116064 [1,045918–1,190915] |

Die sechs alternierenden Paare je SO-Lieferung erfüllen das
20-%-Zeitziel der Referenzmessung und weisen für C einen höheren
Peak-RSS nach. C läuft auf MVStore, die Referenz mit dem unveränderten
P3-Backend und `--allObjectsAccessible`. Der Zeitbefund gilt für
diese beiden Lieferungen mit abgeglichenem Prüfumfang.


### Kontrollmessung auf Fehlerpfaden

Die drei längeren orientierenden Fehlerläufe wurden je mit zwei
ungewerteten und acht gewerteten alternierenden Paaren überprüft.
Alle Berichte blieben vollständig, einschliesslich der Obergrenze
von 16 Diagnosen und der korrekten Gesamtzahl der Verletzungen.

| Fehlerfall | Geprüfte Objekte / Verletzungen | Zeit C/B [95-%-KI] | Peak-RSS C/B [95-%-KI] |
| --- | ---: | ---: | ---: |
| Skalare 2.3 mit gemischten Fehlern | 60’036 / 3 | 0,986308 [0,935923–1,039405] | 1,018683 [0,999505–1,038229] |
| Beschädigter P2-Referenzbestand auf File-Pool | 13’200 / 3 | 0,995543 [0,958850–1,033640] | 1,011934 [0,991270–1,033030] |
| Skalare 2.4 mit häufigen Fehlern | 60’036 / 30’000 | 0,981804 [0,942909–1,022303] | 1,009202 [0,996464–1,022102] |

Die Fehlerpfad-Intervalle umfassen 1. Die Rohdaten stehen unter
`p44/damage-pairs`.

### Unabhängige Reviews und Abschluss

Alle Schritte verwenden OpenCode 2.3.0 mit der bestätigten
Anbieter-/Modell-ID `deepseek/deepseek-flash`. Die Protokolle zu P4.0
bis P4.3 mit Revisionen, Diffs und Behandlung der Befunde stehen in
`review`, `review-followup`, `p41/review*`, `p42/review`,
`p42/followup/review` und `p43/review*` unter
`build/validator-benchmark/p4`. Die unabhängige Abschlussprüfung in
`p44/review*` enthält den geprüften Diff, Rohdatenhashes und das
Verdikt vor den Abnahmeentscheidungen des Auftraggebers. Die Arbeitszähler
und die Nachrechnung aus 1’452 Prozesszeilen bleiben unter
`p44/counts` und `p44/main-independent.tsv` erhalten.

Der vermessene Produktstand C bleibt fixiert. Die Dokumentation weist
die Zeit- und RSS-Nachweise an den ursprünglichen Abnahmeschwellen aus.
Die bekannte externe Normabweichung
`RSU.T16a` und ein allfälliger neuer Nachweis für verkürzte
Einschlussprüfungen bei echten Kontakten oder unentscheidbaren
Bogenstrahlen bleiben separate spätere fachliche Entscheidungen.

### Abnahmeentscheidung des Auftraggebers und gezielte Nachmessung

Der Auftraggeber hat am 2. Dezember 2026 für den fixierten Produktstand
`f4fd6cc6` **23 Zeit-Zellen und 18 Peak-RSS-Gates ausdrücklich als
Ausnahmen akzeptiert**.
Die Einstufungen der Hauptkampagne und die ursprünglichen Schwellen
bleiben wie ausgewiesen. Der Geometriepilot `c652419b` wurde verworfen.
Seine Messungen und fachlichen Gegenproben liegen getrennt unter
`build/validator-benchmark/p4/last-pilot`.

Bei allen sechs synthetischen Zellen ist das Verfehlen des
15-%-Ziels als Ausnahme akzeptiert. Das betrifft AREA 2.3, AREA 2.4 und
WithoutGaps 2.4, jeweils auf Memory und MVStore. Fünf dieser Zellen
bestehen das allgemeine Zeitgate. Bei AREA 2.3 auf MVStore wird dieses
allgemeine Gate nachgemessen. Die fünf vollständig entschiedenen
synthetischen Zeit-Zellen und die 18 allgemeinen Zeit-Ausnahmen ergeben
die 23 akzeptierten Zeit-Zellen.

Die übrigen ausdrücklich akzeptierten Ausnahmen sind in der folgenden
Tabelle nach Messgrösse aufgeführt. Die erste Spalte verwendet die
Datensatznamen der Hauptkampagne.

| Zelle | Akzeptierte Zeit-Ausnahmen | Akzeptierte Peak-RSS-Ausnahmen |
| --- | --- | --- |
| `scalar-23` | Memory, MVStore, File-Pool | Memory, File-Pool |
| `scalar-24` | Memory, MVStore, File-Pool | Memory, MVStore |
| `so-buildings` | File-Pool | — |
| `unique-four-23` | Memory, MVStore, File-Pool | Memory, MVStore, File-Pool |
| `unique-text-23` | Memory, MVStore | Memory, MVStore |
| `unique-composite-24` | Memory, MVStore | Memory, MVStore |
| `p2-reference-24` | Memory, File-Pool | Memory, File-Pool |
| Singlepass XTF 2.3 und 2.4 | beide Kontrollen | — |
| `area-23` | — | Memory |
| `area-24` | — | MVStore |
| `without-gaps-24` | — | Memory, MVStore |
| `fff-ag-complete` | — | File-Pool |
| **Anzahl** | **18 allgemeine Zeitgates** | **18 Peak-RSS-Gates** |

Die acht ausgewählten Zellen decken die verbleibenden zwei allgemeinen
Zeitgates und acht RSS-Gates ab. Sie laufen erneut gegen `a613a045`, je mit
zwei ungewerteten und 20 gewerteten alternierenden Prozesspaaren. Die
Nachmessung verwendet die eingefrorenen Artefakte, Eingaben und JVM-Flags
der Hauptkampagne. Sie verwendet dieselben Kriterien für Abschluss,
Objektzahl, Diagnosen, Store-Bereinigung und Berichtsparität. Die erste
Messreihe bleibt als eigenständiger Nachweis erhalten. Die Nachmessung
wird separat ausgewertet, mit den gleichen gepaarten 95-%-Intervallen
und den ursprünglichen Schwellen für Zeit und Peak-RSS. Beide Reihen
werden gemeinsam betrachtet, wenn die Befunde voneinander abweichen.

| Nachmesszelle | Offene Messgrössen |
| --- | --- |
| `scalar-23` / MVStore | Peak-RSS |
| `scalar-24` / File-Pool | Peak-RSS |
| `so-buildings` / MVStore | Peak-RSS |
| `so-geology` / File-Pool | Peak-RSS |
| `p2-reference-24` / MVStore | Zeit und Peak-RSS |
| `area-23` / MVStore | allgemeines Zeitgate und Peak-RSS |
| `area-24` / Memory | Peak-RSS |
| `fff-ag-complete` / MVStore | Peak-RSS |

Das Aufrufprotokoll, die Rohdaten, der lokale Messskriptdiff und die
Auswertung liegen unter `build/validator-benchmark/p4/p44/gate-recheck`.

### Ergebnis der Nachmessung

Alle 352 Prozesse erfüllten die erwarteten Exitcodes, Objektzahlen,
Diagnosen und Bereinigungskriterien. Die vollständigen Berichte stimmen
mit der Hauptkampagne überein. FFF schliesst wie zuvor mit 19’123
Objekten, null Verletzungen und Exitcode 5 wegen der bekannten offenen
`METAOBJECT.NameUnique`-Prüfung ab. Die Artefakt- und Eingabeprüfsummen
stimmen mit der Hauptkampagne überein. Beide Reihen sind separat
ausgewertet.

| Zelle / Messgrösse | Hauptkampagne R [95-%-KI] | Nachmessung R [95-%-KI] | Median B / C der Nachmessung | Status der Nachmessung |
| --- | ---: | ---: | ---: | --- |
| `scalar-23` / MVStore · Peak-RSS | 1,01520 [0,98149–1,05005] | 0,99232 [0,96111–1,02454] | 475,2 / 471,3 MiB | Unentschieden |
| `scalar-24` / File-Pool · Peak-RSS | 1,00831 [0,96712–1,05125] | 1,01375 [0,98663–1,04161] | 405,5 / 410,3 MiB | Offen |
| `so-buildings` / MVStore · Peak-RSS | 1,00620 [0,98221–1,03078] | 0,98598 [0,95488–1,01809] | 669,9 / 647,5 MiB | Unentschieden |
| `so-geology` / File-Pool · Peak-RSS | 0,99800 [0,94230–1,05699] | 1,03798 [0,97798–1,10165] | 405,8 / 440,3 MiB | Offen |
| `p2-reference-24` / MVStore · Zeit | 1,02008 [0,99909–1,04150] | 0,97908 [0,91531–1,04729] | 1,170 / 1,150 s | Unentschieden |
| `p2-reference-24` / MVStore · Peak-RSS | 1,00118 [0,99309–1,00933] | 1,00566 [0,99457–1,01687] | 297,6 / 298,3 MiB | Offen |
| `area-23` / MVStore · Zeit | 0,99424 [0,98068–1,00798] | 1,00541 [0,97143–1,04059] | 5,090 / 5,035 s | Unentschieden |
| `area-23` / MVStore · Peak-RSS | 1,00238 [0,98589–1,01914] | 1,00294 [0,97843–1,02807] | 712,1 / 713,6 MiB | Offen |
| `area-24` / Memory · Peak-RSS | 1,01062 [0,99224–1,02934] | 1,00843 [0,98287–1,03465] | 687,8 / 691,2 MiB | Offen |
| `fff-ag-complete` / MVStore · Peak-RSS | 1,04996 [0,99705–1,10568] | 0,96225 [0,89611–1,03328] | 840,5 / 849,0 MiB | Unentschieden |

Die Nachmessung stuft alle zehn Gates als offen oder unentschieden ein.
Keines der Intervalle belegt eine Regression. Der FFF-RSS-Schätzer
wechselt von +5,00 % auf −3,77 %. Bei FFF liegt der Median der
Nachmessung auf C höher. Das Gate bewertet den gepaarten Quotienten.
Geologie SO auf File-Pool hat in der Nachmessung mit +3,80 % und einer oberen
Grenze von +10,16 % den auffälligsten RSS-Befund. Die vier übrigen
RSS-Schätzer über 1 liegen bei höchstens +1,38 %. Für die Laufzeit von
AREA 2.4 auf Memory gilt weiterhin das allgemeine Zeitgate aus der
Hauptkampagne, das die Zelle bestanden hat. Die ergänzende Zeitmessung
aus der RSS-Nachmessung bleibt für diese Zelle unentschieden.

Für die drei RSS-Zellen mit `R ≤ 1 < U` liegen separate Phasenprofile
vor. Die Hauptkampagne enthält die Profile für Gebäude SO und FFF auf
MVStore. Für `scalar-23` auf MVStore lief die gleiche Sonde nach der
Nachmessung in getrennten Prozessen. In den beiden natürlichen Paaren
mit entgegengesetzter Reihenfolge änderte sich die Threadallokation bis
zum Abschluss um +0,94 beziehungsweise −12,71 MiB. Der nach GC beim
Abschluss beobachtete Live-Heap lag bei 65,96 MiB auf B und 66,13 MiB
auf C. Die logische Storegrösse betrug in beiden Lanes 35’080’899 Bytes.
Die beiden Paare zeigen keine gleichgerichtete Allokationszunahme.
Das Peak-RSS-Intervall bleibt unentschieden. Die Rohprofile liegen unter
`gate-recheck/scalar-23-mvstore-profile` und
`gate-recheck/scalar-23-mvstore-allocation-replay`.

Die unabhängigen Reviews der Nachmessung verwenden OpenCode 2.3.0 mit
`deepseek/deepseek-flash`. Protokolle und geprüfte Diffs liegen unter
`gate-recheck`.

### Abschliessende Abnahmeentscheidung

Der Auftraggeber hat auch die beiden nachgemessenen allgemeinen
Zeitgates für `area-23` und `p2-reference-24` auf MVStore sowie alle acht
nachgemessenen Peak-RSS-Gates ausdrücklich als Ausnahmen akzeptiert.
Die zehn Entscheidungen beziehen sich auf die Zellen und Befunde der
Tabelle unter [Ergebnis der Nachmessung](#ergebnis-der-nachmessung).

| Pflichtmatrix | Messtechnisch bestanden | Als Ausnahme akzeptiert | Offene Abnahmeentscheidungen |
| --- | ---: | ---: | ---: |
| Zeit-Zellen | 8 | 25 | 0 |
| Peak-RSS-Gates | 5 | 26 | 0 |

Damit ist die P4-Gesamtabnahme für `f4fd6cc6` abgeschlossen. Die
Ausnahmen gelten für diesen Produktstand. Die ursprünglichen
Grenzwerte, die Messergebnisse beider Reihen und die bekannten Grenzen
des ilivalidator-Vergleichs sind im Bericht ausgewiesen.
