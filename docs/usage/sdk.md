# Java SDK

`./gradlew sdkZip` erzeugt
`build/distributions/sdk/sdk.zip`. Es enthält den modularen CLI-Launcher,
die Bibliotheksclosure und kompilierbare Beispiele. `./gradlew packageTest` führt echte
installierte Prozesse und den Archivconsumer aus.

[SdkExample.java](../../examples/sdk/SdkExample.java) erstellt mit der
öffentlichen Engine ein `SourceSet`, analysiert und kompiliert eine
explizite Closure. Das Beispiel zeigt den typisierten Umgang mit
`CompilationOutcome` und der freigegebenen Schemasicht.
[RepositoryNetworkExample.java](../../examples/sdk/RepositoryNetworkExample.java)
konfiguriert den Netzwerkhost mit expliziter Policy.

Host und eingebettete Anwendung besitzen ihre Quellen, den Laufkontext und
gegebenenfalls einen Workspace. Abfragen verwenden zum Snapshot gehörende
Referenzen. Snapshots, Eingabeoptionen und veröffentlichte Diagnosen bleiben
unveränderlich. Die [Compiler- und Modellverträge](../contracts/compiler-and-model.md)
definieren diese Gültigkeitsbereiche. Für Signaturen und Packageexports gilt
die Javadoc der jeweiligen JVM-Module. Bibliotheks-, Wire-, Katalog- und
Ausgabeformate haben getrennte Versionsidentitäten.

Für [lokale Datenvalidierung](transfer.md#lokale-datenvalidierung) und
[Datensatzvalidierung](transfer.md#datensatzvalidierung) fügt der Host
`guru.interlis:interlis-validation` hinzu. Das optionale JVM-Artefakt
`guru.interlis:interlis-validation-mvstore` liefert den dateigestützten
Datensatzspeicher. Diese Module werden wie die Transferadapter unabhängig
vom Compiler-SDK-ZIP gebaut. Der lokale Validator und `TextLengths` wurden
mit SDK 0.4 eingeführt.


## Getrennte Versionen

| Vertrag | Wert | Bedeutung |
|---|---|---|
| Werkzeug und Artefakte | `0.2.0-SNAPSHOT` | Entwicklungsstand der ausgelieferten Module |
| Öffentliche Java-API | `0.22` | Öffentliche Packages und Typen von `guru.interlis` |
| Diagnosekatalog | `interlis-diagnostics/v4` | Stabile Diagnosecodes und typisierte Argumente |
| Bridge | `interlis.compiler/3.1` | Nachrichtenhülle, Ergebnisse und Abfragen |
| Browser-Buildmanifest | `4.0` | Produktversionen, Commit und Ressourcen des Browserpakets |
| Quellformatierung | `2.0` | Formatierungsoptionen und Ergebnisvertrag |
| Diagramm und Diagrammoptionen | `1.0` | Diagrammstruktur, Identitäten und Optionsschema |
| Sprachprofile | INTERLIS 2.3 und 2.4 | [Geltende Sprachauslegung](../contracts/norm-decisions.md) |

`version --json` und das mitgelieferte SDK-Versionsmanifest melden die
Werkzeug- und Protokollversion, die auch die Bridge beim Öffnen einer Sitzung
zurückgibt. Snapshot- und Schemahandles gehören zu ihrer Sitzung und Generation.
Sie werden weder persistiert noch zwischen Clients übertragen.

Java-API 0.22 ergänzt `RejectionReason.LANGUAGE_EXCLUDED`. Exhaustive
Switch-Ausdrücke über `RejectionReason` müssen den neuen Wert behandeln.

Java-API 0.21 veröffentlicht die gebundenen Zwischenwerte von `ObjectPath`
und die Quellsegmente von Enum-Konstanten und qualifizierten Enum-Deklarationen.
Die bisherigen Konstruktoren bleiben verfügbar. Java-Record-Patterns für
`ObjectPath`, `EnumerationConstantExpressionSyntax` und
`EnumerationTypeSyntax.EnumerationValueSyntax` müssen die zusätzliche
Komponente aufnehmen.

Java-API 0.20 ergänzt `DrawingRuleSymbol.MetaObjectValue` und
`NumericRange.ReferenceSystem` um `startBasket`. Compilerergebnisse weisen
damit die Deklarationsidentität und den Suchstart separat aus. Konstruktoren
der bisherigen Form bleiben verfügbar. Record-Patterns müssen beim
Neukompilieren die zusätzliche Komponente aufnehmen. Die Gleichheit der
gebundenen Werte berücksichtigt den Suchstart.

Java-API 0.19 verwendet die wirksame Objekt-OID-Regel im Topic des
Vorkommens. `TransferPlan.objectOidRule(object, topic)` erhält die gebundene
Regel einschliesslich ihres Ursprungs. Bei `INTERLIS.NOOID` liefert XTF 2.4
transferlokale Kennungen für Objekte, Links und Baskets. Anwendungen, die
stabile Identitäten aus alten Explorer-Importen gespeichert haben, können
deren Projektionen durch einen erneuten Import aus dem XTF aktualisieren.

Java-API 0.18 ergänzt `CollectionTypeSyntax` um `explicitCardinality` sowie
`AttributePathTypeSyntax` und `AttributePathType` um `mandatoryRestrictions`.
Beim Neukompilieren beziehen Record-Patterns die zusätzliche letzte Komponente ein.
Die bisherigen Konstruktoren und Accessors bleiben verfügbar.

Java-API 0.17 verwendet `ErrorSyntax` auch als Typ- und Ausdruckssyntax.
Erschöpfende Switches über `TypeSyntax` oder `ExpressionSyntax` erfassen den
neuen Fall. Ein Switch über `SyntaxNode` behandelt `ErrorSyntax` vor den
beiden allgemeineren Fällen, wenn er eine eigene Behandlung benötigt.
Die Fehlerknoten verweisen auf die Diagnose im Syntaxsnapshot.

Java-API 0.16 führt die Diagramm-, Compiler- und Repository-APIs aus dem
Compiler-SDK mit den Transfer-, Speicher- und Validierungs-APIs bis 0.15
zusammen. Anwendungen mit Record-Patterns für `DiagramNode` berücksichtigen
`declaredTypeKind`. Für Transferwerte, eigene Speichertreiber und die
Validatoroptionen gelten die folgenden Migrationen.

Java-API 0.15 entfernt `Xtf23ReadLimits`. Verwende für den
XTF-2.3-Reader den Konstruktor mit Plan, Inputstream und optionaler
Quellidentität. `Xtf24Limits` nimmt XML-Tiefe, Skalar- und Namenslänge
sowie Bytes je Parserfortschritt entgegen. Aufrufer geben keine
aggregierten Objekt-, Ereignis- oder Identitätsquoten mehr an.

Java-API 0.15 verwendet `new InMemoryValidationStorage()` und
`FilePoolValidationStorage.open(tempRoot)`. `MvStoreOptions.defaults()`
setzt den 64-MiB-Cache und den 1’024-KiB-Schreibpuffer. Der explizite
Optionskonstruktor nimmt nur diese beiden Grössen entgegen.
Speicherimplementierungen melden weiterhin Nutzung und echte
Speicherfehler. Logische Mengen und temporäre Dateibytes dienen der
Statistik.

`ValidationOptions` konfiguriert in Java-API 0.15 die Zahl der
Diagnosebeispiele und die numerische Rundung. `DatasetOptions`
enthält die lokalen Optionen und den Lieferumfang. `DatasetLimits`
entfällt. `FunctionContext.checkpoint()` fragt Cancellation ab.
`JtsGeometryEngine.standard()` liefert die Geometrieengine ohne
Komponentenquote. Die übrigen Grenzen der Wert- und Ausdrucksauswertung
stehen in der [Transfer-Anleitung](transfer.md).

Die Java-API 0.14 ändert die Speicherschnittstelle für die
Datensatzvalidierung. Eigene Implementierungen von `ValidationStorage`
stellen die Objekttabelle über `objects()` bereit. `StorageArea.OBJECTS`
entfällt. `ValidationObjectTable.putIfAbsent` schreibt den Objektkopf und
eine optionale Nutzlast als einen logischen Eintrag. `getHeader` und
`scanHeaders` liefern Objektköpfe. `getPayload` liest die Nutzlast gezielt.
Zugriffe und Cursor geben eigene Bytearrays zurück.

`StorageUsage.entries()` zählt einen Objektschlüssel einmal. Die Bytestatistik
erfasst alle gespeicherten Schlüssel und Werte, einschliesslich der Schlüssel
und Werte separat abgelegter Nutzlasten. Die Reihenfolge der Objektschlüssel,
der Cursorvertrag und der exklusive Besitz durch den laufenden Validator
gelten auch für die Objekttabelle. Ein Speicherfehler beendet die Sitzung
vor einem vollständigen Bericht.

Die Java-API 0.13 erweitert die versiegelte Hierarchie `TransferValue` um
gelieferte Werte, deren Interpretation fehlgeschlagen ist. Erschöpfende
Switch-Ausdrücke über `TransferValue` müssen diese Fälle behandeln.
`Reference` kann zusätzlich ein fehlerhaftes Ordnungslexem tragen. Der
bisherige Konstruktor bleibt verfügbar. `DataLocation` kann Eingabe,
Referenzkomponente und XML-Position eines Wertbefunds liefern.
`ValidationCode.MALFORMED_TRANSFER_VALUE` bezeichnet diesen Befund.
Zu den neuen Fällen gehört `InvalidGeometry` mit ursprünglichen
Komponentenpfaden und brauchbaren Teilwerten. Geometriepfade in
`DataLocation` können zusätzlich `GeometryComponent.Kind.RADIUS` enthalten.
Erschöpfende Switch-Ausdrücke über diese Komponenten benötigen den neuen Fall.
Lokale Aufrufe an eine `GeometryEngine` können einen intakten Teil eines
beschädigten Randes mit der ursprünglichen Position und der Deklaration
des umgebenden Attributs liefern.

Die Validator-CLI kann dem bestehenden Datensatzplan primäre Modellwurzeln
aus einer gemeinsamen Closure übergeben. Die bisherigen Aufrufe des
`ValidationPlanner` verwenden weiterhin die Wurzeln des Schemas.
`DatasetValidationSession.findings()` stellt die bislang beobachteten
Verletzungen und begrenzten Diagnosebeispiele auch nach einem gescheiterten
Lese- oder Abschlussversuch bereit. Die neuen Methoden sind additive
Erweiterungen der Java-API 0.10.
Paarweise UNIQUE- und Identitätsbefunde füllen den vorhandenen zweiten
Datenort von `ValidationDiagnostic` aus. Die Diagnosecodes bleiben gültig.

API 0.11 verwendet für `ResolutionLock` den Konstruktor mit Modellpins,
Indexdigests, Suchschritten und nicht verfügbaren Quellen. Der Codec liest
und schreibt XML-Version 2.

`LocalValidator.validateObject` und `DuckDbStore.objectContext` sind additive
Erweiterungen der Java-API 0.11 für die lokale Prüfung eines dekodierten Objekts
mit seinem originalen Basketkontext. `DuckDbStore.storedObjectTypes` und
`DuckDbStore.resolvedReferences` liefern Typnamen eigenständiger gespeicherter
Objekte und gebündelte Referenzziele. Bestehende Aufrufer bleiben kompatibel.

Die Workspace-API übergibt `SourceInventory` direkt an den Resolver und
`CacheLimits` begrenzt die behaltenen Syntaxsnapshots und deren Textlänge.
`WorkspaceCapture` bindet die Übernahme an Herkunft, Workspace-Revision
und den Fingerprint des Compilerrequests. Die Bridge verwendet dieselben
beiden Cachegrenzen.

Java-API 0.11 verwendet `HostRepositories.createObserved` und
`RepositoryCacheObservation` für Cachebeobachtungen. Suchschritte werden
direkt als `RepositorySearchStep` übergeben. Wenn ein Host den HTTP-Loader
dekoriert, erhält `HostRepositories.Access.closureService(SourceLoader)`
dessen Zuständigkeit für die Veröffentlichung im gemeinsamen Cache.
Der Lauf-Lifecycle emittiert Ereignisschema 2 mit Start, Phasen,
Cachebeobachtungen und typisiertem Abschluss.

API 0.10 erhält additive Zugänge für Resolverentscheidungen, Modellvererbung
und gemeinsam budgetierte Syntax. Die bisherigen Konstruktoren und
Factory-Signaturen bleiben gültig. Die Budget- und Snapshotprüfungen
setzen die bereits dokumentierten Invarianten durch.

API 0.4 ergänzt bei `TransferValue.XmlFragment` die unveränderliche
`namespaceBindings()`-Map. Sie erhält auch den Namespacekontext textueller
QNames ausserhalb von Kindelementen. Der Einargument-Konstruktor erzeugt eine
leere Zusatzmap. Record-Patterns verwenden die beiden Komponenten `xml` und
`namespaceBindings`; die zusätzliche Komponente begründet die Erhöhung der
Java-API-Vertragsversion.

API 0.5 ergänzt `ValidationCoverage` um `datasetRules()`. Der bisherige
Konstruktor erzeugt weiterhin einen Bericht für lokale Prüfungen. Record-Patterns
müssen die zusätzliche Komponente aufnehmen. Ein erschöpfender Switch über
`PlanningProblem.Code` muss den neuen Fall `EXPRESSION_LIMIT_EXCEEDED` behandeln.
`ValidationCoverage.ConstraintStatus` weist `UNSUPPORTED_EXPRESSION` für
tatsächlich ausgewählte, nicht ausführbare generische Domainregeln aus.

`TransferReader.transferPlan()` gibt den gebundenen Plan für den
Revisionsabgleich einer Datensatzsession zurück.
`stableIdentityNamespaces()` stellt die vom Reader gelesenen Aliasbindungen
bereit. Diese Methoden erweitern die Reader-API. Die Datensatzvalidierung
ergänzt ausserdem `ValidationCode` um Diagnosen zu mehrdeutiger Identität sowie
fehlenden, typfremden und basketfremden Referenzzielen.

API 0.6 ergänzt `DatasetLimits` um `maxRelationWork()`. Der bisherige
Konstruktor setzt das neue Limit auf 10 Millionen Arbeitsschritte.
Record-Patterns müssen die neue Komponente aufnehmen. Ein erschöpfender Switch
über `ValidationCode` muss auch `ORDER_POSITION_DUPLICATE`,
`ORDER_POSITION_GAP`, `COMPOSITION_MULTIPLE_OWNERS` und
`COMPOSITION_CYCLE` behandeln.

Die Standardkardinalität einer Assoziation ohne `CARDINALITY` ist `{0..1}`
pro Teilnehmerkombination. INTERLIS 2.3 und 2.4 erlauben bei einer
Kompositionsrolle `{0..1}` und `{1}`. Ohne Angabe gilt `{0..1}`.

API 0.7 ergänzt `DatasetLimits` um `maxConstraintWork()` und
`maxKeyBytes()`. Die bisherigen Konstruktoren setzen dafür 10 Millionen
Arbeitsschritte und 8 MiB pro kanonischem Schlüssel. Record-Patterns müssen die
beiden Komponenten aufnehmen. Erschöpfende Switches über `ValidationCode`
und `DatasetRuleCoverage.Outcome` müssen die neuen Fälle behandeln.

`DATASET_UNIQUE_DUPLICATE` erscheint einmal pro Dublettengruppe mit
ausgewähltem Subjekt. Die Argumente enthalten Eingabe, Basket und Kennung
eines weiteren Gruppenmitglieds sowie die Gruppengrösse. Teilen zwei
virtuelle Zeilen denselben Datenort, folgen als fünftes und sechstes Argument
die einsbasierten Zeilennummern von Subjekt und Zeuge in der
Auswertungsreihenfolge der Sicht. Die Zeilennummern gelten nur für den
jeweiligen Validierungslauf. Diese optionale Erweiterung erhält die ersten
vier Argumente und die SDK-API-Version 0.8. Ein partieller Lauf kann konkrete Dubletten im verfügbaren Bestand belegen. `EXISTENCE_TARGET_MISSING` setzt voraus, dass sämtliche relevanten
Zielalternativen geschlossen und prüfbar sind. Eine beobachtete Übereinstimmung
genügt auch bei offenen Alternativen. `UNSUPPORTED_VALUE_SEMANTICS` kennzeichnet
unter anderem Geometrievergleiche, die eine topologische Gleichheit voraussetzen.

API 0.8 verwendet `Optional<BasketId>` für `DataLocation.basket()`.
Der Konstruktor mit einem gelieferten `BasketId` bleibt verfügbar.
Globale Mengenbefunde können ohne Basket und ohne Objektkennung
ausgegeben werden. Ein erschöpfender Switch über `ValidationCode`
berücksichtigt auch `SET_CONSTRAINT_FALSE` und
`PLAUSIBILITY_CONSTRAINT_FALSE`.

Ein geschlossener Lieferbestand oder tatsächlich gelieferter leerer Basket
kann einen SET-Befund mit null Kandidaten und einer Auswertung erzeugen.
Für einen nicht gelieferten Basket weist die Coverage null Scopes aus.
Prozentbedingungen vergleichen Zähler und Nenner exakt. Die Argumente eines
Befunds enthalten erfüllte Instanzen, Gesamtzahl, Richtung und Grenzwert.

API 0.8 erhält zusätzlich `INVALID_FORMATTED_VALUE` für Verletzungen
gebundener nichttemporaler FORMAT-Layouts und Grenzen sowie
`DERIVED_VALUE_MISMATCH` bei einem gelieferten Wert, der von seiner
gebundenen Ableitung abweicht. Geprüfte Wertebereiche und Schlüssel
berücksichtigen formatierte Werte. Bestehende
Methodensignaturen und Diagnoseschlüssel sind kompatibel. Erschöpfende
Switches über `ValidationCode` müssen den zusätzlichen Code berücksichtigen.

Das optionale JVM-Artefakt `interlis-validation-mvstore` liefert
`MvStoreValidationStorage.open(Path, MvStoreOptions)`. Der Host stellt ein
vorhandenes Temp-Wurzelverzeichnis bereit und schliesst den Speicher nach dem
Lauf. Das Backend erzeugt darin ein privates Laufverzeichnis.
Cache und Schreibpuffer steuern die Speicherbewirtschaftung in MVStore.
`diskBytes()` meldet die aktuelle Dateilänge und `peakDiskBytes()` die
höchste durch einen erfolgreichen Schreibvorgang erreichte Dateilänge.
Der Validator übernimmt einen leeren Store exklusiv und schliesst alle
Schreibvorgänge vor Ausgabe des Berichts ab.
[H2 MVStore](https://h2database.github.io/html/mvstore.html)

### Laufzeitparameter und Hostfunktionen (P4.6)

Die zusätzliche Überladung von `ValidationPlanner.plan` nimmt immutable
`RuntimeBindings` entgegen. Schlüssel sind kanonische `SymbolRef`-Werte
des geprüften Snapshots. Eine Funktionsbindung trägt die gebundene Signatur,
Implementierungs-ID und Version. Ein neuer Parametersatz benötigt einen
neuen Plan. Der Host stellt vertrauenswürdige Java-Implementierungen bereit.

Fehlende Parameter ergeben fehlenden Laufzeitkontext. Für nicht registrierte
Funktionen weist die Planung fehlende Ausdrucksunterstützung aus. Eine
Providerexception oder ein unzulässiger Rückgabewert ergibt
`FunctionEvaluationException`. Abbruch und Ressourcenlimits behalten ihren
eigenen Fehlerzustand. Die neue Überladung und die Bindungstypen ergänzen
die SDK-API 0.8 additiv.

Datensatzvalidierung wählt virtuelle Sichten aus den angeforderten Modellroots. Die Transferpläne beschreiben weiterhin die
physisch gelieferten Objekte. Sichten werden aus den gebundenen Basen
ausgewertet. Befunde an Sichtbedingungen enthalten den Modellort der
Bedingung und den Datenort der zugrunde liegenden Lieferung.


### Validator und Datensatzlauf

`ValidationPlanner.plan(transferPlan, profile, bindings)` verwendet die
ursprüngliche Schemainstanz des Transferplans. Datensatz-Reader verwenden
dieselbe Instanz. `DatasetOptions.defaults()` prüft den gelieferten Bestand,
`DatasetScope.PARTIAL_DATASET` lässt Aussagen über fehlende Populationen offen.
Die öffentliche Auswahl und Deklaration einzelner Extents entfällt.
`ValidationReport.datasetScope()` gibt den vereinbarten Laufumfang an.


API 0.9 liefert die XTF-Reader und -Writer gemeinsam als
`guru.interlis:interlis-xtf` im Modul `guru.interlis.xtf`.
Die Java-Packages `guru.interlis.xtf23` und `guru.interlis.xtf24` bleiben erhalten.
Dokumentationsprojektion und Renderer kommen aus `interlis-projection`.

### Optionale Geometrieoperationen

`RuntimeBindings.withGeometry(engine)` bindet eine Host-Implementierung des
neutralen Vertrags `GeometryEngine` explizit. Der Vertrag verwendet gebundene
Geometriewerte, aufgelöste Modellparameter, Datenorte und Abbruchprüfungen.
Die vorhandenen lokalen Werteregelprüfungen benötigen keine Engine. Eine
Geometrieoperation ohne erforderliche Engine oder Parameter bleibt ungeprüft.

Ein lokales `GeometryEngine.checkValue` mit Ergebnis `INVALID` meldet
mindestens ein Finding synchron an den Sink desselben Aufrufs. Auch ein
Finding nach Ausschöpfen des Diagnosebeispiel-Limits zählt. Fehlt das
Finding, beendet der Validator die Sitzung mit einer `ValidationStreamException`.
Bei Datensatz-Flächenprüfungen steuert weiterhin `Source.reportLocalFindings()`
die Weitergabe lokaler Befunde.

Java-API 0.13 ergänzt die Record-Komponente
`DiagramNode.declaredTypeKind()`. Bestehende Konstruktoren bleiben verfügbar.
Record-Patterns müssen die zusätzliche Komponente berücksichtigen.
`DiagramDocument` bleibt bei 1.0. Das neue JSON-Feld ist optional.

Java-API 0.12 ergänzt `ValidationDiagnostic.geometryEvidence()` für räumlich
belegte Geometriebefunde. `ValidationDiagnostic.relatedData()` liefert
weiterhin den zweiten Datenort paarweiser Befunde.
Der Beleg enthält den Geometriecode, den Grund, die vollständigen Datenpfade
der Beteiligten und den XY-Punkt in Achsenreihenfolge und Einheiten des Modells.
Bei Constraints kann der Geometriecode vom Code der verletzten Regel abweichen.
Engines übergeben den Punkt über `GeometryEngine.Finding.witness()` und
weitere beteiligte Datenorte über `GeometryEngine.Finding.relatedLocations()`.
`GeometryEngine.Finding.relatedData()` liefert weiterhin den ersten dieser Orte.
Bei Flächenconstraints gibt `GeometryEngine.Source.reportLocalFindings()`
an, dass Befunde zu einzelnen Eingabegeometrien als Beleg benötigt werden.
Record-Patterns für `ValidationDiagnostic` und `GeometryEngine.Finding` müssen
den neuen Record-Formen folgen. Bei `Finding` ersetzt `relatedLocations`
die Record-Komponente `relatedData`, und `witness` kommt hinzu. Die bisherigen
Konstruktoren bleiben als Überladungen aufrufbar.

`GeometryEngine.Input.coordinateDomain()` liefert den gebundenen
Koordinatentyp für den Vergleich der Koordinatenkontexte einer AREA-Menge.
Java-API 0.12 ergänzt zwei Eingabewerte für die Overlap- und Transferprüfung.
`GeometryEngine.Input.overlapTrackQuantum()` liefert bei einer impliziten
Toleranz die exakte Rasterweite des dafür gebundenen Koordinatentyps.
Die Toleranz ist diese Rasterweite geteilt durch die Quadratwurzel von zwei.
`overlap()` liefert in diesem Fall weiterhin eine Dezimalnäherung für
bestehende Aufrufer. `GeometryEngine.Input.xtfAreaEncoding()` bezeichnet die
bekannte Übertragungsfassung eines nativen AREA-Werts. Sie stammt von der
additiven Methode `TransferReader.xtfEncoding()`. Record-Patterns für `Input`
nehmen die zusätzlichen Komponenten auf. Die bisherigen Input-Konstruktoren
bleiben aufrufbar.

Für JVM-Läufe kann der Host das optionale Artefakt
`guru.interlis:interlis-validation-jts` mit
`RuntimeBindings.empty().withGeometry(JtsGeometryEngine.standard())`
einbinden. Es verwendet LocationTech JTS 1.20.0. Die Module
`guru.interlis.validation` und `guru.interlis.transfer` benötigen JTS
nur, wenn der Host diese Implementierung auswählt.

Die Engine prüft Standardgeraden und Kreisbögen in kartesischer
XY-Projektion. Sie unterstützt analytische zweidimensionale Längen
und Flächen in den Koordinateneinheiten beziehungsweise deren Quadrat.
Die dritte Achse bleibt als Transferwert erhalten und unterliegt weiterhin
der Werteprüfung. Die Engine unterstützt keine 3D-Messungen,
geodätischen Messungen oder CRS-Transformationen. Nicht vergleichbare
Koordinatentypen bleiben in einer gemeinsamen AREA-Prüfung ungeprüft.
Für geometrisch gemeinsame Kanten prüft die Engine die XY-Endpunkte sowie bei Bögen
den Kreis und den durchlaufenen Abschnitt. Verschiedene Zwischenpunkte
können denselben Abschnitt beschreiben. Für native AREA-Werte mit bekannter
XTF-Fassung folgen der Vergleich aller Stützpunktordinaten, Bogenzwischenpunkte
und Radien sowie die Prüfung der Übertragungsrichtung gemäss der XTF-Fassung.
Die Engine verwendet einen gemeinsamen,
von der Objektreihenfolge unabhängigen Koordinatenursprung. Numerische
Grenzfälle werden aus den Dezimalwerten nachgerechnet. Ein nach dem
Nachrechnen offenes Prädikat wird als ungeprüfter Fall ausgewiesen.
Benutzerdefinierte Linienformen und der netzweite Vergleich von
LINEATTR-Werten sind ausserhalb dieses Profils.

Bei der Schlussprüfung einer AREA-Menge verarbeitet die Engine die
gelieferten Komponenten und die indizierten Flächenpaare. Sie prüft
weiterhin Cancellation und die numerische Beweisbarkeit.
Die JVM-Topologie ist vom lokalen WasmGC-Validator getrennt.
