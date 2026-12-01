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
