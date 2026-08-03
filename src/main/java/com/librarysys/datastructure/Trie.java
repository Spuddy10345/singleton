package com.librarysys.datastructure;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * <h2>Advanced data structure 1 - Trie (prefix tree), used by the Search module.</h2>
 *
 * <p>A Trie stores strings as a tree of characters: every edge is one character
 * and every path from the root spells a prefix. Each node also carries the set of
 * catalogue identifiers whose indexed text passes through it, so answering
 * "which books start with <i>algo</i>?" is a walk of four edges followed by a set
 * read.</p>
 *
 * <h3>Why a Trie rather than the obvious alternatives</h3>
 *
 * <table border="1">
 *   <caption>Cost of an as-you-type prefix query over n titles</caption>
 *   <tr><th>Approach</th><th>Lookup cost</th><th>Notes</th></tr>
 *   <tr><td>Linear scan of an ArrayList</td><td>O(n · m)</td>
 *       <td>Every keystroke re-examines every title.</td></tr>
 *   <tr><td>SQL {@code LIKE 'algo%'}</td><td>O(log n) + network</td>
 *       <td>A round trip per keystroke; the leading-wildcard form
 *           {@code LIKE '%algo%'} cannot use the index at all.</td></tr>
 *   <tr><td>HashMap of title to book</td><td>O(1) exact only</td>
 *       <td>Hashing destroys ordering, so prefixes are impossible.</td></tr>
 *   <tr><td><b>Trie</b></td><td><b>O(p)</b></td>
 *       <td>p = length of the prefix typed, <em>independent of catalogue size</em>.
 *           Also yields autocomplete suggestions for free.</td></tr>
 * </table>
 *
 * <p>The decisive property is that lookup cost depends only on how much the user
 * has typed, not on how many books the library owns - which is exactly what an
 * as-you-type search box needs. The trade-off is memory: identifiers are stored
 * at every node along a path so that a prefix query never has to walk the subtree
 * beneath it. For a catalogue of this size that trade is clearly worth it.</p>
 *
 * <h3>Thread safety</h3>
 * <p>The index is read by the search box on the event dispatch thread while a
 * background thread may be rebuilding it after a catalogue edit. A
 * {@link ReentrantReadWriteLock} lets any number of searches proceed in parallel
 * but gives a rebuild exclusive access, so a query can never observe a
 * half-built tree.</p>
 */
public class Trie {

    /** One character of one or more indexed words. */
    private static final class TrieNode {
        private final Map<Character, TrieNode> children = new HashMap<>();
        /** Identifiers of every entry whose indexed text passes through this node. */
        private final Set<Integer> ids = new LinkedHashSet<>();
        private boolean endOfWord;
    }

    private final ReadWriteLock lock = new ReentrantReadWriteLock();
    private TrieNode root = new TrieNode();
    private int wordCount;
    private int nodeCount = 1;

    /**
     * Indexes every word of a phrase against one identifier.
     *
     * <p>Indexing word by word rather than whole-string means a search for
     * "concurrency" finds <i>Java Concurrency in Practice</i>, not only searches
     * that begin with "java".</p>
     *
     * @param phrase free text such as a title and author
     * @param id     the catalogue identifier to associate with it
     */
    public void insertPhrase(String phrase, int id) {
        if (phrase == null || phrase.isBlank()) {
            return;
        }
        for (String word : phrase.split("\\s+")) {
            insert(word, id);
        }
    }

    /**
     * Indexes a single word.
     *
     * <p>Cost: O(m) where m is the length of the word.</p>
     */
    public void insert(String word, int id) {
        String normalised = normalise(word);
        if (normalised.isEmpty()) {
            return;
        }
        lock.writeLock().lock();
        try {
            TrieNode current = root;
            current.ids.add(id);
            for (int i = 0; i < normalised.length(); i++) {
                char character = normalised.charAt(i);
                TrieNode next = current.children.get(character);
                if (next == null) {
                    next = new TrieNode();
                    current.children.put(character, next);
                    nodeCount++;
                }
                current = next;
                current.ids.add(id);
            }
            if (!current.endOfWord) {
                current.endOfWord = true;
                wordCount++;
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Returns the identifiers of every entry with a word starting with
     * {@code prefix}.
     *
     * <p>Cost: O(p) to walk the prefix, then a copy of the identifier set held at
     * that node - no subtree traversal is required.</p>
     *
     * @return an empty set when the prefix is not present
     */
    public Set<Integer> findIdsWithPrefix(String prefix) {
        String normalised = normalise(prefix);
        lock.readLock().lock();
        try {
            TrieNode node = walkTo(normalised);
            return node == null ? Set.of() : new LinkedHashSet<>(node.ids);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** True when the exact word was indexed. Cost O(m). */
    public boolean contains(String word) {
        String normalised = normalise(word);
        lock.readLock().lock();
        try {
            TrieNode node = walkTo(normalised);
            return node != null && node.endOfWord;
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Autocomplete: the indexed words that begin with {@code prefix}, shortest
     * first, capped at {@code limit}.
     *
     * <p>Implemented as a breadth-first traversal of the subtree below the
     * prefix node, which naturally yields shorter completions before longer ones.</p>
     */
    public List<String> suggest(String prefix, int limit) {
        String normalised = normalise(prefix);
        if (normalised.isEmpty() || limit <= 0) {
            return List.of();
        }
        lock.readLock().lock();
        try {
            TrieNode start = walkTo(normalised);
            if (start == null) {
                return List.of();
            }
            List<String> suggestions = new ArrayList<>();
            Deque<Map.Entry<String, TrieNode>> queue = new ArrayDeque<>();
            queue.add(Map.entry(normalised, start));

            while (!queue.isEmpty() && suggestions.size() < limit) {
                Map.Entry<String, TrieNode> entry = queue.poll();
                String word = entry.getKey();
                TrieNode node = entry.getValue();
                if (node.endOfWord) {
                    suggestions.add(word);
                }
                // Sorted so that suggestions are stable between runs.
                List<Character> keys = new ArrayList<>(node.children.keySet());
                Collections.sort(keys);
                for (Character character : keys) {
                    queue.add(Map.entry(word + character, node.children.get(character)));
                }
            }
            return suggestions;
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Empties the index, ready for a rebuild. */
    public void clear() {
        lock.writeLock().lock();
        try {
            root = new TrieNode();
            wordCount = 0;
            nodeCount = 1;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Number of distinct words indexed. */
    public int getWordCount() {
        lock.readLock().lock();
        try {
            return wordCount;
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Number of nodes in the tree - reported in the search screen's index statistics. */
    public int getNodeCount() {
        lock.readLock().lock();
        try {
            return nodeCount;
        } finally {
            lock.readLock().unlock();
        }
    }

    public boolean isEmpty() {
        return getWordCount() == 0;
    }

    /** Walks the tree along {@code prefix}; caller must already hold a lock. */
    private TrieNode walkTo(String prefix) {
        if (prefix.isEmpty()) {
            return null;
        }
        TrieNode current = root;
        for (int i = 0; i < prefix.length(); i++) {
            current = current.children.get(prefix.charAt(i));
            if (current == null) {
                return null;
            }
        }
        return current;
    }

    /**
     * Case-folds and strips punctuation so that "O'Reilly", "oreilly" and
     * "O'REILLY" all reach the same node.
     */
    private static String normalise(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder(value.length());
        for (char character : value.toLowerCase().toCharArray()) {
            if (Character.isLetterOrDigit(character)) {
                builder.append(character);
            }
        }
        return builder.toString();
    }
}
