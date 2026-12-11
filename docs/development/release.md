# Compiler-Freigabeprüfung

## Vertragsversionen

Vergleiche im Freigabereview die öffentlichen Verträge mit der letzten
veröffentlichten Version. Prüfe und dokumentiere die Versionsentscheidung
für jede betroffene Fläche separat.

- Öffentliche Java-SDK-API
- Diagnosekatalog
- Bridge-Protokoll
- Browser-Buildmanifest
- Unterstützte INTERLIS-Sprachprofile
- Quelltextformatierung
- Diagrammschema

Erhöhe bei einem inkompatiblen Bruch die betroffene Vertragsversion im
selben PR und aktualisiere Verbraucher, Vertragstests und Dokumentation.
Begründe bei kompatiblen Änderungen die Versionsentscheidung. Die Tests
prüfen die Übereinstimmung der veröffentlichten Versionsangaben. Das Review
bewertet die Kompatibilität anhand der Verträge und ihrer Verbraucher.

## Plattformen und Ablauf

Der [Workflow](../../.github/workflows/compiler-platforms.yml) verwendet Java
25.0.3. Unter Linux führt er `./gradlew check packageTest compilerZipChecksum`
aus. Danach folgen die Compiler Test Suite und die Validator Test Suite.
Windows führt gezielte CLI-, Repository- und Validator-Tests und dieselben
Paketprüfungen aus. Der macOS-ARM64-Job für Paketprüfungen und
Plattformartefakte ist vorübergehend pausiert. Die aktiven Plattformjobs
laden die geprüften Compiler- und Validator-Anwendungen inklusive Laufzeit
als Workflow-Artefakte hoch.

Der Portable-Job prüft die erzeugten TeaVM-JS- und WasmGC-Artefakte mit Node
und Chromium. Dazu gehören Client, Worker, Diagrammprojektion und der
Validator-WasmGC-Probe. Für eine Browserveröffentlichung werden die
zugesagten Browser mit den tatsächlichen Browserartefakten geprüft.

## Veröffentlichung

Compiler- und LSP-Artefakte werden ausschliesslich als Maven-Snapshots über die
CI auf `main` veröffentlicht. Dafür werden keine GitHub-Releases oder
Versionstags erstellt.

Nach einem Push auf `main` und erfolgreichen Pflichtjobs veröffentlicht der
Workflow das geprüfte Compiler-ZIP unter
`guru.interlis:interlis-compiler-bindist` im
[SOGEO-Snapshot-Repository](https://jars.sogeo.services/snapshots/). Das Paket enthält
POSIX- und Windows-Launcher und setzt Java 25 voraus. Gradle Maven Publish übernimmt
das ZIP und seine Prüfsumme aus demselben Workflow und prüft nach dem Upload
die heruntergeladenen Bytes. Im GitHub-Actions-Environment
`jvm-snapshots` liegen `SOGEO_MAVEN_USERNAME` und
`SOGEO_MAVEN_PASSWORD` für das SOGEO-Konto mit Schreibrechten im
Snapshot-Repository.

Das plattformunabhängige LSP-ZIP wird aus demselben Workflow unter
`guru.interlis:interlis-lsp-distribution:0.2.0-SNAPSHOT@zip` veröffentlicht.
Der Workflow vergleicht auch dieses heruntergeladene ZIP mit dem geprüften Input.
Die Editor-Protokoll- und Diagrammversionen stehen im Wire-Inhalt.

Der Publish-Job veröffentlicht ausserdem die Java-25-JARs
`guru.interlis:interlis-model:0.2.0-SNAPSHOT` und
`guru.interlis:interlis-compiler:0.2.0-SNAPSHOT` in dieser Reihenfolge mit
ihren Maven-Abhängigkeitsmetadaten. Die [SDK-Anleitung](../usage/sdk.md#compiler)
zeigt die Compiler-Abhängigkeit für Verbraucher.

Für einen lokalen LSP-Producer-/Consumer-Test verwende ein leeres temporäres
Maven-Dateirepository.

```sh
./gradlew :interlis-lsp:distZip packageTest
./gradlew publishLspSnapshotPublicationToLspTestRepository \
  -PlspTestRepository=/absolute/temp/maven
```

In der Extension löst `./gradlew stageLsp -PlspRepository=file:///absolute/temp/maven/`
dieselbe Maven-Koordinate auf. Die normale CI bezieht sie vom Snapshot-Repository.
