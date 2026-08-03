package com.librarysys.datastructure;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the co-borrowing {@link BookGraph} behind the recommendation
 * module.
 */
@DisplayName("BookGraph (co-borrowing graph)")
class BookGraphTest {

    @Nested
    @DisplayName("Building the graph from loan history")
    class Building {

        @Test
        @DisplayName("one member borrowing three titles creates three edges")
        void singleMemberFormsTriangle() {
            // Alice borrowed books 1, 2 and 3, so all three pairs are linked.
            BookGraph graph = BookGraph.fromBorrowingHistory(Map.of(100, List.of(1, 2, 3)));

            assertEquals(3, graph.getVertexCount());
            assertEquals(3, graph.getEdgeCount(), "pairs (1,2) (1,3) (2,3)");
            assertEquals(2, graph.degreeOf(1));
        }

        @Test
        @DisplayName("two members borrowing the same pair give that edge weight 2")
        void repeatedPairStrengthensEdge() {
            BookGraph graph = BookGraph.fromBorrowingHistory(Map.of(
                    100, List.of(1, 2),
                    200, List.of(1, 2)));

            assertEquals(1, graph.getEdgeCount());
            assertEquals(2, graph.neighboursOf(1).get(2),
                    "two members borrowed both, so the link is twice as strong");
        }

        @Test
        @DisplayName("a member who borrowed one title adds a vertex but no edge")
        void singleBorrowingAddsNoEdge() {
            BookGraph graph = BookGraph.fromBorrowingHistory(Map.of(100, List.of(42)));

            assertTrue(graph.containsBook(42));
            assertEquals(0, graph.getEdgeCount());
            assertEquals(0, graph.degreeOf(42));
        }

        @Test
        @DisplayName("borrowing the same title twice does not create a self-loop")
        void duplicateBorrowingIgnored() {
            BookGraph graph = BookGraph.fromBorrowingHistory(Map.of(100, List.of(7, 7, 7)));

            assertEquals(1, graph.getVertexCount());
            assertEquals(0, graph.getEdgeCount());
        }

        @Test
        @DisplayName("empty or null history produces an empty graph rather than failing")
        void emptyHistoryIsSafe() {
            assertEquals(0, BookGraph.fromBorrowingHistory(Map.of()).getVertexCount());
            assertEquals(0, BookGraph.fromBorrowingHistory(null).getVertexCount());
        }
    }

    @Nested
    @DisplayName("Recommendations")
    class Recommendations {

        /**
         * A deliberately shaped history:
         * <pre>
         *   1 ── 2   (weight 2: two members borrowed both)
         *   1 ── 3   (weight 1)
         *   2 ── 4   (weight 1)  -> 4 is two hops from 1
         *   5        (isolated)
         * </pre>
         */
        private BookGraph sampleGraph() {
            return BookGraph.fromBorrowingHistory(Map.of(
                    1, List.of(1, 2),
                    2, List.of(1, 2, 3),
                    3, List.of(2, 4),
                    4, List.of(5)));
        }

        @Test
        @DisplayName("a directly co-borrowed title is recommended first")
        void directLinkRanksHighest() {
            List<BookGraph.Recommendation> results = sampleGraph().recommend(1, 5);

            assertFalse(results.isEmpty());
            assertEquals(2, results.get(0).bookId(), "book 2 shares two readers with book 1");
            assertEquals(1, results.get(0).hops());
            assertEquals(2, results.get(0).sharedReaders());
        }

        @Test
        @DisplayName("a title two hops away is recommended, but ranked below direct links")
        void twoHopLinksAreIncludedButRankLower() {
            List<BookGraph.Recommendation> results = sampleGraph().recommend(1, 5);

            BookGraph.Recommendation twoHop = results.stream()
                    .filter(recommendation -> recommendation.bookId() == 4)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("book 4 should be reachable in two hops"));

            assertEquals(2, twoHop.hops());
            assertTrue(twoHop.score() < results.get(0).score(),
                    "an indirect link must never outrank a direct one");
        }

        @Test
        @DisplayName("the starting title is never recommended back to itself")
        void neverRecommendsItself() {
            List<BookGraph.Recommendation> results = sampleGraph().recommend(1, 10);

            assertTrue(results.stream().noneMatch(recommendation -> recommendation.bookId() == 1));
        }

        @Test
        @DisplayName("results are capped at the requested limit")
        void limitIsRespected() {
            assertEquals(1, sampleGraph().recommend(1, 1).size());
            assertTrue(sampleGraph().recommend(1, 0).isEmpty());
        }

        @Test
        @DisplayName("an unknown or isolated title yields no recommendations")
        void unknownOrIsolatedTitleYieldsNothing() {
            assertTrue(sampleGraph().recommend(999, 5).isEmpty(), "unknown title");
            assertTrue(sampleGraph().recommend(5, 5).isEmpty(), "title nobody co-borrowed");
        }

        @Test
        @DisplayName("the wording explains why a title was suggested")
        void reasonDescribesTheEvidence() {
            List<BookGraph.Recommendation> results = sampleGraph().recommend(1, 5);

            assertEquals("2 readers borrowed both", results.get(0).getReason());
        }
    }

    @Nested
    @DisplayName("Path finding")
    class PathFinding {

        @Test
        @DisplayName("breadth-first search returns the shortest chain between titles")
        void findsShortestPath() {
            // 1 - 2 - 3 - 4 as a chain, plus a shortcut is absent
            BookGraph graph = BookGraph.fromBorrowingHistory(Map.of(
                    1, List.of(1, 2),
                    2, List.of(2, 3),
                    3, List.of(3, 4)));

            assertEquals(List.of(1, 2, 3, 4), graph.findPath(1, 4));
        }

        @Test
        @DisplayName("a title connected to itself returns a single-element path")
        void pathToSelf() {
            BookGraph graph = BookGraph.fromBorrowingHistory(Map.of(1, List.of(1, 2)));

            assertEquals(List.of(1), graph.findPath(1, 1));
        }

        @Test
        @DisplayName("unconnected titles return an empty path")
        void noPathBetweenSeparateComponents() {
            BookGraph graph = BookGraph.fromBorrowingHistory(Map.of(
                    1, List.of(1, 2),
                    2, List.of(8, 9)));

            assertTrue(graph.findPath(1, 9).isEmpty());
            assertTrue(graph.findPath(1, 404).isEmpty(), "unknown title");
        }
    }

    @Nested
    @DisplayName("Neighbours")
    class Neighbours {

        @Test
        @DisplayName("neighbours come back strongest link first")
        void neighboursAreSortedByWeight() {
            BookGraph graph = new BookGraph();
            graph.addCoBorrowing(1, 2);
            graph.addCoBorrowing(1, 3);
            graph.addCoBorrowing(1, 3);
            graph.addCoBorrowing(1, 3);

            List<Integer> order = List.copyOf(graph.neighboursOf(1).keySet());

            assertEquals(List.of(3, 2), order, "book 3 shares three readers, book 2 only one");
        }

        @Test
        @DisplayName("a self-referencing edge is rejected")
        void selfEdgeIgnored() {
            BookGraph graph = new BookGraph();
            graph.addCoBorrowing(5, 5);

            assertEquals(0, graph.getEdgeCount());
        }
    }
}
