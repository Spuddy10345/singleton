package com.librarysys.datastructure;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * <h2>Advanced data structure 2 - weighted undirected graph, used by the Loans module.</h2>
 *
 * <p>Loan history is naturally a <em>bipartite</em> graph of members and books.
 * Projecting it onto the books alone gives the structure held here: each vertex
 * is a title, and an edge joins two titles that at least one member has borrowed
 * together. The edge weight is how many members did so - a direct measure of how
 * related the two titles are in practice.</p>
 *
 * <pre>
 *   Alice borrowed: Clean Code, Clean Architecture, Design Patterns
 *   Bilal borrowed: Clean Code, Design Patterns, Head First Design Patterns
 *
 *   projected graph:      Clean Code ──2── Design Patterns
 *                              │ 1            │ 1
 *                      Clean Architecture   Head First DP
 * </pre>
 *
 * <h3>Why a graph</h3>
 * <p>The question "what else should this borrower look at?" is a question about
 * <em>relationships between</em> records, not about the records themselves. In a
 * table that means a self-join of the loans table against itself for every
 * query; as a graph it is a two-level breadth-first traversal from one vertex,
 * costing O(V + E) in the worst case but in practice only touching the small
 * neighbourhood around the starting title. Depth 2 is what produces genuinely
 * useful suggestions: depth 1 is "borrowed with this book", depth 2 reaches
 * "borrowed with books that are borrowed with this book" - a title the reader has
 * no direct connection to yet.</p>
 *
 * <p>An adjacency <em>map</em> ({@code Map<Integer, Map<Integer, Integer>>}) is
 * used rather than an adjacency matrix because the graph is sparse: a library
 * with 10,000 titles would need a 100-million-cell matrix, almost all zero, while
 * the map holds only edges that actually exist and still answers "neighbours of
 * v" in O(1).</p>
 *
 * <h3>Thread safety</h3>
 * <p>As with the search index, a {@link ReentrantReadWriteLock} allows concurrent
 * recommendation queries while a background rebuild takes exclusive access.</p>
 */
public class BookGraph {

    /** A suggested title, with the evidence behind the suggestion. */
    public record Recommendation(int bookId, double score, int hops, int sharedReaders) {

        /** Wording shown in the "why am I seeing this" column. */
        public String getReason() {
            if (hops == 1) {
                return sharedReaders == 1
                        ? "1 reader borrowed both"
                        : sharedReaders + " readers borrowed both";
            }
            return "Linked through a related title";
        }
    }

    /** book -> (neighbour -> number of members who borrowed both). */
    private final Map<Integer, Map<Integer, Integer>> adjacency = new HashMap<>();
    private final ReadWriteLock lock = new ReentrantReadWriteLock();

    /**
     * Builds the projected graph from the bipartite borrowing history.
     *
     * <p>For each member, every unordered pair of the titles they borrowed gains
     * one unit of weight. Cost is O(sum of k² ) over members who borrowed k
     * titles each - trivial at library scale, and the whole graph is rebuilt in a
     * background thread rather than on the event dispatch thread.</p>
     *
     * @param historyByMember member identifier to the titles that member borrowed
     */
    public static BookGraph fromBorrowingHistory(Map<Integer, List<Integer>> historyByMember) {
        BookGraph graph = new BookGraph();
        if (historyByMember == null) {
            return graph;
        }
        for (List<Integer> borrowed : historyByMember.values()) {
            if (borrowed == null || borrowed.isEmpty()) {
                continue;
            }
            List<Integer> distinct = new ArrayList<>(new java.util.LinkedHashSet<>(borrowed));
            for (Integer bookId : distinct) {
                graph.addVertex(bookId);
            }
            for (int i = 0; i < distinct.size(); i++) {
                for (int j = i + 1; j < distinct.size(); j++) {
                    graph.addCoBorrowing(distinct.get(i), distinct.get(j));
                }
            }
        }
        return graph;
    }

    /** Adds an isolated title, so books nobody has borrowed still appear in the graph. */
    public void addVertex(int bookId) {
        lock.writeLock().lock();
        try {
            adjacency.computeIfAbsent(bookId, key -> new HashMap<>());
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Records that one further member borrowed both titles, strengthening the
     * edge between them by one. The edge is undirected, so both directions are
     * updated.
     */
    public void addCoBorrowing(int bookA, int bookB) {
        if (bookA == bookB) {
            return;
        }
        lock.writeLock().lock();
        try {
            adjacency.computeIfAbsent(bookA, key -> new HashMap<>()).merge(bookB, 1, Integer::sum);
            adjacency.computeIfAbsent(bookB, key -> new HashMap<>()).merge(bookA, 1, Integer::sum);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Recommends titles related to {@code bookId} by breadth-first search to a
     * depth of two.
     *
     * <p>Scoring: a title borrowed directly alongside the starting title scores
     * its edge weight; a title two hops away scores the weaker of the two edges
     * on the path, halved, so an indirect connection can never outrank a direct
     * one of equal strength. Results are sorted by score, highest first.</p>
     *
     * @param bookId the title being viewed
     * @param limit  maximum number of suggestions
     * @return suggestions, excluding {@code bookId} itself, strongest first
     */
    public List<Recommendation> recommend(int bookId, int limit) {
        if (limit <= 0) {
            return List.of();
        }
        lock.readLock().lock();
        try {
            if (!adjacency.containsKey(bookId)) {
                return List.of();
            }

            Map<Integer, Double> scores = new HashMap<>();
            Map<Integer, Integer> hopsTo = new HashMap<>();
            Map<Integer, Integer> sharedReaders = new HashMap<>();

            Set<Integer> visited = new HashSet<>();
            visited.add(bookId);

            // --- hop 1: direct co-borrowings -----------------------------
            Map<Integer, Integer> direct = adjacency.getOrDefault(bookId, Map.of());
            for (Map.Entry<Integer, Integer> edge : direct.entrySet()) {
                int neighbour = edge.getKey();
                int weight = edge.getValue();
                visited.add(neighbour);
                scores.merge(neighbour, (double) weight, Double::sum);
                hopsTo.put(neighbour, 1);
                sharedReaders.put(neighbour, weight);
            }

            // --- hop 2: neighbours of those neighbours --------------------
            for (Map.Entry<Integer, Integer> edge : direct.entrySet()) {
                int neighbour = edge.getKey();
                int firstWeight = edge.getValue();
                for (Map.Entry<Integer, Integer> second : adjacency.getOrDefault(neighbour, Map.of()).entrySet()) {
                    int candidate = second.getKey();
                    if (visited.contains(candidate)) {
                        continue;
                    }
                    double score = Math.min(firstWeight, second.getValue()) * 0.5;
                    scores.merge(candidate, score, Double::sum);
                    hopsTo.putIfAbsent(candidate, 2);
                    sharedReaders.merge(candidate, second.getValue(), Integer::max);
                }
            }

            List<Recommendation> recommendations = new ArrayList<>(scores.size());
            for (Map.Entry<Integer, Double> entry : scores.entrySet()) {
                recommendations.add(new Recommendation(
                        entry.getKey(),
                        entry.getValue(),
                        hopsTo.getOrDefault(entry.getKey(), 2),
                        sharedReaders.getOrDefault(entry.getKey(), 0)));
            }
            // Strongest first; ties broken by identifier so output is deterministic.
            recommendations.sort((left, right) -> {
                int byScore = Double.compare(right.score(), left.score());
                return byScore != 0 ? byScore : Integer.compare(left.bookId(), right.bookId());
            });

            return recommendations.size() > limit
                    ? new ArrayList<>(recommendations.subList(0, limit))
                    : recommendations;
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Shortest chain of titles connecting two books, found by breadth-first
     * search. Used by the search screen to explain <em>how</em> two titles are
     * related.
     *
     * @return the path including both endpoints, or an empty list if unconnected
     */
    public List<Integer> findPath(int from, int to) {
        lock.readLock().lock();
        try {
            if (!adjacency.containsKey(from) || !adjacency.containsKey(to)) {
                return List.of();
            }
            if (from == to) {
                return List.of(from);
            }

            Map<Integer, Integer> parent = new HashMap<>();
            Set<Integer> seen = new HashSet<>();
            Deque<Integer> queue = new ArrayDeque<>();
            queue.add(from);
            seen.add(from);

            while (!queue.isEmpty()) {
                int current = queue.poll();
                for (int neighbour : adjacency.getOrDefault(current, Map.of()).keySet()) {
                    if (!seen.add(neighbour)) {
                        continue;
                    }
                    parent.put(neighbour, current);
                    if (neighbour == to) {
                        return reconstructPath(parent, from, to);
                    }
                    queue.add(neighbour);
                }
            }
            return List.of();
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Titles borrowed directly alongside this one, strongest link first. */
    public Map<Integer, Integer> neighboursOf(int bookId) {
        lock.readLock().lock();
        try {
            Map<Integer, Integer> edges = adjacency.get(bookId);
            if (edges == null || edges.isEmpty()) {
                return Map.of();
            }
            List<Map.Entry<Integer, Integer>> sorted = new ArrayList<>(edges.entrySet());
            sorted.sort(Map.Entry.<Integer, Integer>comparingByValue().reversed());
            Map<Integer, Integer> ordered = new LinkedHashMap<>();
            for (Map.Entry<Integer, Integer> entry : sorted) {
                ordered.put(entry.getKey(), entry.getValue());
            }
            return Collections.unmodifiableMap(ordered);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Number of titles in the graph. */
    public int getVertexCount() {
        lock.readLock().lock();
        try {
            return adjacency.size();
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Number of distinct relationships; each undirected edge counted once. */
    public int getEdgeCount() {
        lock.readLock().lock();
        try {
            int directed = adjacency.values().stream().mapToInt(Map::size).sum();
            return directed / 2;
        } finally {
            lock.readLock().unlock();
        }
    }

    /** How many titles are directly related to this one. */
    public int degreeOf(int bookId) {
        lock.readLock().lock();
        try {
            return adjacency.getOrDefault(bookId, Map.of()).size();
        } finally {
            lock.readLock().unlock();
        }
    }

    public boolean containsBook(int bookId) {
        lock.readLock().lock();
        try {
            return adjacency.containsKey(bookId);
        } finally {
            lock.readLock().unlock();
        }
    }

    public void clear() {
        lock.writeLock().lock();
        try {
            adjacency.clear();
        } finally {
            lock.writeLock().unlock();
        }
    }

    private static List<Integer> reconstructPath(Map<Integer, Integer> parent, int from, int to) {
        List<Integer> path = new ArrayList<>();
        Integer step = to;
        while (step != null) {
            path.add(step);
            if (step == from) {
                break;
            }
            step = parent.get(step);
        }
        Collections.reverse(path);
        return path;
    }
}
