# Sky data notice

The sky of the space dimension is drawn from the following data. It is derived by
`tools/sky/prepare_sky_data.py` in the mod's repository, which lists each source's URL and SHA-256.

## Stars: `sky/stars.csv`

- Source: HYG database v4.4 by the astronexus project (https://codeberg.org/astronexus/hyg), which
  combines the Hipparcos, Yale Bright Star and Gliese catalogues.
- Terms: Creative Commons Attribution-ShareAlike 4.0 (https://creativecommons.org/licenses/by-sa/4.0/).
- Changes: rows filtered to apparent visual magnitude 6.5 or brighter, the Sun removed, and reduced
  to five columns (HYG id, right ascension in degrees, declination in degrees, magnitude, B-V
  colour index). Right ascension was converted from hours to degrees.
- `stars.csv` is distributed under CC BY-SA 4.0. This licence applies to that file, not to the
  mod's code.

## Earth map: `textures/sky/earth.png`

- Source: NASA Blue Marble: Next Generation, August 2004, with topography and bathymetry.
- Credit: NASA Earth Observatory.
- Terms: NASA media usage guidelines (https://www.nasa.gov/nasa-brand-center/images-and-media/).
- Changes: downscaled from 5400 x 2700 to 2048 x 1024 pixels and saved as PNG.

## Moon map: `textures/sky/moon.png`

- Source: NASA CGI Moon Kit (SVS 4720), `lroc_color_2k.jpg`.
- Credit: NASA's Scientific Visualization Studio.
- Terms: NASA media usage guidelines (https://www.nasa.gov/nasa-brand-center/images-and-media/).
- Changes: converted from JPEG to PNG.

## Earth layers: `textures/sky/earth_water.png`, `earth_clouds.png`, `earth_air.png`

- Water: made with Natural Earth 1:50m Oceans, public domain
  (https://www.naturalearthdata.com/about/terms-of-use/). Ocean polygons rasterized to the same
  longitude and latitude grid as the Earth map; inland waters are not included.
- Clouds: original synthetic pattern by Space Mod contributors, distributed under CC0 1.0
  (https://creativecommons.org/publicdomain/zero/1.0/). Seeded (`401021`) spherical noise is
  warped into bands, then combined with seam-wrapped fine detail to make a 4096 × 2048 grayscale
  opacity field. The fine detail fades toward the poles.
- Air: original Space Mod numerical lookup, distributed under CC0 1.0. Stores integrated
  density columns for exponential molecular and aerosol layers, with no external input.
- Reproduce all three with `tools/sky/prepare_earth_layers.py <download dir>` and
  `tools/sky/requirements.txt`. The generator pins the ocean download URL and SHA-256.

No NASA logo or insignia is used. Nothing here states or implies endorsement by NASA, the astronexus
project or any other source.
