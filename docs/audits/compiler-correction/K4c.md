# K4c · Pflichtigkeit und Plausibilitätsgrenzen

| Stand | SHA |
|---|---|
| Produktbasis | `9eca0c4218729e0ebf6970b605eaac4fddbde9f0` |
| Audit-Tip | `6c979afd3f384b89a8561785b9cd58c6c06d638f` |
| Paket-Ausgang | `e2212009f6dc6468ca359abc16fe563514450e76` |
| Unabhängig geprüfter Kandidat (HEAD bei der Verifikation) | `d9f3ed7a4caba55e850e0642769f5373070e40a2` |

Branch `codex/compiler-correction`, Index leer, Arbeitsbaum zu Beginn sauber.
Die Produktbasis ist Vorfahr. Korrekturplan und C9-Einzelentscheide wurden
byteweise gegen den Audit-Tip geprüft. Die SHA-256 der Norm-PDFs entsprechen
K0. Das verwendete ili2c-5.6.8-JAR hat SHA-256
`db7ae9eaef3dda2d6b6a2dcbb33144d58f8cfd5989beee8fe1e55d8f1b0b9f42`.
[K0](K0.md) · [Auditplan P3 und A3](../../../build/compiler-correction-reference/docs/audits/compiler-final/KORREKTURPLAN.md) · [C9-Einzelentscheide](../../../build/compiler-correction-reference/docs/audits/compiler-final/C9/evidence/final/einzelentscheide.md)

## Einzelentscheide

| ID | Entscheid und Fachbeleg |
|---|---|
| C4.2-05 | **BEHOBEN.** `DeclarationBindings` prüft die explizite Pflicht am gebundenen Domänenverweis mit der vorhandenen FINAL-Metadatenabfrage. `MANDATORY Wide` bei `Wide (FINAL) = TEXT*10` liefert `SOURCE_ERRORS / ILI-SEM-0010 / MANDATORY_FINAL_DOMAIN` am Typverweis für Laufzeitparameter, Parameter einer Signaturklasse sowie formales Funktionsargument und Funktionsergebnis. Klassen- und Strukturattribute publizieren Pflichtflags `true, true, false` für die zwei Pflichtfelder und das optionale Feld. Die Domäne `Wide` selbst bleibt optional. Ein unmarkierter Verweis übernimmt die Pflicht einer bereits obligatorischen FINAL-Domäne. Die ausdrückliche Wiederholung dieser Pflicht bleibt zulässig, da sie den Wertebereich unverändert lässt. Die frische und die wiederverwendete Kompilierung liefern nach dem Edit `Base.Wide → Base.Wide (FINAL)` dieselbe Diagnose an `Base.Wide` in Revision 1 des unveränderten Verbrauchers. Der ursprüngliche Snapshot bleibt erfolgreich. 2.3 §§2.8, 2.10.2.2, 2.11, 2.14 S. 37, 58–59, 65 und 2.4 §§3.8, 3.10.2.2, 3.11, 3.14 S. 47, 75–77, 84–85. [Audit C4.2](../../../build/compiler-correction-reference/docs/audits/compiler-final/C4.2/final.md) |
| C4.6-01 | **BEHOBEN.** `ConstraintBindings` vergleicht den exakten Dezimalwert mit dem geschlossenen Intervall 0 bis 100. Die Ablehnung gilt in beiden Richtungen. `>= 100.0000001%` und `<= -0.1%` sowie die umgekehrten Richtungen liefern `SOURCE_ERRORS / ILI-SEM-0010 / PLAUSIBILITY_PERCENTAGE` mit genau dem Zahlenlexem als Primärbereich. Für `0.000` und `100.000` erhalten SDK und Ausdruck den exakten BigDecimal einschliesslich Skala, `GTE` oder `LTE` und das gebundene BOOLEAN-Prädikat `active`. Im abgewiesenen Teilgraphen bleibt der geschriebene Schwellenwert sichtbar. 2.3 §2.12 S. 59, 61 und 2.4 §3.12 S. 77, 79 definieren den Anteil der Klasseninstanzen. Das Intervall folgt aus dieser Bedeutung und der geforderten Prüfung der Prozentangabe. [Audit C4.6](../../../build/compiler-correction-reference/docs/audits/compiler-final/C4.6/final.md) · [Compilervertrag](../../contracts/compiler-and-model.md) |
| C2-04 | **BEREITS BEHOBEN** in K4b. Inneres `MANDATORY` verlangt ein obligatorisches Zielattribut. Das äussere Formal behält seinen getrennten Pflichtflag. `>>label` auf obligatorisches `TEXT*7` und die unmarkierte Formalrestriktion mit optionalem `TEXT*7` gelingen. Das optionale Ziel gegen die Pflichtrestriktion, `TEXT*8` und ein numerischer Pfad liefern `FUNCTION_ATTRIBUTE`. Die SDK-Zuweisungsrelation erlaubt obligatorisch → optional und weist die Gegenrichtung ab. [K4b](K4b.md) |
| C4.2-02, R-C4.2-01, C4.2-03, C4.2-06 | **BEREITS BEHOBEN** in K4a. Gleichartige Ausrichtungen und Gefässe, eingeschränkte CLASS-/STRUCTURE-Relationen und NAME-/URI-Konstanten bleiben durch die Compiler-Suite geprüft. [K4a](K4a.md) |
| C4.5-01, R-C4.5-02, C4.5-03 | **BEREITS BEHOBEN** durch K1a und K4a. Die ursprünglichen P5-Proben prüfen zulässige Sammlungselemente, gesperrte Restriktionswechsel und LIST-/BAG-Inline-Enums. [K1a](K1a.md) · [K4a](K4a.md) · [K4b](K4b.md) |
| C4.3-05, C4.5-04, R-C4.5-03, R-C4.5-04 | **BEREITS BEHOBEN** in K4a/K4b. Die frühere Testlücke ist durch die ursprünglichen P5-Assertions sowie die nativen Grenz-, Selektor-, Duplikat- und Zuweisungsproben geschützt. [K4a](K4a.md) · [K4b](K4b.md) |

## Aufruf- und Datenwirkung

Die vorhandene Argumentprüfung akzeptiert explizites `UNDEFINED` bei
optionalen Formalen und weist es wie leeren Text bei einem pflichtigen
Formal mit `FUNCTION_ARGUMENT_MANDATORY` ab. Auch eine geerbte
Domänenpflicht hält dieses Verhalten ein. Das Pflichtfeld vom Typ `Wide`
bindet am Formal vom Typ `Required` mit obligatorischem `TEXT*10`.
Die Handbücher verlangen
Typkompatibilität (2.3 §§2.13–2.14 S. 64–65, 2.4 §§3.13–3.14 S. 84–85).
Eine mögliche strengere Regel würde potenziell undefinierte Ausdrücke
statisch sperren und bräuchte für geschützte Zugriffe eine
Definiertheitsanalyse. K4c erhält die Vertragsregel für explizit
undefinierte Werte. Der 2.4-Kompatibilitätsentscheid 12 für OBJECTS-Aufrufe
in objektbezogenen Prädikaten gilt weiter. Die A3-Auslegungen zu mittlerem
THIS, externem CONSTRAINTS OF und anderen Kontexten bleiben in den ihnen
zugeordneten Paketen. [Sprachsemantik](../../contracts/language-semantics.md) · [Normentscheid 12](../../contracts/norm-decisions.md#decision-12)

Im echten XTF-Datenlauf erzeugen zwei Objekte mit je einem wahren und
einem falschen BOOLEAN-Wert zwei Verstösse. Sie tragen die Argumente
`[1, 2, LTE, 0]` und `[1, 2, GTE, 100]`. Die beiden anderen Regeln
`>= 0%` und `<= 100%` sind erfüllt. Die bestehende Prüfung von exakten
Drittelgrenzen und leeren bzw. unvollständigen Populationen bleibt grün.

Der Java-SDK-Vertrag 0.18 behält seine Typen und die Darstellung gültiger
Schemas. Der Diagnosekatalog v4 nutzt den bestehenden Quellfehlercode mit
präziserer Regelangabe und Quellposition. Bridge 3.0, Browsermanifest,
Format- und Diagrammvertrag sind von der korrigierten Fachprüfung
strukturell unberührt. Die Gültigkeitsänderung folgt den bestehenden
Sprachverträgen für 2.3 und 2.4. [Freigabeprüfung](../../development/release.md#vertragsversionen)

## Ausführungsbelege

Java Temurin 25.0.3+9, Gradle-Wrapper 9.8.1. `build/k4c/gradle.sh`
setzt nur den Paket-Temp-/Projektcache und den vorbereiteten Gradle-Cache.
Die Gradle-Aufrufe liefen offline. Logs und Rohberichte liegen unter
`build/k4c/` und in den Gradle-Testausgaben der Module.

| Befehl | Exit, Fälle und Ergebnis |
|---|---|
| `sh build/k4c/gradle.sh :interlis-compiler-cli:installDist` am Ausgang | 0. Verteilungsbaum separat als `baseline/` gesichert. `baseline-build.log` |
| `sh build/k4c/gradle.sh :interlis-compiler:test --tests '*FinalDomainMandatoryContractTest' --tests '*PlausibilityPercentageContractTest'` am Ausgang | 1. Vier Methoden, zwei fachliche Fehlschläge, null Skips. Die Korrektur-Assertions trafen auf `Succeeded` bei zusätzlicher Pflicht und bei einem negativen Prozentsatz. Beide positiven Methoden bestanden. `red.log`, `red-xml/` |
| Erster gezielter Kandidatenlauf mit `:interlis-compiler:test` und den Klassen `FinalDomainMandatoryContractTest`, `PlausibilityPercentageContractTest`, `AttributePathRestrictionContractTest` und `UndefinedFunctionContractTest` | 1. 17 Compilermethoden, ein Testmodell mit Klassenparameter am falschen Owner. Die Probe wurde auf eine gültige Signaturklasse umgestellt, damit sie die FINAL-Regel isoliert. Der Aufruf erreichte die nachfolgenden Validator- und Distributionsaufgaben erst im nächsten Lauf. `targeted.log`, `first-targeted-xml/` |
| `sh build/k4c/gradle.sh :interlis-compiler:test :interlis-model:test :interlis-compiler-cli:test :interlis-validation:test --tests '*PlausibilityTest' --tests '*LocalValueRuleTest' :interlis-compiler-cli:installDist :interlis-validator-cli:installDist` | 0. Compiler 993, Modell 26, CLI 167, Validator 11. Insgesamt 1’197 Tests, null Fehler, Fehlschläge und Skips. Beide Distributionen gebaut. `modules.log` |
| Derselbe Modul-/Distributionslauf nach Verschieben des Dezimalgrenzenvergleichs in den Plausibilitätszweig | 0. Compiler 993, CLI 167 und Validator 11 erneut ausgeführt. Die 26 unveränderten Modelltests blieben `UP-TO-DATE`. Null Fehler, Fehlschläge und Skips. Die finale Distribution liegt unter `candidate/`. `modules-final.log` |
| `python3 -B build/k4c/audit-cases.py` | 0. 34 Originalmodelle, 102 CLI-Prozesse. In beiden Editionen wechseln `parameter-fix` und `argument-fix` von Exit 0 auf 1. ili2c akzeptiert sie wie zuvor. Die gültigen Attribut-/Signaturkontrollen sind 0/0/0 und die verbotene Domänenerweiterung 1/1/1. `plaus-ueber`, `plaus-negativ` und `anteil-plus` ergeben Vorgänger/Kandidat/ili2c 0/1/1. `anteil-100` und `plaus-mengenfunktion` liefern 0/0/0. Die fünf Attributpfadkontrollen je Ausgabe stimmen zwischen Vorgänger und Kandidat überein. `audit-cases.log`, `audit-cases/` |
| `sh build/k4c/p5.sh candidate` | 0. Acht unveränderte P5-Methoden aus C4.5 bestanden. Null Fehler, Skips und Abbrüche. `p5.log` |
| `python3 -B build/k4c/data.py` | 0. Je zwei Validator-CLI-Prozesse für XTF 2.3 und 2.4. In allen vier Fällen abgeschlossene Validierung von einem Objekt. Mit Pflichtwerten und ohne optionale Werte Exit 0, ohne Pflichtwerte Exit 1 mit genau zwei `REQUIRED_VALUE_MISSING` an `/required` und `/nested/required`. `data.log`, `data/` |

## Performanceguard B1, B2 und B6

Der Projektbenchmark verglich Vorgänger, Kandidat und ili2c mit identischen
Eingaben, JVM-Optionen und lokalen Cachekopien. Der vorhandene
Darwin-`wait4`-Timer erfasst CPU, Wandzeit und Peak-RSS getrennt.
Je Edition und Szenario starteten drei Vorläufe und zehn gemessene
Prozesse je Launcher in rotierender Reihenfolge. B1, B2, B6 und B6typed
sind lokale Fälle. Die B6-Ergänzung prüft die Verwendung eines
Importtyps. Der eigentliche K4c-Importfall ist zusätzlich im nativen
Revisionstest geprüft.

Der erste Vergleich mit statisch initialisierter Dezimalgrenze ergab 0
als Runner-Exit für beide Editionen. Der CPU-Leerlauf in den 60 Sekunden
davor lag bei 76,500 % und 78,328 %. B1 und B2 lagen im Median vor allem
in 2.3 höher. Die Obergrenze wird deshalb im finalen Kandidaten erst
im Plausibilitätszweig als Dezimalwert erzeugt. Die Gegenmessung begann
mit verschobener Launcherrotation. Die erste Messung bleibt als
`measure-2.3.log`, `measure-2.4.log`, `runs-2.3/` und
`runs-2.4/` erhalten.

```sh
export JAVA_HOME="$HOME/.sdkman/candidates/java/25.0.3-tem"
export TMPDIR="$PWD/build/k4c/tmp/"
export K2B_ORDER_OFFSET=2 K0_RUN_SUFFIX=-final
python3 -B build/k4c/measure.py 2.3 B1 B2 B6 B6typed
python3 -B build/k4c/measure.py 2.4 B1 B2 B6 B6typed
python3 -B build/k4c/verify-perf.py
```

Beide finalen Messläufe endeten mit Exit 0. Alle 312 Prozesse
lieferten Exit 0 und null HTTP-Anfragen. Der Leerlauf der vorausgehenden
60 Sekunden betrug 60,079 % (2.3) und 65,818 % (2.4). Die Messwerte
sind daher informativ. `measure-*-final.log`, `runs-*-final/runs.jsonl`
und `host-*-final.tsv` enthalten die Einzelwerte und Hoststichproben.

| Edition | Fall | Vorgänger Wandzeit s | Kandidat Wandzeit s | ili2c Wandzeit s | CPU-Mediane s | Peak-RSS MiB | Faktor Kandidat zu Vorgänger / ili2c |
|---|---|---:|---:|---:|---:|---:|---:|
| 2.3 | B1 | 0.272 [0.255 / 0.292 / 0.289] | 0.269 [0.246 / 0.303 / 0.290] | 0.121 [0.117 / 0.133 / 0.129] | 0.559 / 0.545 / 0.223 | 105.5 / 104.9 / 57.1 | 0.990 / 2.224 |
| 2.3 | B2 | 0.327 [0.303 / 0.336 / 0.334] | 0.320 [0.279 / 0.331 / 0.330] | 0.125 [0.114 / 0.143 / 0.131] | 0.668 / 0.646 / 0.237 | 112.3 / 112.0 / 57.1 | 0.978 / 2.554 |
| 2.3 | B6 | 0.433 [0.370 / 0.454 / 0.442] | 0.426 [0.362 / 0.445 / 0.444] | 0.968 [0.921 / 1.016 / 0.988] | 1.101 / 1.060 / 2.368 | 138.2 / 136.6 / 216.2 | 0.983 / 0.440 |
| 2.3 | B6typed | 0.471 [0.408 / 0.487 / 0.487] | 0.466 [0.463 / 0.495 / 0.490] | 1.010 [0.900 / 1.028 / 1.027] | 1.155 / 1.195 / 2.430 | 138.0 / 137.8 / 207.5 | 0.990 / 0.462 |
| 2.4 | B1 | 0.267 [0.241 / 0.283 / 0.273] | 0.265 [0.261 / 0.279 / 0.275] | 0.119 [0.112 / 0.134 / 0.124] | 0.554 / 0.545 / 0.223 | 104.5 / 104.9 / 57.5 | 0.996 / 2.235 |
| 2.4 | B2 | 0.315 [0.279 / 0.337 / 0.334] | 0.311 [0.288 / 0.326 / 0.321] | 0.126 [0.119 / 0.141 / 0.137] | 0.640 / 0.639 / 0.239 | 112.2 / 111.5 / 59.2 | 0.988 / 2.462 |
| 2.4 | B6 | 0.433 [0.418 / 0.452 / 0.442] | 0.421 [0.394 / 0.460 / 0.428] | 0.946 [0.909 / 1.000 / 0.972] | 1.060 / 1.059 / 2.311 | 137.8 / 139.6 / 209.2 | 0.972 / 0.445 |
| 2.4 | B6typed | 0.458 [0.406 / 0.485 / 0.484] | 0.459 [0.428 / 0.479 / 0.477] | 0.989 [0.941 / 1.028 / 1.006] | 1.129 / 1.124 / 2.413 | 137.8 / 139.0 / 210.4 | 1.003 / 0.465 |

Wandzeit als Median [Minimum / Maximum / p90]. CPU und RSS stehen in
der Reihenfolge Vorgänger / Kandidat / ili2c. Die höhere Wandzeit von
B1 und B2 aus der ersten Reihe wiederholte sich beim finalen Stand
in keiner Edition. B6typed 2.4 liegt im finalen Lauf 0,3 % über dem
Vorgänger. Der CPU-Median für B6typed 2.3 sowie einzelne RSS-Spitzen in
2.4 liegen über dem Vorgänger. Die Stichproben erlauben bei dieser
Hostlast keine kausale Einordnung dieser kleinen Unterschiede. Gegen
ili2c liegt B6 unter Faktor 1,10, B1 und B2 liegen darüber.

`verify-perf.py` endete mit Exit 0. Modellidentitäten, Importkanten und
CLI-Resolution-Digests stimmen überein. Beide Produktstände benötigen
in B1 einen vollständigen Parse, in B2/B6/B6typed vier. B2 scannt drei
Nachbarn, B6 und B6typed je 113. Die Resolver-Einstiege bleiben pro
Fall gleich. Für B6typed binden beide SDKs `Base.T.C.a → Base.D TEXT*5`,
und der entsprechende IMD16-Export von ili2c liefert Ziel `Base.D`
mit `MaxLength=5`. Rohbelege liegen in `verify-perf.log`,
`benchmark-inputs.sha256` und `distributions.sha256`.

## Unabhängiger Review und Verifikation

Das vom Runner übergebene Review ergab **PASS** für `d9f3ed7a`. Vor der
Verifikation waren Index und Arbeitsbaum sauber. Die Verifikation verglich
den Kandidatendiff, die gepinnten Auditakten und die Originalnormstellen
mit den nativen Testberichten und den Einzelresultaten der gebauten CLI.

| Reviewbefund | Ergebnis der Verifikation |
|---|---|
| C4.2-05 · zusätzliche Pflicht in Signaturen | Bestätigt. `DeclarationBindings.signatureMandatory` prüft den gebundenen Verweis und die wirksame Pflicht am jeweiligen Verwendungspunkt. Die nativen Proben belegen für beide Editionen die vier abgewiesenen Signaturkontexte, die erlaubte Pflicht an Klasse und Struktur sowie die übereinstimmende Diagnose an `Base.Wide` in Revision 1 bei frischer und wiederverwendeter Analyse. Der vorherige Snapshot bleibt erfolgreich. Eine zusätzliche CLI-Probe akzeptiert die Wiederholung der von `Parent` geerbten Pflicht am FINAL-Typ `Child`. Mit optionalem `Parent` wird die hinzugefügte Pflicht am Ergebnistyp `Child` genau an diesem Verweis abgewiesen. |
| C4.2-05 · vordefinierte Basistypen und gewöhnliche Domänen | Bestätigt. Die CLI akzeptiert in 2.3 und 2.4 ausdrücklich obligatorische direkte Basistypen `BOOLEAN`, `NAME`, `URI`, `HALIGNMENT` und `VALIGNMENT` sowie `PARAMETER numeric: MANDATORY 0..10` und `flag: MANDATORY Flag` bei einer gewöhnlichen Domäne. `INTERLIS.BOOLEAN` bindet als Verweis auf die vordefinierte FINAL-Domäne. Eine zusätzliche Pflicht in der Signatur liefert dafür `MANDATORY_FINAL_DOMAIN` am qualifizierten Namen. Eine Gleichbehandlung der unqualifizierten Basistypschreibweisen wäre eine separate Auslegungsfrage für A2/A3. |
| C4.6-01 · exakte Prozentgrenzen und Datenwirkung | Bestätigt. `ConstraintBindings` vergleicht mit `BigDecimal` und meldet am Zahlenlexem. Die nativen Proben belegen `0.000` und `100.000` einschliesslich Skala, Richtung und gebundenem Prädikat sowie `-0.1` und `100.0000001` in beiden Richtungen. Die ergänzende CLI-Probe akzeptiert `0.0000000000000000001` und `99.9999999999999999999`. Die Werte `-0.0000000000000000001` und `100.0000000000000000001` ergeben genau einen Fehler am ganzen Lexem. Die Validator-XMLs belegen die beiden Verstösse mit `[1, 2, LTE, 0]` und `[1, 2, GTE, 100]`, die beiden erfüllten Gegenrichtungen sowie die bestehenden Drittel- und Leerpopulationsfälle. Die vier separaten XTF-CLI-Läufe bestätigen die Pflichtwerte an `/required` und `/nested/required`. |
| P3 · Testumfang und Regressionen | Alle 14 IDs aus P3 sind zugeordnet. Die nativen XMLs belegen 1’197 JVM-Tests ohne Fehler, Fehlschläge oder Skips, einschliesslich der direkten und geerbten Pflicht formaler Argumente und der Attributpfadrestriktionen. Die zwei roten Assertions am Ausgang ergaben jeweils `Succeeded` für ein fachlich ungültiges Modell. Die acht gepinnten P5-Methoden bestehen. Die 34 extrahierten Auditmodelle stimmen byteweise mit den Originalen überein. Die CLI-Rohdaten bestätigen die erwarteten Wechsel und die erhaltenen Attributpfadkontrollen. |
| Performance · B1/B2/B6/B6typed | Die 312 Rohdatensätze bestätigen drei Vorläufe und zehn Messprozesse pro Edition, Fall und Launcher, durchgehend Exit 0 und null HTTP-Anfragen. Die nachgerechneten Wandzeitfaktoren zum Vorgänger liegen zwischen 0,972 und 1,003. Der CPU-Leerlauf vor den Reihen lag bei 60,079 % und 65,818 %. Die formale Leistungsabnahme gegen ili2c bleibt für K13 offen. |

`python3 -B build/k4c/verify/probe.py` endete mit Exit 0. Die 16
zusätzlichen Modelle liefen mit Vorgänger und Kandidat in 32 frischen
Compilerprozessen offline. Der Treiber prüft bei jeder erwarteten Ablehnung
`SOURCE_ERRORS`, `ILI-SEM-0010`, die Regelkennung und den genauen Bereich
in Revision 1. Er gleicht ausserdem die 21 Distributions-JARs mit den
protokollierten SHA-256-Werten ab. `python3 -B build/k4c/verify/evidence.py`
prüfte die vorhandenen Rohbelege mit Exit 0. Modelle, JSON-Antworten und
Logs liegen unter `build/k4c/verify/`.

Die K4c-Paketpflichten sind erfüllt. Die Verifikation ergänzt ausschliesslich
diesen Bericht. Externe Konformität und portable Laufzeiten bleiben Teil der
übergreifenden Prüfungen. Der Runner führt die Git-Abnahme aus.

ACCEPT

## Runner-Abnahme

Unabhängig geprüft: `d9f3ed7a4caba55e850e0642769f5373070e40a2`. OpenCode: PASS. Angeforderte Modelle erfolgreicher CLI-Aufrufe: gpt-6.2-sol (xhigh), deepseek/deepseek-flash (Provider-Standard), gpt-6.2-sol (high)
