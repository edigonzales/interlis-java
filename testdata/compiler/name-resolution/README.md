# Compilerfixtures zur Namensauflösung

`CorpusOuterNameTest` prüft die Modell- und Attributauflösung bei
gleichnamigen Deklarationen. Die beiden Originale stammen aus dem kantonalen
Modellrepository. Die umbenannten Gegenproben liegen neben den Originalen.

- [SO_AGI_Metadata_20230304.ili](https://geo.so.ch/models/AGI/SO_AGI_Metadata_20230304.ili)
  mit SHA-256 `1dd1c4fbfcabfb9966478e51b062178bf22a36206210126c1ae263ea3807200d`.
- [SO_AWJF_Gesuchsteller_20210202.ili](https://geo.so.ch/models/AWJF/SO_AWJF_Gesuchsteller_20210202.ili)
  mit SHA-256 `8f363a179dc03397776f98874143533a76a37602a0ca6724b5ecd78e478efbfe`.

`DiagnosticPresentationContractTest` prüft
`SO_AGI_DataCatalog_Base_20260529.ili` mit gleichnamiger Klasse und Topic in
beiden Diagnosesprachen. Das unveränderte Modell des Amts für Geoinformation
hat SHA-256 `fbb1bccc0e84795284f9fb1a3c0be9e6db516c3c4b8ae43ad2f856cf70948431`.
Die [Git-Attribute](.gitattributes) sichern die Originalbytes der Modelle.
