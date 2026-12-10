/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.tools.model.messages.SearchResponse;
import com.top_logic.ai.core.tools.model.messages.SearchResult;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.util.TLContext;
import com.top_logic.util.model.ModelService;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;

/**
 * Tests {@link ModelSearchTool} with queries of several words against the test model
 * {@code test.modelsearch}, whose labels are given in English and German.
 */
public class TestModelSearchTool extends BasicTestCase {

	private static final String MODULE = "test.modelsearch";

	private static final String PROJECT = MODULE + ":Project";

	private static final String PROJECT_MEMBERS = PROJECT + "#members";

	private static final String PROJECT_EDITORS = PROJECT + "#editors";

	private static final String PROJECT_VIEWERS = PROJECT + "#viewers";

	private static final String PROJECT_OWNER = PROJECT + "#owner";

	private static final String TEAM_MEMBERS = MODULE + ":Team#members";

	/**
	 * A word of the type label and a word of the attribute label find only the attribute of that
	 * type: neither the attribute of the same name of another type nor the type itself.
	 */
	public void testTypeWordNarrowsToAttributeOfThatType() {
		SearchResponse response = search("Projekt Mitglieder", null);

		assertTrue(response.isAllWordsMatched());
		assertEquals(List.of(PROJECT_MEMBERS), qualifiedNames(response));
		assertEquals(List.of("projekt", "mitglieder"), response.getResults().get(0).getMatchedWords());
		assertEquals(List.of(), response.getUnmatchedWords());
		assertFalse(qualifiedNames(response).contains(TEAM_MEMBERS));
		assertFalse(qualifiedNames(response).contains(PROJECT));
	}

	/**
	 * Punctuation that cannot occur in a model name separates words.
	 */
	public void testPunctuationSeparatesWords() {
		SearchResponse response = search("„Projekt“, Mitglieder!", null);

		assertTrue(response.isAllWordsMatched());
		assertEquals(List.of(PROJECT_MEMBERS), qualifiedNames(response));
	}

	/**
	 * A word given twice counts once.
	 */
	public void testDuplicateWordCountsOnce() {
		SearchResponse response = search("owner Owner", MODULE);

		assertTrue(response.isAllWordsMatched());
		assertEquals(PROJECT_OWNER, response.getResults().get(0).getQualifiedName());
		assertEquals(List.of("owner"), response.getResults().get(0).getMatchedWords());
	}

	/**
	 * Synonyms in German and English that no element matches together find every element that
	 * matches one of them.
	 */
	public void testSynonymsFindEveryElementMatchingAWord() {
		SearchResponse response = search("Betrachter editors viewers owner", MODULE);

		assertFalse(response.isAllWordsMatched());
		List<String> names = qualifiedNames(response);
		assertTrue(names.toString(), names.contains(PROJECT_VIEWERS));
		assertTrue(names.toString(), names.contains(PROJECT_EDITORS));
		assertTrue(names.toString(), names.contains(PROJECT_OWNER));
		assertEquals(List.of(), response.getUnmatchedWords());
	}

	/**
	 * If no element matches all words, an element with more matched words comes before an element
	 * with fewer, even with a lower score.
	 */
	public void testMoreWordsComeBeforeHigherScore() {
		SearchResponse response = search("Betrachter Bearbeiter owner", MODULE);

		assertFalse(response.isAllWordsMatched());
		SearchResult first = response.getResults().get(0);
		assertEquals(PROJECT_VIEWERS, first.getQualifiedName());
		assertEquals(List.of("betrachter", "bearbeiter"), first.getMatchedWords());

		SearchResult owner = result(response, PROJECT_OWNER);
		assertEquals(List.of("owner"), owner.getMatchedWords());
		assertTrue(first.getScore() < owner.getScore());
	}

	/**
	 * A query of one word ranks by the kind of match: exact name before name prefix before name
	 * contains before label.
	 */
	public void testOneWordRanksByKindOfMatch() {
		SearchResponse response = search("budget", MODULE);

		assertTrue(response.isAllWordsMatched());
		assertEquals(List.of("budget", "budgetLimit", "totalBudget", "costs"), names(response));
		assertEquals(List.of(1000, 500, 250, 100),
			response.getResults().stream().map(SearchResult::getScore).toList());
		assertEquals(List.of("name", "name", "name", "label"),
			response.getResults().stream().map(SearchResult::getMatchedField).toList());
	}

	/**
	 * A German label matches in an English session; the result shows the label of the session.
	 */
	public void testLabelOfAnotherLanguageMatches() {
		SearchResponse english = inLocale(Locale.ENGLISH, () -> search("Eigentümer", MODULE));
		assertEquals(List.of(PROJECT_OWNER), qualifiedNames(english));
		assertEquals("Owner", english.getResults().get(0).getLabel());

		SearchResponse german = inLocale(Locale.GERMAN, () -> search("owner", MODULE));
		assertEquals(PROJECT_OWNER, german.getResults().get(0).getQualifiedName());
		assertEquals("Eigentümer", german.getResults().get(0).getLabel());
	}

	/**
	 * A word that matches only a type finds the type but none of its attributes.
	 */
	public void testTypeWordAloneFindsNoAttribute() {
		SearchResponse response = search("Projekt", MODULE);

		assertEquals(List.of(PROJECT), qualifiedNames(response));
	}

	/**
	 * The qualified name of an attribute finds exactly this attribute.
	 */
	public void testQualifiedNameFindsAttribute() {
		SearchResponse response = search(PROJECT_MEMBERS, null);

		assertEquals(List.of(PROJECT_MEMBERS), qualifiedNames(response));
		assertEquals("qualifiedName", response.getResults().get(0).getMatchedField());

		SearchResponse local = search("Project#members", null);
		assertEquals(List.of(PROJECT_MEMBERS), qualifiedNames(local));
	}

	/**
	 * The module name alone matches the qualified names of the types, but not those of the
	 * attributes.
	 */
	public void testModuleNameFindsNoAttribute() {
		SearchResponse response = search(MODULE, MODULE);

		assertFalse(response.getResults().isEmpty());
		for (SearchResult result : response.getResults()) {
			assertTrue(result.getKind(), List.of("module", "class").contains(result.getKind()));
		}
	}

	/**
	 * A query without any match is no error and names all its words as unmatched.
	 */
	public void testNoMatch() {
		SearchResponse response = search("xyzzy quux", null);

		assertEquals(0, response.getResultCount());
		assertEquals("", response.getError());
		assertFalse(response.isAllWordsMatched());
		assertEquals(List.of("xyzzy", "quux"), response.getUnmatchedWords());
	}

	/**
	 * More candidates than a search returns are counted in the total.
	 */
	public void testTotalCountBeyondLimit() {
		SearchResponse response = search("note", MODULE);

		assertEquals(10, response.getResultCount());
		assertEquals(10, response.getResults().size());
		assertEquals(12, response.getTotalCount());
	}

	private static SearchResponse search(String query, String module) {
		String json = new ModelSearchTool().searchModel(query, module == null ? null : List.of(module), null);
		try {
			SearchResponse response = SearchResponse.readSearchResponse(new JsonReader(new StringR(json)));
			assertEquals(json, "", response.getError());
			return response;
		} catch (IOException ex) {
			throw new AssertionError("Not a search response: " + json, ex);
		}
	}

	private static List<String> qualifiedNames(SearchResponse response) {
		return response.getResults().stream().map(SearchResult::getQualifiedName).toList();
	}

	private static List<String> names(SearchResponse response) {
		return response.getResults().stream().map(SearchResult::getName).toList();
	}

	private static SearchResult result(SearchResponse response, String qualifiedName) {
		return response.getResults().stream()
			.filter(r -> qualifiedName.equals(r.getQualifiedName()))
			.findFirst()
			.orElseThrow(() -> new AssertionError("No result " + qualifiedName + " in " + qualifiedNames(response)));
	}

	/** Runs the given call in a session of the given locale. */
	private static <T> T inLocale(Locale locale, Supplier<T> call) {
		return ThreadContext.inSystemContext(TestModelSearchTool.class, () -> {
			TLContext context = TLContext.getContext();
			Locale previous = context.getCurrentLocale();
			try {
				context.setCurrentLocale(locale);
				return call.get();
			} finally {
				context.setCurrentLocale(previous);
			}
		});
	}

	/**
	 * The model with the test types, and the accounts.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestModelSearchTool.class),
				ModelService.Module.INSTANCE));
	}
}
