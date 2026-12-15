package spacemod.sky;

/**
 * A latitude-longitude sphere of unit normals for one body, as quads, in the space dimension's
 * native axes and oriented by the body's spin axis {@code k} and prime meridian {@code i0}
 * (astronomical, CORE-02 section 4). Each vertex is {@code nx, ny, nz, u, v}, with the map
 * coordinates of an equirectangular map centred on 0 degrees longitude, north at the top:
 * {@code u = 0.5 + longitude / 360, v = 0.5 - latitude / 180}. The column at 180 degrees is
 * duplicated (u = 0 and u = 1) so the map has no seam. The pole rows are degenerate quads.
 * Quads wind counter-clockwise seen from outside.
 */
public final class SphereMesh {
    public static final int FLOATS_PER_VERTEX = 5;

    private final int latCells;
    private final int lonCells;
    private final float[] vertices;

    private SphereMesh(int latCells, int lonCells, float[] vertices) {
        this.latCells = latCells;
        this.lonCells = lonCells;
        this.vertices = vertices;
    }

    /** @param spinAxis {@code k}; @param primeMeridian {@code i0}, perpendicular to it */
    public static SphereMesh build(SkyVector spinAxis, SkyVector primeMeridian, int latCells,
            int lonCells) {
        SkyVector k = spinAxis.normalized();
        SkyVector i0 = primeMeridian.normalized();
        SkyVector j = k.cross(i0);
        float[] v = new float[latCells * lonCells * 4 * FLOATS_PER_VERTEX];
        int n = 0;
        for (int row = 0; row < latCells; row++) {
            for (int col = 0; col < lonCells; col++) {
                // v00, v10, v11, v01: south-west, south-east, north-east, north-west.
                int[][] corners = {{col, row}, {col + 1, row}, {col + 1, row + 1}, {col, row + 1}};
                for (int[] c : corners) {
                    double lon = -Math.PI + 2 * Math.PI * c[0] / lonCells;
                    double lat = -Math.PI / 2 + Math.PI * c[1] / latCells;
                    SkyVector p = i0.times(Math.cos(lat) * Math.cos(lon))
                            .plus(j.times(Math.cos(lat) * Math.sin(lon)))
                            .plus(k.times(Math.sin(lat)))
                            .toNative();
                    v[n++] = (float) p.x();
                    v[n++] = (float) p.y();
                    v[n++] = (float) p.z();
                    v[n++] = (float) ((double) c[0] / lonCells);
                    // North at the top of the image: row index grows southward in the image.
                    v[n++] = (float) (1.0 - (double) c[1] / latCells);
                }
            }
        }
        return new SphereMesh(latCells, lonCells, v);
    }

    /** The default 1 degree mesh. */
    public static SphereMesh build(SkyVector spinAxis, SkyVector primeMeridian) {
        return build(spinAxis, primeMeridian, 180, 360);
    }

    public int quadCount() {
        return latCells * lonCells;
    }

    public int vertexCount() {
        return quadCount() * 4;
    }

    /** Interleaved {@code nx, ny, nz, u, v} per vertex, four vertices per quad. Not copied. */
    public float[] vertices() {
        return vertices;
    }

    public SkyVector normal(int vertex) {
        int o = vertex * FLOATS_PER_VERTEX;
        return new SkyVector(vertices[o], vertices[o + 1], vertices[o + 2]);
    }

    public double u(int vertex) {
        return vertices[vertex * FLOATS_PER_VERTEX + 3];
    }

    public double v(int vertex) {
        return vertices[vertex * FLOATS_PER_VERTEX + 4];
    }
}
