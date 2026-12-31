/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.feedback;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.top_logic.tracker.Issue;
import com.top_logic.tracker.IssueTracker;

/**
 * Looks for issues, open and closed, that may be about the same subject as one to be filed.
 *
 * <p>
 * The search does not rely on the search terms of the agent alone: the server also searches for the
 * title and for its longest words. An issue found by a term counts, and so does one with the whole
 * title. A single word of the title finds too much, so an issue has to contain two of them.
 * </p>
 */
final class DuplicateSearch {

	/** How many search terms of the agent are used at most. */
	static final int MAX_TERMS = 3;

	/** How many words of the title are searched for. */
	private static final int TITLE_WORDS = 3;

	/** The length of the shortest word of the title worth a search. */
	private static final int MIN_WORD_LENGTH = 4;

	/** How many hits of a search for a term or the title are named. */
	private static final int HITS = 10;

	/** How many hits of a search for a word are compared with those of the other words. */
	private static final int WORD_HITS = 50;

	private DuplicateSearch() {
		// Static utility.
	}

	/**
	 * The issues that may be about the same subject, each once.
	 *
	 * @param issues
	 *        The issues to search.
	 * @param title
	 *        The title of the issue to be filed.
	 * @param terms
	 *        The search terms of the agent, of which the first {@link #MAX_TERMS} are used.
	 */
	static List<Issue> find(IssueTracker issues, String title, List<String> terms) {
		Map<Integer, Issue> result = new LinkedHashMap<>();
		Set<String> texts = new LinkedHashSet<>();
		texts.add(title.strip());
		terms.stream().filter(term -> term != null && !term.isBlank()).map(String::strip).limit(MAX_TERMS)
			.forEach(texts::add);
		for (String text : texts) {
			for (Issue issue : search(issues, text, HITS)) {
				result.putIfAbsent(Integer.valueOf(issue.number()), issue);
			}
		}

		List<String> words = words(title);
		Map<Integer, Integer> matches = new HashMap<>();
		for (String word : words) {
			for (Issue issue : search(issues, word, WORD_HITS)) {
				Integer number = Integer.valueOf(issue.number());
				if (matches.merge(number, Integer.valueOf(1), Integer::sum).intValue() >= 2) {
					result.putIfAbsent(number, issue);
				}
			}
		}
		return new ArrayList<>(result.values());
	}

	private static List<Issue> search(IssueTracker issues, String text, int limit) {
		return issues.search(text, null, 1, limit);
	}

	/** The longest words of the given title, longest first. */
	private static List<String> words(String title) {
		Set<String> words = new LinkedHashSet<>();
		for (String word : title.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
			if (word.length() >= MIN_WORD_LENGTH) {
				words.add(word);
			}
		}
		return words.stream().sorted(Comparator.comparingInt(String::length).reversed()).limit(TITLE_WORDS).toList();
	}

}
