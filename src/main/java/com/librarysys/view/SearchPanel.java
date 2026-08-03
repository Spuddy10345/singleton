package com.librarysys.view;

import com.librarysys.controller.SearchController;
import com.librarysys.model.entity.Book;
import com.librarysys.service.RecommendationService;
import com.librarysys.view.table.BookTableModel;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.List;

/**
 * The Search screen, where both advanced data structures are visible at work.
 *
 * <p>Typing filters the catalogue on every keystroke using the in-memory
 * {@link com.librarysys.datastructure.Trie}: the lookup costs O(length of the
 * prefix) and touches neither the database nor a background thread, which is what
 * makes as-you-type response possible. Selecting a result runs a depth-two
 * breadth-first search over the co-borrowing
 * {@link com.librarysys.datastructure.BookGraph} to suggest related titles.</p>
 *
 * <p>The footer reports live statistics for both structures - node counts, word
 * counts, vertices and edges - so the effect of adding a book or issuing a loan
 * on the underlying structures can be seen directly in the interface.</p>
 */
public class SearchPanel extends GlassPanel {

    private static final int MAX_SUGGESTIONS = 6;

    private final SearchController controller;

    private final JTextField queryField = UITheme.textField(30);
    private final JLabel suggestionLabel = UITheme.caption(" ");
    private final JLabel resultCountLabel = UITheme.caption("Start typing to search the catalogue.");
    private final JLabel structureLabel = UITheme.caption(" ");

    private final BookTableModel resultsModel = new BookTableModel();
    private final JTable resultsTable = new JTable(resultsModel);

    private final JPanel recommendationList = new JPanel();
    private final JLabel recommendationHeading = UITheme.heading("Related Titles");

    public SearchPanel(SearchController controller) {
        super(new BorderLayout(0, 12));
        this.controller = controller;
        setBorder(UITheme.padding(16, 16, 16, 16));

        add(buildSearchBar(), BorderLayout.NORTH);
        add(buildBody(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);
    }

    private JPanel buildSearchBar() {
        JPanel wrapper = new JPanel(new BorderLayout(0, 6));
        wrapper.setOpaque(false);
        wrapper.add(UITheme.heading("Prefix Search"), BorderLayout.NORTH);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        bar.setOpaque(false);

        queryField.setToolTipText("Type any part of a title or author - results update as you type");
        queryField.setFont(UITheme.SUBTITLE);
        queryField.setPreferredSize(new Dimension(360, 34));

        // Every keystroke re-queries the Trie. Affordable precisely because the
        // structure answers in time proportional to the prefix, not the catalogue.
        queryField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                runSearch();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                runSearch();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                runSearch();
            }
        });

        JButton clearButton = UITheme.secondaryButton("Clear");
        clearButton.addActionListener(event -> {
            queryField.setText("");
            queryField.requestFocusInWindow();
        });

        JButton rebuildButton = UITheme.secondaryButton("Rebuild Index");
        rebuildButton.setToolTipText("Re-reads the catalogue and rebuilds the prefix index");
        rebuildButton.addActionListener(event -> {
            resultCountLabel.setText("Rebuilding index...");
            controller.rebuildIndex(count -> {
                resultCountLabel.setText("Index rebuilt over " + count + " titles.");
                updateStructureStats();
                runSearch();
            }, error -> Dialogs.showError(this, error));
        });

        bar.add(UITheme.caption("Search:"));
        bar.add(queryField);
        bar.add(clearButton);
        bar.add(rebuildButton);

        JPanel labels = new JPanel(new BorderLayout());
        labels.setOpaque(false);
        labels.add(bar, BorderLayout.NORTH);
        labels.add(suggestionLabel, BorderLayout.SOUTH);

        wrapper.add(labels, BorderLayout.CENTER);
        return wrapper;
    }

    private Component buildBody() {
        UITheme.styleTable(resultsTable);
        // Titles and authors matter most here; the identifier and counts are
        // narrow, so the remaining width goes to the text.
        UITheme.applyColumnWidths(resultsTable, 45, 110, 300, 170, 130, 55, 70, 55);
        resultsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        resultsTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                showRecommendationsForSelection();
            }
        });

        recommendationList.setLayout(new BoxLayout(recommendationList, BoxLayout.Y_AXIS));
        recommendationList.setOpaque(false);

        JPanel right = new JPanel(new BorderLayout(0, 8));
        right.setOpaque(false);
        right.setBorder(UITheme.padding(0, 12, 0, 0));

        JPanel headingRow = new JPanel(new BorderLayout());
        headingRow.setOpaque(false);
        headingRow.add(recommendationHeading, BorderLayout.NORTH);
        headingRow.add(UITheme.caption("Readers who borrowed the selected title also borrowed:"),
                BorderLayout.SOUTH);
        right.add(headingRow, BorderLayout.NORTH);
        right.add(UITheme.scrollPane(recommendationList), BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                UITheme.scrollPane(resultsTable), right);
        split.setOpaque(false);
        split.setBorder(null);
        split.setResizeWeight(0.62);
        split.setDividerSize(6);
        return split;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(resultCountLabel, BorderLayout.WEST);
        footer.add(structureLabel, BorderLayout.EAST);
        return footer;
    }

    // ------------------------------------------------------------------
    // Behaviour
    // ------------------------------------------------------------------

    /** Called when the screen becomes visible, and after the index is first built. */
    public void onShown() {
        updateStructureStats();
        queryField.requestFocusInWindow();
        if (!queryField.getText().isBlank()) {
            runSearch();
        }
    }

    private void runSearch() {
        String prefix = queryField.getText().trim();
        if (prefix.isEmpty()) {
            resultsModel.setRows(List.of());
            suggestionLabel.setText(" ");
            resultCountLabel.setText("Start typing to search the catalogue.");
            clearRecommendations("Select a search result to see related titles.");
            return;
        }

        if (!controller.isIndexBuilt()) {
            resultCountLabel.setText("The search index is still being built...");
            return;
        }

        List<Book> matches = controller.searchByPrefix(prefix);
        resultsModel.setRows(matches);
        resultCountLabel.setText(matches.isEmpty()
                ? "No titles begin with '" + prefix + "'."
                : matches.size() + " " + (matches.size() == 1 ? "title" : "titles")
                        + " matched '" + prefix + "'.");

        List<String> suggestions = controller.suggest(prefix, MAX_SUGGESTIONS);
        suggestionLabel.setText(suggestions.isEmpty()
                ? " "
                : "Completions: " + String.join("  ·  ", suggestions));

        clearRecommendations("Select a search result to see related titles.");
    }

    private void showRecommendationsForSelection() {
        int viewRow = resultsTable.getSelectedRow();
        if (viewRow < 0) {
            return;
        }
        Book book = resultsModel.getRow(resultsTable.convertRowIndexToModel(viewRow));
        if (book == null) {
            return;
        }

        recommendationHeading.setText("Related to '" + shorten(book.getTitle()) + "'");
        clearRecommendations("Searching the co-borrowing graph...");

        controller.recommendFor(book.getBookId(), MAX_SUGGESTIONS, suggestions -> {
            if (suggestions.isEmpty()) {
                clearRecommendations("No borrowing history links this title to another yet.");
                return;
            }
            recommendationList.removeAll();
            for (RecommendationService.Suggestion suggestion : suggestions) {
                recommendationList.add(buildSuggestionCard(suggestion));
                recommendationList.add(Box.createVerticalStrut(8));
            }
            recommendationList.revalidate();
            recommendationList.repaint();
        }, error -> Dialogs.showError(this, error));
    }

    /** One suggestion, showing the title, why it was suggested, and its strength. */
    private JPanel buildSuggestionCard(RecommendationService.Suggestion suggestion) {
        JPanel card = new GlassPanel(new BorderLayout(8, 2), UITheme.CARD, 10);
        card.setBorder(BorderFactory.createEmptyBorder(9, 11, 9, 11));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 78));

        Book book = suggestion.book();

        JLabel title = UITheme.label(shorten(book.getTitle()));
        title.setFont(UITheme.BODY_BOLD);

        JLabel author = UITheme.caption(book.getAuthor());

        JLabel reason = UITheme.caption(suggestion.reason()
                + "  ·  " + (suggestion.hops() == 1 ? "direct link" : "2 steps away")
                + "  ·  score " + String.format("%.1f", suggestion.score()));
        reason.setForeground(suggestion.hops() == 1 ? UITheme.ACCENT : UITheme.TEXT_MUTED);

        JPanel text = new JPanel();
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.setOpaque(false);
        text.add(title);
        text.add(author);
        text.add(reason);

        card.add(text, BorderLayout.CENTER);

        JLabel availability = UITheme.caption(book.isAvailable()
                ? book.getAvailableCopies() + " free" : "all out");
        availability.setForeground(book.isAvailable() ? UITheme.SUCCESS : UITheme.WARNING);
        card.add(availability, BorderLayout.EAST);

        return card;
    }

    private void clearRecommendations(String message) {
        recommendationList.removeAll();
        JLabel placeholder = UITheme.caption(message);
        placeholder.setAlignmentX(Component.LEFT_ALIGNMENT);
        recommendationList.add(placeholder);
        recommendationList.revalidate();
        recommendationList.repaint();
    }

    /** Refreshes the live Trie and graph statistics shown in the footer. */
    public void updateStructureStats() {
        structureLabel.setText(controller.describeStructures());
    }

    private static String shorten(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 42 ? text : text.substring(0, 40) + "...";
    }
}
