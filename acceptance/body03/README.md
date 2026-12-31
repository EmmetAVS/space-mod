# BODY-03 acceptance suite

Freeze record: `docs/verification/BODY-03/suite.md`.

| Where | What | Runs with |
| --- | --- | --- |
| `../src/test/java/body03/` | R1 to R6 | `./gradlew build` |
| `src/` | R7 against `core` at `5a9f2dc` | `body03Test` |
| `reference/generate.py` | writes `../src/test/resources/body03/states.csv` (standard library only) | by hand |

```sh
(cd acceptance && for m in *MANIFEST.sha256; do shasum -a 256 -c $m; done)
./gradlew build
./gradlew -I acceptance/body03/body03.init.gradle :acceptance:body03Test
```

`-Dbody03.seed` changes the sampling seed of the tests under `src/test` (default 3).
