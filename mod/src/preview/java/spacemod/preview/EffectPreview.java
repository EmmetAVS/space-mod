package spacemod.preview;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.PointerBuffer;
import org.lwjgl.opengl.CGL;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;
import spacemod.craft.CraftDesign;
import spacemod.craft.effects.CraftEffects;
import spacemod.craft.effects.NozzleGeometry;
import spacemod.craft.effects.Plume;
import spacemod.craft.math.Vec;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Renders contact sheets of the craft's effects with the mod's plume shader, shapes and nozzle
 * geometry. The hull and backdrop are stand-ins: this checks the look of the effects, not their
 * integration with the game. The camera always looks at a point on the craft from a stated
 * distance, with the game's default 70 degree vertical field of view.
 */
public final class EffectPreview {
    private static final int WIDTH = 640;
    private static final int HEIGHT = 400;
    private static final float TIME = 3.7f;

    /**
     * @param azimuth degrees round the craft: 0 is behind (looking towards the nose), 90 its left
     * @param target the point looked at, relative to the craft's centre
     */
    private record Shot(String label, double azimuth, double elevation, double distance, Vec target,
                        Double throttle, Vec steering, boolean brightBackdrop) {}

    private static int flat;
    /** If not empty, the one sheet to render ({@code -Psheet=jets}). */
    private static String only = "";
    private static int plume;
    private static int backdrop;

    public static void main(String[] args) throws IOException {
        File out = new File(args[0]);
        only = args.length > 1 ? args[1] : "";
        out.mkdirs();
        context();
        flat = program(FLAT_VERTEX, FLAT_FRAGMENT);
        plume = program(resource("craft_plume.vsh"), resource("craft_plume.fsh"));
        backdrop = program(SCREEN_VERTEX, BACKDROP_FRAGMENT);
        framebuffer();

        Vec aft = new Vec(0, 0, -10);
        sheet(new File(out, "throttle.png"), 3, List.of(
                new Shot("off, cold", 75, 12, 22, aft, null, Vec.ZERO, false),
                new Shot("throttle 25%", 75, 12, 22, aft, 0.25, Vec.ZERO, false),
                new Shot("throttle 50%", 75, 12, 22, aft, 0.5, Vec.ZERO, false),
                new Shot("throttle 75%", 75, 12, 22, aft, 0.75, Vec.ZERO, false),
                new Shot("throttle 100%", 75, 12, 22, aft, 1.0, Vec.ZERO, false),
                new Shot("100% against bright surface", 75, 12, 22, aft, 1.0, Vec.ZERO, true)));
        sheet(new File(out, "angles.png"), 3, List.of(
                new Shot("rear three-quarter", 35, 22, 24, aft, 1.0, Vec.ZERO, false),
                new Shot("directly behind", 0, 0, 22, Vec.ZERO, 1.0, Vec.ZERO, false),
                new Shot("just off the axis", 8, 5, 30, aft, 1.0, Vec.ZERO, false),
                new Shot("above", 90, 85, 26, aft, 1.0, Vec.ZERO, false),
                new Shot("front three-quarter", 145, 18, 26, aft, 1.0, Vec.ZERO, false),
                new Shot("close to the nozzle", 55, 12, 7, new Vec(0, 0, -8), 1.0, Vec.ZERO, false)));
        sheet(new File(out, "distance.png"), 2, List.of(
                new Shot("12 blocks", 70, 10, 12, new Vec(0, 0, -9), 1.0, Vec.ZERO, false),
                new Shot("30 blocks", 70, 10, 30, aft, 1.0, Vec.ZERO, false),
                new Shot("80 blocks", 70, 10, 80, aft, 1.0, Vec.ZERO, false),
                new Shot("200 blocks", 70, 10, 200, aft, 1.0, Vec.ZERO, false)));
        List<Shot> jets = new ArrayList<>();
        String[] names = {"pitch + (nose down)", "yaw + (nose left)", "roll + (left side up)",
                "pitch - (nose up)", "yaw - (nose right)", "roll - (right side up)"};
        for (int i = 0; i < 6; i++) {
            double sign = i < 3 ? 1 : -1;
            Vec steering = new Vec(i % 3 == 0 ? sign : 0, i % 3 == 1 ? sign : 0, i % 3 == 2 ? sign : 0);
            // Pitch seen from the side, yaw from above, roll from ahead.
            double[][] view = {{90, 8, 17}, {90, 80, 17}, {145, 5, 22}};
            jets.add(new Shot(names[i], view[i % 3][0], view[i % 3][1], view[i % 3][2], Vec.ZERO,
                    null, steering, false));
        }
        sheet(new File(out, "jets.png"), 3, jets);
        sheet(new File(out, "combined.png"), 2, List.of(
                new Shot("burn and all three axes", 40, 30, 22, new Vec(0, 0, -4), 1.0, new Vec(1, 1, 1), false),
                new Shot("jets near bright surface", 60, 20, 18, Vec.ZERO, null, new Vec(1, 1, 1), true)));
        System.out.println("Wrote sheets to " + out);
    }

    private static void sheet(File file, int columns, List<Shot> shots) throws IOException {
        if (!only.isEmpty() && !file.getName().equals(only + ".png")) {
            return;
        }
        int rows = (shots.size() + columns - 1) / columns;
        BufferedImage sheet = new BufferedImage(columns * WIDTH, rows * HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 18));
        for (int i = 0; i < shots.size(); i++) {
            int x = i % columns * WIDTH;
            int y = i / columns * HEIGHT;
            g.drawImage(render(shots.get(i)), x, y, null);
            g.setColor(Color.YELLOW);
            g.drawString(shots.get(i).label(), x + 10, y + 24);
            g.setColor(Color.DARK_GRAY);
            g.drawRect(x, y, WIDTH - 1, HEIGHT - 1);
        }
        g.dispose();
        ImageIO.setUseCache(false);
        ImageIO.write(sheet, "png", file);
    }

    private static BufferedImage render(Shot shot) {
        double a = Math.toRadians(shot.azimuth());
        double e = Math.toRadians(shot.elevation());
        Vec eye = shot.target().add(new Vec(Math.sin(a) * Math.cos(e), Math.sin(e),
                -Math.cos(a) * Math.cos(e)).scale(shot.distance()));
        Matrix4f modelView = new Matrix4f().lookAt(
                (float) eye.x(), (float) eye.y(), (float) eye.z(),
                (float) shot.target().x(), (float) shot.target().y(), (float) shot.target().z(), 0, 1, 0);
        Matrix4f projection = new Matrix4f().perspective(
                (float) Math.toRadians(70), WIDTH / (float) HEIGHT, 0.05f, 1000);

        glViewport(0, 0, WIDTH, HEIGHT);
        glDepthMask(true);
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glDisable(GL_BLEND);
        glUseProgram(backdrop);
        glDisableVertexAttribArray(0);
        glDisableVertexAttribArray(1);
        glUniform1i(glGetUniformLocation(backdrop, "Bright"), shot.brightBackdrop() ? 1 : 0);
        glDrawArrays(GL_TRIANGLES, 0, 3);

        glEnable(GL_DEPTH_TEST);
        matrices(flat, modelView, projection);
        hull();
        boolean firing = shot.throttle() != null;
        solid(NozzleGeometry.hardware(), 74 / 255.0, 79 / 255.0, 90 / 255.0);
        double heat = firing ? 0.45 + 0.55 * shot.throttle() : 0;
        solid(NozzleGeometry.bellLining(), 0.11 + 0.62 * heat, 0.12 + 0.20 * heat * heat,
                0.14 + 0.06 * heat * heat * heat);

        CraftEffects.EffectState state = CraftEffects.from(firing, shot.steering());
        List<Plume> plumes = new ArrayList<>();
        if (state.mainExhaust()) {
            plumes.add(Plume.main(shot.throttle()));
        }
        state.directional().forEach(jet -> plumes.add(Plume.jet(jet)));
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_COLOR);
        glDepthMask(false);
        matrices(plume, modelView, projection);
        set("HullHalf", CraftDesign.CENTRE);
        glUniform1f(glGetUniformLocation(plume, "Time"), TIME);
        for (Plume p : plumes) {
            draw(p, new Matrix4f(projection).mul(modelView));
        }

        ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
        glReadPixels(0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                int at = ((HEIGHT - 1 - y) * WIDTH + x) * 4;
                image.setRGB(x, y, (pixels.get(at) & 255) << 16 | (pixels.get(at + 1) & 255) << 8
                        | pixels.get(at + 2) & 255);
            }
        }
        return image;
    }

    /** As CraftEffectRenderer draws one plume. */
    private static void draw(Plume p, Matrix4f clipFromLocal) {
        float[] rect = p.screenRect(clipFromLocal);
        if (!(rect[0] < rect[2] && rect[1] < rect[3])) {
            return;
        }
        glUniform4f(glGetUniformLocation(plume, "ScreenRect"), rect[0], rect[1], rect[2], rect[3]);
        set("BoxMin", p.boxMin());
        set("BoxMax", p.boxMax());
        set("Nozzle", p.nozzle());
        set("Axis", p.axis());
        glUniform4f(glGetUniformLocation(plume, "Shape"), (float) p.length(), (float) p.exitRadius(),
                (float) p.spread(), (float) p.intensity());
        glUniform1f(glGetUniformLocation(plume, "Engine"), p.main() ? 1 : 0);
        List<float[]> square = new ArrayList<>();
        for (int[] c : new int[][] {{0, 0}, {1, 0}, {1, 1}, {0, 0}, {1, 1}, {0, 1}}) {
            square.add(new float[] {c[0], c[1], 0});
        }
        upload(square);
    }

    // A plain box with 1-block panel lines and the craft's window strip, standing in for the hull.
    private static void hull() {
        Vec h = CraftDesign.CENTRE;
        List<float[]> v = new ArrayList<>();
        for (int axis = 0; axis < 3; axis++) {
            for (int side = -1; side <= 1; side += 2) {
                int u = (axis + 1) % 3;
                int w = (axis + 2) % 3;
                double[] half = {h.x(), h.y(), h.z()};
                double shade = axis == 1 ? (side > 0 ? 0.80 : 0.40) : axis == 0 ? 0.55 : 0.66;
                for (int i = 0; i < (int) (2 * half[u]); i++) {
                    for (int j = 0; j < (int) (2 * half[w]); j++) {
                        // On the sides (x faces) u is y and w is z.
                        boolean window = axis == 0 && (i == 2 || i == 3) && j >= 3;
                        double s = window ? 0.12 : shade;
                        for (double inset : new double[] {0, 0.05}) {
                            double[][] q = {{i + inset, j + inset}, {i + 1 - inset, j + inset},
                                    {i + 1 - inset, j + 1 - inset}, {i + inset, j + 1 - inset}};
                            double colour = inset == 0 ? s * 0.75 : s;
                            for (int k : new int[] {0, 1, 2, 0, 2, 3}) {
                                double[] p = new double[3];
                                p[axis] = side * (half[axis] + (inset > 0 ? 0.002 : 0));
                                p[u] = q[k][0] - half[u];
                                p[w] = q[k][1] - half[w];
                                v.add(new float[] {(float) p[0], (float) p[1], (float) p[2],
                                        (float) colour, (float) colour, (float) colour});
                            }
                        }
                    }
                }
            }
        }
        upload(v);
    }

    private static void solid(List<NozzleGeometry.Vertex> quads, double r, double g, double b) {
        List<float[]> v = new ArrayList<>();
        for (int i = 0; i < quads.size(); i += 4) {
            for (int k : new int[] {0, 1, 2, 0, 2, 3}) {
                NozzleGeometry.Vertex q = quads.get(i + k);
                v.add(new float[] {(float) q.position().x(), (float) q.position().y(), (float) q.position().z(),
                        (float) (r * q.shade()), (float) (g * q.shade()), (float) (b * q.shade())});
            }
        }
        upload(v);
    }

    /** Draws triangles of position, or position and colour. */
    private static void upload(List<float[]> vertices) {
        int size = vertices.get(0).length;
        float[] data = new float[vertices.size() * size];
        for (int i = 0; i < vertices.size(); i++) {
            System.arraycopy(vertices.get(i), 0, data, i * size, size);
        }
        int buffer = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        glBufferData(GL_ARRAY_BUFFER, data, GL_STREAM_DRAW);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, size * 4, 0);
        if (size == 6) {
            glEnableVertexAttribArray(1);
            glVertexAttribPointer(1, 3, GL_FLOAT, false, size * 4, 12);
        } else {
            glDisableVertexAttribArray(1);
        }
        glDrawArrays(GL_TRIANGLES, 0, vertices.size());
        glDeleteBuffers(buffer);
    }

    private static void matrices(int program, Matrix4f modelView, Matrix4f projection) {
        glUseProgram(program);
        glUniformMatrix4fv(glGetUniformLocation(program, "ModelViewMat"), false, modelView.get(new float[16]));
        glUniformMatrix4fv(glGetUniformLocation(program, "ProjMat"), false, projection.get(new float[16]));
    }

    private static void set(String uniform, Vec v) {
        glUniform3f(glGetUniformLocation(plume, uniform), (float) v.x(), (float) v.y(), (float) v.z());
    }

    private static void context() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            // OpenGL core profile; needs no window server, so it also works in a sandbox.
            // Profile 3.2+ core (99), on Apple's software renderer (70): no GPU or window server needed.
            IntBuffer attributes = stack.ints(99, 0x3200, 70, 0x00020400, 0);
            PointerBuffer format = stack.mallocPointer(1);
            PointerBuffer context = stack.mallocPointer(1);
            IntBuffer count = stack.mallocInt(1);
            int error = CGL.CGLChoosePixelFormat(attributes, format, count);
            if (error == 0) {
                error = CGL.CGLCreateContext(format.get(0), 0, context);
            }
            if (error != 0) {
                throw new IllegalStateException("no off-screen OpenGL context: CGL error " + error
                        + ", formats " + count.get(0));
            }
            CGL.CGLSetCurrentContext(context.get(0));
            GL.createCapabilities();
        }
    }

    private static void framebuffer() {
        glBindFramebuffer(GL_FRAMEBUFFER, glGenFramebuffers());
        int colour = glGenRenderbuffers();
        glBindRenderbuffer(GL_RENDERBUFFER, colour);
        glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, WIDTH, HEIGHT);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, colour);
        int depth = glGenRenderbuffers();
        glBindRenderbuffer(GL_RENDERBUFFER, depth);
        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, WIDTH, HEIGHT);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth);
        glBindVertexArray(glGenVertexArrays());
    }

    private static String resource(String name) throws IOException {
        String path = "/assets/spacemod/shaders/core/" + name;
        try (InputStream in = EffectPreview.class.getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static int program(String vertex, String fragment) {
        int program = glCreateProgram();
        for (int stage : new int[] {GL_VERTEX_SHADER, GL_FRAGMENT_SHADER}) {
            int shader = glCreateShader(stage);
            glShaderSource(shader, stage == GL_VERTEX_SHADER ? vertex : fragment);
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) == 0) {
                throw new IllegalStateException(glGetShaderInfoLog(shader));
            }
            glAttachShader(program, shader);
        }
        glBindAttribLocation(program, 0, "Position");
        glBindAttribLocation(program, 1, "Color");
        glLinkProgram(program);
        if (glGetProgrami(program, GL_LINK_STATUS) == 0) {
            throw new IllegalStateException(glGetProgramInfoLog(program));
        }
        return program;
    }

    private static final String FLAT_VERTEX = """
            #version 150
            in vec3 Position;
            in vec3 Color;
            uniform mat4 ModelViewMat;
            uniform mat4 ProjMat;
            out vec3 colour;
            void main() { colour = Color; gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0); }
            """;
    private static final String FLAT_FRAGMENT = """
            #version 150
            in vec3 colour;
            out vec4 fragColor;
            void main() { fragColor = vec4(colour, 1.0); }
            """;
    private static final String SCREEN_VERTEX = """
            #version 150
            void main() { gl_Position = vec4(float(gl_VertexID & 1) * 4.0 - 1.0, float(gl_VertexID >> 1) * 4.0 - 1.0, 0.0, 1.0); }
            """;
    // Stars on black, or a sunlit planet's surface colours filling the lower view.
    private static final String BACKDROP_FRAGMENT = """
            #version 150
            uniform int Bright;
            out vec4 fragColor;
            void main() {
                vec2 p = gl_FragCoord.xy;
                float star = step(0.9985, fract(sin(dot(floor(p / 2.0), vec2(12.9898, 78.233))) * 43758.5453));
                vec3 colour = vec3(0.55 * star);
                if (Bright == 1 && p.y < 260.0) {
                    float cloud = 0.5 + 0.5 * sin(p.x * 0.031 + sin(p.y * 0.047) * 2.0) * sin(p.y * 0.023);
                    colour = mix(vec3(0.10, 0.24, 0.45), vec3(0.85, 0.83, 0.78), cloud);
                }
                fragColor = vec4(colour, 1.0);
            }
            """;

    private EffectPreview() {}
}
