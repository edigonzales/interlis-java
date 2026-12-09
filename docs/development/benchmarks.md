# Compiler- und Validator-Messungen

## Compiler-Modellauflösung

Baue die zu vergleichenden Installationen mit
`./gradlew :interlis-compiler-cli:installDist` und demselben Java-25-JDK.
Der Python-3-Treiber nimmt die Launcher aus den Installationen, eine
ili2c-Referenz-JAR und ein neues Ausgabeverzeichnis entgegen.
Mit `--current` kommt ein zweiter Compilerstand hinzu.

```sh
python3 tools/verification/model-resolution-benchmark.py \
  --java "$JAVA_HOME/bin/java" --reference /abs/ili2c.jar \
  --baseline /abs/baseline/bin/interlis-compiler --current /abs/candidate/bin/interlis-compiler \
  --arp /abs/arp-source --arp-modern /abs/compiler-cache --arp-reference /abs/ili2c-cache \
  --edition 2.4 --cases B1 B2 B3 B6 B6typed B7 --out build/model-resolution-comparison
```

B1 prüft ein eigenständiges Modell, B2 lokale Imports, B3 einen warmen
HTTP-Cache, B6 viele Nachbardateien, B6typed zusätzlich benannte
Attributtypen und B7 kalte HTTP-Caches. Die HTTP-Fälle verwenden Loopback.
Die 2.3-Fälle B4/B5 verwenden `SO_ARP_SEin_Konfiguration_20250115.ili`
aus dem [gepinnten Modellrepository](https://github.com/sogis/sogis-interlis-repository/tree/efcb4dca75d9e7fd90a09939a76b1a817db67560/models/ARP).
Ihr Cachevergleich benötigt drei Indexdateien und die vier Quellen der
Closure aus demselben Repositoryzustand in beiden Cacheformaten.
Der Treiber leitet ARP-Netzwerkversuche während der Messung nicht weiter.
`--no-reference` misst nur die Produktlauncher. Der Treiber verlangt
derzeit die Referenz- und ARP-Pfadargumente auch bei reiner Produktmessung
oder synthetischer Fallauswahl. Für die ARP-Pfade genügen ohne ARP-Fälle
Pfade ausserhalb der Ausgabeordner.

Standard sind drei Warmups und zehn Messprozesse pro Fall und Launcher in
rotierender Reihenfolge. Warme HTTP-, Pin-, Offline- und Replay-Fälle
brauchen mindestens einen Warmup. Die Messung erfasst Wallzeit, CPU und
Peak-RSS des Kindprozesses sowie Exit, Ausgaben und HTTP-Requests. Im
Ausgabeverzeichnis stehen `runs.jsonl` und die zusammengefassten Statistiken.

## Validator-Paarvergleich

Baue zwei getrennte, saubere Worktrees mit demselben Java-25-JDK und je
`./gradlew :interlis-validator-cli:installDist`. Verwende hashgeprüfte
Messdaten mit `SHA256SUMS`. `tools/prepare-validator-benchmark.sh` lädt
öffentliche XTF- und Modelldaten in `build/validator-benchmark/inputs`.
`tools/benchmark-validator.sh prepare` erzeugt daraus `continue-inputs`
einschliesslich der synthetischen Skalar- und UNIQUE-Fälle.
Der AREA-Fall `area-24` bezieht seine Eingaben aus `p4/inputs` der
eingefrorenen Messdaten. Kopiere benötigte Eingabeverzeichnisse aus dem
Messarchiv in eine neue Messwurzel und verwende einen neuen Ausgabenamen.

```sh
export VALIDATOR_BENCHMARK_ROOT=/abs/new-measurements
tools/benchmark-validator.sh targeted /abs/baseline /abs/candidate geometry-check 4 \
  area-24/memory scalar-24/memory unique-four-23/memory
```

`targeted` verwendet ein ungewertetes Paar für vier Messpaare und zwei
ungewertete Paare für 20 Messpaare. B→C und C→B wechseln sich ab. Jeder
Lauf startet eine neue JVM und einen neuen Store. Die vollständige
Offlineprüfung verwendet `-Xms256m -Xmx2g -XX:+UseG1GC` und 300 Sekunden
Prozesslimit. Exit, Abschluss, Objektzahl, Verletzungen, Diagnosen,
offene Prüfungen und Store-Cleanup werden kontrolliert.

Laufdaten, Sollwertprüfungen und vollständige CLI-Berichte liegen im
gewählten Ausgabeordner. `results.md` fasst Wallzeit und Peak-RSS mit Median,
Spannweite und geometrischem C/B-Quotienten `R` zusammen. `U` bezeichnet die
obere Grenze des gepaarten zweiseitigen 95-%-t-Intervalls auf den
Logquotienten. Die Messung setzt vergleichbare Hardware, JDK,
Betriebssystem und Temp-Dateisystem voraus.

Bei einer Performance-Regression dienen vier Paare der Orientierung.
Für eine belastbare Freigabe prüfe 20 Paare, einen betroffenen Fall und
zwei unbetroffene Kontrollen. Für Zeitkontrollen gilt `U ≤ 1,02`.
Für den betroffenen Fall ohne Verbesserungsziel gilt zusätzlich `R ≤ 1`.
Bei einer geplanten Verbesserung gilt das vorab vereinbarte Ziel und
`U ≤ 1`. Für RSS-Kontrollen gelten `R ≤ 1,02` und `U ≤ 1,05`.
Für vorab definierte primäre RSS-Ziele gilt `R ≤ 1`. Geteilte CI-Runner
verwenden keine absoluten Zeit- oder RSS-Gates.
