# REGION-01 session analysis

Failures reported by the session: none

## Mapping: actual position against mapped position, at the end of every tick

| rows | max error m | over 1 mm | rows with the craft not ticking | max error m while frozen |
|---|---|---|---|---|
| 357790 | 0.000000 | 0 | 1006 | – |

## Steps

| step | outcome | rating A | rating B | marks | max mapping error m |
|---|---|---|---|---|---|
| step01-pair-1 | done | – | – | 0 | 0.000000 |
| step02-drift-2 | done | – | – | 0 | 0.000000 |
| step03-cross-3 | done | – | – | 0 | 0.000000 |
| step04-tilted-4 | done | – | – | 0 | 0.000000 |
| step05-kick1-5 | done | – | – | 1 | 0.000000 |
| step06-kick10-6 | done | – | – | 0 | 0.000000 |
| step07-kick40-7 | done | – | – | 0 | 0.000000 |
| step08-kick100-8 | repeated | – | – | 0 | 0.000000 |
| step08-kick100-9 | done | – | – | 1 | 0.000000 |
| step09-kick300-10 | done | – | – | 1 | 0.000000 |
| step10-kick-empty-11 | done | – | – | 0 | 0.000000 |
| step11-follow-12 | repeated | – | – | 0 | 0.000000 |
| step11-follow-13 | done | – | – | 0 | 0.000000 |
| step12-follow-kick1-14 | done | – | – | 0 | 0.000000 |
| step13-follow-kick10-15 | done | – | – | 0 | 0.000000 |
| step14-float-16 | done | – | – | 0 | 0.000000 |
| step15-jump-seated-17 | done | – | – | 1 | 0.000000 |
| step16-jump-floating-18 | done | 2 | – | 2 | 0.000000 |
| step17-coordinated-seated-19 | done | – | 2 | 4 | 0.000000 |
| step18-coordinated-floating-20 | done | – | – | 2 | 0.000000 |
| step19-spaced-seated-21 | done | – | – | 2 | 0.000000 |
| step20-spaced-floating-22 | done | – | – | 4 | 0.000000 |
| step21-drift-seated-23 | done | – | – | 0 | 0.000000 |
| step22-drift-floating-24 | done | – | – | 1 | 0.000000 |
| step23-auto-jump-25 | done | – | – | 1 | 0.000000 |
| step24-auto-coordinated-26 | done | – | – | 0 | 0.000000 |
| step25-auto-drift-27 | done | – | – | 0 | 0.000000 |
| step26-auto-sprint-28 | done | – | – | 0 | 0.000000 |
| step27-far-29 | done | – | – | 0 | 0.000000 |
| step28-delay-30 | done | – | – | 2 | 0.000000 |

## What each client drew

Delay and residual: the drawn relative position of the two craft against the server's, shifted by the
best single delay in universe time (the client's display clock). `any`: the motion was too slight to
measure a delay. Camera: distance from the eye the seated player should have.

| step | client | frames/s | delay ms | rms m | max m | relative speed m/s | note | camera m |
|---|---|---|---|---|---|---|---|---|
| step01-pair-1 | PlayerA | 107 | 100 | 0.000 | 0.006 | 0.1 |  | 0.0000 |
| step01-pair-1 | PlayerB | 109 | 100 | 0.000 | 0.004 | 0.1 |  | 0.0000 |
| step02-drift-2 | PlayerA | 111 | 105 | 0.001 | 0.003 | 0.1 | 306 frames with time sped up or stopped | 0.0000 |
| step02-drift-2 | PlayerB | 111 | 105 | 0.001 | 0.003 | 0.1 | 304 frames with time sped up or stopped | 0.0000 |
| step03-cross-3 | PlayerA | 111 | 105 | 0.005 | 0.166 | 0.1 | 916 frames with time sped up or stopped | – |
| step03-cross-3 | PlayerB | 111 | 105 | 0.006 | 0.232 | 0.1 | 910 frames with time sped up or stopped | 0.0000 |
| step04-tilted-4 | PlayerA | 111 | 100 | 0.005 | 0.189 | 0.1 | 288 frames with time sped up or stopped | – |
| step04-tilted-4 | PlayerB | 111 | 105 | 0.004 | 0.165 | 0.1 | 294 frames with time sped up or stopped | – |
| step05-kick1-5 | PlayerA | 111 | 80 | 0.011 | 0.040 | 1.1 |  | – |
| step05-kick1-5 | PlayerB | 111 | 100 | 0.002 | 0.044 | 1.1 |  | – |
| step06-kick10-6 | PlayerA | 112 | 85 | 0.104 | 0.461 | 10.1 |  | – |
| step06-kick10-6 | PlayerB | 111 | 100 | 0.030 | 0.433 | 10.1 |  | – |
| step07-kick40-7 | PlayerA | 111 | 90 | 0.003 | 0.042 | 5.4 |  | – |
| step07-kick40-7 | PlayerB | 111 | 10 | 0.007 | 0.075 | 4.9 |  | – |
| step08-kick100-8 | PlayerA | 112 | 95 | 0.001 | 0.002 | 4.0 |  | – |
| step08-kick100-8 | PlayerB | 112 | 95 | 0.006 | 0.100 | 3.1 |  | 0.0000 |
| step08-kick100-9 | PlayerA | 111 | 100 | 0.001 | 0.002 | 5.8 |  | – |
| step08-kick100-9 | PlayerB | 112 | 5 | 0.006 | 0.038 | 8.1 |  | 0.0000 |
| step09-kick300-10 | PlayerA | 111 | 95 | 0.001 | 0.002 | 0.1 |  | – |
| step09-kick300-10 | PlayerB | 112 | 100 | 0.000 | 0.000 | 0.1 |  | 0.0000 |
| step10-kick-empty-11 | PlayerA | 109 | 90 | 0.001 | 0.002 | 5.6 |  | – |
| step10-kick-empty-11 | PlayerB | 109 | 10 | 0.006 | 0.085 | 7.3 |  | – |
| step11-follow-12 | PlayerA | 111 | any | 0.417 | 5.407 | 0.1 |  | – |
| step11-follow-12 | PlayerB | 111 | any | 0.424 | 5.518 | 0.1 |  | – |
| step11-follow-13 | PlayerA | 111 | 85 | 0.001 | 0.002 | 0.1 |  | – |
| step11-follow-13 | PlayerB | 110 | any | 0.255 | 5.111 | 0.1 |  | – |
| step12-follow-kick1-14 | PlayerA | 111 | 80 | 0.212 | 4.890 | 1.1 |  | 0.0000 |
| step12-follow-kick1-14 | PlayerB | 112 | 100 | 0.254 | 5.222 | 1.1 |  | 0.0000 |
| step13-follow-kick10-15 | PlayerA | 111 | 85 | 0.098 | 0.239 | 10.1 |  | 0.0000 |
| step13-follow-kick10-15 | PlayerB | 111 | 100 | 0.348 | 5.148 | 10.1 |  | 0.0000 |
| step14-float-16 | PlayerA | 111 | 95 | 0.001 | 0.002 | 0.1 | 2 frames with time sped up or stopped | 0.0000 |
| step14-float-16 | PlayerB | 112 | 100 | 0.000 | 0.001 | 0.1 | 3 frames with time sped up or stopped | 0.0000 |
| step15-jump-seated-17 | PlayerA | 111 | any | 0.135 | 4.590 | 0.1 |  | 0.0000 |
| step15-jump-seated-17 | PlayerB | 111 | any | 0.401 | 13.351 | 0.1 |  | 0.0000 |
| step16-jump-floating-18 | PlayerA | 111 | any | 0.371 | 12.780 | 0.1 |  | 0.0000 |
| step16-jump-floating-18 | PlayerB | 111 | any | 0.413 | 13.920 | 0.1 |  | – |
| step17-coordinated-seated-19 | PlayerA | 111 | 80 | 0.004 | 0.012 | 0.1 |  | – |
| step17-coordinated-seated-19 | PlayerB | 111 | 80 | 0.004 | 0.011 | 0.1 |  | 0.0000 |
| step18-coordinated-floating-20 | PlayerA | 112 | 80 | 0.004 | 0.012 | 0.1 |  | 0.0000 |
| step18-coordinated-floating-20 | PlayerB | 111 | 85 | 0.004 | 0.012 | 0.1 |  | 0.0000 |
| step19-spaced-seated-21 | PlayerA | 111 | any | 0.366 | 3.502 | 0.1 |  | – |
| step19-spaced-seated-21 | PlayerB | 111 | any | 0.418 | 3.468 | 0.1 |  | 0.0000 |
| step20-spaced-floating-22 | PlayerA | 111 | any | 0.396 | 3.534 | 0.1 |  | – |
| step20-spaced-floating-22 | PlayerB | 111 | any | 0.424 | 3.539 | 0.1 |  | 0.0000 |
| step21-drift-seated-23 | PlayerA | 112 | 100 | 0.009 | 0.226 | 0.1 |  | – |
| step21-drift-seated-23 | PlayerB | 111 | 100 | 0.000 | 0.001 | 0.1 |  | 0.0000 |
| step22-drift-floating-24 | PlayerA | 111 | 65 | 0.013 | 0.251 | 0.1 |  | – |
| step22-drift-floating-24 | PlayerB | 111 | 100 | 0.000 | 0.001 | 0.1 |  | 0.0000 |
| step23-auto-jump-25 | PlayerA | 111 | 90 | 0.001 | 0.002 | 0.1 |  | – |
| step23-auto-jump-25 | PlayerB | 111 | 100 | 0.000 | 0.001 | 0.1 |  | 0.0000 |
| step24-auto-coordinated-26 | PlayerA | 111 | 95 | 0.005 | 0.105 | 0.1 |  | – |
| step24-auto-coordinated-26 | PlayerB | 111 | 100 | 0.000 | 0.000 | 0.1 |  | 0.0000 |
| step25-auto-drift-27 | PlayerA | 111 | 90 | 0.001 | 0.002 | 0.1 |  | – |
| step25-auto-drift-27 | PlayerB | 111 | 100 | 0.000 | 0.000 | 0.1 |  | 0.0000 |
| step26-auto-sprint-28 | PlayerA | 112 | 105 | 0.005 | 0.168 | 0.1 | 88 frames with time sped up or stopped | – |
| step26-auto-sprint-28 | PlayerB | 111 | 105 | 0.006 | 0.218 | 0.1 | 88 frames with time sped up or stopped | 0.0000 |
| step27-far-29 | PlayerA | 111 | 100 | 0.002 | 0.044 | 1.1 |  | – |
| step27-far-29 | PlayerB | 111 | 100 | 0.002 | 0.044 | 1.1 |  | 0.0000 |
| step28-delay-30 | PlayerA | 111 | any | 0.117 | 4.545 | 0.1 |  | – |
| step28-delay-30 | PlayerB | 111 | any | 0.209 | 5.956 | 0.1 |  | 0.0000 |

## Recentring

Each client (A, B), within 2 s after the recentring. Residual and camera: as above, with the step's
fitted delay. Jump: the largest departure of a drawn craft, seen from the camera, from carrying on as
before (in brackets: the 2 s before the recentring). Bytes: per second to each client
(a+b), over the two seconds before, the two during and the two after.

| step | cause | coordinated | blocks | floating | states identical | pairwise change m | seats same | residual m | camera m | jump m (before) | adds, removals, seats | bytes/s |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| step11-follow-12 | session | false | 25 | 0 | true | 7.28e-12 | true | A 5.407; B 5.518 | A –; B – | A 0.791 (0.057); B 1.020 (0.001) | none | 1198+1350 / 2592+4172 / 1042+1078 |
| step11-follow-13 | session | false | 25 | 0 | true | 0.00e+00 | true | A 0.002; B 5.444 | A –; B – | A 0.664 (0.000); B 0.890 (0.000) | none | 1083+1061 / 2748+4438 / 1022+1022 |
| step12-follow-kick1-14 | session | false | 25 | 0 | true | 7.28e-12 | true | A 5.388; B 5.555 | A –; B – | A 1.001 (0.000); B 1.095 (0.000) | none | 1112+1126 / 2808+4474 / 1134+1107 |
| step13-follow-kick10-15 | session | false | 25 | 0 | true | 7.28e-12 | true | A 0.003; B 5.518 | A –; B – | A 0.256 (0.906); B 1.029 (0.000) | none | 997+997 / 2686+4391 / 985+960 |
| step15-jump-seated-17 | session | false | 16 | 0 | true | 0.00e+00 | true | A 0.009; B 0.016 | A 0.0000; B – | A 0.000 (0.000); B 0.000 (0.000) | none | 1042+1052 / 2790+2844 / 1042+1042 |
| step15-jump-seated-17 | session | false | 16 | 0 | true | 0.00e+00 | true | A 0.009; B 0.016 | A 0.0000; B – | A 0.001 (0.000); B 0.000 (0.000) | none | 1042+1042 / 2778+2778 / 1048+1042 |
| step15-jump-seated-17 | session | false | 64 | 0 | true | 0.00e+00 | true | A 0.009; B 0.017 | A 0.0000; B – | A 0.000 (0.000); B 0.000 (0.000) | none | 1062+1100 / 7791+7794 / 1030+1082 |
| step15-jump-seated-17 | session | false | 64 | 0 | true | 0.00e+00 | true | A 4.590; B 13.358 | A 0.0000; B – | A 0.852 (0.000); B 2.876 (0.000) | none | 1006+1006 / 7738+7738 / 1086+1080 |
| step15-jump-seated-17 | session | false | 256 | 0 | true | 0.00e+00 | true | A 0.009; B 0.016 | A 0.0000; B – | A 0.000 (0.000); B 0.000 (0.000) | A removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; A removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; A removed player=PlayerB; A added player=PlayerB; A seat player=PlayerA;from=af806fe4-d7c3-47d4-81d9-04db790649d7/0;to=none; A seat player=PlayerB;from=38d63a7a-a841-486e-bdeb-89218fdc7576/0;to=none; A removed player=PlayerB; A added player=PlayerB; A added craft=bb2992aa-9fe8-4d60-a198-a8e9ac3aaf2d; A added craft=de6bec49-b186-4cfc-a79f-78c62d6e4353; A seat player=PlayerA;from=none;to=af806fe4-d7c3-47d4-81d9-04db790649d7/0; A seat player=PlayerB;from=none;to=38d63a7a-a841-486e-bdeb-89218fdc7576/0; B removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; B removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; B removed player=PlayerA; B added player=PlayerA; B seat player=PlayerB;from=38d63a7a-a841-486e-bdeb-89218fdc7576/0;to=none; B seat player=PlayerA;from=af806fe4-d7c3-47d4-81d9-04db790649d7/0;to=none; B removed player=PlayerA; B added player=PlayerA; B added craft=7a8b7ef0-970b-45a6-9fee-fe34ff4df607; B added craft=26ee7b35-4c18-4178-82aa-970dd4e96778; B seat player=PlayerB;from=none;to=38d63a7a-a841-486e-bdeb-89218fdc7576/0; B seat player=PlayerA;from=none;to=af806fe4-d7c3-47d4-81d9-04db790649d7/0 | 1006+1012 / 26618+26618 / 1908+1914 |
| step15-jump-seated-17 | session | false | 256 | 0 | true | 0.00e+00 | true | A 0.009; B 0.016 | A 0.0000; B – | A 0.003 (0.003); B 0.003 (0.003) | A removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; A added craft=852f6ace-7caf-4b9c-85d1-d5336ce44834; A removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; A added craft=1485660f-fe98-4935-a18d-ceb8f38d347a; A removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; A added craft=8f25e4af-97a8-4e51-90fd-87c904a70d20; A removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; A added craft=a986a6b2-5569-40d3-80f0-9fc21f974642; A removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; A added craft=db57d9cf-0d92-4d7b-abdc-0a8c742f66ce; A removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; A added craft=912177a7-6d74-429b-b5b3-ab43646e79d9; A removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; A added craft=486aaa2d-543c-4723-bf99-a45e47aa1056; A removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; A added craft=3da8e8d6-0f9c-4c8c-ae33-1c61fae040e8; A removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; A removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; A removed player=PlayerB; A added player=PlayerB; A added craft=30c8fb2a-1f6d-4757-bbbc-24be844b41e8; A added craft=76c20e4b-2c4a-4ec2-8112-c3b7ac912a50; B removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; B added craft=d376e1a4-b905-4fb9-b7be-d7b868713e81; B removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; B added craft=991442dd-8bce-4340-a424-640c9cdb848a; B removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; B added craft=15cb1f92-9b11-4ca3-ab72-4d99979f4018; B removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; B added craft=c74031b7-d27e-4564-ac8c-4950dd7f802e; B removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; B added craft=1c427c9a-3ef5-4249-aa91-791902c1e31e; B removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; B added craft=cb97b87e-52c6-4151-bcc3-799549f9a9bf; B removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; B added craft=13fcdcd5-9a8e-479a-a641-b8cf8843f5dd; B removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; B added craft=77dbfdb6-a8dc-44aa-b389-4dd766ed885c; B removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; B removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; B removed player=PlayerA; B added player=PlayerA; B added craft=a626c1d0-9903-4044-8a43-6e5ee1b7ac67; B added craft=2b2f0d11-c82c-403b-9a05-7e0f83af68b5 | 17382+17382 / 34630+34630 / 1000+1000 |
| step15-jump-seated-17 | session | false | 1024 | 0 | true | 0.00e+00 | true | A 0.010; B 0.017 | A 0.0000; B – | A 0.000 (0.000); B 0.291 (0.000) | A removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; A removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; A removed player=PlayerB; A seat player=PlayerA;from=af806fe4-d7c3-47d4-81d9-04db790649d7/0;to=none; A added player=PlayerB; A added craft=b63e9bb7-bfda-4b98-ad33-05c7de6ef111; A added craft=2b095fe9-eeff-4e80-b6ad-07ceda2d5d6a; A removed player=PlayerB; A seat player=PlayerA;from=none;to=af806fe4-d7c3-47d4-81d9-04db790649d7/0; A added player=PlayerB; B removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; B removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; B removed player=PlayerA; B added player=PlayerA; B added craft=80d8a4f8-109b-486a-9217-855e9f088394; B added craft=d9393b75-17f5-4ca3-bd34-c2d6cf46676e; B removed player=PlayerA; B added player=PlayerA | 1046+1052 / 34610+34558 / 9593+9578 |
| step15-jump-seated-17 | session | false | 1024 | 0 | true | 0.00e+00 | true | A 0.011; B 0.018 | A 0.0000; B – | A 0.003 (0.003); B 1008.105 (0.531) | A removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; A added craft=88e7db8a-d2b7-48e2-8441-37de5d79db03; A removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; A added craft=ed217434-304d-479f-b065-eae07b226c01; A removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; A added craft=0b715df5-418e-482c-b785-f439975c3b18; A removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; A added craft=524bd2d0-0994-41cb-af75-db5657062859; A removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; A added craft=35b92aeb-0699-4ab6-8794-82b187384036; A removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; A added craft=4b496db4-2ba3-4298-ac83-1f60df12053e; A removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; A removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; A removed player=PlayerB; A added player=PlayerB; A added craft=15cfcc3b-a6ed-4232-bc58-624a694cd4fc; A removed player=PlayerB; A added player=PlayerB; A added craft=8cbc3989-4ce4-472d-8924-eade45c2ed88; B removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; B added craft=407511c5-2c12-4970-ba12-3c6f7a3bff28; B removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; B added craft=9ef1ec73-c513-467b-bd97-f52b3c1f7453; B removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; B added craft=32081368-376d-4019-b33e-69c055fa03e9; B removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; B added craft=15969abc-5482-44d7-a553-5bd0e389fd53; B removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; B added craft=f32803fc-6828-4ee5-aca3-1fcebe0c778b; B removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; B added craft=21390ed8-50e2-4e6e-8792-c67546c49155; B removed craft=af806fe4-d7c3-47d4-81d9-04db790649d7; B removed craft=38d63a7a-a841-486e-bdeb-89218fdc7576; B removed player=PlayerA; B seat player=PlayerB;from=38d63a7a-a841-486e-bdeb-89218fdc7576/0;to=none; B added player=PlayerA; B added craft=f239e6a7-36c5-485c-a24f-1ae499719d48; B removed player=PlayerA; B added player=PlayerA; B added craft=edad4adb-9e3e-460b-a103-94dc9dc10a36; B seat player=PlayerB;from=none;to=38d63a7a-a841-486e-bdeb-89218fdc7576/0 | 17455+17382 / 40388+40290 / 925+922 |
| step16-jump-floating-18 | session | false | 16 | 1 | true | 0.00e+00 | true | A 0.017; B 0.015 | A 0.0000; B – | A 0.000 (0.000); B 16.000 (0.000) | none | 1080+996 / 2782+2752 / 1029+996 |
| step16-jump-floating-18 | session | false | 16 | 1 | true | 0.00e+00 | true | A 0.017; B 0.015 | A 0.0000; B – | A 0.000 (0.000); B 16.000 (0.000) | none | 1007+996 / 2755+2758 / 1058+1058 |
| step16-jump-floating-18 | session | false | 64 | 1 | true | 0.00e+00 | true | A 0.017; B 0.015 | A 0.0000; B – | A 0.000 (0.000); B 64.000 (0.000) | none | 996+996 / 7770+7767 / 990+984 |
| step16-jump-floating-18 | session | false | 64 | 1 | true | 0.00e+00 | true | A 13.640; B 13.920 | A 0.0000; B – | A 2.173 (0.001); B 64.000 (0.000) | none | 966+960 / 7716+7713 / 1033+985 |
| step16-jump-floating-18 | session | false | 256 | 1 | true | 0.00e+00 | true | A 0.017; B 0.015 | A 0.0000; B – | A 0.000 (0.000); B 0.000 (0.000) | A removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; A removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; A removed player=PlayerB; A seat player=PlayerA;from=0bc6e1f4-aed4-46a7-ac83-d2905585a797/0;to=none; A added player=PlayerB; A added craft=5aaa6186-09dd-45bf-b667-edc2e7d49dad; A added craft=7f39889b-d0af-4614-9fb9-5615c2fd85df; A seat player=PlayerA;from=none;to=0bc6e1f4-aed4-46a7-ac83-d2905585a797/0; B removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; B removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; B removed player=PlayerA; B added player=PlayerA; B seat player=PlayerA;from=0bc6e1f4-aed4-46a7-ac83-d2905585a797/0;to=none; B added craft=1208d850-f171-405a-ab28-a21511af79bb; B added craft=6edac0e9-2e88-4132-b4e6-bd2996f9a0f3; B seat player=PlayerA;from=none;to=0bc6e1f4-aed4-46a7-ac83-d2905585a797/0 | 966+966 / 27040+27042 / 5090+5166 |
| step16-jump-floating-18 | session | false | 256 | 1 | true | 0.00e+00 | true | A 0.017; B 0.015 | A 0.0000; B – | A 0.004 (0.003); B 0.002 (0.002) | A removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; A added craft=03b50bc0-6245-46d9-8903-e67727676988; A removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; A added craft=89c59096-c547-4012-bf88-a747c0e5b986; A removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; A added craft=549e66e7-08e4-4def-8888-2e88473cb1ba; A removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; A added craft=efca8664-0386-402a-9fd3-c036fa71d1a3; A removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; A added craft=379a5821-9a8a-4f1b-8f8b-08e37d6976ca; A removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; A added craft=3d647905-2c6a-4945-bfff-00d0151f68ab; A removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; A removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; A removed player=PlayerB; A added player=PlayerB; A added craft=5135223e-1c25-4d94-8fbc-eb996e643de3; A added craft=40142f3e-2ec5-41bf-95f9-2c50e71ac887; A removed player=PlayerB; A added player=PlayerB; B removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; B added craft=5e3cad85-39da-465b-abe3-c1b31f18710f; B removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; B added craft=c78aab92-2763-47b1-a62f-8c50523610da; B removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; B added craft=12ab3954-8cfc-4edb-a525-9e8f3dff2887; B removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; B added craft=3ccc40f6-8bac-48e9-a647-815babdddf18; B removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; B added craft=46db858e-47fe-41ec-9595-d72fde8fc2af; B removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; B added craft=aa87e768-1cce-41ce-b2a3-756a5e986e85; B removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; B removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; B removed player=PlayerA; B added player=PlayerA; B added craft=dd8e9fab-6109-46e8-b8e9-369ffda7ddf0; B added craft=e29a4207-0b96-4d2e-9fcc-a39abad6716d; B removed player=PlayerA; B removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; B removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; B added player=PlayerA; B seat player=PlayerA;from=0bc6e1f4-aed4-46a7-ac83-d2905585a797/0;to=none; B added craft=9fa1f988-78ea-4b5a-ac86-a0cd98ac5801; B added craft=9a27d192-840e-4cd5-98ba-3f90eb95fe9b; B seat player=PlayerA;from=none;to=0bc6e1f4-aed4-46a7-ac83-d2905585a797/0 | 17556+17556 / 31100+31414 / 960+960 |
| step16-jump-floating-18 | session | false | 1024 | 1 | true | 0.00e+00 | true | A 0.017; B 0.016 | A –; B – | A 0.131 (23.372); B 0.000 (0.000) | A removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; A removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; A removed player=PlayerB; A added player=PlayerB; A seat player=PlayerA;from=0bc6e1f4-aed4-46a7-ac83-d2905585a797/0;to=none; A added craft=b467bfa6-3b31-4541-9216-e46be2ee7f7f; A added craft=46c43f53-1285-47c7-9e1e-37d40b0ccf33; A seat player=PlayerA;from=none;to=0bc6e1f4-aed4-46a7-ac83-d2905585a797/0; A removed player=PlayerB; A added player=PlayerB; B removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; B removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; B removed player=PlayerA; B added player=PlayerA; B added craft=70ac97fd-9598-4989-abb3-4c1e9db83a75; B added craft=1fd83a5f-82c5-43f5-b290-2e34c27dd80f; B removed player=PlayerA; B added player=PlayerA | 960+1002 / 34546+34624 / 5084+5078 |
| step16-jump-floating-18 | session | false | 1024 | 1 | true | 0.00e+00 | true | A 0.018; B 0.018 | A –; B – | A 0.003 (0.003); B 0.003 (0.003) | A removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; A added craft=fde5203e-6b4a-4f85-9a85-ccb5d722d783; A removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; A added craft=23812bb8-ed1d-4202-8edd-1bd5a4007706; A removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; A added craft=6a053f74-5a54-4d0f-a26d-795d61ecf2d0; A removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; A added craft=3e86947d-b6a5-4ff8-be2e-26bdaf68d29c; A removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; A added craft=ffe1b223-6421-4d99-b810-2540d84982eb; A removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; A added craft=5a78817a-b6ef-40d2-a4dd-4113a004d909; A removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; A removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; A removed player=PlayerB; A added player=PlayerB; A removed player=PlayerB; A seat player=PlayerA;from=0bc6e1f4-aed4-46a7-ac83-d2905585a797/0;to=none; A added player=PlayerB; A added craft=77168918-b98a-4ba8-aa4c-bd842b0d614d; A added craft=341e2333-a630-4e04-b9fe-445b3a642168; A seat player=PlayerA;from=none;to=0bc6e1f4-aed4-46a7-ac83-d2905585a797/0; B removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; B added craft=b4224587-67a3-4eed-b3b6-e483eef0e08c; B removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; B added craft=4c56855f-3c21-4a80-9f85-cda200ff3249; B removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; B added craft=434bc986-3692-49e8-8b15-b989cefb792c; B removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; B added craft=2381c222-9599-447d-8c30-f6a87fcb758d; B removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; B added craft=a46fb729-38f1-4636-b3e8-f70625072b6e; B removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; B added craft=dd611cc2-494b-405f-8520-d7faa61afe43; B removed craft=0bc6e1f4-aed4-46a7-ac83-d2905585a797; B removed craft=d1ed4e2f-24fe-49f5-9bd3-c265ad246a47; B removed player=PlayerA; B added player=PlayerA; B removed player=PlayerA; B added player=PlayerA; B added craft=b952e4e3-3fde-4e59-9b39-4444e44c0a38; B added craft=25b04799-0db6-4ed1-9c67-c860e036ff04 | 17562+17556 / 36959+36970 / 906+936 |
| step17-coordinated-seated-19 | session | true | 16 | 0 | true | 0.00e+00 | true | A 0.002; B 0.001 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.001) | none | 1066+1044 / 2823+2780 / 1050+1044 |
| step17-coordinated-seated-19 | session | true | 16 | 0 | true | 0.00e+00 | true | A 0.002; B 0.001 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 1073+1069 / 2780+2780 / 1044+1044 |
| step17-coordinated-seated-19 | session | true | 64 | 0 | true | 0.00e+00 | true | A 0.002; B 0.001 | A –; B 0.0000 | A 0.001 (0.000); B 0.001 (0.000) | none | 1044+1044 / 7782+7782 / 1020+1020 |
| step17-coordinated-seated-19 | session | true | 64 | 0 | true | 0.00e+00 | true | A 0.002; B 0.001 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 1008+1014 / 7806+7740 / 1002+1012 |
| step17-coordinated-seated-19 | session | true | 256 | 0 | true | 0.00e+00 | true | A 0.006; B 0.004 | A –; B 0.0000 | A 0.329 (0.166); B 0.000 (0.000) | A removed craft=d261e54b-1160-456b-9e52-f645391c00e1; A removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; A removed player=PlayerB; A added player=PlayerB; A seat player=PlayerA;from=d261e54b-1160-456b-9e52-f645391c00e1/0;to=none; A seat player=PlayerB;from=dfe122dc-1a68-4d5a-ba00-470201e5f134/0;to=none; A added craft=ed3f38a2-07fa-49af-b1fe-79974e878449; A added craft=19bedbca-1ec2-4eba-bf38-0f399caf9e06; A seat player=PlayerA;from=none;to=d261e54b-1160-456b-9e52-f645391c00e1/0; A seat player=PlayerB;from=none;to=dfe122dc-1a68-4d5a-ba00-470201e5f134/0; B removed craft=d261e54b-1160-456b-9e52-f645391c00e1; B removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; B removed player=PlayerA; B added player=PlayerA; B seat player=PlayerB;from=dfe122dc-1a68-4d5a-ba00-470201e5f134/0;to=none; B seat player=PlayerA;from=d261e54b-1160-456b-9e52-f645391c00e1/0;to=none; B added craft=d7702a8f-036c-46d1-a010-25f6b6164b56; B added craft=17219121-b0dc-4122-8e18-c92b41411798; B seat player=PlayerB;from=none;to=dfe122dc-1a68-4d5a-ba00-470201e5f134/0; B seat player=PlayerA;from=none;to=d261e54b-1160-456b-9e52-f645391c00e1/0 | 1002+1036 / 27110+27062 / 8428+8440 |
| step17-coordinated-seated-19 | session | true | 256 | 0 | true | 0.00e+00 | true | A 0.012; B 0.011 | A –; B 0.0000 | A 0.003 (0.003); B 0.003 (0.003) | A removed craft=d261e54b-1160-456b-9e52-f645391c00e1; A added craft=5c05a4f2-ec19-4682-932c-a5c47e7f96c5; A removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; A added craft=d7cf50c7-91a9-4f52-886d-0e1f318c185f; A removed craft=d261e54b-1160-456b-9e52-f645391c00e1; A added craft=38f631df-f6c6-463e-bd27-19e61dab0ada; A removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; A added craft=950cada7-5547-4e2d-9f94-0cbb06986697; A removed craft=d261e54b-1160-456b-9e52-f645391c00e1; A added craft=b1dd27ec-e5f6-4c8c-89f8-24175b8c6151; A removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; A added craft=19386337-8112-44f8-9e48-440e6fb74cd3; A removed craft=d261e54b-1160-456b-9e52-f645391c00e1; A added craft=bdf80776-93a4-4c88-b372-7a30f4f08ed4; A removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; A added craft=bcd1f3d3-3b5f-4790-b0f3-13d4149573a8; A removed craft=d261e54b-1160-456b-9e52-f645391c00e1; A removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; A removed player=PlayerB; A seat player=PlayerA;from=d261e54b-1160-456b-9e52-f645391c00e1/0;to=none; A added player=PlayerB; A added craft=df7e2e33-4e52-4e53-87c5-4cac32c1abeb; A added craft=a35b3a61-5910-46b3-b139-44841ae92460; A removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; A removed craft=d261e54b-1160-456b-9e52-f645391c00e1; A removed player=PlayerB; A added player=PlayerB; A seat player=PlayerB;from=dfe122dc-1a68-4d5a-ba00-470201e5f134/0;to=none; A added craft=c35a0bb8-475c-4d78-8beb-6171accfe87e; A added craft=405bd609-a1c7-4921-bb5a-66a3df91c2b1; A seat player=PlayerA;from=none;to=d261e54b-1160-456b-9e52-f645391c00e1/0; A seat player=PlayerB;from=none;to=dfe122dc-1a68-4d5a-ba00-470201e5f134/0; B removed craft=d261e54b-1160-456b-9e52-f645391c00e1; B added craft=e406888c-00a3-4261-a71a-6209f99cb5e3; B removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; B added craft=7f857dc2-136a-44b7-8fcc-98ba6798101d; B removed craft=d261e54b-1160-456b-9e52-f645391c00e1; B added craft=eb9e9b17-b98d-4df8-887a-71cf64fd7803; B removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; B added craft=3ed6009e-b0dd-4749-9547-4425bf14dbc5; B removed craft=d261e54b-1160-456b-9e52-f645391c00e1; B added craft=697c42e3-f8f3-4568-890c-7388dd490699; B removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; B added craft=d35ab7ef-2148-4cfc-b241-0a21e5e69fb4; B removed craft=d261e54b-1160-456b-9e52-f645391c00e1; B added craft=5f4de25f-a707-494b-a740-7c8f7f1def27; B removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; B added craft=dbc678ee-1cd5-4e8c-8151-4be8191086ee; B removed craft=d261e54b-1160-456b-9e52-f645391c00e1; B removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; B removed player=PlayerA; B added player=PlayerA; B added craft=54325682-0cde-4340-ae7c-aa8b03835037; B added craft=205eaf39-87b0-4985-9e6d-5736af919c0f; B removed player=PlayerA; B added player=PlayerA | 17464+17458 / 28188+27907 / 1002+1002 |
| step17-coordinated-seated-19 | session | true | 1024 | 0 | true | 0.00e+00 | true | A 0.008; B 0.004 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | A removed craft=d261e54b-1160-456b-9e52-f645391c00e1; A removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; A removed player=PlayerB; A added player=PlayerB; A seat player=PlayerA;from=d261e54b-1160-456b-9e52-f645391c00e1/0;to=none; A seat player=PlayerB;from=dfe122dc-1a68-4d5a-ba00-470201e5f134/0;to=none; A added craft=a19a1157-07e5-4083-a3e1-8dffe66241a9; A added craft=43ab43ee-ced3-413a-95b3-6e3d07b948ee; A seat player=PlayerA;from=none;to=d261e54b-1160-456b-9e52-f645391c00e1/0; A seat player=PlayerB;from=none;to=dfe122dc-1a68-4d5a-ba00-470201e5f134/0; B removed craft=d261e54b-1160-456b-9e52-f645391c00e1; B removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; B removed player=PlayerA; B seat player=PlayerB;from=dfe122dc-1a68-4d5a-ba00-470201e5f134/0;to=none; B added player=PlayerA; B seat player=PlayerA;from=d261e54b-1160-456b-9e52-f645391c00e1/0;to=none; B added craft=619230d2-9eeb-423c-86fc-8c97683f88c5; B added craft=d4988b8f-513c-4c71-8aa2-9a1aee6f9f32; B seat player=PlayerB;from=none;to=dfe122dc-1a68-4d5a-ba00-470201e5f134/0; B seat player=PlayerA;from=none;to=d261e54b-1160-456b-9e52-f645391c00e1/0 | 1002+1002 / 34436+34346 / 8348+8348 |
| step17-coordinated-seated-19 | session | true | 1024 | 0 | true | 0.00e+00 | true | A 0.012; B 0.011 | A –; B 0.0000 | A 0.064 (0.003); B 0.054 (0.003) | A removed craft=d261e54b-1160-456b-9e52-f645391c00e1; A added craft=478c9680-056e-4677-a557-2b872a373cea; A removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; A added craft=d379bb14-afba-482c-be36-75a3caa0a0ad; A removed craft=d261e54b-1160-456b-9e52-f645391c00e1; A added craft=bbfacf5e-0cbf-423f-901e-3ed9d7dc4bae; A removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; A added craft=435ecdbb-737d-4968-9122-5c8fca713b95; A removed craft=d261e54b-1160-456b-9e52-f645391c00e1; A added craft=2b534d6d-993f-43f4-a7f6-2ffefec83278; A removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; A added craft=b4d819b1-4bda-4037-897a-72faeed78475; A removed craft=d261e54b-1160-456b-9e52-f645391c00e1; A removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; A removed player=PlayerB; A added player=PlayerB; A added craft=d9cc77be-60af-4e00-817f-f1914731d5b3; A seat player=PlayerB;from=dfe122dc-1a68-4d5a-ba00-470201e5f134/0;to=none; A removed player=PlayerB; A added craft=001eb723-865e-4045-92e3-21c5ff208b00; A added player=PlayerB; A seat player=PlayerB;from=none;to=dfe122dc-1a68-4d5a-ba00-470201e5f134/0; B removed craft=d261e54b-1160-456b-9e52-f645391c00e1; B added craft=9b71d503-0faa-41f4-a665-22b1893c7237; B removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; B added craft=9faed9f3-0d7a-416e-8359-78589368eebc; B removed craft=d261e54b-1160-456b-9e52-f645391c00e1; B added craft=92d5343d-421f-459f-b56a-adafe24e9be6; B removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; B added craft=c75ee3f7-d628-41a3-ae00-011c3c364aef; B removed craft=d261e54b-1160-456b-9e52-f645391c00e1; B added craft=2e90ea2b-beca-4692-a88c-e4ff7607950b; B removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; B added craft=f01c9d24-d871-44b0-84e9-18b7cc0bb284; B removed craft=d261e54b-1160-456b-9e52-f645391c00e1; B removed craft=dfe122dc-1a68-4d5a-ba00-470201e5f134; B removed player=PlayerA; B seat player=PlayerB;from=dfe122dc-1a68-4d5a-ba00-470201e5f134/0;to=none; B added player=PlayerA; B added craft=a28bc976-5bef-4b3d-99c3-9d056929874c; B removed player=PlayerA; B added player=PlayerA; B added craft=be49340a-6010-4b07-b040-5cb70f5e9e6d; B seat player=PlayerB;from=none;to=dfe122dc-1a68-4d5a-ba00-470201e5f134/0 | 17390+17384 / 33324+33273 / 942+942 |
| step18-coordinated-floating-20 | session | true | 16 | 1 | true | 0.00e+00 | true | A 0.002; B 0.001 | A –; B – | A 0.001 (0.000); B 0.000 (0.000) | none | 1000+980 / 2768+2736 / 1016+986 |
| step18-coordinated-floating-20 | session | true | 16 | 1 | true | 0.00e+00 | true | A 0.002; B 0.001 | A –; B – | A 0.000 (0.016); B 0.000 (0.000) | none | 986+998 / 2768+2736 / 998+980 |
| step18-coordinated-floating-20 | session | true | 64 | 1 | true | 0.00e+00 | true | A 0.002; B 0.001 | A 0.0000; B – | A 39.000 (0.188); B 0.000 (0.000) | none | 986+1016 / 7742+7748 / 974+1056 |
| step18-coordinated-floating-20 | session | true | 64 | 1 | true | 0.00e+00 | true | A 0.002; B 0.001 | A 0.0000; B – | A 23.470 (0.000); B 0.000 (0.000) | none | 964+1039 / 7700+7742 / 944+994 |
| step18-coordinated-floating-20 | session | true | 256 | 1 | true | 0.00e+00 | true | A 0.006; B 0.004 | A –; B – | A 0.101 (0.157); B 0.000 (0.000) | A removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; A removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; A removed player=PlayerB; A seat player=PlayerA;from=102284fc-5c48-4b36-bee8-81f6ca1353eb/0;to=none; A added player=PlayerB; A added craft=cd90b3d2-ee84-425a-8ba9-ef857b5f25b6; A added craft=4efacaa5-ef61-4f6e-bd0c-51a777468363; A seat player=PlayerA;from=none;to=102284fc-5c48-4b36-bee8-81f6ca1353eb/0; B removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; B removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; B removed player=PlayerA; B added player=PlayerA; B seat player=PlayerA;from=102284fc-5c48-4b36-bee8-81f6ca1353eb/0;to=none; B added craft=28012a7c-f126-4596-a303-10fdf066f6f4; B added craft=0fe2faa6-d0ec-4fc3-aee3-ccb1c426f453; B seat player=PlayerA;from=none;to=102284fc-5c48-4b36-bee8-81f6ca1353eb/0 | 944+1008 / 27062+27015 / 3482+3471 |
| step18-coordinated-floating-20 | session | true | 256 | 1 | true | 0.00e+00 | true | A 0.012; B 0.012 | A –; B – | A 0.003 (0.004); B 0.002 (0.003) | A removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; A added craft=f9045a3a-eeb3-4ade-b98f-04e003dab1d5; A removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; A added craft=415e4e00-87f2-461d-aa5c-15d695cf2275; A removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; A added craft=073c26f8-625e-47b7-a007-a172b9c60100; A removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; A added craft=83342ff5-fa04-4d13-baee-f85abc18f585; A removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; A added craft=63bdf04c-2d24-467d-9959-6122e269381c; A removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; A added craft=4f1f957f-08f6-40ef-8433-5f6a52eaaab7; A removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; A added craft=f914e487-835c-4852-950b-a9bd2689b7f3; A removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; A added craft=079b3a7c-664e-48f0-a7de-8aea0f098f1a; A removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; A removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; A removed player=PlayerB; A added player=PlayerB; A added craft=fcbb267a-974e-4f0a-b820-b677295d0f99; A added craft=c66945c2-4b77-4633-90d8-60690785cd04; A removed player=PlayerB; A added player=PlayerB; B removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; B added craft=385b216e-6d5a-42ba-a2b5-eb087074409a; B removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; B added craft=09a2a083-2587-4936-92f3-664806e18a71; B removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; B added craft=10de128d-57aa-4a74-a6c5-43fa3e416461; B removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; B added craft=3f83c9aa-80bf-409b-91fd-ef8722190178; B removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; B added craft=98f2d52b-e3fe-4d5f-b514-f4712487f281; B removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; B added craft=89afb2a7-3b4d-4709-b491-12fef4df401e; B removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; B added craft=5add971a-6532-4f38-b451-7b62e7f7e45a; B removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; B added craft=050263a2-3f62-4c62-8a83-284e1199f30e; B removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; B removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; B removed player=PlayerA; B added player=PlayerA; B added craft=aa95a582-ecc6-4d2d-a51a-dc7e062f46d9; B added craft=d9b93b97-c540-45aa-9f1d-352b98847714; B removed player=PlayerA; B removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; B removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; B added player=PlayerA; B seat player=PlayerA;from=102284fc-5c48-4b36-bee8-81f6ca1353eb/0;to=none; B added craft=7dde4c19-b461-4acc-9a2d-89d9ea550c36; B added craft=d43198d7-0800-4259-b4e4-37702358c1bc; B seat player=PlayerA;from=none;to=102284fc-5c48-4b36-bee8-81f6ca1353eb/0 | 17546+17546 / 32740+33060 / 938+938 |
| step18-coordinated-floating-20 | session | true | 1024 | 1 | true | 0.00e+00 | true | A 0.004; B 0.007 | A –; B – | A 0.002 (0.000); B 1024.000 (0.000) | A removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; A removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; A removed player=PlayerB; A added player=PlayerB; A removed player=PlayerB; A seat player=PlayerA;from=102284fc-5c48-4b36-bee8-81f6ca1353eb/0;to=none; A added player=PlayerB; A added craft=42640021-ca2b-484e-b121-b84efc322a93; A added craft=1f56281a-d5b1-4030-b981-133906d5f9b1; A seat player=PlayerA;from=none;to=102284fc-5c48-4b36-bee8-81f6ca1353eb/0; B removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; B removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; B removed player=PlayerA; B added player=PlayerA; B removed player=PlayerA; B added player=PlayerA; B added craft=55c0feae-6f94-4971-aea9-1eb33b9be7d3; B added craft=34e400cf-84d6-4510-a741-547d19a90d66 | 1004+938 / 34447+34536 / 3414+3400 |
| step18-coordinated-floating-20 | session | true | 1024 | 1 | true | 0.00e+00 | true | A 0.012; B 0.012 | A –; B – | A 0.003 (0.003); B 1024.000 (0.003) | A removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; A added craft=5838d8ac-daae-4251-a3ef-03b21a94fe95; A removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; A added craft=ca782148-c70a-4446-80ff-91fae329a3c8; A removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; A added craft=274e8742-f98c-405e-90bb-12ab155c0276; A removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; A added craft=e028be41-cda3-4956-9fd3-c09a86e929e7; A removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; A added craft=a72cf795-b1b2-433f-892a-0547cf2dcfca; A removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; A added craft=88f138f8-b139-4f3d-b9d7-e346c0e33861; A removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; A removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; A removed player=PlayerB; A added player=PlayerB; A removed player=PlayerB; A seat player=PlayerA;from=102284fc-5c48-4b36-bee8-81f6ca1353eb/0;to=none; A added craft=49d95efe-7f2c-4f90-a98d-1fbea35ec09a; A added craft=63238a9a-9c66-422f-bbe3-2959b77bff8d; A added player=PlayerB; A seat player=PlayerA;from=none;to=102284fc-5c48-4b36-bee8-81f6ca1353eb/0; B removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; B added craft=0832625c-bc0e-4528-b84d-730cb16f8027; B removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; B added craft=fc08c6ee-7b0b-4939-8048-662d14a16076; B removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; B added craft=c6b3d184-81cb-47e6-9037-c9da1179f75d; B removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; B added craft=1e8f0b0c-e8f0-4dae-87c6-2c068bc2eb0a; B removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; B added craft=8bb8d8a2-26d4-4036-8dee-13ea6ff913b7; B removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; B added craft=90f31f87-aed8-4cdd-9c5f-1ab354c4adfd; B removed craft=102284fc-5c48-4b36-bee8-81f6ca1353eb; B removed craft=a3444bf8-e66a-4d3e-8494-e611c3c10f8a; B removed player=PlayerA; B added player=PlayerA; B removed player=PlayerA; B added player=PlayerA; B added craft=47e5f604-7978-45f5-bc2b-0a2cf1e776c9; B added craft=4e7bbedb-2f0b-448f-805c-a0a89e715149 | 17546+17546 / 38301+38287 / 910+878 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 0.018; B 0.016 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 1080+1080 / 2831+2816 / 2822+2867 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 0.018; B 0.016 | A –; B 0.0000 | A 0.706 (0.000); B 0.000 (0.000) | none | 2831+2816 / 2822+2867 / 2836+2854 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 0.018; B 0.016 | A –; B 0.0000 | A 0.157 (0.706); B 0.000 (0.000) | none | 2822+2867 / 2836+2854 / 2810+2826 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 0.018; B 0.016 | A –; B 0.0000 | A 0.161 (0.157); B 0.000 (0.000) | none | 2836+2854 / 2810+2826 / 2786+2804 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 1.165; B 3.571 | A –; B 0.0000 | A 0.204 (0.161); B 0.865 (0.000) | none | 2810+2826 / 2786+2804 / 2780+2780 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 1.177; B 3.431 | A –; B 0.0000 | A 0.231 (0.204); B 0.797 (0.865) | none | 2786+2804 / 2780+2780 / 2870+2870 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.432; B 3.571 | A –; B 0.0000 | A 0.796 (0.231); B 0.876 (0.797) | none | 2780+2780 / 2870+2870 / 2863+2858 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.498; B 3.393 | A –; B 0.0000 | A 0.714 (0.796); B 0.622 (0.876) | none | 2870+2870 / 2863+2858 / 2780+2786 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.538; B 3.399 | A –; B 0.0000 | A 0.961 (0.714); B 0.769 (0.622) | none | 2863+2858 / 2780+2786 / 2786+2786 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.398; B 3.468 | A –; B 0.0000 | A 0.612 (0.961); B 0.719 (0.769) | none | 2780+2786 / 2786+2786 / 2774+2774 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 1.157; B 3.328 | A –; B 0.0000 | A 0.284 (0.612); B 0.682 (0.719) | none | 2786+2786 / 2774+2774 / 2780+2780 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 1.145; B 3.470 | A –; B 0.0000 | A 0.217 (0.284); B 0.977 (0.682) | none | 2774+2774 / 2780+2780 / 2786+2786 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.502; B 3.468 | A –; B 0.0000 | A 1.060 (0.217); B 0.576 (0.977) | none | 2780+2780 / 2786+2786 / 2774+2774 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.434; B 3.327 | A –; B 0.0000 | A 0.356 (1.060); B 0.670 (0.576) | none | 2786+2786 / 2774+2774 / 2780+2780 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.372; B 3.432 | A –; B 0.0000 | A 0.656 (0.356); B 0.634 (0.670) | none | 2774+2774 / 2780+2780 / 2792+2786 |
| step19-spaced-seated-21 | session | false | 16 | 0 | true | 0.00e+00 | true | A 3.469; B 3.432 | A –; B 0.0000 | A 0.714 (0.656); B 0.639 (0.634) | none | 2780+2780 / 2792+2786 / 1038+1044 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 0.017; B 0.016 | A –; B – | A 0.000 (0.614); B 16.000 (0.000) | none | 1078+1178 / 2886+2855 / 2944+2930 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 0.017; B 0.016 | A –; B – | A 0.000 (0.000); B 16.000 (16.000) | none | 2886+2855 / 2944+2930 / 2926+2930 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 0.017; B 0.016 | A –; B – | A 0.000 (0.000); B 16.000 (16.000) | none | 2944+2930 / 2926+2930 / 2920+2918 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 0.017; B 0.016 | A –; B – | A 0.000 (0.000); B 16.000 (16.000) | none | 2926+2930 / 2920+2918 / 2813+2816 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.360; B 3.429 | A –; B – | A 0.625 (0.000); B 16.000 (16.000) | none | 2920+2918 / 2813+2816 / 2821+2824 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.534; B 3.500 | A –; B – | A 0.781 (0.625); B 16.000 (16.000) | none | 2813+2816 / 2821+2824 / 2796+2810 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 1.154; B 3.502 | A –; B – | A 0.234 (0.781); B 16.000 (16.000) | none | 2821+2824 / 2796+2810 / 2807+2813 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.501; B 3.464 | A –; B – | A 0.435 (0.234); B 16.000 (16.000) | none | 2796+2810 / 2807+2813 / 2802+2810 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.434; B 3.468 | A –; B – | A 0.568 (0.435); B 16.000 (16.000) | none | 2807+2813 / 2802+2810 / 2796+2810 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.470; B 3.470 | A –; B – | A 0.713 (0.568); B 16.000 (16.000) | none | 2802+2810 / 2796+2810 / 2807+2813 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 1.100; B 3.539 | A –; B – | A 0.213 (0.713); B 16.000 (16.000) | none | 2796+2810 / 2807+2813 / 2807+2804 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.503; B 3.399 | A –; B – | A 0.784 (0.213); B 16.000 (16.000) | none | 2807+2813 / 2807+2804 / 2796+2804 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.434; B 3.399 | A –; B – | A 0.423 (0.784); B 16.000 (16.000) | none | 2807+2804 / 2796+2804 / 2807+2804 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.469; B 3.396 | A –; B – | A 0.740 (0.423); B 16.000 (16.000) | none | 2796+2804 / 2807+2804 / 2802+2804 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 1.727; B 3.539 | A –; B – | A 0.557 (0.740); B 16.000 (16.000) | none | 2807+2804 / 2802+2804 / 2796+2798 |
| step20-spaced-floating-22 | session | false | 16 | 1 | true | 0.00e+00 | true | A 3.434; B 3.396 | A –; B – | A 0.428 (0.557); B 16.000 (16.000) | none | 2802+2804 / 2796+2798 / 1048+1042 |
| step21-drift-seated-23 | session | true | 32 | 0 | true | 0.00e+00 | true | A 0.002; B 0.000 | A –; B 0.0000 | A 0.117 (0.345); B 0.000 (0.000) | none | 1196+1202 / 4600+4654 / 1184+1242 |
| step21-drift-seated-23 | session | false | 0 | 0 | true | 0.00e+00 | true | A 0.002; B 0.000 | A –; B 0.0000 | A 0.105 (0.059); B 0.000 (0.000) | none | 1184+1242 / 1390+1398 / 1424+1480 |
| step21-drift-seated-23 | drift-arrived | false | 0 | 0 | true | 0.00e+00 | true | A 0.002; B 0.000 | A –; B 0.0000 | A 0.000 (0.255); B 0.000 (0.000) | none | 3121+3133 / 1318+1294 / 1204+1220 |
| step21-drift-seated-23 | session | true | 128 | 0 | true | 0.00e+00 | true | A 0.002; B 0.001 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 1222+1184 / 14630+14603 / 1168+1154 |
| step21-drift-seated-23 | session | false | 0 | 0 | true | 0.00e+00 | true | A 0.002; B 0.000 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 1168+1154 / 1508+1384 / 3098+3098 |
| step21-drift-seated-23 | drift-arrived | false | 0 | 0 | true | 0.00e+00 | true | A 0.231; B 0.000 | A –; B 0.0000 | A 0.817 (0.228); B 0.000 (0.000) | none | 3844+3131 / 1334+3024 / 1184+1190 |
| step22-drift-floating-24 | session | true | 32 | 1 | true | 0.00e+00 | true | A 0.003; B 0.000 | A –; B – | A 0.000 (0.000); B 0.000 (0.000) | none | 1248+1182 / 4640+4618 / 1182+1182 |
| step22-drift-floating-24 | session | false | 0 | 1 | true | 0.00e+00 | true | A 0.003; B 0.000 | A –; B – | A 0.000 (0.001); B 0.011 (0.000) | none | 1182+1182 / 1543+1438 / 1504+1428 |
| step22-drift-floating-24 | drift-arrived | false | 0 | 1 | true | 0.00e+00 | true | A 0.003; B 0.000 | A –; B – | A 0.000 (0.000); B 0.012 (0.005) | none | 3102+1422 / 1362+1258 / 1213+1202 |
| step22-drift-floating-24 | session | true | 128 | 1 | true | 0.00e+00 | true | A 0.003; B 0.000 | A –; B – | A 0.000 (0.000); B 0.000 (0.000) | none | 1209+1182 / 14630+14634 / 1146+1140 |
| step22-drift-floating-24 | session | false | 0 | 1 | true | 0.00e+00 | true | A 0.253; B 0.000 | A –; B – | A 0.023 (0.000); B 0.040 (0.000) | none | 1146+1140 / 3220+1438 / 3140+1422 |
| step22-drift-floating-24 | drift-arrived | false | 0 | 1 | true | 0.00e+00 | true | A 0.003; B – | A –; B – | A 0.000 (0.000); B 0.061 (0.035) | A removed player=PlayerB; B removed craft=0e27add7-7906-454d-a769-80a39048a61f; B removed player=PlayerA | 3228+1522 / 1284+1022 / 1182+942 |
| step23-auto-jump-25 | auto-jump | false | 65 | 0 | true | 0.00e+00 | true | A 0.002; B 0.001 | A –; B 0.0000 | A 0.169 (0.001); B 0.000 (0.000) | none | 3096+3090 / 8022+8028 / 1176+1204 |
| step23-auto-jump-25 | auto-jump | false | 65 | 0 | true | 0.00e+00 | true | A 0.002; B 0.001 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 3094+3090 / 8130+8130 / 1176+1176 |
| step24-auto-coordinated-26 | auto-coordinated | true | 66 | 0 | true | 0.00e+00 | true | A 0.002; B 0.000 | A –; B 0.0000 | A 0.000 (0.005); B 0.001 (0.003) | none | 2914+2914 / 7846+7846 / 1000+1000 |
| step24-auto-coordinated-26 | auto-coordinated | true | 66 | 0 | true | 0.00e+00 | true | A 0.002; B 0.000 | A –; B 0.0000 | A 0.000 (0.138); B 0.000 (0.000) | none | 2918+2969 / 7846+7846 / 1000+1000 |
| step25-auto-drift-27 | auto-drift | false | 0 | 0 | true | 0.00e+00 | true | A 0.001; B 0.000 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 1328+1320 / 1389+1364 / 1343+1340 |
| step25-auto-drift-27 | drift-arrived | false | 0 | 0 | true | 0.00e+00 | true | A 0.002; B 0.000 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 2994+2994 / 1150+1150 / 1080+1080 |
| step26-auto-sprint-28 | auto-coordinated | true | 64 | 0 | true | 0.00e+00 | true | A 0.179; B 0.218 | A –; B 0.0000 | A 0.505 (0.053); B 0.045 (0.036) | none | 83088+83136 / 109252+109356 / 1098+1153 |
| step27-far-29 | session | false | 16 | 0 | true | 0.00e+00 | true | A 0.001; B 0.000 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 1138+1138 / 2900+2886 / 1150+1138 |
| step27-far-29 | session | true | 16 | 0 | true | 0.00e+00 | true | A 0.000; B 0.000 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 1162+1138 / 2912+2902 / 1138+1138 |
| step28-delay-30 | session | false | 64 | 0 | true | 0.00e+00 | true | A 0.006; B 0.014 | A –; B 0.0000 | A 0.000 (0.000); B 0.001 (0.001) | none | 1102+1086 / 7886+7890 / 1092+1086 |
| step28-delay-30 | session | false | 64 | 0 | true | 0.00e+00 | true | A 4.545; B 6.959 | A –; B 0.0000 | A 0.964 (0.000); B 2.487 (0.000) | none | 1056+1056 / 7863+7867 / 1044+1044 |
| step28-delay-30 | session | true | 64 | 0 | true | 0.00e+00 | true | A 0.006; B 0.014 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 1044+1044 / 7760+7764 / 1050+1044 |
| step28-delay-30 | session | true | 64 | 0 | true | 0.00e+00 | true | A 0.006; B 0.014 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.001) | none | 1044+1050 / 7747+7751 / 1062+1062 |
| step28-delay-30 | auto-coordinated | true | 65 | 0 | true | 0.00e+00 | true | A 0.006; B 0.013 | A –; B 0.0000 | A 0.000 (0.000); B 0.000 (0.000) | none | 2991+2992 / 7920+7924 / 1092+1086 |

## Kicks

| step | m/s | bytes/s before / after | client | delay ms | rms m | max m | seconds at that speed | farthest m |
|---|---|---|---|---|---|---|---|---|
| step05-kick1-5 | 1.0 | 1088+1109 / 1232+1246 | PlayerA | 80 | 0.011 | 0.029 | 37.7 | 64 |
| step05-kick1-5 | 1.0 | 1088+1109 / 1232+1246 | PlayerB | 100 | 0.001 | 0.030 | 37.7 | 64 |
| step06-kick10-6 | 10.0 | 1105+1119 / 1226+2912 | PlayerA | 85 | 0.117 | 0.209 | 14.9 | 159 |
| step06-kick10-6 | 10.0 | 1105+1119 / 1226+2912 | PlayerB | 100 | 0.014 | 0.203 | 14.9 | 159 |
| step07-kick40-7 | 40.0 | 1088+1121 / 1166+8979 | PlayerA | 85 | 0.395 | 0.959 | 3.5 | 155 |
| step07-kick40-7 | 40.0 | 1088+1121 / 1166+8979 | PlayerB | 100 | 0.110 | 0.790 | 3.6 | 155 |
| step08-kick100-8 | 100.0 | 1138+1102 / 1123+18918 | PlayerA | 85 | 1.093 | 1.955 | 1.2 | 142 |
| step08-kick100-8 | 100.0 | 1138+1102 / 1123+18918 | PlayerB | 100 | 0.451 | 1.963 | 1.3 | 144 |
| step08-kick100-9 | 100.0 | 1141+1129 / 1107+21150 | PlayerA | 80 | 1.177 | 2.387 | 1.3 | 149 |
| step08-kick100-9 | 100.0 | 1141+1129 / 1107+21150 | PlayerB | 100 | 0.462 | 2.016 | 1.3 | 145 |
| step09-kick300-10 | 300.0 | 1134+1139 / 1115+55462 | PlayerA | 95 | 1.398 | 2.294 | 0.2 | 105 |
| step09-kick300-10 | 300.0 | 1134+1139 / 1115+55462 | PlayerB | 90 | 1.519 | 2.691 | 0.2 | 117 |
| step10-kick-empty-11 | 40.0 | 1172+1110 / 1234+1215 | PlayerA | 85 | 0.365 | 0.943 | 3.6 | 157 |
| step10-kick-empty-11 | 40.0 | 1172+1110 / 1234+1215 | PlayerB | 100 | 0.105 | 0.780 | 3.8 | 165 |
| step12-follow-kick1-14 | 1.0 | 1115+1097 / 1131+1135 | PlayerA | 80 | 0.010 | 0.030 | 32.7 | 61 |
| step12-follow-kick1-14 | 1.0 | 1115+1097 / 1131+1135 | PlayerB | 100 | 0.001 | 0.031 | 32.7 | 61 |
| step13-follow-kick10-15 | 10.0 | 975+966 / 1012+2690 | PlayerA | 85 | 0.114 | 0.214 | 14.9 | 159 |
| step13-follow-kick10-15 | 10.0 | 975+966 / 1012+2690 | PlayerB | 100 | 0.013 | 0.194 | 14.9 | 159 |
| step23-auto-jump-25 | 4.0 | 1176+1201 / 2038+2033 | – | – | – | – | – | – |
| step23-auto-jump-25 | 4.0 | 1176+1201 / 2038+2033 | – | – | – | – | – | – |
| step23-auto-jump-25 | 4.0 | 1200+1176 / 2038+2025 | – | – | – | – | – | – |
| step23-auto-jump-25 | 4.0 | 1200+1176 / 2038+2025 | – | – | – | – | – | – |
| step24-auto-coordinated-26 | 4.0 | 1000+1030 / 1861+1871 | – | – | – | – | – | – |
| step24-auto-coordinated-26 | 4.0 | 1000+1030 / 1861+1871 | – | – | – | – | – | – |
| step24-auto-coordinated-26 | 4.0 | 1004+1038 / 1873+1872 | – | – | – | – | – | – |
| step24-auto-coordinated-26 | 4.0 | 1004+1038 / 1873+1872 | – | – | – | – | – | – |
| step25-auto-drift-27 | 4.0 | 1080+1080 / 1959+1923 | – | – | – | – | – | – |
| step25-auto-drift-27 | 4.0 | 1080+1080 / 1959+1923 | – | – | – | – | – | – |
| step25-auto-drift-27 | 4.0 | 2436+1320 / 1966+2523 | – | – | – | – | – | – |
| step25-auto-drift-27 | 4.0 | 2436+1320 / 1966+2523 | – | – | – | – | – | – |
| step26-auto-sprint-28 | 0.5 | 1089+1121 / 28624+28666 | PlayerA | 105 | 0.005 | 0.179 | 68.1 | 50 |
| step26-auto-sprint-28 | 0.5 | 1089+1121 / 28624+28666 | PlayerB | 105 | 0.006 | 0.218 | 68.1 | 50 |
| step26-auto-sprint-28 | 0.5 | 1089+1121 / 28624+28666 | PlayerA | 105 | 0.005 | 0.179 | 68.1 | 50 |
| step26-auto-sprint-28 | 0.5 | 1089+1121 / 28624+28666 | PlayerB | 105 | 0.006 | 0.218 | 68.1 | 50 |
| step27-far-29 | 1.0 | 1138+1138 / 1295+1295 | PlayerA | 100 | 0.001 | 0.031 | 31.8 | 61 |
| step27-far-29 | 1.0 | 1138+1138 / 1295+1295 | PlayerB | 100 | 0.001 | 0.031 | 31.7 | 61 |
| step28-delay-30 | 4.0 | 1046+1057 / 1930+1934 | – | – | – | – | – | – |
| step28-delay-30 | 4.0 | 1046+1057 / 1930+1934 | – | – | – | – | – | – |

## Marks

| player | step | seconds into the step |
|---|---|---|
| PlayerA | 5 | 24.6 |
| PlayerA | 8 | 16.0 |
| PlayerB | 9 | 13.0 |
| PlayerA | 15 | 31.6 |
| PlayerB | 16 | 18.1 |
| PlayerA | 16 | 54.3 |
| PlayerA | 17 | 38.4 |
| PlayerA | 17 | 40.2 |
| PlayerA | 17 | 41.7 |
| PlayerA | 17 | 43.3 |
| PlayerA | 18 | 37.4 |
| PlayerB | 18 | 61.1 |
| PlayerA | 19 | 18.5 |
| PlayerA | 19 | 20.7 |
| PlayerB | 20 | 8.8 |
| PlayerB | 20 | 10.4 |
| PlayerB | 20 | 12.4 |
| PlayerB | 20 | 39.3 |
| PlayerB | 22 | 50.2 |
| PlayerB | 23 | 47.1 |
| PlayerB | 28 | 11.0 |
| PlayerB | 28 | 18.1 |
