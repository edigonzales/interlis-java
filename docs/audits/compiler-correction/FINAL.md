# INTERLIS-Java – Freigabeentscheid K0 bis K14

**Keine allgemeine Produkt- oder Leistungsfreigabe.** Die entscheidenden fachlichen Regressionen sind auf der JVM für INTERLIS 2.3 und 2.4 geprüft. Die Voll-CLI braucht in vier vergleichbaren Szenarien beider Editionen 2,13–2,77× so lange wie ili2c. Das Ziel beträgt höchstens 1,10× je Szenario. Ein produktiver Gesamtbestand mit den vorgesehenen Verbraucherabfragen, ein echter Chromium-Worker und ein bedienbares Desktopfenster haben weiterhin keinen positiven Endnachweis.

**Stand des Entscheids.** Auditprodukt `42f09b1bb8aa81f9c0ab72a657a07c46960a4e70`, Auditbelege `6c979afd3f384b89a8561785b9cd58c6c06d638f`, Produktbasis `9eca0c4218729e0ebf6970b605eaac4fddbde9f0`, Produkt-End-SHA `b18f3ea10daf69b1cc7d4c6abb7535249806f07d`. K14 ergänzt Tests, externe Suiteauswertung und Vertragsdokumentation. Das unabhängige Endreview des K14-Kandidaten `d2a467f55eb9b6b5a734f7cc8c6ea487f9bfed8d` lautet `PASS`. Die Verifikation schliesst K14 mit `ACCEPT` ab. Die folgenden GO-Entscheide gelten für den jeweils nachgewiesenen Einsatzumfang. [Endreview und Gegenproben](K14.md#unabhängiges-endreview-und-verifikation)

## Einsatzprofile

| Einsatzprofil | Entscheid und nachgewiesene Grenze |
|---|---|
| JVM-CLI 2.3/2.4 | **GO für die geprüften fachlichen Aufträge, NO-GO für allgemeine Ablösung von ili2c.** Typisierte Closure, Quellablehnung, Deadline und interne Fehler bleiben unterscheidbar. Original-ARP liefert bei sieben Überdeckungen einen anderen Ausgang. Auch auf erfolgreichen Eingaben wird das Zeitziel überschritten. |
| JVM-SDK und Schema | **GO im veröffentlichten Sprachprofil.** Auswahl, Quellrevision, effektive Typen, Reihenfolge, OID-Regeln, übersetzte Namen und der Frisch-/Wiederverwendungsvergleich sind geprüft. Die unten ausgewiesenen Auslegungen begrenzen die Norm- und Interoperabilitätszusage. |
| Resolver und Lock | **GO für geprüfte lokale und indizierte Auflösung, Pin, Offline und Replay.** Effektive Grenze 14 bei Priorität, 91 beim Pin der tieferen Quelle, passende Lockbytes. Unvereinbare Editionen im gemeinsamen indizierten Abruf werden abgelehnt. Für eine atomare Sicht auf gleichzeitig in-place überschriebene Dateien fehlt eine Hostgarantie. B6 allein begründet keine betriebliche Laufzeitzusage. |
| JVM-LSP | **GO für den geprüften stdio- und Revisionsvertrag.** 107 LSP-Tests und der gepackte Prozess belegen u. a. Initialisierung, kontrollierte Beendigung und Veröffentlichung nur für den aktuellen Stand. Die echte Desktopinteraktion bleibt gesondert offen. |
| Portable Backends | **GO für die geprüften generierten Laufzeiten unter Node.** TeaVM-JS und WasmGC je 9/9, einschliesslich Ressourcenabbruch und anschliessender Verwendung. GraalVM Web Image 1/1 mit Unicode und unterscheidbarem Quellfehler. Das ist ein Integrationsnachweis im Umfang der jeweiligen Smokes. |
| Browser und Desktop-GUI | **NO-GO für interaktive Freigabe.** Browserclient unter Node 21/21, Manifest mit echtem Wasm und Desktop-Image gültig. Chromium scheitert am Mach-Port (1100), Swing vor dem EDT (134). Realer Abbruch/Wiederanlauf im Worker sowie Dateidrop und Cancel am Fenster bleiben offen. |
| Betroffene FULL-Transferpfade | **GO für die geprüften 2.3-/2.4-Fälle.** Codec und Validator erhalten getrennte Zuständigkeiten. OID-Regel am Vorkommenstopic, transferlokale NOOID-Identitäten, kanonische Original-QNames in 2.4, Joinzeilen und Vertex-Toleranz sind bis zum Verbraucher geprüft. Eine allgemeine ANYOID-Attributcodierung, sprachunabhängige Enum-Lexeme sowie zusätzlicher Exportumfang sind dadurch nicht entschieden. |
| Produktiver Zielbestand | **NO-GO.** Für die unveränderten zwei Einzelmodelle sind Schemawerte und isolierte Messungen vorhanden. Ein benannter Betriebsbestand mit vollständiger Closure, fachlichen Sollabfragen und vergleichbarem Zeit-/Speicherbedarf fehlt. |

## Einzelentscheide und Produktstand

Die ursprünglichen 240 Kennungen sind einmalig auf 167 Befund- und 73 Review-IDs verteilt. Die 125 behobenen oder bereits behobenen Befund-IDs umfassen auch Dokumentation, Testbelege und Vereinfachungen. Innerhalb der Gruppe P entfallen auf die 109 ursprünglichen Befund-IDs 107 behobene, eine bereits behobene und die offene Zeitabnahme C8-01. Die 45 P-Reviewkennungen bewerten dieselben Arbeitsgegenstände. Eine Addition der Review-IDs zu einer Produktfehlerzahl wäre fachlich falsch. [Vollständige Zuordnung mit Einzelbelegen](K14.md#register-der-240-ursprünglichen-entscheide)

| Endentscheid | Befund-IDs | Review-IDs |
|---|---:|---:|
| BEHOBEN | 122 | 42 |
| BEREITS BEHOBEN | 3 | 2 |
| BESTEHENDER PROFILENTSCHEID | 9 | 4 |
| WIDERLEGT/ERLEDIGT | 2 | 14 |
| OFFENE AUSLEGUNG | 28 | 10 |
| NICHT NACHGEWIESEN | 3 | 1 |
| BLOCKIERT | 0 | 0 |
| **Gesamt** | **167** | **73** |

Alle zwölf Dokumentationskennungen haben einen belegten Endentscheid. Die neun B-Kennungen bleiben erledigt oder widerlegt. Separat ergaben sich in K14 drei veraltete Verbraucher-Testmodelle (K14-N1) und drei bisher nicht eingeordnete Codeberg-Erwartungen (K14-N2). Die reparierten Modelle sind mit beiden Compilern gültig. Die externen Ausnahmen sind auf die drei konkreten Test-IDs, Quellablehnung und Fehlerregel begrenzt. [K14-Gegenproben und Normgrundlage](K14.md#zwei-zusätzliche-integrationsbefunde)

**Abgenommene Paketstände.** Die Kürzel bis K13b bezeichnen die Abschlusscommits. Für K14 steht der unabhängig geprüfte Kandidat in der Tabelle. Der externe Runner führt den K14-Abschlusscommit und den Paketstatus. [Paketstatus](STATUS.md)

| Pakete | Abschlussstände |
|---|---|
| Basis, Syntax und Bindung | [K0](K0.md) `c83cfbad`, [K1a](K1a.md) `7d30a29a`, [K1b](K1b.md) `0b9bdb25`, [K2a](K2a.md) `6ea01ecd`, [K2b](K2b.md) `0fd52118`, [K3](K3.md) `ee0f8862` |
| Typen, Assoziationen und Identität | [K4a](K4a.md) `d5a83931`, [K4b](K4b.md) `e2212009`, [K4c](K4c.md) `ea4a5332`, [K5](K5.md) `ed7c7d09`, [K6](K6.md) `0f4719f3` |
| Sichten, Geometrie, Übersetzung, SDK und Hosts | [K7](K7.md) `430b3749`, [K8](K8.md) `7e1cb237`, [K9](K9.md) `a07d66e6`, [K10](K10.md) `9960f9d9`, [K11](K11.md) `3eaa78af` |
| Vereinfachungen und Performance | [K12a](K12a.md) `6f3789a5`, [K12b](K12b.md) `5f295703`, [K12c](K12c.md) `b53759b1`, [K13a](K13a.md) `6a0778fe`, [K13b](K13b.md) `b18f3ea1` |
| Abschlussprüfung | [K14](K14.md) `d2a467f5` |

Die Korrektur baut auf allen 33 zwischenzeitlichen main-Commits auf. Bestehende Deklarations- und Modellindizes liefern die Selektion. Der LSP übernimmt zur Revision passende Syntax. Im kalten Editorlauf sinkt die Zahl der Vollparses pro Edition von vier auf zwei. Graphaufbau und Cachebelegleser sparen Kopien bzw. wiederholten Parseraufbau. Bei IlisMeta16 sinkt die Hauptthread-Allokation des ersten Compile von 29 705 152 auf 28 454 376 Byte bei gleichen 476 Symbolen, 465 qualifizierten Namen, 195 Typen und 282 Referenzen. Die lokale Repository-Quelle liefert Text und Byteherkunft aus denselben gelesenen Bytes. Die Kette führt keine Produktionsabhängigkeit ein. [K12a](K12a.md) · [K12b](K12b.md) · [K12c](K12c.md) · [K13b](K13b.md)

Produkt `0.2.0-SNAPSHOT`. Die Änderungen öffentlicher Verträge führten das SDK von 0.16 über 0.17 (K1b), 0.18 (K4b), 0.19 (K6), 0.20 (K7), 0.21 (K10) auf 0.22 (K11). CLI-Protokoll 3.1, Diagnosen v4, Formatter 2.0, Diagramm 1.0, Browser-Manifest 4.0, Resolution-Lock v2. K14 präzisiert die Dokumentation bestehender Typen und Regeln. Das erfordert keine weitere Versionsänderung. [Installierte CLI](../../../build/k14/version.json) · [Freigabevertrag](../../development/release.md)

## Prüfungen

`check packageTest` endet mit Exit 0. Die 18 Modulberichte umfassen 2 322 JUnit-Fälle, davon 296 Validator, 146 XTF, 43 Transfer, 98 JTS und 20 MVStore. Es gab null Fehler und null Skips. Dazu kommen sechs Paketprozessmethoden und ein Image-Test. Codeberg prüfte 593 Aufträge mit 601 verschiedenen bytegeprüften Eingabepfaden. Ergebnis 571 PASS, 22 begründete XFAIL, null FAIL/ERROR/XPASS. swisstopo führte alle 223 Originalmethoden aus, 222 sind grün, RSU_T16a ist die bekannte Abweichung. Die 24 zugehörigen Adaptertests bestanden. [Befehle, Exits und Editionsaufteilung](K14.md#konformität-build-und-wiederholung)

Beide Editionen binden im typisierten C9-Diamanten die Domäne Base.D mit Länge 5. Alle sechs Quellenreihenfolgen je Edition liefern identische Vererbung und effektive Slots. Der frühere Workspace-Absturz liefert heute einen Quellfehler mit Revision und Bereich. Die ursprünglichen JUnit-Gegenproben für Rollen und Sammlungen bestehen am Endstand (4/4 und 8/8). Die Endläufe prüfen zudem Rolle gegen Attribut, LIST/BAG mit geerbter Kardinalität, NOOID/ANYOID, echten Outer-Join-Verbrauch, q/√2, Übersetzung und QName, Auswahlhandles, Resolverpriorität 14/91 und getrennte Hostfehler. [Ergebnisse und Rohbelege](K14.md#fachliche-gegenproben-am-endstand)

## Leistung je Szenario

Je Zelle steht zuerst K13b, danach der Vergleichslauncher. Wall und CPU sind Mediane in ms, RSS ist der höchste Prozess-Peak in MiB, der Faktor ist der Quotient der Wall-Mediane. Pin, Offline und Replay vergleichen die beiden Produktstände bei identischer Arbeit. Drei Vorläufe und zehn frische Messprozesse je Fall/Launcher, wechselnde Startreihenfolge, JDK 25, Darwin `wait4`. Der Leerlauf in der Vorminute betrug 70,908 % für 2.3, 70,536 % für 2.4 und 70,058 % für die Bestände. Gefordert waren 85 %. Damit sind die Paare informativ, null Prozesse für die formale Leistungsabnahme qualifiziert. K14 hat den gemessenen Laufzeitpfad nicht geändert. [Vollmatrix mit Min/Max, p90, Hashes und Last](K13b.md#abschliessende-cli-reihe)

| Edition | Szenario | Vergleich | Wall ms | CPU ms | Peak MiB | Faktor |
|---|---|---|---:|---:|---:|---:|
| 2.3 | B1 | ili2c | 241,4 / 112,6 | 497,6 / 206,8 | 102,8 / 56,2 | 2,14410 |
| 2.3 | B2 | ili2c | 283,2 / 115,3 | 578,2 / 214,9 | 110,3 / 56,4 | 2,45481 |
| 2.3 | B3 | ili2c | 293,6 / 128,6 | 603,3 / 243,5 | 112,2 / 60,8 | 2,28233 |
| 2.3 | B4 umbenannt | ili2c | 768,6 / 1004,5 | 2459,1 / 2460,9 | 288,3 / 184,4 | 0,76516 |
| 2.3 | B4v umbenannt | ili2c | 793,7 / 1032,4 | 2587,3 / 2540,6 | 283,4 / 186,3 | 0,76883 |
| 2.3 | B5 umbenannt | ili2c | 642,2 / 283,7 | 2173,1 / 962,0 | 194,2 / 130,2 | 2,26363 |
| 2.3 | B6 | ili2c | 354,7 / 856,9 | 906,5 / 2055,5 | 136,7 / 210,9 | 0,41386 |
| 2.3 | B6typed | ili2c | 389,1 / 870,8 | 989,5 / 2084,0 | 137,2 / 210,2 | 0,44685 |
| 2.3 | B7 | ili2c | 401,4 / 145,1 | 905,3 / 280,6 | 147,9 / 69,8 | 2,76559 |
| 2.3 | Fledermausfundorte | ili2c | 310,2 / 119,7 | 759,3 / 239,8 | 125,6 / 57,4 | 2,59220 |
| 2.3 | pin | K0 | 295,3 / 300,4 | 606,2 / 622,1 | 112,7 / 114,0 | 0,98318 |
| 2.3 | offline | K0 | 295,2 / 299,4 | 601,1 / 614,2 | 114,0 / 115,1 | 0,98586 |
| 2.3 | replay | K0 | 296,1 / 297,5 | 598,7 / 602,4 | 113,3 / 114,2 | 0,99528 |
| 2.4 | B1 | ili2c | 239,5 / 112,4 | 495,2 / 208,1 | 102,6 / 56,2 | 2,13070 |
| 2.4 | B2 | ili2c | 279,0 / 115,6 | 574,2 / 216,6 | 110,7 / 56,7 | 2,41341 |
| 2.4 | B3 | ili2c | 292,9 / 129,6 | 599,4 / 245,2 | 112,2 / 60,9 | 2,25965 |
| 2.4 | B6 | ili2c | 352,3 / 798,3 | 905,8 / 1895,3 | 137,3 / 213,6 | 0,44135 |
| 2.4 | B6typed | ili2c | 370,1 / 820,7 | 960,3 / 1974,6 | 137,7 / 209,9 | 0,45091 |
| 2.4 | B7 | ili2c | 400,4 / 145,9 | 896,3 / 281,7 | 144,5 / 70,1 | 2,74391 |
| 2.4 | IlisMeta16 | ili2c | 479,5 / 191,3 | 1441,6 / 597,8 | 151,6 / 91,5 | 2,50613 |
| 2.4 | pin | K0 | 295,2 / 299,8 | 607,9 / 619,4 | 112,2 / 113,9 | 0,98469 |
| 2.4 | offline | K0 | 293,4 / 297,6 | 599,4 / 611,4 | 112,5 / 115,4 | 0,98594 |
| 2.4 | replay | K0 | 296,2 / 296,6 | 599,5 / 603,3 | 113,2 / 113,5 | 0,99863 |

B3 ist ein warmer HTTP-Treffer, der erste Vorlauf lädt Index und zwei Modelle. B7 ist kalt und lädt dieselben drei Ressourcen je Messprozess. Alle übrigen Messprozesse haben null GETs. Die Original-ARP-Aufträge B4, B4v und B5 ergeben jeweils 1/0 mit sieben Produktfehlern an den Überdeckungen. Dafür gibt es keinen fachgleichen Faktor. Die getrennt gekennzeichnete umbenannte Variante bindet nachweislich alle sieben Vererbungsziele. Die zwei unveränderten Einzelbestände liefern quartierid bis Länge 11 bzw. LanguageCode bis Länge 5. B6 und sein typisierter Zwilling unterschreiten 1,10 bei geringerem RSS. B1/B2/B3/B7 sowie das umbenannte B5 und die beiden Einzelbestände überschreiten das Ziel. Ein ruhiger historischer 2.3-Lauf bei 93,39 % Leerlauf zeigt dieselben vier Hauptüberschreitungen. [Fachwerte und Messgrenzen](K13b.md) · [Historischer Vergleich](K13a.md)

## Offene Auslegungen und Nachweise

| Bereich | Wirkung auf das beanspruchte Profil |
|---|---|
| A1 · Sichtbarkeit und Vererbung | Bei Original-ARP bleibt `P.T.S EXTENDS P.S` mit lokaler Namensgleichheit offen. Der heutige Entscheid verwirft die sieben Deklarationen. Eine Zulassung änderte den fachlichen Auftrag. Ebenfalls begrenzt bleiben u. a. Importzyklen, innere Namen gegenüber Laufzeitparametern und konkurrierende Spezialisierungen. [K2a](K2a.md) · [K2b](K2b.md) |
| A2 · Lexik, Typen und Einheiten | Offene Editionsthemen betreffen u. a. das Zeichenrepertoire, abstrakte Zahlen-/Texttypen, leere Formatdefinitionen, nachträgliches CIRCULAR, den Langnamen einer Masseneinheit und den Quotienten ohne konkrete Komponenten. Für Letzteren ist keine gemeinsame Konversion ableitbar. [K1a](K1a.md) · [K4a](K4a.md) · [K9](K9.md) · [K14](K14.md#dokumentations--und-auslegungsentscheide) |
| A3 · Rollen, Pfade, Views und Geometrie | Offen sind u. a. HIDING/Assoziationsfilter, abstrakte Rollenziele, mehrstellige Komposition, THIS im Pfad, externe View-Bedingungen, Kombination BASKET/LOCAL, Strukturen als Sichtpartner sowie unabhängige engere Vertexdomänen und Regeln auf Linienattributstrukturen. Der direkte Toleranzwert und die geprüfte Outer-Join-Semantik sind entschieden. [K5](K5.md) · [K7](K7.md) · [K8](K8.md) · [K14](K14.md#dokumentations--und-auslegungsentscheide) |
| A4 · SDK und Drahtidentität | Der Kompatibilitätshinweis bleibt im Quelltext zugänglich. Die interoperable Zuordnung präfigierter ANYOID-Attributwerte in XTF 2.4, Enum-Lexeme zwischen Übersetzungen und die Sichtbarkeit struktureller Paarungen nach fehlerhaftem Modellprofil bleiben begrenzt. Die konkrete offene Objekt-/Topic-Identität wird abgewiesen, die UUID-Kontrolle akzeptiert. [K6](K6.md) · [K9](K9.md) · [K10](K10.md) |
| A5 · Host und Leistung | Lock und Hash bezeichnen gelesene Bytes. Gleichzeitig in-place schreibende Produzenten benötigen für eine Gesamtsicht eine eigene Veröffentlichungsgarantie. Lose und indizierte Sprachwahl haben verschiedene Verträge. Reale GUI/Browser, ruhige Zeitreihen und die Zielbestandsabnahme stehen aus. [K3](K3.md) · [K11](K11.md) · [K13b](K13b.md) |

**Modellnutzung und unabhängiges Endreview.** Für K0–K13b belegen die jeweiligen Runner-Abnahmen OpenCode mit `deepseek/deepseek-flash` und `PASS` am bezeichneten Kandidaten. Die Implementierungs- und Verifikationsaufrufe enthalten `gpt-6.2-sol` und in K3, K7 und K13a auch `gpt-6.2-astra`. Für K14 ist `gpt-6.2-astra` mit `xhigh` als Implementierungsrolle belegt. Das für K14 vorgelegte unabhängige OpenCode-Review mit `deepseek/deepseek-flash` bestätigt die Fixture-Korrekturen, die drei normbegründeten XFAIL, die Vertragskorrekturen und die Register-, Test- und Leistungsaussagen. Die Verifikation hat alle sechs Reviewpunkte abgeglichen und die sechs Modellpaare neu ausgeführt. Der redaktionelle Hinweis `Aufgabe08` betrifft einen Altbestand ausserhalb des Paketumfangs. Die leicht abweichende Artefaktidentität ist auf die CLI-Revisionsressource und den lokalen Debug-Namen begrenzt. Der Abschlussnachtrag umfasst K14-Bericht und Freigabeentscheid. [K14-Verifikation](K14.md#unabhängiges-endreview-und-verifikation)
