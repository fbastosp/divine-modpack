package divine.patches.fixes.asynclocator;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Which stand-in maps' searches are running and which have an answer, by the stand-in's search id (StandIns). One search
 * per id at a time: a stand-in met again while its search runs waits for it. An answer is kept for the stand-ins copied
 * while their search ran (a hopper, a broken chest, /loot: the copy is met later and gets the answer the original got),
 * the last LIMIT answers only (C-26): a copy met after its answer was dropped is searched again, which costs a search
 * and gives the same answer. Emptied when the server stops (C-08). Plain Java, unit-tested (C-35).
 * Threads: the server thread in practice; synchronized all the same.
 *
 * @param <T> the answer: where the structure is, or null for "nothing found"
 */
final class SearchBook<T> {
    /** What the book knows of a search. */
    enum State { UNKNOWN, RUNNING, ANSWERED }

    private final int limit;
    private final Set<String> running = new HashSet<>();
    private final LinkedHashMap<String, T> answers;

    SearchBook(int limit) {
        this.limit = limit;
        this.answers = new LinkedHashMap<>(16, 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, T> eldest) {
                return size() > SearchBook.this.limit;
            }
        };
    }

    synchronized State state(String id) {
        if (answers.containsKey(id)) return State.ANSWERED;
        return running.contains(id) ? State.RUNNING : State.UNKNOWN;
    }

    /** The answer of an ANSWERED search (null: nothing was found). */
    synchronized T answer(String id) {
        return answers.get(id);
    }

    /** A search for this id is to start: true if none runs and none has answered (then it counts as running). */
    synchronized boolean begin(String id) {
        if (answers.containsKey(id) || running.contains(id)) return false;
        running.add(id);
        return true;
    }

    /** A search for this id has started elsewhere (Async Locator's own, as it makes the stand-in). */
    synchronized void started(String id) {
        if (!answers.containsKey(id)) running.add(id);
    }

    /** A search for this id ended with this answer (null: nothing found). */
    synchronized void finish(String id, T answer) {
        running.remove(id);
        answers.put(id, answer);
    }

    synchronized void forget() {
        running.clear();
        answers.clear();
    }
}
