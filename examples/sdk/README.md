# Compiler-SDK-Beispiele

Die Beispiele benötigen ein Java-25-JDK. Entpacke `sdk.zip` aus
`./gradlew sdkZip` und führe die Befehle im entpackten Verzeichnis aus.
Im Repository kannst du stattdessen die Bibliotheken aus
`interlis-compiler-cli/build/install/interlis-compiler/lib` verwenden,
nachdem du `./gradlew :interlis-compiler-cli:installDist` ausgeführt hast.

```sh
javac --release 25 --module-path cli/lib \
  --add-modules guru.interlis.compiler,guru.interlis.repository \
  -d classes examples/sdk/CompileModel.java examples/sdk/RepositoryNetworkExample.java
java --module-path cli/lib --add-modules guru.interlis.compiler -cp classes CompileModel
java --module-path cli/lib --add-modules guru.interlis.repository -cp classes RepositoryNetworkExample
```

`CompileModel` kompiliert ein eingebettetes INTERLIS-2.4-Modell und gibt
`SDK PASS`, die Snapshot-ID und die Anzahl der Modelle aus.
`RepositoryNetworkExample` zeigt System-Proxy und Fetch-Timeouts. Ohne
Argument gibt es nur die Timeoutkonfiguration aus. Eine optionale HTTP(S)-URL
als letztes Argument löst einen Download ohne Cache aus. Das Beispiel
gibt dann zusätzlich den geladenen Quelltext aus.
