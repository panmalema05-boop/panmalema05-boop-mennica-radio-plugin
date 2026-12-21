# Import and optimization provenance

This working repository was initialized from the source of the original build 227 (upstream commit `42a2fb9da10e25efb7382f7cbfa0fced2b3911cc`). The source files and resources of that commit were verified against their Git blob hashes. This is a new history, not a full clone of upstream history.

- `backup/build-227`: original Java sources and exact JAR.
- `optimization/r1-track-polling`: R1, adaptive current-track reads (15s empty, 5s active).
- `optimization/r2-pairing-status`: R2 adds adaptive paired-browser status checks (15s idle, 5s active, immediate on token/nick/mode changes).
- `main`: R2 and development CI. No release publishing or production deployments.

At each historical stage, `artifacts/mennica-radio.jar` is the exact reference JAR that was previously delivered, not a fresh CI artifact. R1/R2 were built locally by recompiling the changed classes into the verified original JAR; local JUnit results: R1 31/31; R2 36/36. Live Worker measurements and RuneLite end-to-end testing were not performed by CI.

| Reference | SHA-256 |
| --- | --- |
| 227 | 4a1e2d219959bef2b157cae05921c0ac4967dad6809c6e8dbb568e61409e78aa |
| R1 | 1f9251241001403cfff22fe3d54dfaac921e99d9c81253cfdb7234b056ee613a |
| R2 | 92ca4334ea65521e3cf9b52b19c7d43b983ee0020f93c1f0657b5adc11bc2874 |

Future changes should use Java sources, not decompiled classes or edits to binary JARs. The workflow compiles and tests the source and uploads its own fresh JAR and JUnit reports. It does not update the stored reference JAR automatically.
