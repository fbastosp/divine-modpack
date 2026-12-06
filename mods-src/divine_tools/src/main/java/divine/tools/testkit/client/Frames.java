package divine.tools.testkit.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * How long every frame took, so a pause is a number and not a feeling. A script puts marks in the timeline
 * ("the stage opens"); for each mark, the frames from it to the next mark are summed up: how many, the longest, how
 * many were long enough to notice, and when the longest ones happened.
 */
final class Frames {
    /** One stretch of the timeline, from a mark to the next. */
    static final class Span {
        final String label;
        final long startNanos = System.nanoTime();
        int frames, over50, over100;
        long longest, total;
        /** the longest frames: {milliseconds since the mark, frame length in ms} */
        final List<double[]> worst = new ArrayList<>();

        Span(String label) { this.label = label; }

        void add(long nanos, long now) {
            frames++;
            total += nanos;
            if (nanos > longest) longest = nanos;
            if (nanos > 50_000_000L) over50++;
            if (nanos > 100_000_000L) over100++;
            if (nanos > 30_000_000L) {
                worst.add(new double[] { (now - nanos - startNanos) / 1e6, nanos / 1e6 });
                if (worst.size() > 12) { // keep the dozen longest
                    int min = 0;
                    for (int i = 1; i < worst.size(); i++) if (worst.get(i)[1] < worst.get(min)[1]) min = i;
                    worst.remove(min);
                }
            }
        }

        double longestMs() { return longest / 1e6; }

        String line() {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format(Locale.ROOT, "frames after \"%s\": %d in %.1f s, longest %.0f ms, %d over 50 ms, %d over 100 ms", label, frames, total / 1e9, longest / 1e6, over50, over100));
            if (!worst.isEmpty()) {
                sb.append("; long frames (ms after the mark: length):");
                for (double[] w : worst) sb.append(String.format(Locale.ROOT, " %.0f: %.0f", w[0], w[1]));
            }
            return sb.toString();
        }
    }

    private static final List<Span> SPANS = new ArrayList<>();
    private static Span current;
    private static long last;

    private Frames() { }

    /** A new stretch starts here. */
    static void mark(String label) {
        current = new Span(label);
        SPANS.add(current);
        last = 0; // the frame in progress belongs to neither stretch
    }

    /** Called at the start of every frame. */
    static void frame() {
        long now = System.nanoTime();
        if (current != null && last != 0) current.add(now - last, now);
        last = now;
    }

    static List<Span> spans() { return SPANS; }

    static Span span(String label) {
        for (Span s : SPANS) if (s.label.equals(label)) return s;
        return null;
    }
}
