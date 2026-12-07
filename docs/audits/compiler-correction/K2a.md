# K2a – Namensauflösung am Verwendungsort

Ausgang `0b9bdb25cd82b82ea536de867392b6d57b7383aa` auf
`codex/compiler-correction`, Produktbasis `9eca0c4218729e0ebf6970b605eaac4fddbde9f0`
und Audit-Tip `6c979afd3f384b89a8561785b9cd58c6c06d638f`.
Index und Arbeitsbaum waren beim Start sauber. Die auditierte Baseline ist
Vorfahr der Produktbasis. Der Vergleich Produktbasis zum Audit-Tip ergibt
33/21 Commits. Die Arbeitskopie des Audits wurde lesend verwendet. Massgeblich sind P2, A1 und die C9-Einzelentscheide
sowie C1 und C3 mit ihren Schlussberichten, Reviews und Originalproben.

## Entscheide

| ID | Entscheid und fachlicher Nachweis |
|---|---|
| C3-01 | **BEHOBEN.** Der Lookup prüft den Verwendungsort vor Wahl des lokalen oder geerbten Kandidaten. Beide Editionen binden im 13/47-Paar zuerst auf `Root.D/TEXT*47`, nach Verschieben der Domäne hinter den Attributtyp auf `Base.D/TEXT*13`. Frische und wiederverwendete Analyse ergeben jeweils dieselbe fachliche Bindung. Alias und Quellreferenz enthalten innerhalb jedes Snapshots die tatsächlich publizierte Domänen-ID. Der gehaltene Snapshot behält `Root.D/TEXT*47`. Explizites `Base.D` ergibt 13. Fehlendes `Missing`, unqualifiziertes spätes `D` ohne Anbieter sowie qualifiziertes spätes `Root.D` ergeben `SOURCE_ERRORS / ILI-SEM-0001` am geschriebenen Namen. Zwei offene Anbieter ergeben `ILI-SEM-0002` und genau ihre beiden IDs. Rollen und Referenzattribute binden an die vorher erklärte Klasse oder bleiben bei später Erklärung unaufgelöst. Die Klassenbasis bindet im positiven Fall dieselbe ID. Bei später Erklärung trägt die einzige Basisreferenz `InvalidTarget` mit `ILI-SEM-0004`. |
| C3-02 | **BEHOBEN.** `West.Inner` ist allein mit importiertem `Left` unaufgelöst, auch mit `UNQUALIFIED Left`. `Left.West.Inner` bindet explizit `TEXT*7`. Bei `IMPORTS West, Left` bindet `West.Inner` eindeutig die Modelldomäne mit `TEXT*19`. |
| C1-06 | **BEHOBEN.** Die zusätzliche Typnamensprüfung beim Aufbau von Modell und Topic entfällt. Für zwei lokale Klassen gibt es genau eine `SCOPE_TYPE_NAME_UNIQUE`-Diagnose an der zweiten Deklaration mit dem Namen der ersten als verwandter Stelle. Bei einer zusätzlichen Verwendung bleiben beide Kandidaten als Mehrdeutigkeit sichtbar. |
| C3-03 | **BEHOBEN** für lokale Attributpaare in Klasse, Struktur und Assoziation. Zwei Deklarationen desselben Namens sind auch mit `EXTENDED` ein lokaler Namenskonflikt. Beide IDs bleiben abfragbar und keine trägt eine lokale Override-Kante. Bestehende Tests belegen weiterhin einen echten Override auf dem Basismember. |
| R-C3-02 | **BEHOBEN** für die lokale falsche Kante im zurückgewiesenen Graphen. Bei Rolle und Attribut gleichen Namens bleibt `ROLE_ATTRIBUTE_CONFLICT` erhalten und `AttributeSymbol.overrides` ist leer. Die im Audit widerlegte Annahme einer Schemafreigabe bleibt **WIDERLEGT/ERLEDIGT**. |
| C3-05 | **BEHOBEN.** `DOMAIN_TYPE_CYCLE` enthält die geschlossene Folge der Deklarationsanker in Abhängigkeitsreihenfolge. Der gemischte Zweierzyklus enthält beide Namen und den ersten nochmals als Abschluss. Der 4’000er-Zyklus enthält alle 4’001 Positionen in der tatsächlichen Kantenreihenfolge und Quellrevision. Das Gate meldet weiter `SOURCE_ERRORS`. Der Klassen-, Struktur- und Topiczyklustest behält `ILI-SEM-0006`. |
| R-C3-03 | **WIDERLEGT/ERLEDIGT** als eigener Produktbefund. Der redaktionelle Reviewpunkt ist mit den vier 2.3-Originalblöcken in `C3/evidence/final/vorwaerts-23.log` geschlossen. Die Codekorrektur und beide Editionsnachweise stehen unter C3-01. |
| R-C9-01 | **WIDERLEGT/ERLEDIGT** als eigenständiger Produktdefekt in K2a. Der typisierte B6-Zwilling ergänzt die Closure-Kontrolle. Der spät überschattete Zweig ist unter C3-01 korrigiert. Die Freigabe eines produktiven Zielbestands mit eigenem Zeitnachweis bleibt gemäss P12 offen. |

Die übrigen P2-IDs betreffen die zugrunde liegende Vererbung und den
Deklarationsinhalt. C4.1-03, C4.1-04, C4.1-05, C4.1-06, C4.3-01,
C4.3-02, C4.3-03 für **geerbte** Slots, C4.3-04, C4.3-06,
C4.3-07 und R-C4.3-03 bleiben K2b zugeordnet. C3-04/R-C3-01 bleiben bei
öffentlichen Mitgliederabfragen und Completion (P9).

## Norm und Profil

- 2.3 §2.6.2 S. 32 und 2.4 §3.6.2 S. 40 setzen für benannte
  Attributdomänen bereits definierte Wertebereiche voraus. 2.3 §1.4.4 S. 14
  und 2.4 §2.4.4 S. 17 verlangen bekannte Klassenziele für Beziehungen
  und Referenzattribute. 2.3 §2.5.3 S. 30 und 2.4 §3.5.3 S. 37–38
  beschreiben die bereits definierte Klasse oder Struktur als Basis.
  Domänen-Abhängigkeitszyklen behalten ihre bestehende Prüfung und werden
  nach SEM-009 mit ihrem konkreten Pfad diagnostiziert.
- Die Importregeln in 2.3 §2.5.1 S. 28 und 2.4 §3.5.1 S. 34 sowie
  `DomainRef` in 2.3 §2.8 S. 37 und 2.4 §3.8 S. 47 stützen die
  Auswahl des geschriebenen Modellqualifikators. Die Namenskategorien und
  die Kollisionsregel in 2.3 §2.5.4 S. 30–31 und 2.4 §3.5.4 S. 38
  verlangen eine eindeutige Deklaration je lokaler Kategorie.
  Die Override-Regel für geerbte Attribute steht in 2.3 §2.6.1 S. 31 und
  2.4 §3.6.1 S. 38. Ein geerbtes Attribut ist ein anderer Fall als eine
  wiederholte lokale Deklaration.

| A1-ID | Editionsbezogene Auslegung und beobachtbare Alternative |
|---|---|
| C0-04, R-C0-01 | **OFFENE AUSLEGUNG.** 2.3 §§2.5.3–4 S. 29–31 und 2.4 §§3.5.3–4 S. 36–38 stützen die Kollision für `P.T.S EXTENDS P.S` ohne Topic-Vererbung. Die Gegenlesart erlaubt diese ausdrücklich qualifizierte Erweiterung. Das informative Glossar und die XSD-Regel in 2.4 §4.4.2 S. 114 sind dafür Indizien mit begrenztem Geltungsbereich. Im A/A2-Paar weist das Produkt `S` ab. Nach Umbenennung in `S2` gelingt die Bindung an `P.S`. ili2c akzeptiert beide. Entscheid 09 deckt nur die dort aufgeführten Überdeckungen. Original-ARP bleibt als Profilfall mit sieben Kollisionen von der B4/B4v/B5-Faktorwertung ausgeschlossen. |
| C3-06 | **OFFENE AUSLEGUNG.** Haupttext 2.3 §2.5.4 S. 30–31 und 2.4 §3.5.4 S. 38 übernimmt äussere Bestandteilnamen. Die informativen Anhänge K S. 186 bzw. M S. 229 beschreiben lokale Neudefinition. Strenge Übernahme weist gleichnamige Laufzeitparameter und Attribute ab. Im bestehenden Verhalten bindet `Tag == PARAMETER Tag` links das Attribut und rechts den Laufzeitparameter. |
| C3-07 | **OFFENE AUSLEGUNG.** Ein Kreis reiner Modellimporte kann zwei gebundene Modellkanten liefern. Ein allgemeines Verbot würde bereits die Rückkante abweisen. Das ausdrückliche Verbot in 2.3 §2.5.2 S. 29 und 2.4 §3.5.2 S. 35–36 betrifft Themenabhängigkeiten. |
| C3-08 | **BESTEHENDER PROFILENTSCHEID** 09. Prüfung über Klasse/Topic, gleichnamige Domäne/Assoziation und IlisMeta16. Das Thema und die Klasse `Building` haben getrennte Ziele. Die Basket-OID-Referenz in IlisMeta16 zeigt auf die Modelldomäne. Die gleichnamige Assoziation bleibt mit ihren eigenen Rollen im Schema. Die 2.3-Kontrolle und der Konflikt im selben Scope werden abgelehnt. |
| C3-09 | **BESTEHENDER PROFILENTSCHEID** für die Produktpriorität, allgemeine Normrangfolge **OFFENE AUSLEGUNG**. Ein sichtbarer Benutzerimport gewinnt weiterhin gegen ein unqualifiziertes Builtin. Priorität nach Reihenfolge würde bei `UNQUALIFIED INTERLIS` an erster Stelle `INTERLIS.UUIDOID` statt `Left.UUIDOID/TEXT*17` liefern. Die Normstellen zum Import schreiben diese Rangfolge nicht vor. |
| C4.1-10, C4.1-11 | **OFFENE AUSLEGUNG**, Topic-/Modellkategorien in K2b. Für das 2.3-Beispiel Kanton (§3.3.4.2 S. 82–85) unterscheiden sich Ablehnung der abstrakten Klasse im konkreten Topic und Freigabe des Originalbeispiels. Bei der modellweiten Klasse ohne `ABSTRACT` unterscheiden sich die Annahme im normalen Modell und das Markierungserfordernis aus der Referenz. |
| C4.3-11, R-C4.3-04, R-C4.3-05 | **OFFENE AUSLEGUNG**, K2b. Bei `ABSTRACT, FINAL` unterscheidet sich Annahme des kinderlosen Kopfs von dessen Ablehnung. Ein konkretes Kind bleibt wegen FINAL unzulässig. Der Klassenabsatz zur konkurrierenden Spezialisierung entscheidet die analoge Struktur- bzw. Assoziationsdefinition nicht ausdrücklich. Dessen Übertragung würde das konkurrierende Strukturpaar ablehnen. |

Die SHA-256 der Original-PDFs sind
`8ab1c6b5815aa31f424389d7ffd7af95fe0480d95e24ed926366e8db75afbc52` (2.3)
und `a8fa2679615ed4bd6939055f3adfd799e0e101afdf7c4cdea9ba85d177e75069` (2.4).
Die geprüfte Referenz ist ili2c 5.6.8 mit SHA-256
`db7ae9eaef3dda2d6b6a2dcbb33144d58f8cfd5989beee8fe1e55d8f1b0b9f42`.
PDF-, Text- und JAR-Hashes stehen in `build/k2a/inputs.sha256`.

## Umsetzung und Vertragsversionen

Ein Kandidatenlookup verwendet den vorhandenen Deklarationsindex und die
gebundenen Importziele der Closure. Er filtert nach Zielart, Modellidentität
und, für Verwendungen mit Deklarationsvorgeschichte, nach dem geschriebenen
Quellanker. Importierte Modelle werden über ihre gebundene Modellidentität
ausgewählt. Vererbte Topic-Mitglieder laufen durch dieselbe Filterung.
Der frühere doppelte lokale Suchlauf und die parallele Ersatzsuche für
Rollenziele entfallen. Explizites `EXTENDS` kann nach einem erfolglosen
gefilterten Lookup eine rekonstruierbare spätere Basis im abgelehnten
Teilgraphen erhalten, damit der vorhandene Vererbungszyklusnachweis
erhalten bleibt. Die geprüfte Basisreferenz trägt dabei die
Sichtbarkeitsdiagnose. Das Gate bleibt die Freigabegrenze.

Die Java-SDK-Version **0.17** und der Diagnosekatalog
**interlis-diagnostics/v4** gelten weiter. Der Fix erfüllt die vorhandenen
Abfrage-, Sichtbarkeits- und Mehrdeutigkeitsverträge. Die Diagnosen verwenden
bestehende Codes, Argumenttypen und `RelatedLocation`. Der spezifische
Regelwert für die Vorwärtsbasis und die verwandten Stellen für Zyklen
präzisieren Quellfehler innerhalb dieses Vertrags. Für lokale Klassenduplikate
bleibt die bereits vorhandene kanonische Kollisionsmeldung bestehen.
Die Normprofile folgen den beschriebenen Entscheiden.

## Ausgeführte Prüfung

Temurin 25.0.3+9 und der Gradle-Wrapper verwendeten das vorbereitete
Gradle-Home. `build/k2a/gradle.sh` setzt `JAVA_HOME`,
`GRADLE_USER_HOME=$PWD/build/compiler-correction-inputs/gradle-home` und
`TMPDIR=$PWD/build/k2a/tmp/`. Der Wrapperaufruf lautet
`./gradlew --offline --console=plain --project-cache-dir "$PWD/build/k2a/project-cache" "-Djava.io.tmpdir=$TMPDIR" …`.

```sh
sh build/k2a/gradle.sh :interlis-compiler-cli:installDist
sh build/k2a/gradle.sh :interlis-compiler:test --tests '*NameVisibilityContractTest'
sh build/k2a/gradle.sh :interlis-compiler:test :interlis-model:test \
  :interlis-workspace:test :interlis-repository:test :interlis-compiler-cli:test \
  :interlis-lsp:test :interlis-compiler-cli:installDist
```

- Der Vorgängerbuild endete mit Exit **0**. Die separat gesicherte
  Distribution steht unter `build/k2a/baseline/`. Die Dateihashes
  beider Installationen stehen in `build/k2a/{baseline,candidate}.sha256`.
- Die gezielte Sollprüfung am Vorgänger endete mit Exit **1**, sechs
  fachlichen Fehlschlägen und null Skips. Das SDK publizierte die falsche
  lokale Domänen-ID, akzeptierte zu späte bzw. falsch qualifizierte Bezüge
  und erreichte die noch nicht sichtbaren Kandidaten. `red.xml` und
  `red.log` erfassen den Lauf vor den Produktänderungen.
- Der erste Compilerlauf mit Korrektur hatte 946 Erfolge und einen
  Fehlschlag. Die Fixture des Objektsatztests stellte die referenzierte
  Klasse B hinter das Referenzattribut. Die Deklaration B steht nun vor
  der Referenz und die bestehenden Assertions zu Pfadtyp und
  Zuweisungsrelation bleiben bestehen. Der rohe Fehlschlag ist in
  `compiler-first-association.xml` erhalten. Ein nachfolgender
  Kompilierfehler im Testcode wegen eines fehlenden Java-Imports ist mit
  `modules.log` dokumentiert. Der gültige Abschlusslauf steht in
  `modules-2.log` und liefert Exit **0**.

| JVM-Modul | Ausgeführt | Fehlschläge / Fehler / Skips |
|---|---:|---:|
| Compiler | 951 | 0 / 0 / 0 |
| Modell | 26 | 0 / 0 / 0 |
| Workspace | 32 | 0 / 0 / 0 |
| Repository | 126 | 0 / 0 / 0 |
| Compiler-CLI | 167 | 0 / 0 / 0 |
| LSP | 101 | 0 / 0 / 0 |
| Gesamt | 1’403 | 0 / 0 / 0 |

Beim archivierten C3-Satz extrahiert `sh build/k2a/c3.sh` die Originalmodelle
unter `build/`. Die lokale Kopie der SDK-Leseprobe lässt das in der ZIP
fehlende Metadatenfeld weg. Beide JVM-Prozesse endeten mit Exit **0** und je
48 Fällen. Die korrigierte Auswertung `python3 -B build/k2a/c3-compare.py`
liest diese unveränderten Ausgaben und endet mit Exit **0**. Die Rohdaten
`c3-baseline.log` und `c3-candidate.log` zeigen in beiden Editionen den
Wechsel von `Root.Mark/TEXT*33` zu `Left.Mark/TEXT*11` bei spätem lokalen
`Mark`. Vorher erklärte lokale Domäne, explizite Anbieterqualifikation,
Namenskategorien, echte Überschreibung und die bekannten positiven
A1-Kontrollen liefern die erwarteten Ziele. Die vier Originalvarianten
mit zu früh verwendeten Zielen wechseln von Annahme zu Quellfehlern.

`python3 -B build/k2a/arp.py` endete mit Exit **0**. Die gepinnte
Originalwurzel `SO_ARP_SEin_Konfiguration_20250115.ili` hat SHA-256
`ca064853cfb332295094b4c110fd33ed0cd7182a299e7f1d7f995c453fff702c`.
Beide Produktstände ergeben CLI-Exit **1** mit denselben sieben
`SCOPE_OUTER_TYPE_NAME`-Diagnosen. ili2c ergibt Exit **0**. Der Aufruf
verwendete eigene Kopien der vorhandenen ARP-Caches.

`sh build/k2a/profiles.sh` endete mit Exit **0** für vier SDK-Proben.
Auch mit `UNQUALIFIED INTERLIS` an erster Stelle bindet in beiden Editionen
`Left.UUIDOID/TEXT*17`. Die Variante mit beiden Modellen in derselben Datei
publiziert ebenso die beiden Importkanten des reinen Modellzyklus.

## B2/B6-Leistungsnachweis

`python3 -B build/k2a/guard.py` endete mit Exit **0**
(`guard-final.log`). B2, B6 und der typisierte B6-Zwilling liefern im
öffentlichen SDK-Graphen und im ili2c-Metamodell für beide Editionen
`Root@1`, `Branch@1`, `Leaf@1` und `Base@1`. Die Kanten sind
`Root → Branch`, `Root → Leaf`, `Branch → Base` und `Leaf → Base`.
Das weitere Modell in der Branch-Datei und die 110 B6-Nachbarn liegen
ausserhalb der Closure. In den zwölf instrumentierten Prozessen beider
Stände, Editionen und drei Fälle ergeben sich jeweils vier Dokumentparses,
ein Repository-Closurelauf und sechs innere Resolver-Prepare-Aufrufe.
Die Zahl der lexikalischen Modellscans beträgt drei in B2 und 113
in beiden B6-Varianten. Alle zwölf Prozesse endeten mit Exit **0**.

Der typisierte Zwilling publiziert in beiden Ständen und Editionen
`Base.T.C.a → Base.D/TEXT*5`. Im C9-Zweig mit später lokaler Domäne
liefert der Vorgänger `Branch.T.C.a → Branch.D/TEXT*47`, der Kandidat
`Branch.T.C.a → Base.D/TEXT*5`. Die CLI und ili2c liefern jeweils
Exit **0**. Der IMD16-Export bestätigt `Base.D/MaxLength=5`. Die
qualifizierte Variante ergibt diese Bindung in beiden Ständen. Der
unbekannte Name ergibt beidseits Prozess-Exit **1**. Die Produkt-CLI
meldet genau `ILI-SEM-0001` und das SDK `Rejected / SOURCE_ERRORS`.
Der SDK-Treiber vergleicht die Alias-ID mit derjenigen der über
qualifizierten Namen gefundenen Domäne.

```sh
sh build/k2a/timing.sh
```

Der Guard verwendet Temurin 25.0.3+9, identische Modellbytes je Fall,
separate frische JVMs und den vorhandenen Benchmark. Der lokale Treiber
rotiert die drei Launcher und misst mit Darwin-`wait4`. Je Launcher,
Fall und Edition gibt es drei Vorläufe und zehn Messungen. Der typisierte
Zwilling ersetzt allein die Base-Datei durch den Inhalt aus der
C9-Probe. Die verglichene Arbeit ist in jeder Reihe fachlich gleichwertig.
Für die spät überschattete Fehlervariante wird wegen des unterschiedlichen
Typs kein Laufzeitfaktor angesetzt.

Beide Reihen und die Auswertung endeten mit Exit **0**. Von 180 Messungen
und 54 Vorläufen hatten alle Exit **0**, gültige RSS-Werte und null
HTTP-Anfragen. Die CPU-Leerlaufmessung der vorherigen 60 Sekunden ergab
60,480 % für 2.3 und 56,757 % für 2.4. Beide Reihen sind informativ.
Die Zellen enthalten Wall-Median [Min, Max, p90] und CPU-Median in
Sekunden, gefolgt von Peak-RSS in MiB.

| Edition | Fall | Vorgänger | Kandidat | ili2c | Kandidat/Vorgänger | Kandidat/ili2c |
|---|---|---:|---:|---:|---:|---:|
| 2.3 | B2 | 0.320 [0.304, 0.333, 0.330] · 0.659 · 112.0 | 0.322 [0.302, 0.394, 0.359] · 0.648 · 112.2 | 0.128 [0.117, 0.150, 0.131] · 0.243 · 57.5 | 1.008 | 2.521 |
| 2.3 | B6 | 0.428 [0.401, 0.452, 0.443] · 1.094 · 139.5 | 0.416 [0.386, 0.434, 0.429] · 1.014 · 135.2 | 0.963 [0.857, 1.103, 0.993] · 2.377 · 216.0 | 0.973 | 0.432 |
| 2.3 | B6typed | 0.459 [0.447, 0.549, 0.489] · 1.143 · 139.7 | 0.467 [0.425, 0.506, 0.484] · 1.177 · 139.9 | 0.991 [0.945, 1.046, 1.022] · 2.438 · 203.0 | 1.017 | 0.471 |
| 2.4 | B2 | 0.316 [0.295, 0.322, 0.319] · 0.642 · 112.2 | 0.318 [0.303, 0.326, 0.325] · 0.650 · 112.6 | 0.129 [0.121, 0.139, 0.133] · 0.243 · 57.4 | 1.008 | 2.468 |
| 2.4 | B6 | 0.426 [0.378, 0.544, 0.450] · 1.049 · 138.1 | 0.430 [0.391, 0.461, 0.460] · 1.114 · 137.7 | 0.970 [0.939, 0.989, 0.987] · 2.355 · 207.2 | 1.011 | 0.444 |
| 2.4 | B6typed | 0.459 [0.415, 0.483, 0.463] · 1.167 · 137.8 | 0.464 [0.409, 0.485, 0.481] · 1.171 · 136.7 | 0.994 [0.951, 1.027, 1.009] · 2.443 · 217.3 | 1.010 | 0.467 |

Die Wall-Medianfaktoren gegen den Paketvorgänger liegen zwischen 0,973
und 1,017. Die Spitze des RSS der Kandidatenprozesse liegt zwischen
4,3 MiB unter und 0,4 MiB über dem Vorgänger. Rohdaten und Eingabe-Hashes
stehen in `build/k2a/runs-{2.3,2.4}/runs.jsonl` und
`build/k2a/timing-summary.log`. Der CPU-Median in B6/2.4 lag im ersten
Lauf 65 ms über dem Vorgänger. B6/2.3 lag 80 ms darunter. Die
Parse- und Resolverzahlen waren in beiden Editionen identisch.

```sh
K2A_ORDER_OFFSET=2 K0_RUN_SUFFIX=-b6-repeat python3 -B build/k2a/measure.py 2.4 B6
python3 -B build/k2a/repeat-summary.py
```

Beide Befehle endeten mit Exit **0**. Die Wiederholung bestätigt 114
bytegleiche Eingaben, dreimal drei Vorläufe und 30 Messungen mit rotierter
Startreihenfolge. Alle Prozesse endeten erfolgreich ohne HTTP-Anfragen.
Der vorangegangene CPU-Leerlauf betrug 59,457 %. Der Wall-Median lag bei
0,401 s für den Vorgänger und 0,402 s für den Kandidaten (Faktor 1,003).
Der CPU-Median lag bei 0,953 s bzw. 0,993 s, der Peak-RSS bei 135,9 bzw.
136,4 MiB. ili2c lag bei 0,897 s Wall, 2,214 s CPU und 207,9 MiB. Die
Rohwerte stehen in `build/k2a/runs-2.4-b6-repeat/runs.jsonl`, Min, Max
und p90 in `build/k2a/repeat-summary.log`.

Die Kontrolle mit demselben Vorgänger in beiden Messrollen verwendet
`K2A_ORDER_OFFSET=2 K0_RUN_SUFFIX=-b6-aa K2A_CURRENT=build/k2a/baseline/bin/interlis-compiler python3 -B build/k2a/measure.py 2.4 B6`.
Messung und `python3 -B build/k2a/aa-summary.py` endeten mit Exit **0**.
Bei 72,528 % Leerlauf und 30 Messungen plus neun Vorläufen mit null HTTP
beträgt der Wall-Median 0,389 s bzw. 0,388 s und der CPU-Median
0,952 s bzw. 0,980 s. Der Peak-RSS beträgt 136,6 bzw. 134,5 MiB.
Die CPU-Differenz von 28 ms bei identischem Launcher zeigt die
Streuung dieser Reihen. Der CPU-Anstieg im 2.4-Paar bleibt deshalb
ein offener Messbefund. Die gepaarten Wall-Zeiten, Peak-RSS und die
identischen Zähler liefern keinen belastbaren Hinweis auf zusätzliche
Parse- oder Resolverarbeit. Rohbelege stehen in
`build/k2a/runs-2.4-b6-aa/runs.jsonl` und `build/k2a/aa-summary.log`.

## Reviewverifikation

Das unabhängige Review des Kandidaten
`c5988a41f683175b6219687e3e0338f422a770b9` endete mit **PASS**.
Die Originalausgabe ist in den Runnerdaten unter
`compiler-correction/logs/K2a-review-4b6501cc1b/{result.md,stdout.log}` im
Git-Worktree-Metadatenverzeichnis erhalten. Beim Beginn der Verifikation
waren Index und Arbeitsbaum sauber. Normen, Referenz-JAR und beide
Distributionen stimmen mit den erfassten SHA-256 überein. Die CLI bestätigt
die Vertragsversionen 0.17 und `interlis-diagnostics/v4`. Ihre Build-Metadaten
stammen aus der Installation vor dem Kandidatencommit und nennen den
damaligen HEAD `0b9bdb25`.

| Reviewbefund | Verifikation |
|---|---|
| C3-01, C3-02 | `NameResolver.visibleAt` filtert bei den betroffenen Bindungen vor der Kandidatenwahl. Mehrteilige externe Namen verwenden die gebundene Modellidentität. Die erneute Auswertung der C3-Rohdaten bestätigt in beiden Editionen `Root.Mark/33 → Left.Mark/11`, die drei Qualifikationsfälle und die vier Vorwärtsfälle. Die acht nativen Sichtbarkeitstests prüfen zusätzlich 13/47, die SDK-Ziel-ID, die effektive Länge, die Quellrevision, frische und wiederverwendete Analyse sowie die getrennten Diagnosen für fehlende und mehrdeutige Ziele. |
| C1-06 | `validateTypeNamespaces` verwendet den bestehenden `TYPE_KINDS`-Umfang und übernimmt nach Entfernen der Modell- und Topic-Doppelprüfungen die Typkollisionen je Owner. Der native Test prüft genau eine Meldung an der zweiten Klassendeklaration und den Namensanker der ersten. |
| C3-03, R-C3-02 | `collectEffective` prüft die Owner vor dem Override. Die nativen Klassen-, Struktur- und Assoziationsfälle prüfen die fehlende lokale Override-Kante. Die C3-Gegenprobe `override-real` bestätigt den gültigen Basisoverride. |
| C3-05 | `TypeBindings` sammelt die aktiven Domänen in Traversalreihenfolge. Die nativen Tests prüfen die geschlossenen Pfade und Quellrevisionen. Die zusätzliche SDK-Probe bestätigt beim tiefen Zyklus `SOURCE_ERRORS` und alle 4’001 Namensanker in Kantenreihenfolge. Der Vorgänger liefert bei demselben Testbudget `SOURCE_ERRORS` ohne verwandte Stellen. |
| R-C3-03, R-C9-01 | Die vier 2.3-Originalblöcke in `vorwaerts-23.log` schliessen den redaktionellen Einwand. `guard-final.log` und die IMD16-Prüfung bestätigen in beiden Editionen `Base.D/TEXT*5` im korrigierten C9-Zweig. B2, B6 und der typisierte Zwilling behalten Graph, Parse- und Resolverzahlen. Die produktive Zeitabnahme bleibt offen. |
| A1 | Die archivierten ARP-JSON-Ausgaben stimmen überein und enthalten sieben `SCOPE_OUTER_TYPE_NAME`. `profiles-sdk.log` belegt die Bindung an `Left.UUIDOID/TEXT*17` und beide Importkanten des Ein-Datei-Zyklus in beiden Editionen. Die C3- und nativen Profilkontrollen stützen die oben erfassten A1-Entscheide. |

1. **Überholte C3-Exits.** `c3.exit=1` gehört zum fehlenden `expect`-Feld,
   `c3-final.exit=1` zur früheren Inline-Assertion. Beide sind historische
   Fehlläufe. Massgeblich sind die vollständigen `c3-{baseline,candidate}.log`
   und `c3-compare.exit=0`. `python3 -B build/k2a/c3-compare.py` bestätigte
   erneut je 24 Fälle pro Edition und Distribution mit Exit **0**.
2. **Budget des tiefen Zyklus.** Beide Stände liefern für dasselbe Modell mit
   4’000 Domänen beim Standardbudget von 10 Mio. Arbeitseinheiten
   `Cancelled / RESOURCE_LIMIT`. `mandatoryDomain` traversiert beim Aufbau
   der Domänenköpfe in beiden Ständen die Basiskette für jede Domäne und hat
   für diesen Zyklus quadratischen Aufwand. Der explizite Testwert von
   25 Mio. Arbeitseinheiten ermöglicht die Prüfung des Diagnosepfads.
3. **Diagnoseformatierung.** Die SDK-Probe prüft mit echten Diagnosen die
   vollständigen DE- und EN-Texte für `BASE_BEFORE_DECLARATION`,
   `SCOPE_ATTRIBUTE_NAME_UNIQUE`, die drei vorhandenen Typnamensregeln und
   den verwandten Zyklusanker. Die bestehenden Katalogcodes und
   Argumentformen bleiben gültig.
4. **Lokales Attributduplikat in einer Basisklasse.** Die SDK-Probe mit
   `Base.a`, `Base.a (EXTENDED)` und `Derived EXTENDS Base` ergibt in 2.3
   und 2.4 genau eine `SCOPE_ATTRIBUTE_NAME_UNIQUE`-Meldung mit dem ersten
   Namen als verwandter Stelle. Beide Attributsymbole haben leere
   Override-Kanten. `Derived` erbt den ersten Slot. Beim erneuten Besuch
   derselben Deklaration dedupliziert `DiagnosticCollector` über die ID aus
   Code, Phase, Primärbereich, Message-Key und Argumenten.

Die SDK-Gegenproben liefen mit Temurin 25.0.3+9 gegen die geprüften JARs.

```sh
"$JAVA_HOME/bin/javac" -cp 'build/k2a/baseline/lib/*' \
  -d build/k2a/verify/classes build/k2a/verify/ReviewProbe.java
"$JAVA_HOME/bin/java" -cp 'build/k2a/verify/classes:build/k2a/baseline/lib/*' \
  ReviewProbe baseline
"$JAVA_HOME/bin/java" \
  -cp 'build/k2a/verify/classes:interlis-compiler-cli/build/install/interlis-compiler/lib/*' \
  ReviewProbe candidate
```

Kompilierung und beide JVM-Prozesse endeten mit Exit **0**. Die unveränderten
nativen XML-Berichte bestätigen 1’403 ausgeführte JVM-Tests ohne Fehler,
Fehlschläge oder Skips. Der frühere Rotlauf führte sechs Fälle aus, die alle
fachlich fehlschlugen. Die damalige Fixture-Diagnose für `REFERENCE TO B`
und der Diff bestätigen, dass die Umstellung allein die Deklarationsfolge
korrigiert. Die erneute Auswertung von `summarize.py`, `repeat-summary.py`
und `aa-summary.py` stimmt mit den archivierten Messtabellen überein.

Der geprüfte Kandidat erfüllt die K2a-Paketpflichten. Die Verifikation
ergänzt nur diesen Bericht und lokale Belege unter `build/k2a/verify/`.

## Offene Nachweise

Die formale Leistungsmessung unter mindestens 85 % Leerlauf und das
CLI-Gesamtziel bleiben offen. B2 liegt in den informativen Reihen bei
2,521× bzw. 2,468× ili2c. Beide B6-Varianten liegen unter 1,10×.
Die ausgewiesenen A1-Auslegungen bleiben fachlich offen. Die breiten
Konformitäts- und portablen Läufe sind Integrationsnachweise.
Der externe Runner übernimmt den dokumentierten Abnahmeentscheid.

`git diff --check` und `git diff --cached --check` endeten mit Exit **0**.
Die Distributionen wurden nach den Messungen per SHA-256 gegen die
gesicherten Dateilisten geprüft. Die nativen XML-Berichte des
Abschlusslaufs liegen zusätzlich unter `build/k2a/junit.tar.gz`.

ACCEPT

## Runner-Abnahme

Unabhängig geprüft: `c5988a41f683175b6219687e3e0338f422a770b9`. OpenCode: PASS. Angeforderte Modelle erfolgreicher CLI-Aufrufe: gpt-6.2-sol (xhigh), deepseek/deepseek-flash (Provider-Standard), gpt-6.2-sol (high)
