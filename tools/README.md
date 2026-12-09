# Werkzeuge

## Build und Publikation

Gradle baut die Distributionen und Paketprüfungen. Die
[Buildanleitung](../docs/development/build.md) nennt Aufgaben und Ausgaben.
`release/verify-snapshot.cjs` und `release/browser-manifest.cjs` sind
interne Helfer des Snapshot-Workflows und Browserbuilds.

## Prozessprüfungen

Die [direkten Prozessaufrufe](verification/README.md) prüfen installierte
Launcher, Repositorycache, HTTP und LSP. Lokal liefern sie Prozesslogs unter
`build/verification`. `node tools/verification/repository-hygiene.cjs`
prüft lokale Markdown-Links und Anker mit der Node-Version aus `gradle.properties`.

## Compiler-Messungen

`verification/model-resolution-benchmark.py --help` zeigt die Optionen
für installierte Compiler, Modellvarianten und die ili2c-Referenz.
Rohdaten und Zusammenfassung gehen in das gewählte Ausgabeverzeichnis.
Die [Messanleitung](../docs/development/benchmarks.md#compiler-modellauflösung)
zeigt einen vollständigen Aufruf.

## Validator-Messungen

`prepare-validator-benchmark.sh` lädt öffentliche Modelle und Transfers.
`benchmark-validator.sh` prüft und misst installierte Validatoren mit
vorbereiteten lokalen Eingaben. Die [Messanleitung](../docs/development/benchmarks.md#validator-paarvergleich)
zeigt Eingaben, Paarlauf und Ergebnisdateien. Die Java-Sonden und
Reporter unter `verification/` sind Helfer der Messaufrufe.
