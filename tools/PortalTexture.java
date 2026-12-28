import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Draws the picture of the copies' portals (mods-src/divine_worldgen, textures/block/copy_portal.png; D-092): 32 frames of
 * two whirls turning against each other, in greys, so the game can lay any copy's colour over it. Ours from nothing: no
 * picture of the game's is read or changed. Run it only to change the look:
 *   java tools/PortalTexture.java mods-src/divine_worldgen/src/main/resources/assets/divine_worldgen/textures/block/copy_portal.png
 * Exit code 0: written.
 */
public class PortalTexture {
    static final int SIZE = 16, FRAMES = 32;

    public static void main(String[] args) throws Exception {
        BufferedImage strip = new BufferedImage(SIZE, SIZE * FRAMES, BufferedImage.TYPE_INT_ARGB);
        Random dice = new Random(92);
        for (int t = 0; t < FRAMES; t++) for (int x = 0; x < SIZE; x++) for (int y = 0; y < SIZE; y++) {
            double v = 0;
            for (int whirl = 0; whirl < 2; whirl++) {
                // one whirl sits in the middle, the other on the corners; distances go round the edge, so tiles meet without a seam
                double dx = around(x + 0.5 - 8 * whirl), dy = around(y + 0.5 - 8 * whirl);
                double far = Math.hypot(dx, dy) / 8, turn = 2 * Math.PI * t / FRAMES;
                double arm = Math.atan2(dy, dx) + (whirl == 0 ? turn : -turn) - far * 9 + whirl * 2;
                v += (Math.sin(whirl == 0 ? arm : -arm) + 1) / 2 / (1 + far * far);
            }
            v = Math.min(1, v * 0.62 + dice.nextDouble() * 0.10);
            int grey = (int) (125 + 130 * v), alpha = (int) (195 + 45 * v);
            strip.setRGB(x, t * SIZE + y, alpha << 24 | grey << 16 | grey << 8 | grey);
        }
        File out = new File(args[0]);
        ImageIO.write(strip, "png", out);
        System.out.println("wrote " + out + " (" + SIZE + "x" + SIZE * FRAMES + ")");
    }

    /** A distance on a tile that repeats: from -8 to 8. */
    static double around(double d) {
        while (d >= SIZE / 2.0) d -= SIZE;
        while (d < -SIZE / 2.0) d += SIZE;
        return d;
    }
}
