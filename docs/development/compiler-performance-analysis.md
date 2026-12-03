# Performanceanalyse des Compilerpfads

Ausgangspunkt ist `550a7bd02a96b908ad738fcb39b9cd68fe53c7ff`, der zu
Beginn geprüfte Stand von `origin/main`. Die Referenz ili2c 5.6.8 stammt
aus [`e6f7ab6`](https://github.com/claeis/ili2c/commit/e6f7ab6dd5cdba29afc9b24866ecb98c057d82b2).
Die SHA-256 des Referenz-JARs lautet
`db7ae9eaef3dda2d6b6a2dcbb33144d58f8cfd5989beee8fe1e55d8f1b0b9f42`.

## Baseline

Gemessen am 3. Dezember 2026 auf einem MacBook Air M1 mit acht Kernen,
16 GiB RAM, macOS 15.8.1 (24H32), Netzbetrieb, Temurin 25.0.3+9 ARM64
und Python 3.9.6. Beide Programme laufen mit dem gleichen JDK und
Standardoptionen. Die installierte Gradle-Distribution war vor dem
ersten Prozess fertig. Die Tabelle verwendet die dritte Messreihe
`baseline-quiet/` mit allen Fällen und derselben Distribution. Während
dieser Reihe liefen keine Builds oder Reviews. Die Laststichproben
zeigen zeitweise Spotlight, macOS-Medienanalyse, Browser und Docker.
Die Messung auf dem laufenden Desktop bietet daher keine vollständige
Lastisolation. Alle Reihen und Stichproben bleiben verfügbar.

Die [Modellauflösungs-Benchmarks](compiler-model-resolution-performance.md)
definieren die Fälle und Cache-Inhalte. Jeder Fall rotiert die Compiler
innerhalb von drei vorbereitenden und zehn gemessenen Prozessen pro
Compiler. Ausgaben gehen in Dateien. Die Wall-Clock misst den ganzen
Aufruf via Python. `/usr/bin/time -l -p` liefert User- und Systemzeit
sowie Peak-RSS. Die ganze Prozesszeit umfasst JVM-Start, Klassenarbeit,
CLI und Compilerarbeit. Der lokale HTTP-Server kontrolliert Requests. Die beiden Cacheformate
enthalten hashgeprüfte gleiche Eingaben. B7 leert den jeweiligen
Compiler-Cache, während der Betriebssystem-Dateicache regulär weiterläuft. Gemessene
warme Läufe hatten keine Requests. B7 beschaffte Index und beide Modelle.
Der Prio-1-Stand liefert in B4, B4v und B5 Exit 1 und jeweils die
gleichen sieben `ILI-SEM-0010`-Namensraumdiagnosen. Ili2c akzeptiert
die Closure mit Exit 0. Das Sternchen markiert diese Fälle. Der Faktor
vergleicht hier zwei unterschiedliche fachliche Ausgänge. B1–B3 und B6–B7 liefern
beidseits Exit 0. Modellpin, Offline und Lock-Replay liefern Exit 0.

Zeit in ms als Median [Minimum, Maximum, p90 nach Nearest Rank]. CPU ist der
Median aus User plus System. RSS ist das höchste Peak-RSS in MiB.

| Fall | ili2c | interlis-compiler | Faktor | CPU ili2c / neu | RSS ili2c / neu |
|---|---:|---:|---:|---:|---:|
| B1 | 118 [116, 123, 118] | 268 [255, 293, 289] | 2.28 | 200 / 520 | 55.5 / 103.6 |
| B2 | 122 [118, 168, 124] | 301 [291, 697, 311] | 2.47 | 210 / 605 | 55.9 / 111.0 |
| B3 | 135 [133, 148, 139] | 316 [308, 333, 325] | 2.34 | 245 / 640 | 60.5 / 113.4 |
| B4 \* | 1022 [1013, 1150, 1075] | 864 [847, 992, 919] | 0.85 | 2535 / 2825 | 181.0 / 301.2 |
| B4v \* | 1026 [1010, 1148, 1112] | 870 [843, 1361, 1104] | 0.85 | 2530 / 2840 | 182.2 / 300.8 |
| B5 \* | 292 [282, 339, 335] | 774 [724, 867, 825] | 2.65 | 970 / 2490 | 129.0 / 217.4 |
| B6 | 854 [835, 892, 864] | 375 [362, 408, 395] | 0.44 | 2050 / 940 | 212.4 / 135.9 |
| B7 | 151 [148, 161, 159] | 420 [411, 451, 436] | 2.79 | 275 / 940 | 69.5 / 152.8 |
| pin | | 312 [306, 338, 325] | | 635 | 113.9 |
| offline | | 315 [304, 358, 336] | | 640 | 113.6 |
| replay | | 308 [305, 319, 316] | | 620 | 113.7 |

Die erste Reihe streute besonders in B3, B4 und B5. Dort lagen die
Mediane (ili2c / interlis-compiler) bei 171 / 380, 1305 / 1126 und
350 / 996 ms. Eine gezielte Zwischenreihe ergab 137 / 323, 1075 / 904
und 285 / 750 ms. Die vollständige dritte Reihe wiederholt auch B4v.
Bei B4v überlappen die beobachteten Bereiche. Der Medianabstand
quantifiziert deshalb keinen stabilen Vorteil im ausführlichen Modus.

### Baseline reproduzieren

Aus der Repositorywurzel mit den bereits vorbereiteten ARP-Quellen und
beiden Caches aus der Prio-1-Anleitung ausführen. Die ARP-Wurzel hat
SHA-256 `ca064853cfb332295094b4c110fd33ed0cd7182a299e7f1d7f995c453fff702c`.
Die temporäre Kopie
ändert nur die ARP-Exit-Erwartung für den Parameter `--baseline`,
der im Original auf den Stand vor Prio 1 zeigt.

```sh
export JAVA_HOME="$HOME/.sdkman/candidates/java/25.0.3-tem"
./gradlew :interlis-compiler-cli:installDist
study=build/compiler-performance-analysis
mkdir -p "$study"
cp -R interlis-compiler-cli/build/install/interlis-compiler "$study/baseline-dist"
sed 's/expected = 4 if compiler == "baseline" and case != "B5" else 1/expected = 1/' \
  tools/verification/model-resolution-benchmark.py > "$study/model-resolution-benchmark.py"
python3 "$study/model-resolution-benchmark.py" \
  --java "$JAVA_HOME/bin/java" --reference "$HOME/apps/ili2c-5.6.8/ili2c.jar" \
  --baseline "$study/baseline-dist/bin/interlis-compiler" \
  --arp build/model-resolution-benchmark/arp-source \
  --arp-modern "$HOME/.interlis-cache" --arp-reference "$HOME/.ilicache" \
  --out "$study/baseline"
```

Für die Zwischenreihe `--out "$study/baseline-repeat" --cases B3 B4 B5`
verwenden. Für die dritte Reihe `--out "$study/baseline-quiet"` und
die vollständige Fallauswahl verwenden. Der lokale Aufruf lief ohne
`PROBE_MODE` über `run-matrix.sh` und protokolliert zusätzlich dieselbe
Kommandozeile als `actualCommand` ausserhalb des Zeitfensters.
Die Verzeichnisse enthalten `runs.jsonl`,
Cachekopien und die Prozessausgaben. `baseline-dist.sha256` enthält
die Prüfsummen der gesamten Ausgangsdistribution. `provenance.txt`
hält die ARP- und Referenz-Prüfsummen sowie den Commitstempel im
gebauten CLI-JAR fest.

OpenCode 2.0.28 prüfte die Baseline mit `deepseek/deepseek-flash`
über den direkten DeepSeek-Provider. Beide Prüfungen rechneten die
B4-Mediane und das p90 aus den Einzelwerten der Zwischenreihe nach.
Der fokussierte Review akzeptierte Guard, Rotation und HTTP-Kontrolle.
Das ausführliche Review verlangte zusätzlich eine zusammenhängende
Reihe und eine genauere Dokumentation von Wrapper, ARP-Status und
Last. Die dritte Reihe und die oben genannten Nachweise beantworten
diese Befunde. Eine dauerhafte Parametrisierung des Skripts würde
für diesen Auftrag eine zusätzliche Änderung ohne Produktbedarf
einführen. Die lokale Kopie enthält ausschliesslich die geprüfte
Korrektur der alten Exit-Erwartung.
Der erneute fokussierte Review bestätigte die dritte Reihe sowie die
B4-, B4v- und B5-Werte, die ARP-Markierung und die Lastgrenze. Die
vollständigen Reviewprotokolle liegen lokal unter
`build/compiler-performance-analysis/review-baseline*.jsonl`.
