package divine.patches.fixes.minecraft;

import it.unimi.dsi.fastutil.longs.Long2BooleanFunction;
import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A structure's predictions map under its level's lock (minecraft_search_tables_lock): the prediction runs with the lock
 * free, a remembered answer is never predicted again, the first stored answer is kept, and many threads predicting,
 * reading and removing at once leave a consistent map.
 */
class StructureTablesTest {
    private static Long2BooleanOpenHashMap checks(ReentrantLock lock) {
        return StructureTables.lockedChecks(lock, new AtomicInteger());
    }

    @Test
    void thePredictionRunsWithTheLockFree() {
        ReentrantLock lock = new ReentrantLock();
        Long2BooleanOpenHashMap map = checks(lock);
        boolean[] lockedDuring = { true };
        boolean answer = map.computeIfAbsent(7L, (Long2BooleanFunction) k -> { lockedDuring[0] = lock.isLocked(); return true; });
        assertTrue(answer);
        assertFalse(lockedDuring[0], "no thread holds the lock while the structure's spot is predicted");
        assertFalse(lock.isLocked(), "the lock is free afterwards");
    }

    @Test
    void aRememberedAnswerIsNotPredictedAgain() {
        Long2BooleanOpenHashMap map = checks(new ReentrantLock());
        map.computeIfAbsent(7L, (Long2BooleanFunction) k -> false);
        AtomicInteger predictions = new AtomicInteger();
        boolean again = map.computeIfAbsent(7L, (Long2BooleanFunction) k -> { predictions.incrementAndGet(); return true; });
        assertFalse(again, "the remembered answer");
        assertEquals(0, predictions.get());
    }

    @Test
    void theFirstStoredAnswerIsKept() {
        Long2BooleanOpenHashMap map = checks(new ReentrantLock());
        // another thread stores its answer while this one predicts: the stored one is kept and given back
        boolean got = map.computeIfAbsent(9L, (Long2BooleanFunction) k -> { map.put(9L, true); return false; });
        assertTrue(got, "the answer stored first");
        assertTrue(map.get(9L));
    }

    @Test
    void removeTakesTheLock() throws Exception {
        ReentrantLock lock = new ReentrantLock();
        Long2BooleanOpenHashMap map = checks(lock);
        map.put(1L, true);
        lock.lock();
        try {
            ExecutorService other = Executors.newSingleThreadExecutor();
            Future<Boolean> removal = other.submit(() -> map.remove(1L));
            Thread.sleep(100);
            assertFalse(removal.isDone(), "a remove waits while another thread holds the level's lock");
            lock.unlock();
            assertTrue(removal.get(5, TimeUnit.SECONDS));
            other.shutdown();
        } finally {
            if (lock.isHeldByCurrentThread()) lock.unlock();
        }
    }

    @Test
    void manyThreadsLeaveAConsistentMap() throws Exception {
        ReentrantLock lock = new ReentrantLock();
        Long2BooleanOpenHashMap map = checks(lock);
        int threads = 8, rounds = 20_000, keys = 512;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> work = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            boolean remover = t % 4 == 0; // as the server thread drops a chunk's predictions once its starts are real
            work.add(pool.submit(() -> {
                start.await();
                ThreadLocalRandom r = ThreadLocalRandom.current();
                for (int i = 0; i < rounds; i++) {
                    long key = r.nextInt(keys);
                    if (remover && r.nextBoolean()) map.remove(key);
                    else if (map.computeIfAbsent(key, (Long2BooleanFunction) k -> (k & 1) == 0) != ((key & 1) == 0)) throw new AssertionError("wrong answer for " + key);
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : work) f.get(60, TimeUnit.SECONDS);
        pool.shutdown();
        int present = 0;
        for (long k = 0; k < keys; k++) {
            if (map.containsKey(k)) {
                present++;
                assertEquals((k & 1) == 0, map.get(k), "a stored answer is the prediction for its key");
            }
        }
        assertEquals(present, map.size(), "the map's count matches what it holds");
        assertFalse(lock.isLocked());
    }
}
