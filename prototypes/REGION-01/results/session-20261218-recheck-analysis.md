# REGION-01 session analysis

Failures reported by the session: none

## Mapping: actual position against mapped position, at the end of every tick

| rows | max error m | over 1 mm | rows with the craft not ticking | max error m while frozen |
|---|---|---|---|---|
| 16632 | 0.000000 | 0 | 0 | – |

## Steps

| step | outcome | rating A | rating B | marks | max mapping error m |
|---|---|---|---|---|---|
| step09-kick300-1 | repeated | – | – | 0 | 0.000000 |
| step09-kick300-2 | repeated | – | – | 0 | 0.000000 |
| step09-kick300-3 | repeated | – | – | 0 | 0.000000 |
| step09-kick300-4 | repeated | – | – | 0 | 0.000000 |
| step09-kick300-5 | done | – | – | 0 | 0.000000 |
| step10-kick-empty-6 | skipped | – | – | 0 | – |
| step11-follow-7 | skipped | – | – | 0 | – |
| step12-follow-kick1-8 | skipped | – | – | 0 | – |
| step13-follow-kick10-9 | skipped | – | – | 0 | – |
| step14-float-10 | skipped | – | – | 0 | – |
| step15-jump-seated-11 | skipped | – | – | 0 | – |
| step16-jump-floating-12 | skipped | – | – | 0 | – |
| step17-coordinated-seated-13 | skipped | – | – | 0 | – |
| step18-coordinated-floating-14 | skipped | – | – | 0 | – |
| step19-spaced-seated-15 | done | – | – | 12 | 0.000000 |
| step20-spaced-floating-16 | done | – | – | 13 | 0.000000 |
| step21-drift-seated-17 | done | – | – | 0 | 0.000000 |
| step22-drift-floating-18 | done | – | – | 1 | 0.000000 |
| step23-auto-jump-19 | done | – | – | 0 | 0.000000 |
| step24-auto-coordinated-20 | skipped | – | – | 0 | 0.000000 |
| step25-auto-drift-21 | skipped | – | – | 0 | – |
| step26-auto-sprint-22 | skipped | – | – | 0 | – |
| step27-far-23 | skipped | – | – | 0 | – |
| step28-delay-24 | skipped | – | – | 0 | – |

## What each client drew

Delay and residual: the drawn relative position of the two craft against the server's, shifted by the
best single delay in universe time (the client's display clock). `any`: the motion was too slight to
measure a delay. Camera: distance from the eye the seated player should have.

| step | client | frames/s | delay ms | rms m | max m | relative speed m/s | note | camera m |
|---|---|---|---|---|---|---|---|---|
| step09-kick300-1 | PlayerA | 110 | 100 | 0.000 | 0.000 | 0.1 |  | 0.0000 |
| step09-kick300-1 | PlayerB | 112 | 100 | 0.000 | 0.000 | 0.1 |  | 0.0000 |
| step09-kick300-2 | PlayerA | 112 | 100 | 0.000 | 0.000 | 0.1 |  | – |
| step09-kick300-2 | PlayerB | 112 | 100 | 0.000 | 0.000 | 0.1 |  | 0.0000 |
| step09-kick300-3 | PlayerA | 111 | 100 | 0.000 | 0.000 | 0.1 |  | 0.0000 |
| step09-kick300-3 | PlayerB | 111 | 100 | 0.000 | 0.000 | 0.1 |  | 0.0000 |
| step09-kick300-4 | PlayerA | 111 | 100 | 0.000 | 0.000 | 0.1 |  | 0.0000 |
| step09-kick300-4 | PlayerB | 112 | 100 | 0.000 | 0.000 | 0.1 |  | 0.0000 |
| step09-kick300-5 | PlayerA | 110 | 100 | 0.000 | 0.000 | 0.1 |  | 0.0000 |
| step09-kick300-5 | PlayerB | 111 | 100 | 0.000 | 0.000 | 0.1 |  | 0.0000 |
| step19-spaced-seated-15 | PlayerA | 111 | any | 0.422 | 3.571 | 0.1 |  | 0.0000 |
| step19-spaced-seated-15 | PlayerB | 111 | any | 0.411 | 3.570 | 0.1 |  | 0.0000 |
| step20-spaced-floating-16 | PlayerA | 111 | any | 0.420 | 3.500 | 0.1 |  | – |
| step20-spaced-floating-16 | PlayerB | 111 | any | 0.377 | 3.569 | 0.1 |  | 0.0000 |
| step21-drift-seated-17 | PlayerA | 111 | 100 | 0.000 | 0.002 | 0.1 |  | – |
| step21-drift-seated-17 | PlayerB | 111 | 100 | 0.000 | 0.002 | 0.1 |  | 0.0000 |
| step22-drift-floating-18 | PlayerA | 111 | 100 | 0.000 | 0.001 | 0.1 |  | 0.0000 |
| step22-drift-floating-18 | PlayerB | 111 | 100 | 0.000 | 0.010 | 0.1 |  | 0.0000 |
| step23-auto-jump-19 | PlayerA | 111 | 100 | 0.000 | 0.001 | 0.1 |  | – |
| step23-auto-jump-19 | PlayerB | 110 | 100 | 0.000 | 0.002 | 0.1 |  | 0.0000 |
| step24-auto-coordinated-20 | PlayerA | 111 | 100 | 0.000 | 0.000 | 0.1 |  | – |
| step24-auto-coordinated-20 | PlayerB | 111 | 100 | 0.000 | 0.000 | 0.1 |  | 0.0000 |

## Recentring

Each client (A, B), within 2 s after the recentring. Residual and camera: as above, with the step's
fitted delay. Jump: the largest departure of a drawn craft, seen from the camera, from carrying on as
before (in brackets: the 2 s before the recentring). Bytes: per second to each client
(a+b), over the two seconds before, the two during and the two after.

| step | cause | coordinated | blocks | floating | states identical | pairwise change m | seats same | residual m | camera m | jump m (before) | adds, removals, seats | bytes/s |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 0.016; B 0.015 | A –; B 0.0000 | A 0.001 (0.000); B 0.000 (0.000) | none | 1060+1048 / 2794+2784 / 2790+2784 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 0.016; B 0.015 | A –; B 0.0000 | A 0.000 (0.001); B 0.000 (0.000) | none | 2794+2784 / 2790+2784 / 2799+2796 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 0.016; B 0.015 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 2790+2784 / 2799+2796 / 2784+2790 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 0.016; B 0.015 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 2799+2796 / 2784+2790 / 2751+2751 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.429; B 3.356 | A –; B 0.0000 | A 0.640 (0.000); B 0.760 (0.000) | none | 2784+2790 / 2751+2751 / 2918+2918 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.571; B 3.499 | A –; B 0.0000 | A 0.808 (0.640); B 0.843 (0.760) | none | 2751+2751 / 2918+2918 / 2840+2840 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.500; B 3.570 | A –; B 0.0000 | A 0.744 (0.808); B 0.874 (0.843) | none | 2918+2918 / 2840+2840 / 2829+2829 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.429; B 1.687 | A –; B 0.0000 | A 0.640 (0.744); B 0.398 (0.874) | none | 2840+2840 / 2829+2829 / 2840+2834 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.326; B 3.399 | A –; B 0.0000 | A 0.654 (0.640); B 0.569 (0.398) | none | 2829+2829 / 2840+2834 / 2840+2840 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.397; B 3.435 | A –; B 0.0000 | A 0.569 (0.654); B 0.586 (0.569) | none | 2840+2834 / 2840+2840 / 2860+2860 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.327; B 3.364 | A –; B 0.0000 | A 0.734 (0.569); B 0.569 (0.586) | none | 2840+2840 / 2860+2860 / 2840+2846 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.327; B 3.364 | A –; B 0.0000 | A 0.753 (0.734); B 0.679 (0.569) | none | 2860+2860 / 2840+2846 / 2834+2834 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.398; B 3.541 | A –; B 0.0000 | A 0.569 (0.753); B 0.860 (0.679) | none | 2840+2846 / 2834+2834 / 2840+2840 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.468; B 3.541 | A –; B 0.0000 | A 0.727 (0.569); B 0.870 (0.860) | none | 2834+2834 / 2840+2840 / 2840+2840 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.469; B 3.399 | A –; B 0.0000 | A 0.927 (0.727); B 0.851 (0.870) | none | 2840+2840 / 2840+2840 / 2834+2834 |
| step19-spaced-seated-15 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.504; B 3.399 | A –; B 0.0000 | A 0.774 (0.927); B 0.857 (0.851) | none | 2840+2840 / 2834+2834 / 1015+1010 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 0.016; B 0.014 | A –; B – | A 0.000 (0.000); B 15.466 (0.000) | none | 1111+1062 / 2833+2812 / 2815+2812 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 0.016; B 0.014 | A –; B – | A 0.000 (0.000); B 15.893 (15.466) | none | 2833+2812 / 2815+2812 / 2976+2978 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 0.016; B 0.014 | A –; B – | A 0.000 (0.000); B 15.893 (15.893) | none | 2815+2812 / 2976+2978 / 2904+2902 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 0.016; B 0.014 | A –; B – | A 0.000 (0.000); B 15.893 (14.826) | none | 2976+2978 / 2904+2902 / 2880+2872 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.500; B 3.534 | A –; B – | A 0.667 (0.000); B 17.476 (15.893) | none | 2904+2902 / 2880+2872 / 2768+2770 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.429; B 3.498 | A –; B – | A 0.640 (0.667); B 18.135 (17.476) | none | 2880+2872 / 2768+2770 / 2780+2788 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.464; B 0.014 | A –; B – | A 0.634 (0.640); B 18.362 (18.135) | none | 2768+2770 / 2780+2788 / 2862+2860 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.500; B 3.569 | A –; B – | A 0.731 (0.634); B 15.253 (18.362) | none | 2780+2788 / 2862+2860 / 2856+2860 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.362; B 1.656 | A –; B – | A 0.640 (0.731); B 16.000 (15.253) | none | 2862+2860 / 2856+2860 / 2856+2860 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.433; B 3.470 | A –; B – | A 0.569 (0.640); B 18.390 (16.000) | none | 2856+2860 / 2856+2860 / 2880+2860 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.362; B 3.470 | A –; B – | A 0.580 (0.569); B 15.360 (18.390) | none | 2856+2860 / 2880+2860 / 2862+2860 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.362; B 1.656 | A –; B – | A 0.640 (0.580); B 16.000 (15.360) | none | 2880+2860 / 2862+2860 / 2856+2860 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.398; B 3.399 | A –; B – | A 0.777 (0.640); B 18.316 (16.000) | none | 2862+2860 / 2856+2860 / 2894+2891 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.540; B 3.471 | A –; B – | A 0.821 (0.777); B 15.680 (18.316) | none | 2856+2860 / 2894+2891 / 2850+2859 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.469; B 3.542 | A –; B – | A 0.658 (0.821); B 16.000 (15.680) | none | 2894+2891 / 2850+2859 / 2868+2866 |
| step20-spaced-floating-16 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.398; B 3.364 | A –; B – | A 0.802 (0.658); B 16.000 (15.573) | none | 2850+2859 / 2868+2866 / 1026+1020 |
| step21-drift-seated-17 | session | true | 32 | 0 | true | 0.00e+00 | true | A 0.000; B 0.000 | A –; B 0.0000 | A 0.253 (0.209); B 0.000 (0.000) | none | 1180+1178 / 4578+4604 / 1182+1197 |
| step21-drift-seated-17 | session | false | 0 | 0 | true | 0.00e+00 | true | A 0.000; B 0.000 | A –; B 0.0000 | A 0.000 (0.158); B 0.000 (0.000) | none | 1182+1197 / 1416+1422 / 1402+1402 |
| step21-drift-seated-17 | drift-arrived | false | 0 | 0 | true | 0.00e+00 | true | A 0.000; B 0.000 | A –; B 0.0000 | A 0.109 (0.205); B 0.000 (0.000) | none | 3076+3092 / 1224+1243 / 1182+1198 |
| step21-drift-seated-17 | session | true | 128 | 0 | true | 0.00e+00 | true | A 0.000; B 0.002 | A –; B 0.0000 | A 0.001 (0.000); B 0.001 (0.000) | none | 1162+1162 / 14596+14596 / 1126+1120 |
| step21-drift-seated-17 | session | false | 0 | 0 | true | 0.00e+00 | true | A 0.000; B 0.000 | A –; B 0.0000 | A 0.098 (0.014); B 0.000 (0.002) | none | 1126+1120 / 3094+3116 / 3116+3122 |
| step21-drift-seated-17 | drift-arrived | false | 0 | 0 | true | 0.00e+00 | true | A 0.000; B 0.000 | A –; B 0.0000 | A 0.007 (0.056); B 0.000 (0.000) | none | 3102+3103 / 1264+1264 / 1182+1188 |
| step22-drift-floating-18 | session | true | 32 | 1 | true | 0.00e+00 | true | A 0.000; B 0.001 | A –; B – | A 0.000 (0.144); B 0.000 (0.000) | none | 1189+1190 / 4622+4604 / 1186+1180 |
| step22-drift-floating-18 | session | false | 0 | 1 | true | 0.00e+00 | true | A 0.000; B 0.000 | A –; B – | A 0.000 (0.000); B 0.014 (0.000) | none | 1186+1180 / 1430+1364 / 1527+1420 |
| step22-drift-floating-18 | drift-arrived | false | 0 | 1 | true | 0.00e+00 | true | A 0.000; B 0.000 | A 0.0000; B – | A 0.000 (0.000); B 0.015 (0.007) | none | 3124+1420 / 1394+1328 / 1260+1246 |
| step22-drift-floating-18 | session | true | 128 | 1 | true | 0.00e+00 | true | A 0.001; B 0.002 | A –; B – | A 1.197 (19.142); B 0.000 (0.000) | none | 1180+1180 / 14642+14702 / 1162+1196 |
| step22-drift-floating-18 | session | false | 0 | 1 | true | 0.00e+00 | true | A 0.000; B 0.000 | A –; B – | A 0.465 (0.362); B 0.045 (0.000) | none | 1162+1196 / 1406+1391 / 3171+1468 |
| step22-drift-floating-18 | drift-arrived | false | 0 | 1 | true | 0.00e+00 | true | A 0.000; B – | A –; B – | A 0.000 (0.700); B 0.058 (0.018) | A removed player=PlayerB; B removed craft=0e406707-9bf7-4a00-b5fa-760f1ff0948c; B removed player=PlayerA | 3100+1448 / 3018+1176 / 1180+940 |
| step23-auto-jump-19 | auto-jump | false | 64 | 0 | true | 0.00e+00 | true | A 0.001; B 0.001 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 3103+2958 / 7948+7948 / 1194+1194 |
| step23-auto-jump-19 | auto-jump | false | 64 | 0 | true | 0.00e+00 | true | A 0.001; B 0.001 | A –; B 0.0000 | A 0.000 (0.206); B 0.000 (0.000) | none | 3088+3110 / 7948+7948 / 1174+1174 |

## Kicks

| step | m/s | bytes/s before / after | client | delay ms | rms m | max m | seconds at that speed | farthest m |
|---|---|---|---|---|---|---|---|---|
| step09-kick300-1 | 300.0 | 1096+1070 / 1084+53125 | PlayerA | 90 | 1.543 | 2.652 | 0.3 | 120 |
| step09-kick300-1 | 300.0 | 1096+1070 / 1084+53125 | PlayerB | 90 | 1.220 | 3.009 | 0.3 | 119 |
| step09-kick300-2 | 300.0 | 1099+1070 / 1059+61481 | PlayerA | 90 | 1.241 | 2.620 | 0.2 | 119 |
| step09-kick300-2 | 300.0 | 1099+1070 / 1059+61481 | PlayerB | 95 | 1.704 | 3.260 | 0.2 | 115 |
| step09-kick300-3 | 300.0 | 1076+1070 / 1066+62114 | PlayerA | 90 | 1.588 | 2.987 | 0.3 | 117 |
| step09-kick300-3 | 300.0 | 1076+1070 / 1066+62114 | PlayerB | 85 | 1.304 | 2.148 | 0.3 | 119 |
| step09-kick300-4 | 300.0 | 1094+1070 / 12777+55203 | PlayerA | 90 | 1.221 | 3.047 | 0.3 | 117 |
| step09-kick300-4 | 300.0 | 1094+1070 / 12777+55203 | PlayerB | 85 | 1.013 | 1.720 | 0.2 | 117 |
| step09-kick300-5 | 300.0 | 1078+1070 / 1072+56499 | PlayerA | 90 | 1.554 | 2.731 | 0.3 | 120 |
| step09-kick300-5 | 300.0 | 1078+1070 / 1072+56499 | PlayerB | 90 | 1.559 | 2.770 | 0.3 | 119 |
| step23-auto-jump-19 | 4.0 | 1178+1174 / 2043+2095 | – | – | – | – | – | – |
| step23-auto-jump-19 | 4.0 | 1178+1174 / 2043+2095 | – | – | – | – | – | – |
| step23-auto-jump-19 | 4.0 | 1174+1174 / 2042+2100 | – | – | – | – | – | – |
| step23-auto-jump-19 | 4.0 | 1174+1174 / 2042+2100 | – | – | – | – | – | – |

## Marks

| player | step | seconds into the step |
|---|---|---|
| PlayerB | 19 | 15.5 |
| PlayerB | 19 | 17.0 |
| PlayerB | 19 | 18.8 |
| PlayerB | 19 | 20.8 |
| PlayerB | 19 | 22.6 |
| PlayerB | 19 | 24.5 |
| PlayerB | 19 | 26.6 |
| PlayerB | 19 | 28.7 |
| PlayerB | 19 | 30.6 |
| PlayerB | 19 | 32.6 |
| PlayerB | 19 | 34.6 |
| PlayerB | 19 | 36.6 |
| PlayerB | 20 | 9.7 |
| PlayerB | 20 | 10.7 |
| PlayerB | 20 | 12.3 |
| PlayerB | 20 | 14.4 |
| PlayerB | 20 | 20.4 |
| PlayerB | 20 | 22.4 |
| PlayerB | 20 | 24.5 |
| PlayerB | 20 | 26.4 |
| PlayerB | 20 | 28.4 |
| PlayerB | 20 | 30.5 |
| PlayerB | 20 | 32.5 |
| PlayerB | 20 | 34.6 |
| PlayerB | 20 | 36.8 |
| PlayerB | 22 | 3.2 |
