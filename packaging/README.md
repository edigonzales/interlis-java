# Distributionsdateien

Baue die Pakete mit dem Gradle-Wrapper und einem Java-25-JDK. Die Quellen
in diesem Verzeichnis liefern Pakettexte, Lizenzen und Windows-Launcher.

| Quelle | Gradle-Aufgabe | Distributionsziel |
|---|---|---|
| `compiler/`, `windows/interlis-compiler.bat` | `compilerZip` | Compiler-Snapshot-ZIP mit `cli/` unter `build/distributions/compiler/` |
| Compiler-Installation und `examples/sdk/` | `sdkZip` | Compiler-SDK unter `build/distributions/sdk/sdk.zip` |
| Compiler-Installation und `licenses/` | `compilerAppZip` | Compiler-Anwendung mit Laufzeit unter `build/distributions/apps/` |
| `validator/`, `windows/interlis-validator.bat`, `licenses/` | `:interlis-validator-cli:installDist`, `validatorAppZip` | Lokale Installation und Validator-Anwendung mit Laufzeit unter `build/distributions/apps/` |
| `lsp/`, `windows/interlis-lsp.bat`, `licenses/` | `:interlis-lsp:distZip` | Plattformunabhängiges LSP-ZIP unter `interlis-lsp/build/distributions/` |

Die Validator-Pakete beziehen `licenses/Grammar-NOTICE.txt` aus der
[Grammatik-Notice](../interlis-compiler/src/main/antlr/NOTICE).
Buildaufgaben und Plattformen sind in der [Buildanleitung](../docs/development/build.md)
und der [Freigabeprüfung](../docs/development/release.md) beschrieben.
