package divine.patches.fixes.asynclocator;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The book of stand-ins' searches (asynclocator_stand_ins): one search per stand-in, answers kept for copies, bounded. */
class SearchBookTest {
    @Test
    void aStandInMetTwiceIsSearchedOnce() {
        SearchBook<String> book = new SearchBook<>(8);
        assertTrue(book.begin("a"), "met first: its search starts");
        assertFalse(book.begin("a"), "met again while it runs: no second search");
        assertEquals(SearchBook.State.RUNNING, book.state("a"));
    }

    @Test
    void asyncLocatorsOwnSearchCountsAsRunning() {
        SearchBook<String> book = new SearchBook<>(8);
        book.started("a");
        assertFalse(book.begin("a"), "a copy met while Async Locator's own search runs waits for it");
    }

    @Test
    void anAnswerIsKeptForCopiesIncludingNothingFound() {
        SearchBook<String> book = new SearchBook<>(8);
        book.started("a");
        book.finish("a", "100 64 200");
        assertEquals(SearchBook.State.ANSWERED, book.state("a"));
        assertEquals("100 64 200", book.answer("a"));
        assertFalse(book.begin("a"), "answered: a copy gets the answer, no search");
        book.finish("b", null);
        assertEquals(SearchBook.State.ANSWERED, book.state("b"), "nothing found is an answer too");
        assertNull(book.answer("b"));
    }

    @Test
    void onlyTheLastAnswersAreKept() {
        SearchBook<String> book = new SearchBook<>(2);
        book.finish("a", "1");
        book.finish("b", "2");
        book.finish("c", "3");
        assertEquals(SearchBook.State.UNKNOWN, book.state("a"), "the oldest answer is dropped past the limit");
        assertTrue(book.begin("a"), "a copy met after its answer was dropped is searched again");
        assertEquals(SearchBook.State.ANSWERED, book.state("c"));
    }

    @Test
    void forgetEmptiesEverything() {
        SearchBook<String> book = new SearchBook<>(8);
        book.started("a");
        book.finish("b", "2");
        book.forget();
        assertEquals(SearchBook.State.UNKNOWN, book.state("a"));
        assertEquals(SearchBook.State.UNKNOWN, book.state("b"));
    }
}
