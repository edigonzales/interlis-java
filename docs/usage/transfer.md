# Transfer als Java-Bibliothek

`interlis-transfer` projiziert einen unveränderlichen `CompiledSchema` in einen
`TransferPlan`. `interlis-xtf` bietet objektweise Reader und
Writer für die jeweiligen FULL-Profile. Die Laufzeitclosure eines XML-Adapters
enthält nur das Modell, den Transferkern und den Adapter sowie JDK-Module.
Compiler, LSP und Browser nehmen den XML-Adapter über diese Ergänzung nicht auf.

## XTF 2.4 verwenden

Das Maven-Artefakt heisst `guru.interlis:interlis-xtf`, das JPMS-Modul
`guru.interlis.xtf`. Es exportiert `guru.interlis.xtf23` und `guru.interlis.xtf24` und macht den
Transferkern transitiv lesbar. Der Compiler wird nur zum Erstellen des Schemas
benötigt. Die [SDK-Anleitung](sdk.md) beschreibt die Kompilierung.

```java
var result = TransferPlanner.plan(schema, TransferPlanner.Names.DECLARED);
if (!(result instanceof TransferPlanningResult.Ready ready)) {
    throw new IllegalArgumentException("Schema cannot be transferred");
}
var plan = ready.plan();
try (var reader = new Xtf24Reader(plan, input);
     var writer = new Xtf24Writer(plan, output)) {
    for (var event = reader.readNext(cancellation); event.isPresent();
         event = reader.readNext(cancellation)) {
        writer.write(event.orElseThrow(), cancellation);
    }
}
```

Die Typen stammen aus `guru.interlis.transfer` und `guru.interlis.xtf24`.
`input`, `output` und der Abbruchtoken werden vom Host bereitgestellt. Beide
Streams bleiben Eigentum des Aufrufers. Die Konstruktoren führen keine
Stream-I/O aus. Reader und Writer werden jeweils von einem Aufrufer verwendet.
Der Reader prüft das XML-Dokumentende vor der Ausgabe von `EndTransfer`.
Das anschliessende leere Ergebnis bestätigt den Protokollabschluss. Erst ein erfolgreiches `EndTransfer` beendet
und flusht die Ausgabe. Ein vorzeitiges Writer-Close meldet einen unvollständigen
Transfer. Nach einem Fehler innerhalb einer Operation bleibt nur Close möglich.
Eine bereits vor dem Aufruf angeforderte Annullierung lässt die Position bestehen.
Annullierung während einer Operation wird zwischen Parser-/Writeroperationen
beobachtet. Ein blockierender Host-Stream braucht hostseitige Timeouts.

## Unterstütztes Profil

XTF 2.4 FULL verwendet die normativen INTERLIS- und Geometrienamespaces,
Modell-XMLNS und Originalnamen übersetzter Modelle. Der Reader akzeptiert beliebige
Präfixe. Die Headerdeklarationen behalten ihre Reihenfolge und Herkunft.
Deklarierte Modelle decken ihre gerichtete Importclosure ab. Teilen sich ein
Original und seine Übersetzungen einen Basketnamen, wählt der Reader das
Original, sofern es vom Header abgedeckt ist. Bei kollidierenden Strukturnamen
bestimmen der Attributtyp, das umgebende Modell und dessen Importe die Auflösung. Der Writer
weist Werte zurück, deren Wire-Name eine andere Deklaration auswählen würde.
Pro Basket werden
generische Domains mit expliziten vollqualifizierten `generic=concrete`-Paaren
gebunden. Ein Basket beeinflusst die Bindungen des folgenden Baskets nicht.

Der Adapter transportiert typisierte Skalare mit exakten Zahlenlexemen,
Strukturen, LIST/BAG mit Reihenfolge und Duplikaten, Vererbung, Referenzen und
Association-Payloads. Native 2D-/3D-Koordinaten, Linien, Flächen, Areas und
Mehrfachgeometrien sowie Standardkreisbögen sind unterstützt. INCOMPLETE erlaubt
die vorgesehenen Mehrfachdarstellungen einfacher Linien und Flächen.
BLACKBOX BINARY und XML werden begrenzt verarbeitet. XML-Fragmente behalten den
Namespacekontext, einschliesslich Bindungen für QName-Textwerte.

Beide XTF-Codecs lesen die Vererbung aus dem gebundenen Modell. Die
Transferdeskriptoren liefern das Wire-Layout der übertragbaren Deklarationen.
Eine vordefinierte Basisklasse wie `INTERLIS.REFSYSTEM` braucht deshalb
keinen eigenen Transferdeskriptor.

Abstrakte und transiente Sichten bleiben im Schemagrafen abfragbar. Sie
erzeugen keine Transferobjekte. Eine konkrete, nicht transiente Sicht in
einem `VIEW TOPIC` benötigt Unterstützung für materialisierte Sichten und
führt im vorliegenden Profil zu `Unsupported` mit Merkmal `VIEW`.

Die Codecs prüfen XML-/Protokollsyntax, Dekodierbarkeit, Reihenfolge und
Ressourcenlimits. Modellbereiche, Pflichtwerte, Kardinalitäten, Zielobjektexistenz,
Strukturzuweisbarkeit und Geometrietopologie gehören zur separaten Datenvalidierung.
Dekodierbare fachlich ungültige Werte bleiben typisiert erhalten. In XTF 2.3
und 2.4 lesen die Reader bei einem abgrenzbaren Darstellungsfehler in einem
bekannten Feld weiter. Das Objekt bleibt mit seinen Identitäten, Feldern
und Sammlungspositionen erhalten. Abnehmer prüfen die gelieferte
Fehlerdarstellung vor einer typabhängigen Verarbeitung. XML-, Struktur-,
Protokoll-, Limit- und I/O-Fehler folgen weiterhin den Fehlerverträgen des Adapters.
Die handgeschriebenen
Beispiele unter `testdata/reference/iox/ili24` enthalten dafür einen bewusst
ungültigen Transfer. Ausgewählte externe Referenzprüfungen stehen in der
[IOX-Referenz](../reference/iox-legacy.md).

## Grenzen und Fehler

INITIAL/UPDATE und Löschereignisse, eigene LINE FORM, nichtleere unbekannte
Erweiterungen und Metadaten, 1D-Geometrie sowie vom Transferplaner ausgeschlossene
Views, Graphics und abgeleitete/synthetische Transferobjekte werden nicht angeboten.
Eine automatische Konvertierung zwischen XTF 2.3 und 2.4 ist nicht enthalten.
Mehrere Aussenringe werden beim Lesen und Schreiben abgelehnt. Kurvenpartitionen,
mehrteilige Linien in einem Flächenrand und LINEATTR-Payloads benötigen beim
Schreiben eine explizite externe Transformation. Ein synthetisches Embedded-Feld
repräsentiert genau einen Link. Wiederholte gleichnamige Embedded-Links am
selben Objekt werden mit `INVALID_WIRE` abgelehnt.
Negative native 2.4-Radien werden gelesen und erhalten. Der Writer meldet dafür
`UNSUPPORTED`, weil der neutrale Bogenwert sie nicht von der signierten
Richtungsdarstellung aus XTF 2.3 unterscheiden kann. Nullradien bleiben erhalten.
In XTF 2.3 prüft die Geometrieengine den gelieferten Nullradius bei der
Topologieprüfung. Der XTF-2.3-Writer weist ihn zurück.
Ein abgrenzbarer Fehler in einer Ordinate oder einem Radius wird in
`TransferValue.InvalidGeometry` mit dem ursprünglichen Komponentenpfad
erhalten. Der Reader liest weitere Komponenten und Linienattribute. Die
exakten Geometrietypen bleiben für intakte Werte und intakte Teile verfügbar.

Bei Mehrfachgeometrien folgt der Adapter der wiederholbaren EBNF der Norm und
akzeptiert leere Mehrfachwerte. Die abweichende Maximalmultiplizität im publizierten
Geometrie-XSD begrenzt eine allgemeine XSD-Interoperabilitätsaussage. Die
Referenztests prüfen tatsächlich mehrere Komponenten mit IOX.

`Xtf24Exception` unterscheidet XML-, Sicherheits-, Wire-, Identitäts-, Limit-,
I/O-, Konfigurations- und Unsupported-Fehler und liefert verfügbare Quellpositionen.
Die gemeinsamen Sequenzfehler verwenden `TransferProtocolException`.
`Xtf24Limits` begrenzt XML-Tiefe, einzelne Skalare, technische Namen und
Bytes je Parserfortschritt. Beide XTF-Versionen prüfen Attribute,
Namespace-Deklarationen, Identitäten und die Form des Protokolls. XTF 2.4
erlaubt 64 Attribute und 64 Namespace-Deklarationen pro Element und
4’096 Modelle im Header. DTD und externe Entities sind gesperrt.

Reader und Writer puffern jeweils ein Objekt und behalten Identitätsmengen bis
Abschluss, Fehler oder Close. Der Speicher wächst mit der Objektgrösse und der
Anzahl eindeutiger IDs. In einer direkten Reader-Writer-Pipeline existieren die
Identitätsindizes beider Instanzen. Die Einzelgrenzen für XML liefern keine
feste Heap-Kapazitätsgarantie.

Der [Java-SDK-Vertrag](sdk.md#getrennte-versionen) ist Version 0.22. Ein
`TransferValue.Malformed` steht für einen gelieferten, unbrauchbaren Wert.
`TransferValue.Invalid` erhält das Lexem und verfügbare XML-Positionen.
Ein Referenzwert mit brauchbarem Ziel kann einen Fehler der Ordnungsangabe
separat tragen. Validierungssitzungen zählen jeden Wertbefund bei der Aufnahme
des jeweiligen Vorkommens. Abhängige Prüfungen bleiben gegebenenfalls offen.
XTF-Writer weisen unbrauchbare Werte und Ordnungsangaben zurück.

`TransferGeometry.Arc` speichert einen gelieferten
Radius als `ArcRadius` mit exaktem Wert und Kodierungskonvention. Die
Writer verlangen bei vorhandenem Radius die Konvention ihres Formats.
`TransferValue.XmlFragment` erhält neben `xml` den Namespacekontext in
`namespaceBindings`. Der Einargumentkonstruktor bleibt verfügbar.


## Lokale Datenvalidierung

`guru.interlis:interlis-validation` (`requires guru.interlis.validation;`)
prüft neutrale Daten nach INTERLIS 2.3 und 2.4. Modell und Transferkern
bilden die Laufzeitclosure der Bibliothek. Für XML wählt der Host zusätzlich
den passenden XTF-Reader. Beispiel mit einem `CompiledSchema` und einem
`TransferPlan` aus derselben Kompilierung:

```java
var projection = ValidationPlanner.plan(transferPlan);
if (projection instanceof ValidationPlanningResult.Rejected rejected) {
    throw new IllegalArgumentException(rejected.problems().toString());
}
var plan = ((ValidationPlanningResult.Ready) projection).plan();
try (var reader = new Xtf24Reader(transferPlan, input)) {
    var report = LocalValidator.validate(plan, reader, ValidationOptions.defaults(), cancellation);
    System.out.println(report.result());
    System.out.println(report.coverage());
}
```

Der Host besitzt Reader und Inputstream. `validate` liest bis zum
bestätigten Quellenende und gibt erst dann einen Bericht zurück. Readerfehler,
Abbruch und technische Fehler beenden den Lauf vor einem Bericht. Wer bereits
neutrale Events liefert, kann eine eigene `ValidationSession` öffnen, Events
synchron mit `accept` prüfen und nach `EndTransfer` einmal `finish` aufrufen.
In diesem Fall bestätigt der Host selbst das Quellenende und liefert zum
Plan passende, strukturell dekodierte Events.

Für ein bereits dekodiertes Einzelobjekt erhält
`LocalValidator.validateObject(plan, basket, objectEvent, options, cancellation)`
den originalen `StartBasket` und das `ObjectEvent` derselben Schemarevision.
Die Prüfung verwendet die lokalen Regeln für das Objekt sowie
die Domänenbindungen und den Konsistenzzustand des Baskets. Der Bericht zählt
ein geprüftes Objekt und null geprüfte Baskets. Der Datenort übernimmt die
Transferquelle aus der Objektidentität, falls vorhanden.

Das Profil prüft Pflichtwerte, Kardinalitäten, Strukturzuweisung, unterstützte
Skalare und Modellwerte sowie lokale Geometriewerte wie Achsendimensionen,
Achsenbereiche und Standardsegmentformen. Generische Basketbindungen wählen
die wirksame Domäne für die Achsenbereiche und lokalen Domain-Ausdrücke.
Es wertet vollständig unterstützte
lokale `MANDATORY CONSTRAINT`- und Domain-Ausdrücke sowie `UNIQUE (LOCAL)`
mit direkten, typisierten Schlüsseln aus Text, Zahlen, Aufzählungen,
Ausrichtungen oder BOOLEAN aus. Der Index gilt pro Besitzer. In XTF 2.3 gelten die Strukturregeln auch
für gelieferte Linienattribute von SURFACE und AREA. Diagnosen nennen den
Ring und den Linienzug vor dem betroffenen Strukturattribut. Globale
Datensatzregeln auf eingebetteten Strukturen bleiben als ungeprüft sichtbar.

Im XTF-2.3-Header bleibt `MODEL URI` als übertragene Metadatenangabe
erhalten. Der Reader bindet das Modell über Name und Version an den
übergebenen Plan. Eine abweichende URI ändert diese Bindung nicht.

Bei INTERLIS 2.3 und 2.4 rundet der Validator gelieferte numerische Attribute und
Koordinaten vor der Prüfung auf die im Modell deklarierte Genauigkeit.
Halbwerte werden wie in ilivalidator zur grösseren Zahl gerundet.
Kreisbogen-Zwischenpunkte (`a1`, `a2`) fliessen in beiden Sprachversionen
mit der gelieferten Genauigkeit in die Prüfung ein. Das gilt auch bei
explizit geliefertem Radius. Die Start- und Endkoordinaten werden bei
aktivierter Rundung auf Modellpräzision gerundet.
Bereichsprüfungen, Ausdrücke und Geometrieprüfungen verwenden die dadurch
gebildete interne Wertsicht. Der Transfer-Reader liefert weiterhin die
ursprünglichen Werte. `ValidationOptions.withNumericRounding(false)`
schaltet die Rundung gelieferter Werte vor der Prüfung aus. Für das
Datensatzprofil wird dieselbe lokale Option über `DatasetOptions` gesetzt.

BID und TID müssen in XTF 2.3 FULL im Transfer eindeutig sein. Wenn die
wirksame Regel für den Behälter oder das Objekt `INTERLIS.UUIDOID` vorgibt,
prüft der Validator auch transferlokale Kennungen aus der Quelle auf
UUID-Form. Das gilt auch ohne `OIDSPACES` und lässt Gross- und Kleinbuchstaben
zu. Die Kennung bleibt transferlokal. Gelieferte stabile OIDs werden gegen
ihre Domäne geprüft. INITIAL und UPDATE benötigen stabile Identifikatoren.

Bei XTF 2.3 gelten für die Basket-OID auch die Domänen zusätzlicher Topics
aus `TOPICS`. Eine gemeinsam geerbte Domäne wird pro Basket einmal geprüft.
Objekt-OIDs folgen der gebundenen Klassenregel oder dem Objektdefault des
Topics, in dem die Klasse im Basket vorkommt. Bei `TOPICS` hat das primäre
Topic Vorrang, wenn es die Klasse enthält. Sonst gilt das eindeutige
zusätzliche Topic oder bei mehreren möglichen Topics das Deklarationstopic.
Links verwenden ihre eigene Regel. XTF 2.4 überträgt bei gebundener
`INTERLIS.NOOID` die TID bzw. BID als transferlokale Kennung. Auch eine
Referenz auf ein Ziel mit dieser Regel verwendet einen transferlokalen Schlüssel.
Bei Referenzen ohne gebundene stabile Zielregel bleibt der Schlüssel
transferlokal, auch wenn das tatsächlich referenzierte Objekt durch sein
Topic zusätzlich eine stabile OID erhält.

`PASSED_CHECKED_SCOPE` bedeutet, dass die ausgeführten Regeln keinen Verstoss
ergaben. `coverage()` zeigt geplante, aber nicht ausgeführte Regeln und
Laufzeitlücken; normativ undefinierte Ausdrücke bleiben davon unterscheidbar.
Globale und basketweite Eindeutigkeit, `EXISTENCE`, `SET CONSTRAINT`,
Prozent-Plausibilität und referenzielle Zielprüfung benötigen das
Datensatzprofil. Mit dem optionalen Modul `interlis-validation-jts` und
einer gebundenen Geometrieengine prüft `LOCAL_ONLY` auch die Topologie
einzelner Geometriewerte, einschliesslich Standardkreisbögen mit Radius.
Bei `WITHOUT OVERLAPS` erlaubt die JTS-Engine für INTERLIS 2.3 und 2.4
Kontakte an gemeinsamen Segmentendpunkten eines Linienzugs. Der Punkt
muss in beiden Durchgängen als Stützpunkt vorliegen. Für Schnitte im
Segmentinneren gilt die bestehende Prüfung einschliesslich der Toleranz
für bestimmte Bogenüberschneidungen. Flächenränder haben eigene
Topologieregeln. Die [Normauslegung](../contracts/norm-decisions.md#gemeinsame-segmentendpunkte-bei-linienzügen)
dokumentiert die Kompatibilitätsentscheidung.

Die Funktionen `INTERLIS_ext.areAreas2` und `INTERLIS_ext.areAreas3` des
INTERLIS-2.3-Erweiterungsmodells sind mit der Geometrieengine für gebundene
TEXT-Pfade verfügbar. Bei `SurfaceBag = UNDEFINED` prüft `areAreas2` die
Flächen des Startobjekts und `areAreas3(ALL, …)` die Flächen der
ausgewählten Objektmenge. Ein gesetzter `SurfaceBag`-Pfad bildet je
erreichtem Strukturelement eine Prüfgruppe. Dynamische TEXT-Pfade
lassen sich über eine explizite Hostbindung für Einzelobjektaufrufe
auswerten. Dynamische TEXT-Pfade mit `ALL` erscheinen als ungeprüfte Bedingungen.

Ohne Engine zeigt die Coverage die ausstehende Topologieprüfung. Externe
Funktionen ohne Hostbindung und `UNIQUE` mit lokalem `WHERE` werden
ebenfalls als ungeprüft ausgewiesen.

Für beschädigte Geometrien prüft der Validator die weiterhin auswertbaren
Ordinaten, Komponenten und Linienattribute. AREA verwendet intakte
Flächen für nachweisbare Überlappungen. Wenn Flächen fehlen, bleiben
die davon abhängigen Lückenaussagen offen.

Der Bericht zählt alle erkannten Verstösse und behält standardmässig höchstens
200 Beispiele mit Datenpfad und Modellherkunft. Die Sitzung behält keine
Objektliste. Reader können für ihr Transferprotokoll eigene Identitätsmengen
halten. Die Tiefe des SDK-Wertbaums ist von der XML-Tiefengrenze der Reader
getrennt. Einzelne Werte sowie Modell- und Ausdrucksauswertung können
weiterhin technische Implementierungsgrenzen erreichen.

## Datensatzvalidierung

Ein `DATASET`-Plan verwendet denselben geprüften Schema-Snapshot. Der Host
liefert eine oder mehrere vollständige Quellen mit jeweils einer eindeutigen
`InputId`. Der Datensatzlauf akzeptiert FULL-Baskets, einschliesslich leerer
Baskets und Eingaben ohne Basket. Jede Quelle wird bis zum bestätigten EOF
gelesen. Referenzdaten erhalten `InputRole.REFERENCE` und können Zeugen
liefern. Subjekte für lokale Regeln, SET und Prozentbedingungen stammen aus
`PRIMARY`-Eingaben. Darstellungsfehler erfasst der Datensatzlauf bereits
bei der Aufnahme, auch in Referenzdaten und unabhängig von der Auswahl
lokaler Regelanwendungen.

```java
var projection = ValidationPlanner.plan(transferPlan, ValidationProfile.DATASET);
if (projection instanceof ValidationPlanningResult.Rejected rejected) {
    throw new IllegalArgumentException(rejected.problems().toString());
}
var plan = ((ValidationPlanningResult.Ready) projection).plan();
var options = DatasetOptions.defaults();
try (var storage = new InMemoryValidationStorage();
     var run = DatasetValidator.session(plan, options, storage);
     var reader = new Xtf24Reader(transferPlan, input)) {
    run.readInput(new InputDescriptor(new InputId("survey"), InputRole.PRIMARY),
            reader, cancellation);
    var report = run.finish(cancellation);
    System.out.println(report.coverage().datasetRules());
}
```

Für einen dateigestützten Lauf wählt der Host
`MvStoreValidationStorage.open(tempRoot, MvStoreOptions.defaults())`
aus dem optionalen Modul `guru.interlis.validation.mvstore`.
`tempRoot` ist ein vorhandenes Verzeichnis. Das Backend legt darin sein
privates Arbeitsverzeichnis an und entfernt es beim Schliessen. Reader und
Speicher bleiben im Besitz des Hosts. Die Session meldet Lese- und Speicherfehler vor einem Bericht.

Der Datensatzplan behält Objektidentität und Herkunft für spätere
Referenzprüfungen und Diagnosen. Wenn die geplanten Regeln keinen vollständigen
Objektinhalt benötigen, speichert die Session den Objektkopf und die Felder,
die für die gebundenen Schlüssel und WHERE-Ausdrücke der anwendbaren
`UNIQUE`-Regeln benötigt werden. Pfade in lokale Strukturen behalten das
vollständige betreffende Feld. Bei nicht bestimmbaren Abhängigkeiten oder
weiteren späteren Verbrauchern bleibt der benötigte Objektinhalt erhalten.
Die lokalen Prüfungen erhalten das vollständige dekodierte Objekt. Objektkopf
und Nutzlast sind getrennt lesbar. Ein Objekt mit leerer Projektion benötigt
keine Nutzlast. Die Objekttabelle zählt pro Objekt einen logischen Eintrag.

Bei neutralen Transferereignissen bleibt `TransferIdentity.source()` eine
optionale Herkunft des Objekts. Die Transferquelle aus `StartTransfer` und
die vom Host gelieferte `InputId` behalten ihre eigene Bedeutung.

Das Profil prüft aufgelöste Referenzen, Rollen- und Linkkardinalitäten,
Positionen geordneter Rollen und Kompositionen. Es prüft globale und
basketbezogene `UNIQUE`-Regeln mit ausführbarem `WHERE` sowie
`EXISTENCE` für unterstützte Skalare, Strukturwerte, Koordinaten und
Stützpunkte von Standardlinien und Flächenrändern. Die Ausdruckslaufzeit
unterstützt gebundene Referenz- und Assoziationspfade, abgeleitete Werte,
nichtgeometrische Standardfunktionen und explizite Hostbindungen.
`SET` kann kontextgebundenes und explizites `ALL` zählen.
Prozentbedingungen verwenden einen exakten Vergleich.
Bei `EXISTENCE`-Pfaden durch Struktursammlungen bleibt die Prüfung
vorhandener Sammlungseinträge als ungeklärt ausgewiesen.

Bei vollständigen Transfers muss ein obligatorisches, nichttransientes
Attribut auch dann geliefert werden, wenn es berechenbar ist. Der Validator
prüft gelieferte Werte und vergleicht sie mit der verfügbaren Ableitung.
Ein fehlender Lieferwert wird im Transferobjekt nicht ergänzt. Wenn die
Ableitung einen Wert liefert, greifen dafür die fachlichen Wertregeln,
einschliesslich bei nachgelagerter Referenzauflösung. Ein fachlich
undefiniertes obligatorisches Ergebnis wird als Pflichtverletzung erfasst.
Fehlender Laufzeitkontext bleibt als Prüflücke sichtbar.

Virtuelle Sichten verarbeiten Projektion, Selektion, Union, Join,
Gruppierung und nichtgeometrische Strukturinspektion. Gruppengrössen
sind über `elementCount(AGGREGATES)` verfügbar. Materialisierte Sichten
haben keinen XTF-Ausgabepfad in diesem Profil.

Standardmässig prüft die Session den vollständig eingelesenen Lieferbestand
(`SUPPLIED_DATASET`). Ein benötigtes externes Ziel muss im gelieferten Primär-
oder Referenzbestand vorhanden sein. Bei `PARTIAL_DATASET` bleiben Aussagen
über nicht zugängliche Ziele und offene Populationen ausstehend. Beobachtete
Verstösse und vorhandene Zeugen zählen in beiden Betriebsarten. Eine geschlossene
Basketregel kann auch im partiellen Lauf abschliessend geprüft werden.
Unvollständige oder inkonsistente Transferdaten begrenzen die betroffenen
Aussagen in beiden Betriebsarten.

Der Bericht nennt den vereinbarten Lieferumfang. Die Modellroots bestimmen
die Prüfsubjekte in den Primäreingaben. Referenzeingaben liefern Ziele und Zeugen
und zählen nicht zur primären SET-Population. Reader und Validator müssen mit
derselben unveränderlichen Schemainstanz geplant sein.

## INTERLIS Object Explorer

Starte den lokalen Explorer mit `./gradlew :interlis-explorer-gui:run`.
Wähle unter **Open dataset…** die zum Transfer gehörenden lokalen ILI-Dateien
und anschliessend eine XTF-2.4-FULL-Datei. Der Explorer sucht fehlende
Modellimporte in benachbarten ILI-Dateien und danach in den öffentlichen
Modellrepos `models.geo.admin.ch` und `models.interlis.ch`. Er löst auch
weitere Modellnamen aus dem XTF-Kopf auf. Für die Codierung im amtlichen
DMAV-1.1-Testtransfer akzeptiert der Import einen Bogen-Zwischenpunkt vor dem
Endpunkt, mehrere Struktureinträge pro Attributelement einer Sammlung und
ausgeschriebene Topic-Namen vor Objekttypen. Der Explorer
merkt sich den Ordner des letzten erfolgreichen Imports auch über einen
Neustart hinweg. Im Modellbaum kennzeichnen **M**, **T**, **C** und **A**
Modelle, Topics, Klassen und Assoziationen. Beim Öffnen zeigt der Baum die Topics der
importierten Baskets und ihre Modelle. Auch ein leerer Basket macht sein
Topic sichtbar. Mit **Show all models** blendest du den vollständigen
Modellbaum ein. Wähle eine Klasse oder eine Assoziation mit eigenständigen
Vorkommen und danach ein Objekt. Die Liste zeigt bis zu 100 Instanzen des
gewählten Typs in Transferreihenfolge. Bei Assoziationen ohne TID oder OID
zeigt die Zeile die Transferposition, Rollennamen und Zielkennungen,
etwa **Object 4  source → TID first, destination → OID …**. Der Tooltip
zeigt die vollständige Zeile. Der Inspektor zeigt die Attribute in
effektiver Modellreihenfolge. Ein Klick auf ein aufklappbares Attribut oder die
Leertaste auf seiner Zeile zeigt Struktur- und Sammlungseinträge direkt
darunter. LIST-Einträge sind nummeriert. BAG-Einträge behalten Duplikate
und erscheinen ohne Nummer. Mit **⌘C** unter macOS bzw. **Strg+C** auf den
anderen Plattformen kopierst du den angezeigten Wert der ausgewählten
Zeile. In der Objektliste und im Inspektor öffnen der unterstrichene Pfeil und
die Zielkennung das aufgelöste Referenz- oder Rollenziel. **Go to target**
ist im Kontextmenü auch mit **Umschalt+F10** erreichbar. Im Inspektor führt
ebenfalls **Enter** zum Ziel. Ein Ziel ausserhalb der ersten 100 Instanzen wird
zusätzlich in die Liste aufgenommen. **Back** oder **Alt+←** kehrt zum
Ausgangsobjekt und gegebenenfalls zur Referenzzeile zurück.
Der Abschnitt **Beziehungen** zeigt aufklappbare
Assoziationen mit Rollennamen, Zielen und eigenen Attributen. Beim
Schliessen wird die temporäre DuckDB-Datenbank entfernt.

**Validate object** am Objekttitel oder im Kontextmenü prüft genau die
ausgewählte Instanz mit dem originalen Basketkontext. Der Dialog zeigt lokale
Befunde mit Datenpfad und prüft Geometrien mit JTS. Basketregeln,
Referenzzielprüfung und weitere Datensatzregeln liegen ausserhalb des lokalen
Prüfumfangs. Ein Wechsel der Auswahl oder des Datensatzes verwirft die laufende
Prüfung.

### Daten abfragen

Im Tab **Query** wählst du **IQL** oder **SQL**. **Run** führt die Abfrage aus.
Auf macOS geht das auch mit **⌘Enter**, auf den übrigen Plattformen mit
**Strg+Enter**. Vorschläge erscheinen beim Tippen und auf **⌘⇧Leertaste**
unter macOS bzw. **Strg+Leertaste**. Ein gewählter Vorschlag ersetzt den
ganzen Bezeichner an der Cursorposition.
Mit **Cancel** kannst du eine laufende Abfrage abbrechen. Die Ergebnistabelle
zeigt bis zu 1000 Zeilen und meldet, wenn weitere Treffer vorhanden sind.
Echte `NULL`-Werte erscheinen kursiv und haben den Tooltip «SQL NULL».
Spaltennamen werden als Klartext angezeigt.

IQL verwendet die deklarierten Namen aus dem Modell. Ein Klassen- oder
Assoziationsname in `FROM` darf kurz sein, wenn er in den geladenen
Modellen eindeutig ist. Mit `RelationsDemo.ili` und `relations-demo.xtf`
liefert diese Abfrage den Namen des aufgelösten Zielobjekts.

```sql
SELECT i.details.owner.title
FROM RelationsDemo.Data.Item AS i
WHERE i.title = 'Item with relationships'
```

Beim Vergleich zweier numerischer Attribute verlangt IQL dieselbe Einheit
und passende Referenzsysteme. Eine einfache Zahl wird in der Einheit des
Attributs interpretiert. Bei Aufzählungen prüft IQL, ob die Modelltypen der
beiden Attribute vergleichbar sind.

`IN` und `NOT IN` vergleichen mit typgeprüften Literalen.
`BETWEEN` und `NOT BETWEEN` verwenden inklusive Grenzen für Zahlen und
ISO-Daten. `CONTAINS(pfad, 'text')` und `STARTS_WITH(pfad, 'text')` suchen
wörtlich und unterscheiden Gross- und Kleinschreibung. Fehlende und
undefinierte Werte ergeben bei diesen Filtern ein unbekanntes Ergebnis.

Bei Sammlungen bindet `EXISTS` die Bedingungen an ein einzelnes Vorkommen.
Mit `Reference24.ili` und `structures-and-link.xtf` findest du das Objekt, das
einen Eintrag mit dem Namen `first` enthält.

```sql
SELECT i.count
FROM Reference24.Data.Item AS i
WHERE EXISTS(i.details AS detail WHERE detail.label = 'first')
```

`EXPAND pfad AS eintrag` gibt eine Zeile pro Eintrag einer `LIST` oder
eines `BAG` aus. Bei mehrwertigen Rollen liefert es die aufgelösten Ziele
je Rollenvorkommen. Jede Folge-Expansion beginnt beim unmittelbar
vorangehenden Eintragsalias. Leere, fehlende und undefinierte Sammlungen
liefern null Zeilen. Ein `BAG` behält Duplikate. Für eine `LIST` bindet
`AT pos` optional die ursprüngliche Position ab `1`. Diese Position kannst
du in `SELECT`, `WHERE` und `ORDER BY` verwenden. Ohne eigene Sortierung
folgen die Einträge einer `LIST` ihrer Reihenfolge im Transfer.

Die folgende DMAV-Abfrage liefert die Strassenachsen der Lokalisation
`1193` in einem kleinen LV95-Ausschnitt. Ein ausdrücklich gewählter
Geometriepfad und `GEOMETRY(pfad)` liefern beide die native Geometrie.
Die Ergebnistabelle zeigt Geometrietyp und CRS oder einen Hinweis zum
Projektionsfehler. `SELECT *` verwendet die kompakte Geometrieübersicht.

```sql
SELECT l.LokalisationNummer, pos AS Listenposition, s.IstAchse,
       s.Geometrie AS Linie
FROM DMAV_Gebaeudeadressen_V1_1.Gebaeudeadressen.Lokalisation AS l
EXPAND l.Strassenstueck AS s AT pos
WHERE l.LokalisationNummer = '1193'
  AND s.IstAchse
  AND INTERSECTS(s.Geometrie, BOX(2586065, 1224223, 2586066, 1224225))
ORDER BY pos
```

Markiere in der Ergebnistabelle eine navigierbare IQL-Zeile und öffne
sie mit **Open in Inspector** oder **Enter**. Bei der DMAV-Abfrage
öffnet der Explorer die Lokalisation am betreffenden Strassenstück.
Bei der Expansion einer Rolle öffnet er das Zielobjekt. Mit `TID(alias)`,
`OID(alias)` und `BID(alias)` kannst du die einzelnen Transferidentitäten
eines Objekt- oder Assoziationsalias ausgeben und als Filter verwenden.

`ELEMENT_COUNT(pfad)` zählt LIST- und BAG-Einträge einschliesslich
Duplikaten. Im Transfer fehlende und leere Sammlungen zählen als `0`.
Explizit undefinierte Sammlungen liefern `NULL`. Gruppen und einfache
Häufigkeiten lassen sich zusammen abfragen.

```sql
SELECT l.Lokalisationsart, COUNT(*) AS Anzahl
FROM Lokalisation AS l
GROUP BY l.Lokalisationsart
ORDER BY Anzahl DESC
```

`IS MISSING` fragt nach einem im Transfer fehlenden Attribut.
`IS UNDEFINED` prüft einen explizit undefinierten Wert. Mit
`INTERSECTS(pfad, BOX(xmin, ymin, xmax, ymax))` suchst du Geometrien im
Koordinatenreferenzsystem des Attributs. Die Vorprüfung berücksichtigt
nicht räumliche Filter, die festlegen, ob eine Geometrie das Ergebnis
beeinflussen kann. Innerhalb von `EXISTS` gilt das für den jeweiligen
Eintrag. Für die verbleibenden Geometrien meldet IQL fehlende Projektionen
und unbekannte oder unterschiedliche CRS. Die räumliche Abfrage benötigt
DuckDB Spatial. `WITHIN_DISTANCE(pfad, POINT(x, y), 20)` findet Geometrien
innerhalb von 20 Metern um den angegebenen LV95-Punkt. Die Distanzprüfung
verlangt `EPSG:2056` für die relevanten Geometrien. Der Explorer lädt die
signierte Extension aus dem lokalen Cache oder bezieht sie beim Öffnen aus
dem offiziellen DuckDB-Repository.

SQL arbeitet mit Tabellen und Spalten aus dem DuckDB-Katalog. Nach einem
Tabellenalias und einem Punkt schlägt der Editor die Spalten der zugehörigen
Quelle vor. Das gilt auch für qualifizierte oder in doppelte Anführungszeichen
gesetzte Tabellennamen und für erkennbare Ausgabespalten von `WITH`-Abfragen.
Der Datensatz ist für diese Abfragen schreibgeschützt. Die folgende Abfrage
zählt Objekte je konkreter Klasse.

```sql
SELECT type_name, count(*) AS objects
FROM object
GROUP BY type_name
ORDER BY type_name
```

## Objektspeicher in DuckDB

`interlis-explorer` ist ein lokaler Java-25-Prototyp für einen XTF-2.4-FULL-Transfer
pro DuckDB-Datei. Import und Export verwenden die Transferwerte und XTF-Codecs
der Bibliothek. Die Transaktion wird nach `EndTransfer` und bestätigtem
Quellenende abgeschlossen. Readerfehler, unbrauchbare Werte oder
Referenzpositionen und beobachteter Abbruch rollen den Import zurück.
Für einen weiteren Transfer braucht es eine neue Datei.
Die fachliche Datenvalidierung bleibt Aufgabe des Validators.

Der Host benötigt `requires guru.interlis.explorer;` und für den
`Xtf24Reader` zusätzlich `requires guru.interlis.xtf;`. Auf dem Modulpfad
aktiviert `--enable-native-access=duckdb.jdbc` den nativen JDBC-Treiber.

```java
var ready = (TransferPlanningResult.Ready)
        TransferPlanner.plan(schema, TransferPlanner.Names.DECLARED);
var plan = ready.plan();
try (var store = DuckDbStore.open(database, plan);
     var reader = new Xtf24Reader(plan, input)) {
    store.importTransfer(reader, cancellation);
}

try (var store = DuckDbStore.open(database, reboundPlan)) {
    var type = QualifiedName.of("Reference24", "Data", "Item");
    for (var item : store.objects(type)) {
        var object = item.object();
        var outgoing = store.outgoing(item.position());
        var incoming = store.incoming(item.position());
    }
    store.exportTransfer(output, cancellation);
}
```

`input` und `output` gehören dem Aufrufer. Der Import erwartet einen frischen,
zum Plan passenden Reader mit XTF-2.4-FULL-Ereignissen. Beim erneuten Öffnen
liefert der Aufrufer den passenden Plan aus dem Compiler. Der Store bindet
Typen und Slots anhand ihrer deklarierten qualifizierten Namen neu und meldet
fehlende oder mehrdeutige Deklarationen beim Lesen der betroffenen Werte.
`basketTopics()` liefert die eindeutigen Topic-Referenzen der gespeicherten
Baskets im aktuell gebundenen Plan, einschliesslich leerer Baskets.
`find(basketId, objectKey)` sucht nach TID oder OID im angegebenen Basket.
Vorkommen ohne TID oder OID bleiben über `objects(type)` zugänglich.
`objects(type, limit)` liest höchstens die angegebene Anzahl Vorkommen des
exakten Typs in Transferreihenfolge. `objectAt(position)` öffnet ein
Vorkommen direkt. `referencePositions(sourcePosition)` liefert die
indizierten Referenzen mit ihren aufgelösten Positionen.
`storedObjectTypes()` liefert die deklarierten Namen der als eigenständige
Objekte gespeicherten Typen. `resolvedReferences(positions, slots)` liest
aufgelöste Zielpositionen gebündelt für Quellpositionen und Slots.
`objectContext(position)` liefert den originalen Basketheader und die
Konsistenz des Objekt-Ereignisses. Die Symbolreferenzen gehören zum
Transferplan des geöffneten Speichers.
`incomingRoleSources(targetPosition, limit)` liefert bis zum angegebenen
Limit die Quellvorkommen eingehender Assoziationsrollen in
Transferreihenfolge. Die Positionsnummern gelten innerhalb der Datei.

| Tabelle | Inhalt |
|---|---|
| `transfer` | Eine Zeile mit den Header-Metadaten und den geordneten Modelldeklarationen |
| `basket` | Position, BID und Basket-Metadaten einschliesslich Domainbindungen |
| `object` | Position, Basket, deklarierter Typ, TID, OID, vollständige Identität, Konsistenz und typisierte JSON-Attributwerte |
| `reference` | Abgeleitete Referenzen mit Quellposition, qualifiziertem Slot, ursprünglichem Referenzwert und optionaler Zielposition |

Referenzen aus verschachtelten Strukturen und eingebetteten Assoziationen
führen vom gespeicherten Quellobjekt zum referenzierten Vorkommen. Der Index
bindet eine TID oder OID an ein eindeutiges lokales Ziel im erforderlichen
Basketkontext. Fehlt ein eindeutiger Treffer, bleibt die ursprüngliche
Referenz mit leerer Zielposition verfügbar.

Die Schlüssel in `object.fields` sind deklarierte qualifizierte Slotnamen.
Ein Zahlenwert enthält Typkennung, Lexem und exakten Dezimalwert als
`["number", "5", "5"]`. Abfragen können DuckDBs JSON-Funktionen verwenden.

```sql
SELECT tid FROM object
WHERE type_name = 'Reference24.Data.Item'
  AND CAST(json_extract_string(fields, '$."Reference24.Data.Item.count"[2]') AS INTEGER) = 5;
```

Der Store erhält Reihenfolge, Duplikate, Referenzmetadaten, eingebettete
Assoziationsattribute und native Geometrien einschliesslich Kreisbögen.
Explizit undefinierte Werte haben eine eigene JSON-Darstellung, sofern ein
neutraler Reader sie liefert. Beim XTF-Export gelten die Grenzen des
bestehenden Writers, unter anderem für explizites UNDEFINED, leere
LIST-/BAG-Werte und negative native Radien. Inkrementelle Transfers,
OID-Namensraumaliase und LINEATTR-Payloads werden beim Import abgelehnt.
Modellquellen verbleiben beim Aufrufer. Der Prototyp ist auf einen Aufrufer
ausgelegt. Direkte SQL-Abfragen sind möglich. Schreibende SQL-Änderungen
umgehen den Store und können den Referenzindex inkonsistent machen.
