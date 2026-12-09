# Testdaten

- `models/` enthält kleine Modelle für gemeinsame CLI-, Paket- und SDK-Checks.
  [`compiler/`](compiler/name-resolution/README.md) und `conformance/` enthalten gezielte Compilerfixtures,
  [Normoriginale und Gegenproben](conformance/normative/README.md). Für die
  externen Compiler Test Suite und Validator Test Suite liegen die
  qualifizierten Abweichungen und der Compiler-Pin unter `conformance/`.
- `formatter/` trennt unveränderte `originals`, gezielte `cases` und die
  erwartete formatierte Ausgabe unter `golden`.
- `reference/` enthält Referenzdaten mit Herkunft und Lizenz. Dazu gehören
  XTF-Gegenproben für IOX und gepinnte Unicode-Tabellen.
- Fixtures für Validator, JTS, Repository und CLI bleiben bei ihren jeweiligen
  Modultests unter `src/test/resources/`.

Bei externen Originalen gelten die Herkunftsangaben an der Ablage. Änderungen
an Bytes oder Zeilenenden können Hashes, Diagnoseoffsets und Goldens verändern.
Beachte dafür die Regeln in [.gitattributes](../.gitattributes). Lege neue
eigene Gegenproben getrennt ab und benenne sie nach dem geprüften Verhalten.

Manche Tests lesen ein ganzes Fixture-Verzeichnis automatisch. Prüfe den
Verbraucher vor dem Ablegen weiterer Dateien. So behandelt
`GraphicBindingContractTest` alle Dateien unter `conformance/no-oid/roads`
als Compilerquellen. Die [Testanleitung](../docs/development/testing.md)
beschreibt die direkten Aufrufe.
