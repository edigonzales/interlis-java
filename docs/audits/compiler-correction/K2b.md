# K2b – Deklarationsart, Topic- und Klassenvererbung

Paketbasis `6ea01ecd627a16c6d27d7faa3bfebcacbc55b7ff` auf
`codex/compiler-correction`, Produktbasis `9eca0c4218729e0ebf6970b605eaac4fddbde9f0`
und Audit-Tip `6c979afd3f384b89a8561785b9cd58c6c06d638f`. Index und Arbeitsbaum
waren beim Start sauber. Die Produktbasis ist Vorfahr des Paketstands.
P2 und A1 im Korrekturplan, C9-Einzelentscheide und die Phasen C4.1 und C4.3
wurden mit ihren Originalproben lesend verwendet. Die verwendeten
Auditberichte und Modellarchive wurden byteweise gegen den Audit-Tip
verglichen. Die Nachprüfung bestätigt 17 bytegleiche Dateien und hält
deren SHA-256 in `build/k2b/verify/audit-inputs.sha256` fest. K2a liefert
die Vorgängernachweise für C1 und C3.

## Einzelentscheide und Normbelege

| ID | Entscheid und Beobachtung |
|---|---|
| C1-06 | **BEREITS BEHOBEN** in K2a. Die kanonische Typnamensdiagnose mit verwandter erster Deklaration liegt weiterhin in der vorhandenen Namensraumprüfung. |
| C3-01, C3-02, C3-05 | **BEREITS BEHOBEN** in K2a. Die Namensverwendung am Quellanker, explizite Modellqualifikation und der geschlossene Domänenzyklus bleiben von der Prüfung gebundener Basen getrennt. Der Compiler-Modullauf umfasst die K2a-Regressionen. |
| C3-03 | **BEREITS BEHOBEN** in K2a für lokale Attributduplikate. Der K2b-Kontrollfall meldet `SCOPE_ATTRIBUTE_NAME_UNIQUE` für das zweite lokale Assoziationsattribut mit `EXTENDED`. Beide Attribute haben leere Override-Kanten. Echte vererbte Attribut-Overrides behalten Ziel-ID und Slot. |
| R-C3-02 | **BEREITS BEHOBEN** in K2a für die lokale falsche Override-Kante. Die behauptete lokale Schemafreigabe bleibt **WIDERLEGT/ERLEDIGT**. K2b erfasst die korrespondierende Kollision mit einem geerbten Member unter C4.3-03. |
| C4.1-03 | **BEHOBEN.** In 2.4 weist `TYPE_MODEL_CONTENT` den `CONTEXT Catalog` im Typenmodell zurück. Im normalen Modell bindet der Kontext `General → [Local]`. Das Typenmodell mit allein den Domänen bleibt gültig. 2.4 §§3.5.1, 3.8.8 S. 32–33, 58. Die Ausnahmen 02 und 03 führen weder GENERIC-Kontexte noch eine allgemeine Freigabe für weitere Deklarationsfamilien ein. |
| C4.1-04 | **BEHOBEN.** `METAOBJECT_CLASS_KIND` prüft die Klassenfamilie und die Modellart am Deklarationsort der gebundenen Objektklasse. Der richtige Kopf liefert `Root.B.item → Library.T.Entry`. Normaler oder gekreuzter Bibliothekskopf sperrt beide Korbarten in beiden Editionen. Die Zusatzprobe prüft `SCALSYSTEM` und den fehlenden Vorfahren. Ein normaler Verbraucher kann einen Korb für Klassen aus einer importierten REFSYSTEM-Bibliothek deklarieren. Die eingebaute Klasse für den Zeitkorb behält ihre Identität. Die Modellinhaltsempfehlungen in §§2.5.1/3.5.1 S. 26–27/32–33 bleiben von der Ortsregel für tatsächlich verwendete Metaobjekte getrennt. 2.3 §§2.10.1, 2.16 S. 57, 71 und 2.4 §§3.10.1, 3.16 S. 73–74, 93. |
| C4.1-05 | **BEHOBEN.** In 2.4 führt das offene lokale oder über eine Zwischenstufe geerbte `Item` zu `ABSTRACT_TOPIC`. Eine fremde Klasse ersetzt die Spezialisierung nicht. Das abstrakte Kindtopic und die echte Konkretisierung bleiben zulässig. `Complete.baseType` zeigt auf `Item`, `Complete.value.overrides` auf `Item.value`. Eine konkrete Spezialisierung im Vorfahrentopic genügt auch dem Nachfolger. 2.4 §§3.5.2–3 S. 34–37. Die schon geprüfte 2.3-Klassenregel betrachtet offene geerbte Klassen ebenso über ihre gebundenen Kanten. Dadurch wird auch `Child` mit dem fachfremden `Special` abgewiesen. Die 2.3-Kontrolle mit einer abstrakten Struktur im konkreten Topic bleibt gültig. |
| C4.1-06 | **BEHOBEN.** Beide Editionen akzeptieren das leere konkrete Kind einer leeren abstrakten Basis, mit gebundener `baseTopic`. Eine fachfremde Domäne als Füllinhalt ist entbehrlich. 2.3 §2.5.2 S. 28–29 und 2.4 §3.5.2 S. 34–35. |
| C4.3-01 | **BEHOBEN.** Alle sechs Zuordnungen in beiden Editionen liefern dieselben Topic-, Klassen- und Assoziationskanten. Der Vorgänger sperrt in beiden Editionen `012`, `102` und `201`. Die kanonischen Endkanten lauten `Abschluss.T2 → Zwischen.T1`, `Abschluss.T2.Ding → Zwischen.T1.Ding` und `Abschluss.T2.Paar → Zwischen.T1.Paar`. Der bereits gesetzte EXTENDED-Marker der Vorgängerklasse ist kein Verbot einer weiteren namensgleichen Fortsetzung. 2.3 §§2.4, 2.5.3 S. 26, 30 und 2.4 §§3.4, 3.5.3 S. 31–32, 37. |
| C4.3-02 | **BEHOBEN.** `EXTENDED_CLASS_CONFLICT` wird für konkrete Konkurrenz mit derselben Basis-ID im Ursprungstopic, Zwischen- oder aktuellen Topic gemeldet. Ohne `Side` bindet die Fortsetzung über die Lücke direkt `Base.Item`. Ohne Fortsetzung bleibt die explizite Erweiterung `Side` gültig. 2.3 §2.5.3 S. 30 und 2.4 §3.5.3 S. 37. |
| C4.3-03 | **BEHOBEN.** `ROLE_ATTRIBUTE_CONFLICT` sperrt die Kollision mit und ohne EXTENDED sowie die umgekehrte Artkollision. Im zurückgewiesenen Graphen bleibt Slot 1 die geerbte Rolle `Root.right`, das Attribut `Leaf.right` trägt keine Override-ID. In Gegenrichtung bleibt Slot 2 `Middle.value`. Die positive Assoziationskette behält die Rollenverengung und das Attribut-Override. 2.3 §§2.5.4, 2.6.1, 2.7.1 S. 30–34 und 2.4 §§3.5.4, 3.6.1, 3.7.1 S. 38–39, 42–44. |
| C4.3-04 | **BEHOBEN.** Sicht- und Assoziationsköpfe mit EXTENDED und EXTENDS ergeben `EXTENDED_EXPLICIT_BASE`. Explizites EXTENDS allein bindet den benannten Vorgänger. EXTENDED allein bindet die gleichnamige Deklaration des Vorgängertopics. 2.3 §§2.4, 2.7.1, 2.15 S. 26, 34, 67 und 2.4 §§3.4, 3.7.1, 3.15 S. 31–32, 42–43, 88. |
| C4.3-06 | **BEHOBEN** für die beziehungsbeteiligte Basisklasse. `Kind EXTENDS Erste.A` allein mit DEPENDS ON ergibt `CLASS_RELATION_TOPIC`. Die unbeteiligte Klasse und die Übernahme von `Erste` mit Topic-EXTENDS bleiben gültig. Die öffentliche Kontrolle zeigt die Klassenbasis-ID und das tatsächliche Rollenziel. 2.3 §2.5.3 S. 30 und 2.4 §3.5.3 S. 37. **OFFENE AUSLEGUNG** für eine Beziehung, die erst am Kind entsteht. Eine Regel an der Basisklasse lässt die erst dort definierte Beziehung zu. Eine Regel an beiden Enden der Klassenvererbung würde auch diesen Fall zurückweisen. |
| C4.3-07, R-C4.3-03 | **BEHOBEN.** Konkrete Attribute gegen eine ausdrücklich abstrakte Quelldomäne mit `TEXT*8` oder `0.0..100.0` ergeben `ATTRIBUTE_ABSTRACT_DOMAIN`. Der Test erfasst in 2.4 auch die Verwendung als Listenelement. Die echte konkrete Spezialisierung erscheint als Referenzziel im Schema. Das markierte abstrakte Attribut bleibt gültig. Eingebaute `ANYOID`-Attributtypen und die besondere Vollständigkeitsprüfung von `LineCoord` behalten ihre bestehenden Regeln. 2.3 §2.6.1 S. 31 und 2.4 §3.6.1 S. 38. |

### A1 und angrenzende Zuständigkeiten

- **C0-04, R-C0-01 – OFFENE AUSLEGUNG.** Für `P.T.S EXTENDS P.S`
  sind die Ablehnung wegen äusserer Namenskollision und die Freigabe
  der explizit qualifizierten Spezialisierung die zwei Auslegungen.
  K2a prüfte das Paar `S/S2`. K2b prüfte den gepinnten ARP-Bestand mit
  getrennten Versuchscaches erneut. Vorgänger und Kandidat melden
  dieselben sieben `SCOPE_OUTER_TYPE_NAME`-Diagnosen, ili2c meldet Erfolg.
  Damit bleiben B4/B4v/B5 für Original-ARP fachlich unvergleichbar.
- **C3-06, C3-07, C3-08, C3-09** führen die A1-Entscheide in
  [K2a](K2a.md#norm-und-profil) fort. Sie betreffen Namensüberdeckung,
  Importzyklen, Entscheidung 09 und die Priorität von Benutzerimporten.
- **C4.1-10 – OFFENE AUSLEGUNG.** Im gedruckten 2.3-Modell
  `Kanton.TKanton` bleibt `K` ohne konkrete Spezialisierung.
  Das Original wird in beiden Hosts abgelehnt. Mit `TKanton (ABSTRACT)`
  akzeptieren beide. Die Lesart des gedruckten Beispiels würde das
  ursprüngliche Topic freigeben. 2.3 §3.3.4.2 S. 82–85 gegenüber der
  ausdrücklichen Konkretisierungsregel in 2.4 §3.5.2 S. 34.
- **C4.1-11 – OFFENE AUSLEGUNG.** Eine konkrete Klasse im normalen
  Modellrumpf bleibt zulässig. Die alternative allgemeine
  ABSTRACT-Pflicht würde sie zurückweisen. §§2.5.1/3.5.1 und 2.5.3/3.5.3
  liefern dafür keine ausdrückliche Markierungspflicht. Anhang A
  bezeichnet den dargestellten internen Modelltext als nicht kompilierbar.
- **C4.3-11, R-C4.3-04 – OFFENE AUSLEGUNG.** `ABSTRACT, FINAL` ohne
  Kind bleibt zulässig. Die alternative Lesart weist den Kopf bereits
  zurück. Beide Editionen sperren das Kind über `OBJECT_FINAL`, ohne
  FINAL wird die Kontrollquelle akzeptiert. 2.3 §§2.2.5, 2.5.3 S. 24,
  30 und 2.4 §§3.2.5, 3.5.3 S. 28–29, 37.
- **R-C4.3-05 – OFFENE AUSLEGUNG.** Die Konkurrenzregel nennt die
  Basis-Klasse. Der Strukturzwilling ergibt weiterhin Produkt/Referenz
  0/1, der Assoziationszwilling 0/0. Eine Übertragung der Klassenregel
  würde die konkurrierende Struktur- und Assoziationsfortsetzung sperren.
- C4.1-09, die übrigen SDK-Abfragebefunde aus C3/C4.1/C4.3, die
  LIST-Kardinalität aus C4.3-05 und die eigenständigen Rollenregeln bleiben
  den im Korrekturplan vorgesehenen Paketen zugeordnet.

## Umsetzung und Verträge

Die Topicprüfung verwendet die fertig gebundenen Topic- und Objektbasen.
Der lokale Klassenaufbau enthält keine von der Quellreihenfolge
abhängige Prüfung aufgebauter Nachbarsymbole mehr. Die Prüfung
konkurrierender Spezialisierungen verwendet Basis-IDs und den
Topic-Pfad. Sie ersetzt die Suche nach Namen in direkten Basistopic-Kindern
und die ungenutzte Unterklassensammlung. Für Einzelvererbung prüft
`TopicBindings` die gebundenen effektiven Rollen im Basistopic-Verbund.
Die Slotbelegung prüft die Memberart am vorhandenen Slot vor dessen
Ersatz. Der Artkonflikt nennt den Namen der geerbten Deklaration als
verwandte Quellstelle. Die Typprüfung verwendet den vorhandenen Alias-Pfad und bei
Collections den Elementtyp. Metadaten verwenden die deklarierte Modellart
auch während des bedarfsweisen Aufbaus importierter Klassen. Die Binder
verwenden die vorhandenen Laufphasen und unveränderlichen Ergebnisformen.

Die Java-SDK-Version **0.17**, der Diagnosekatalog
**interlis-diagnostics/v4** und die Wire-Vertragsversionen gelten weiter.
Die ABI, die Datentypen und die Diagnoseargumente bleiben kompatibel.
Die präzisierten Quellfehler fallen in die vorhandene Klasse
`ILI-SEM-0010` und die Gate-Ablehnung `SOURCE_ERRORS`.
Die Sprachprofile 2.3/2.4 setzen für die korrigierten Fälle die
nachgewiesenen Regeln um. Dokumentiert sind die 2.3-Klassenprüfung im
Topic-Bestand und die verbleibenden A1-Entscheide.
Die Metadaten- und Projektionskontrollen verwenden passende Modellköpfe.
Die sechs hashgeprüften Signatur-Originale bleiben erhalten und werden
als Negativfälle für den Modellkopf geprüft. Ihre Variante mit
SYMBOLOGY-Kopf prüft weiter die Originalassertionen zu Grafikparametern.

## Prüfungen am ursprünglichen Kandidaten

Temurin 25.0.3+9 und Gradle 9.8.1. `build/k2b/gradle.sh` setzt
`JAVA_HOME`, das vorbereitete
`GRADLE_USER_HOME=build/compiler-correction-inputs/gradle-home` und
`TMPDIR=build/k2b/tmp/`. Der Wrapper verwendet
`--offline --console=plain --project-cache-dir build/k2b/project-cache`
und `-Djava.io.tmpdir` für denselben Scratchpfad.

Die Norm-PDFs ergeben SHA-256
`8ab1c6b5815aa31f424389d7ffd7af95fe0480d95e24ed926366e8db75afbc52` (2.3)
und `a8fa2679615ed4bd6939055f3adfd799e0e101afdf7c4cdea9ba85d177e75069` (2.4).
Das geprüfte ili2c-5.6.8-JAR ergibt
`db7ae9eaef3dda2d6b6a2dcbb33144d58f8cfd5989beee8fe1e55d8f1b0b9f42`.
PDF-, Text- und JAR-Hashes stehen in `build/k2b/inputs.sha256`.

```sh
sh build/k2b/gradle.sh :interlis-compiler-cli:installDist
sh build/k2b/gradle.sh :interlis-compiler:test --tests '*InheritanceFoundationContractTest' \
  --tests '*ModelKindContractTest' --tests '*MetadataBindingContractTest'
sh build/k2b/gradle.sh :interlis-compiler:test :interlis-model:test \
  :interlis-workspace:test :interlis-repository:test :interlis-compiler-cli:test \
  :interlis-lsp:test :interlis-projection:test :interlis-compiler-cli:installDist
sh build/k2b/gradle.sh :interlis-compiler:test --tests '*InheritanceFoundationContractTest'
sh build/k2b/gradle.sh :interlis-compiler:test
sh build/k2b/gradle.sh :interlis-compiler-cli:installDist
```

- Vorgänger-Distribution **Exit 0**. Beide Distributionen sind separat
  gesichert und unter `build/k2b/{baseline,candidate}.sha256` erfasst.
- Solltests am Vorgänger **Exit 1**, 41 Fälle, neun fachliche Fehlschläge,
  null Skips. Gesichert sind die JUnit-XML unter `build/k2b/tmp/` und
  `red.log`. Die ausgelösten Fehlschläge waren die zulässige leere
  Topic-Erweiterung und Quellenpermutation sowie die unzulässig
  freigegebenen Negativfälle der neuen Methoden.
- Der erste vollständige Compilerlauf der Implementierung ergibt
  **Exit 1**, 960 Fälle und 31 Fehlschläge (`compiler-first.log`).
  Darunter sind Metadaten- und Grafikfixtures sowie die Kontrollen
  für das leere Kindtopic, abstrakte Domänen und `LineCoord`.
  Der finale Compilerlauf löst diesen Zwischenstand ab.
- Modullauf **Exit 0** in `modules-final.log`. Der vorangegangene Lauf
  `modules.log` endete mit **Exit 1** und zwei Fehlschlägen. Sie
  betrafen den Modellkopf der Original-Signaturproben und eine für den
  Dialekt unzulässige Alias-Schreibweise der neuen Probe. Der letzte
  Modullauf hat keine fehlgeschlagene oder übersprungene Testaufgabe.
  Erhaltene Einzelreports zählen Modell 26, Workspace 32, Repository
  126, CLI 167, LSP 101 und Projektion 34 Fälle mit null Fehlern,
  Fehlschlägen und Skips.
- Die abschliessend ergänzte Editfolge lief gezielt mit **Exit 0**,
  23 Fällen und null Skips (`edit.log` und Compiler-JUnit-XML).
  Für alle sechs Zuordnungen je Edition vergleicht sie frische und
  wiederverwendende Kompilationen in vier Revisionen. Sie prüft die
  gültige Kette, die fehlende lokale Zwischenklasse, den Konflikt mit
  `Side` und die Wiederherstellung. Der festgehaltene erste Graph
  behält seine Herkunft und Quellrevision.
- Nach Ergänzung der verwandten Stelle für den negativen Slotfall lief
  der Compiler-Modultest erneut mit **Exit 0**, 960 Fällen und null
  Fehlern, Fehlschlägen oder Skips. Der Kandidatenbuild lief mit
  **Exit 0** (`candidate-final.log`).

```sh
python3 -B build/k2b/hosts.py build/k2b/baseline
python3 -B build/k2b/hosts.py build/k2b/candidate
python3 -B build/k2b/arp.py
java -cp 'build/k2b/sdk-classes:build/k2b/candidate/lib/*' TopicContinuationProbe build/k2b
python3 -B build/k2b/final-smoke.py
```

Die Hosttreiber endeten je mit **Exit 0**. Je Stand liegen 75
Modellpaare mit Produkt-/Referenzexits und Originalausgaben in
`hosts-{baseline,candidate}.tsv`. Die Eingabehashes stehen in
`hosts.sha256`. Die SDK-Probe kompiliert
`build/k2b/TopicContinuationProbe.java` zusammen mit dem lesend
verwendeten C4.3-`SchemaProbe.java` mit Java 25 gegen die installierte
Distribution. **Exit 0**, zwölf erfolgreiche Kompilationen (`sdk.log`).
Für jede Edition stimmen die normalisierten öffentlichen Fachwerte
über alle sechs Zuordnungen überein. Die fünf Ding-Slots sind
`code, wert, titel, ort, aktiv`. `code` ist lokal überschrieben mit
`MANDATORY TEXT*6` und Basis-ID `Fundus.T0.Ding.code`.
`wert` behält den Pfad durch alle drei Klassen. `titel` bleibt
`Zwischen.T1.Ding.titel` mit `TEXT*8` und Override-ID der Fundus-Klasse.
Bei `Paar` liegen die Rollen an Slot 0 und 1, danach `info`.
Die Rolle `Zwischen.T1.Paar.links` behält `2..3` und bindet auf
`Zwischen.T1.Ding`. `Fundus.T0.Paar.rechts` behält `1..1` und
den durchgehenden Pfad. `arp.log` belegt **Exit 0** des Guards mit
Produkt-Exits 1/1 und Referenz-Exit 0.
Die abschliessende CLI-Probe lief mit **Exit 0**. Die Rollen-
und Attributkollision liefert je Edition Prozess-Exit 1 und genau
eine Diagnose mit dem Quellanker von `rechts` in Revision 1 als
verwandter Stelle. Die Zusatzvariante mit einer allein am Kind
definierten Beziehung ergibt in beiden Hosts und Editionen Exit 0.
Die Ausgaben stehen in `final-smoke.log`.

## Leistungsprüfung

```sh
python3 -B build/k2b/guard.py
sh build/k2b/timing.sh
```

Der Funktionsguard lief mit **Exit 0**. B2, B6 und der typisierte
B6-Zwilling ergeben im öffentlichen SDK und im ili2c-Metamodell in
beiden Editionen die Modelle `Root@1`, `Branch@1`, `Leaf@1` und
`Base@1` mit den Kanten `Root → Branch`, `Root → Leaf`,
`Branch → Base` und `Leaf → Base`. Das zusätzliche Modell in der
Branch-Datei und die 110 B6-Nachbarn gehören nicht zur Closure.
Der typisierte Zwilling bindet `Base.T.C.a → Base.D/TEXT*5`. Der
IMD16-Export zeigt `Base.D` und `MaxLength=5`.

Alle zwölf instrumentierten Prozesse endeten mit **Exit 0**.
Je Prozess wurden vier innere Dokumentparses, ein innerer
Repository-Closurelauf und sechs innere Resolver-Prepare-Aufrufe
gezählt. Es gab drei lexikalische Modellscans in B2 und 113 in
beiden B6-Varianten. Der Guard verglich den Vorgänger mit dem
Kandidaten vor Ergänzung der verwandten Stelle im Fehlerzweig für
Rollen-/Attributkollisionen. B2 und B6 enthalten solche Kollisionen
nicht. Die Messreihe verwendet die danach neu gebaute und gehashte
Distribution. Die Aufzeichnungen stehen in `build/k2b/guard.log`.

Die Messreihe verwendet den vorhandenen Modellauflösungsbenchmark
mit lokalem Darwin-`wait4` für Wallzeit, Prozess-CPU und Peak-RSS.
Sie rotiert die drei Launcher und startet drei Vorläufe sowie zehn
Messprozesse je Launcher, Fall und Edition. Der B6-Zwilling verwendet
die typisierte Base-Datei aus K0. Die übrigen Modellbytes bleiben
identisch zum gepinnten B2- bzw. B6-Input. Die Einheiten der Messwerte
sind Sekunden für Wallzeit und CPU sowie MiB für Peak-RSS. Das
90. Perzentil folgt Nearest Rank.

Beide Messreihen und die Auswertung endeten mit **Exit 0**.
Alle 54 Vorläufe und 180 Messprozesse lieferten gültige RSS-Werte
und Exit 0. Der Proxy erfasste null HTTP-Anfragen. Der CPU-Leerlauf
der vorausgehenden 60 Sekunden betrug 56,517 % für 2.3 und
57,534 % für 2.4. Beide Reihen sind deshalb informativ. Pro Launcher
stehen Wall-Median [Min, Max, p90], CPU-Median und maximales Peak-RSS.

| Edition | Fall | Vorgänger | Kandidat | ili2c | Kandidat/Vorgänger | Kandidat/ili2c |
|---|---|---:|---:|---:|---:|---:|
| 2.3 | B2 | 0.322 [0.292, 0.342, 0.330] · 0.652 · 111.2 | 0.322 [0.282, 0.339, 0.330] · 0.664 · 112.6 | 0.123 [0.115, 0.132, 0.130] · 0.232 · 58.3 | 1.002 | 2.619 |
| 2.3 | B6 | 0.434 [0.381, 0.473, 0.453] · 1.072 · 139.1 | 0.442 [0.414, 0.477, 0.461] · 1.089 · 135.0 | 1.008 [0.926, 1.038, 1.037] · 2.452 · 203.6 | 1.018 | 0.439 |
| 2.3 | B6typed | 0.482 [0.428, 0.496, 0.491] · 1.233 · 138.1 | 0.488 [0.460, 0.532, 0.521] · 1.239 · 139.7 | 1.034 [0.981, 1.083, 1.075] · 2.528 · 211.5 | 1.013 | 0.472 |
| 2.4 | B2 | 0.323 [0.289, 0.350, 0.345] · 0.652 · 112.5 | 0.319 [0.289, 0.348, 0.339] · 0.655 · 112.1 | 0.130 [0.125, 0.139, 0.136] · 0.244 · 57.5 | 0.990 | 2.457 |
| 2.4 | B6 | 0.435 [0.374, 0.471, 0.449] · 1.096 · 137.6 | 0.440 [0.405, 0.506, 0.474] · 1.110 · 136.3 | 1.008 [0.948, 1.071, 1.051] · 2.441 · 206.7 | 1.011 | 0.437 |
| 2.4 | B6typed | 0.477 [0.420, 0.501, 0.486] · 1.203 · 136.9 | 0.485 [0.422, 0.495, 0.494] · 1.221 · 138.3 | 1.034 [0.989, 1.096, 1.073] · 2.554 · 213.2 | 1.016 | 0.469 |

Der beobachtete Wall-Medianfaktor zum Vorgänger liegt zwischen 0,990
und 1,018. Die CPU-Mediane liegen zwischen 3 und 18 ms über dem
Vorgänger. Der Peak-RSS liegt zwischen 4,1 MiB unter und 1,6 MiB
über dem Vorgänger. Die Streuung der Wallzeiten und die gleichen
Parse- und Resolverzähler liefern keinen belastbaren Hinweis auf
Mehrarbeit. Die ruhige Leistungsmessung bleibt offen. B2 liegt in
beiden Editionen über dem Gesamtziel von 1,10 gegenüber ili2c.
Rohwerte, Hashes und Laststichproben stehen in
`build/k2b/runs-{2.3,2.4}/runs.jsonl`, `timing-summary.log` und
`host-{2.3,2.4}.tsv`.

## Unabhängiges Review und Nachprüfung

Das unabhängige Review meldet **PASS** für den ursprünglichen Kandidaten
`56614add87d3a50aebb49f107a184e439b35319f`. Bei Beginn der Nachprüfung
waren Index und Arbeitsbaum sauber. Die JUnit-XML bestätigen die neun
erwarteten Fehlschläge am Vorgänger sowie 960 grüne Compilerfälle und
486 grüne Fälle in den sechs beteiligten JVM-Modulen. Die grünen Läufe
enthalten null Fehler, Fehlschläge oder Skips. Beide Distributionen,
die Normeingaben und die Hashes der Hostmodelle wurden nachgeprüft.

| Reviewbefund | Prüfung am Kandidaten |
|---|---|
| **C4.3-01/-02** · Klassenfortsetzung und Konkurrenz | `InheritanceBindings.baseTopicMember` überspringt Topics ohne lokale Klasse. `validateClassExtensions` vergleicht gebundene Basis-IDs innerhalb des Topic-Pfads. `InheritanceFoundationContractTest` prüft zwölf Quellenzuordnungen mit je vier Revisionen und Konflikte im Ursprungs-, Zwischen- und aktuellen Topic. `hosts-candidate.tsv` bestätigt alle zwölf gültigen Zuordnungen und die Ablehnung zusammen mit der Lücke. `sdk.log` belegt dabei die gleichen Basiskanten, Slots und Herkunftspfade je Edition. |
| **C3-03, R-C3-02, C4.3-03** · Memberarten und Duplikate | `InheritanceBindings.collectEffective` prüft lokale Duplikate vor dem Vergleich mit der Art des geerbten Slots. Die Assoziationstests belegen `SCOPE_ATTRIBUTE_NAME_UNIQUE` beim lokalen Attributduplikat und `ROLE_ATTRIBUTE_CONFLICT` für beide Artrichtungen. Der verworfene Graph behält den geerbten Slot ohne lokale Override-Kante. `final-smoke.log` enthält je Edition den Quellanker von `rechts` in Revision 1. |
| **C4.1-05/-06** · Topic-Abstraktion | `TopicBindings.validateTopicAbstraction` prüft gebundene Basisketten. Die Hostpaare belegen die Ablehnung der fachfremden Konkretisierung in beiden Editionen, die gültige echte Konkretisierung und die leere abstrakte Basis. Das Topic mit offener abstrakter Struktur ist in 2.3 gültig. In 2.4 weist es der Kandidat gemäss §3.5.2 ab, ili2c akzeptiert es. Die neue Domänenprobe unten bestätigt eine weitere Definitionsart. Für abstrakte Sichten wurde keine eigene Zusatzprobe ausgeführt. |
| **C4.1-04** · Metadatenbibliotheken | `MetadataBindings.object` prüft Klassenfamilie und Modellart der Klassendeklaration. `MetadataBindingContractTest` bestätigt den importierten Klassenbezug und die Identität der vordefinierten Zeitklasse. Die sechs Hostvarianten je Edition zeigen die gültigen Bibliotheksköpfe sowie `METAOBJECT_CLASS_KIND` bei normalen oder gekreuzten Modellköpfen. |
| **C4.3-07, R-C4.3-03** · Abstrakte Domänen | `TypeBindings.validateAbstractDomainUse` folgt dem Alias- und Elementtyp bis zur deklarierten Domäne. JUnit und die `p5`-Hostproben unterscheiden das vollständige abstrakte Intervall, die konkrete Domäne und das markierte Attribut. Der 2.4-JUnit-Fall erfasst den Listenelementtyp. `PredefinedOidIdentityContractTest` ist grün. Die `LineCoord`-Kontrolle in `CrossModelSemanticClosureContractTest` behält genau eine `NUMERIC_ABSTRACT`-Diagnose. |
| **C4.3-04, C4.1-03** · Deklarationsköpfe | `DeclarationBindings` und `ViewBuilder` melden `EXTENDED_EXPLICIT_BASE` für die doppelten Köpfe. `InheritanceFoundationContractTest` belegt beide zulässigen Einzelvarianten. `ModelKindContractTest` und die `kontext-*`-Hostpaare bestätigen die Zurückweisung im `TYPE MODEL` und die wirksame Domänenzuordnung im normalen Modell. |

Die ersten zwölf Zusatzkompilationen unter `build/k2b/verify/` prüfen die
öffentlichen SDK-Werte mit Temurin 25. `ReviewProbe.java` verwendet den
gepinnten `SchemaProbe.java` aus C4.3. Der Probenlauf hat **Exit 0**
(`sdk.log`, `sdk.exit`). Die separaten CLI- und ili2c-Ausgaben stehen
in `hosts.log` und `reference-bases.log`.

- **C4.3-02, Geschwistertopic.** In beiden Editionen binden
  `Sibling.Side` und die Fortsetzung `Next.Item` an `First.Item`.
  Beide Hosts akzeptieren. Der SDK-Slot der Fortsetzung überschreibt
  `First.Item.value` mit `TEXT*4`. Der IMD16-Export bestätigt
  `Sibling.Side → First.Item`.
- **C4.3-02, Spezialisierung einer lokalen Fortsetzung.** Ohne weitere
  Fortsetzung akzeptieren beide Hosts in beiden Editionen
  `Next.Side → Next.Item`. Das SDK zeigt den geerbten Slot von
  `Next.Item` mit `TEXT*4`, der IMD16-Export dieselbe Basiskante.
- **C4.3-02, explizit qualifizierter Vorfahr.** In beiden Editionen
  bindet `Last.Item (EXTENDED)` an `Next.Item` mit `TEXT*4` und
  `Last.Side EXTENDS Probe.First.Item` an `First.Item` mit `TEXT*12`.
  Die Handbuchregel bezieht sich auf die Basis-Klasse der Fortsetzung.
  Die Namensraumregel unterscheidet den qualifizierten Bezug auf
  `First.Item` vom geerbten Namen im aktuellen Topic
  (2.3 §§2.5.3–4, 2.4 §§3.5.3–4). ili2c lehnt die Probe ab und nennt
  `Next.Item` als Basis von `Side`. Ohne die lokale Fortsetzung
  exportiert ili2c die ausdrücklich benannte Basis `First.Item`.
  Die direkte Konkurrenzkontrolle mit `EXTENDS Probe.Next.Item`
  scheitert bei beiden Hosts, im Produkt mit `EXTENDED_CLASS_CONFLICT`.
  Der Vorgänger weist beide Varianten mit der früheren
  `EXTENDED_BASE_CLASS`-Regel zurück (`ancestor-baseline.log`).
- **C4.1-05, abstrakte Domäne im 2.4-Topic.** Ohne Spezialisierung
  liefert das konkrete Kindtopic `SOURCE_ERRORS` mit
  `ABSTRACT_TOPIC` für `First.General`. Mit der konkreten Domäne
  liefern beide Hosts Erfolg. Das SDK bindet
  `Next.Concrete → First.General` mit `TEXT*4`. Die Ablehnung der
  offenen Variante folgt §3.5.2. ili2c akzeptiert auch diese Variante.

### C4.1-05 · Korrektur nach dem Review

Eine weitere Gegenprobe zur vom Review benannten Lücke bei anderen
2.4-Definitionsarten bestätigt eine falsche Ablehnung. In `unit-concrete`
deklariert das abstrakte Topic `First` die abstrakte Einheit `Extent`.
`Next EXTENDS First` konkretisiert sie mit `Gauge EXTENDS Extent`.
Der alte Kandidat liefert trotzdem `SOURCE_ERRORS` mit
`ABSTRACT_TOPIC` für `First.Extent`. Dieselbe falsche Ablehnung tritt
auf, wenn beide Einheiten im selben konkreten Topic liegen. Vorgänger
und ili2c akzeptieren beide Modelle. Die offene Variante ohne konkrete
Einheit muss nach §3.5.2 abgelehnt werden. Der alte Kandidat meldet hier
bereits die richtige Regel, der Vorgänger `ABSTRACT_TOPIC_EXTENSION`.
ili2c akzeptiert auch diese offene Variante (`build/k2b/verify/units.log`).

`UnitSymbol` hält die explizite Basis und das Umrechnungsziel.
Die bisherige Topicprüfung prüfte nur die allgemeinen Basiskanten.
`TopicBindings` verwendet jetzt für konkrete Einheiten die vorhandene
Traversierung in `UnitBindings`, um erreichte abstrakte Basiseinheiten
aus der offenen Menge zu nehmen. Das deckt die direkte Spezialisierung
und die nach §3.9.2 über ein Umrechnungsziel ererbte abstrakte Basis ab.
`concreteUnitsResolveAbstractUnitsInTheTopicChain` prüft die falsche
Konkretisierung durch eine fremde oder abstrakte Einheit, die gültige
lokale und geerbte Spezialisierung sowie die SDK-Basiskante und das
Umrechnungsziel. Der neue JUnit-Test wurde vor der Korrektur ausgeführt
und scheiterte bei der zulässigen Spezialisierung (**Exit 1**, ein Fall,
ein Fehlschlag, null Skips, `build/k2b/verify/units-red.{log,xml}`).

```sh
sh build/k2b/gradle.sh :interlis-compiler:test --tests '*InheritanceFoundationContractTest' \
  --tests '*UnitBindingContractTest' --tests '*Unit*ContractTest'
sh build/k2b/gradle.sh :interlis-compiler:test :interlis-model:test \
  :interlis-workspace:test :interlis-repository:test :interlis-compiler-cli:test \
  :interlis-lsp:test :interlis-projection:test :interlis-compiler-cli:installDist
```

- Gezielter Lauf **Exit 0**, 60 Fälle. Der Modullauf und der
  Distributionsbuild ergeben **Exit 0**. Der Compiler hat 961 Fälle.
  Workspace, Repository, CLI, LSP und Projektion wurden mit 460 Fällen
  erneut ausgeführt. Der unveränderte Modelltest wurde mit den
  vorhandenen 26 Fällen von Gradle als aktuell erkannt. Alle Reports
  haben null Fehler, Fehlschläge oder Skips. Die Logs stehen unter
  `build/k2b/verify/{units-targeted,modules}.log`.
- Die korrigierte Distribution ist in `build/k2b/verify/corrected.sha256`
  erfasst. Die 15 SDK-Proben ergeben **Exit 0** für den Prüftreiber
  (`sdk-corrected.log`). Die CLI bestätigt **Exit 0** für beide
  konkreten Einheitenvarianten und **Exit 1** mit genau
  `ABSTRACT_TOPIC` für die offene Einheit (`units-corrected.log`).
  Im SDK bindet `Gauge` an `First.Extent`.
- `python3 -B build/k2b/verify/guard-final.py` ergibt **Exit 0** für
  B2, B6 und den typisierten B6-Zwilling in beiden Editionen. SDK- und
  ili2c-Closure stimmen überein. Der typisierte Fall behält
  `Base.T.C.a → Base.D/TEXT*5`. Die sechs instrumentierten
  CLI-Prozesse liefern gegenüber dem Vorgänger wieder vier innere
  Parses, einen Closurelauf und sechs Resolver-Prepare-Aufrufe.
  B2 zählt drei Modellscans und beide B6-Varianten zählen 113.
  Der Treiber verwendet den bereits gültigen 2.3-B2-Prozess und für
  die übrigen fünf Prozesse gezielte JDI-Haltepunkte am Methodeneintritt.
  Der breitere JDI-Ereignisfilter hatte bei der Wiederholung ein Timeout
  (`build/k2b/verify/guard-corrected-replay.log`). Massgeblich für den
  korrigierten Stand sind `guard-final.log` und `guard-final.exit`.
  Die frühere Zeitreihe bleibt informativ.

## Abnahme des korrigierten Kandidaten

Das zweite unabhängige Review ergibt **PASS** für
`d4669d528487d21e3db48db1155ff6060ac5bd35`. HEAD, Index und Arbeitsbaum
wurden vor der Nachprüfung abgeglichen. Das bereitgestellte Review liegt
unter `build/k2b/verify/acceptance/independent-review.md`.

| Reviewbefund | Nachprüfung |
|---|---|
| **C4.1-05 · Einheiten und Reihenfolge** | Die gepinnten §§3.5.2 und 3.9.2 der 2.4-Norm decken die Regel. `TopicBindings.validateTopicAbstraction` erfasst zuerst die offenen Definitionen und verwendet danach für konkrete Einheiten die `base`- und `derivedFrom`-Kanten aus `UnitBindings`. Die direkten Proben ergeben CLI-Exits 0/0/1. Im SDK bindet `Gauge` an `First.Extent`. Der offene Fall meldet genau `ABSTRACT_TOPIC` für `First.Extent`. Die Produkt- und Paketbasis liefern je 0/0/1 mit `ABSTRACT_TOPIC_EXTENSION` im offenen Fall. In zwei vertauschten Deklarationsreihenfolgen löst `SmallGauge` über `Standard` die abstrakte Einheit `Extent` auf und `Clock` bindet an `Duration`. Mit einem fachfremden Umrechnungsziel bleibt `Extent` offen. Ein abstraktes `Tick` lässt `Duration` und `Tick` offen. |
| **C4.1-05 · Editionen und Sichten** | In 2.3 bleibt eine abstrakte Struktur im konkreten Topic zulässig. In 2.4 folgt `ABSTRACT_TOPIC`. Das konkrete 2.3-Kindtopic mit einer fachfremden Klasse gelingt auf der Produktbasis. Der Kandidat und ili2c 5.6.8 weisen es zurück und akzeptieren die echte Spezialisierung. Das SDK zeigt deren Klassenbasis. Die Zusatzprobe mit einer offenen abstrakten Sicht in 2.4 meldet `ABSTRACT_TOPIC` für `T.Original`. Die konkrete Erweiterung bindet `T2.Concrete → T.Original` und übernimmt den Slot 0 `code` mit `TEXT*8` und Herkunft `T.Original`. |
| **C4.3-07, R-C4.3-03 · LineCoord** | `TypeBindings.validateAbstractDomainUse` beschränkt `ATTRIBUTE_ABSTRACT_DOMAIN` auf deklarierte Quelldomänen. In beiden Editionen bekommen das konkrete und das abstrakte Besitzerpaar für das konkrete `LineCoord`-Attribut jeweils genau eine `NUMERIC_ABSTRACT`-Diagnose. Die deklarierte Domänenreferenz bleibt `INTERLIS.LineCoord`. Der Compiler-Modulreport enthält auch den Fall im Liniensegment. |
| **C4.3-01/-04, C4.1-03 · Namensraum und Deklarationsköpfe** | In beiden Editionen meldet die Namensraumprüfung für eine gleichnamige Domäne über zwei Topic-Stufen genau `SCOPE_INHERITED_TYPE_NAME` mit der älteren Deklaration als verwandter Stelle. Der freie Name bindet mit `TEXT*4`. Klassen, Strukturen, Assoziationen und Sichten mit doppeltem Kopf liefern je `EXTENDED_EXPLICIT_BASE`. Die gleichnamige Fortsetzung mit `EXTENDED` allein behält jeweils die öffentliche Basiskante. Der `CONTEXT` im `TYPE MODEL` ergibt `TYPE_MODEL_CONTENT`. Das Typenmodell mit allein den Domänen und das normale Modell mit der SDK-Zuordnung `General → [Local]` sind gültig. |

Die 39 Zusatzfälle liefen mit Temurin 25 über die korrigierte CLI
(`check --offline --no-cache --json`) und das öffentliche SDK.
`python3 -B build/k2b/verify/acceptance/probes.py` und die Wiederholung
der drei Einheitenfälle in `original-and-baseline.py` ergaben **Exit 0**.
Die vier Kopfvarianten für Strukturen sind in `structures.log` belegt.
Quellen, Treiber, SDK-Werte und Prozessausgaben liegen unter
`build/k2b/verify/acceptance/`.

Die 17 Auditdateien stimmen mit dem gepinnten Audit-Tip und dem
Hashmanifest überein. Die Norm- und JAR-Hashes sind bestätigt.
Die JUnit-Rotprobe belegt den Fehlschlag an der gültigen Spezialisierung.
Die nachfolgenden Reports enthalten 24 grüne Fälle in der gezielt
geprüften Testklasse, 961 grüne Compilerfälle und 486 grüne Fälle der
übrigen Module, jeweils ohne Fehler oder Skips. Der erste Compilerlauf
mit 31 Fehlschlägen bleibt oben ausgewiesen. Der vorhandene Modulnachweis
deckt die übrigen P2-Regressionen einschliesslich Frisch/Reuse und
Editfolge ab. Der B2/B6-Guard bestätigt die Closures und das typisierte
Ziel `Base.D/TEXT*5`. Die Aufrufzahlen entsprechen dem Vorgänger mit
vier inneren Parses, einem Closurelauf, zwei Aufrufen von `prepare/3`
und sechs Aufrufen von `prepare/4`. Der alternative JDI-Lauf mit Timeout
bleibt als solcher dokumentiert.

K2b ist für diesen Commit abgenommen. Die Nachprüfung erforderte
ausschliesslich diesen Berichtsnachtrag.

## Offene Nachweise

Die offenen A1-Auslegungen und der Sonderfall einer erst am Kind
definierten Beziehung sind oben einzeln begrenzt. Die vollständige
Leistungsabnahme und zusätzliche Plattform- und Konformitätsmatrizen
bleiben den vorgesehenen Integrationspunkten zugeordnet.

ACCEPT

## Runner-Abnahme

Unabhängig geprüft: `d4669d528487d21e3db48db1155ff6060ac5bd35`. OpenCode: PASS. Angeforderte Modelle erfolgreicher CLI-Aufrufe: gpt-6.2-sol (xhigh), deepseek/deepseek-flash (Provider-Standard), gpt-6.2-sol (high), deepseek/deepseek-flash (Provider-Standard), gpt-6.2-sol (high)
