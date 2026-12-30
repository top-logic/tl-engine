/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.script;

import static com.top_logic.search.config.IndexTestModel.*;
import static com.top_logic.search.script.SearchScriptFunctions.*;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.search.SearchIndexService;
import com.top_logic.search.query.SearchFixture;
import com.top_logic.search.query.SearchMode;
import com.top_logic.search.query.SearchRequest;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * The TL-Script functions {@code searchIndex}, {@code searchSimilar} and {@code searchStatus} over
 * the running {@link SearchIndexService}.
 */
public class TestSearchScriptFunctions extends BasicTestCase {

	/** A query word no other test uses. */
	private static final String WORD = "zirkonquarz";

	private static TLObject strong;

	private static TLObject weak;

	private static TLObject child;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (strong == null) {
			committed(() -> {
				TLObject project = create(PROJECT, Map.of("name", "Script functions"));
				strong = create(STATEMENT, Map.of("text", WORD + " " + WORD + " " + WORD + ".", "project", project));
				weak = create(STATEMENT, Map.of("text",
					"A long note that names the " + WORD + " once among many other words of no interest.",
					"project", project));
				child = create(INDEXED_CHILD, Map.of("name", "The " + WORD + " child"));
				return null;
			});
		}
		SearchFixture.await(SearchIndexService.getInstance().index());
	}

	/**
	 * The objects come best first: the word in the name, three times in a short text, once in a long
	 * text. Without a limit, every object found.
	 */
	public void testHitsByRelevance() throws ConfigurationException {
		assertEquals(List.of(child, strong, weak), search("mode: \"words\""));
	}

	/** {@code types} restricts the hits to the type and its specializations. */
	public void testTypesWithSpecializations() throws ConfigurationException {
		assertEquals(List.of(strong, weak), search("types: [`" + STATEMENT + "`], mode: \"words\""));
		assertEquals(List.of(child), search("types: \"" + UNINDEXED + "\", mode: \"words\""));
	}

	/** {@code limit} bounds the number of objects. */
	public void testLimit() throws ConfigurationException {
		assertEquals(List.of(child), search("mode: \"words\", limit: 1"));
	}

	/** Named arguments in any order, also with the Java name of the mode. */
	public void testNamedArguments() throws ConfigurationException {
		assertEquals(List.of(child, strong),
			search("limit: 2, mode: \"WORDS\", types: [`" + STATEMENT + "`, `" + INDEXED_CHILD + "`]"));
	}

	/** The arguments can be given by position. */
	public void testPositionalArguments() throws ConfigurationException {
		assertEquals(List.of(strong, weak), search("[`" + STATEMENT + "`], null, \"words\", 3"));
	}

	/** A text with more words than the index can evaluate finds the objects with one of its first words. */
	public void testLongText() throws ConfigurationException {
		String text = WORD + " " + IntStream.range(0, 300).mapToObj(n -> "word" + n + "x").collect(Collectors.joining(" "));
		assertEquals(List.of(child, strong, weak), run("x -> searchIndex($x, mode: \"words\")", text));
	}

	/** {@code searchSimilar} starts from an object and does not answer it. */
	public void testSimilar() throws ConfigurationException {
		Object found = run("x -> searchSimilar($x, mode: \"words\")", strong);
		assertTrue(String.valueOf(found), ((List<?>) found).contains(weak));
		assertFalse(String.valueOf(found), ((List<?>) found).contains(strong));
	}

	/** {@code searchStatus} tells that the index is ready. */
	public void testStatus() throws ConfigurationException {
		Map<?, ?> status = (Map<?, ?>) run("x -> searchStatus()", null);
		assertEquals(Boolean.TRUE, status.get(STATUS_READY));
	}

	/** An enumeration value filters by its name, a type by its qualified name. */
	public void testArgumentsBecomeTheRequest() {
		Map<String, Object> filters = Map.of("kind", List.of(kind("RISK"), "REQUIREMENT"));
		SearchRequest request = SearchScriptFunctions.request("pump", TLModelUtil.findType(STATEMENT), filters,
			SearchMode.MEANING, null);
		assertEquals(Map.of("kind", Set.of("RISK", "REQUIREMENT")), request.filters());
		assertEquals(Set.of(STATEMENT), request.types());
		assertEquals(SearchMode.MEANING, request.mode());
		assertEquals(SearchRequest.NO_LIMIT, request.limit());
	}

	/** An unknown mode is the error of a wrong argument, with a message for the user. */
	public void testUnknownMode() {
		assertWrongArgument("mode: \"fuzzy\"");
	}

	/** A limit that is no number is the error of a wrong argument. */
	public void testLimitNoNumber() {
		assertWrongArgument("limit: \"many\"");
	}

	private static void assertWrongArgument(String arguments) {
		try {
			search(arguments);
			fail("The argument must be refused: " + arguments);
		} catch (TopLogicException ex) {
			// The error of the script conversion.
		} catch (ConfigurationException ex) {
			throw new AssertionError(ex);
		}
	}

	private static List<?> search(String arguments) throws ConfigurationException {
		return (List<?>) run("x -> searchIndex(\"" + WORD + "\", " + arguments + ")", null);
	}

	/** Runs the script, a function of one argument, as the root account. */
	static Object run(String script, Object arg) throws ConfigurationException {
		QueryExecutor executor = QueryExecutor.compile(ExprFormat.INSTANCE.getValue("script", script));
		return SearchFixture.asUser(PersonManager.getManager().getRoot(), () -> executor.execute(arg));
	}

	/** The knowledge base with the test model, accounts, TL-Script and the running index. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(SearchFixture.withEmptyServiceIndex(
			ServiceTestSetup.createSetup(new TestSuite(TestSearchScriptFunctions.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE,
			SearchIndexService.Module.INSTANCE)));
	}

}
