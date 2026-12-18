# Precision of relative positions (REGION-01, spec R6)

`r_B − r_A` from two `CoastingOrbit`s, as the product computes it, against the difference integrated directly (`region01.math.RelativeReference`). Sampled every tick for the first 10 minutes (20 for the eccentric orbit) and every second after. Written by `./gradlew -p prototypes/REGION-01 precisionStudy`.

| Orbit | Separation | Largest error | Largest tick-to-tick departure | Samples |
| --- | --- | --- | --- | --- |
| Earth 400 km | 10 m | 6.16e-06 mm | 2.19e-06 mm | 16945 |
| Earth 400 km | 100 m | 1.74e-05 mm | 3.69e-06 mm | 16945 |
| Earth 400 km | 1000 m | 3.86e-06 mm | 2.33e-06 mm | 16945 |
| Earth 400 km | 10000 m | 1.36e-05 mm | 4.01e-06 mm | 16945 |
| Earth geostationary | 10 m | 0.000189 mm | 1.36e-05 mm | 97564 |
| Earth geostationary | 100 m | 0.000123 mm | 1.39e-05 mm | 97564 |
| Earth geostationary | 1000 m | 6.94e-05 mm | 1.39e-05 mm | 97564 |
| Earth geostationary | 10000 m | 0.000112 mm | 1.38e-05 mm | 97564 |
| Earth e = 0.7, from 10 min before periapsis | 10 m | 0.000130 mm | 8.52e-06 mm | 56545 |
| Earth e = 0.7, from 10 min before periapsis | 100 m | 4.74e-05 mm | 9.19e-06 mm | 56545 |
| Earth e = 0.7, from 10 min before periapsis | 1000 m | 7.16e-05 mm | 8.80e-06 mm | 56545 |
| Earth e = 0.7, from 10 min before periapsis | 10000 m | 0.000281 mm | 9.29e-06 mm | 56545 |
| Moon 100 km | 10 m | 3.45e-06 mm | 8.06e-07 mm | 18468 |
| Moon 100 km | 100 m | 5.29e-06 mm | 7.95e-07 mm | 18468 |
| Moon 100 km | 1000 m | 4.53e-06 mm | 8.28e-07 mm | 18468 |
| Moon 100 km | 10000 m | 3.63e-06 mm | 5.39e-07 mm | 18468 |
| Sun 1 au (one day) | 10 m | 0.0380 mm | 0.0609 mm | 97801 |
| Sun 1 au (one day) | 100 m | 0.0381 mm | 0.0600 mm | 97801 |
| Sun 1 au (one day) | 1000 m | 0.0384 mm | 0.0511 mm | 97801 |
| Sun 1 au (one day) | 10000 m | 0.0413 mm | 0.0690 mm | 97801 |
