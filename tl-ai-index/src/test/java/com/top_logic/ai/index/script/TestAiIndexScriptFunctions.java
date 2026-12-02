/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.index.script;

import static com.top_logic.ai.index.config.IndexTestModel.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.SecurityContextProxy;
import com.top_logic.ai.index.AiIndex;
import com.top_logic.ai.index.lucene.IndexFixture;
import com.top_logic.ai.index.query.SearchFixture;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.util.model.ModelService;

/**
 * The options of {@code aiIndexSearch} become the request the index understands, and the search
 * functions read with the model access of the run they are called in.
 */
public class TestAiIndexScriptFunctions extends BasicTestCase {

	private static final String CONFIG = """
		<index>
			<types>
				<type name="test.aiindex:Statement">
					<text attribute="text"/>
				</type>
			</types>
		</index>
		""";

	/** Found by {@link #QUERY}; every reader of this test may read it. */
	private static TLObject shown;

	/** Found by {@link #QUERY}; only the account may read it, not the run. */
	private static TLObject hidden;

	private static final String QUERY = "sigma valve";

	/** The largest page, so that the statements of other tests in the shared index push out none of these. */
	private static final Map<String, Object> ALL = Map.of("limit", 50);

	private Path _dir;

	private AiIndex _index;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (shown == null) {
			committed(() -> {
				shown = create(STATEMENT, Map.of("text", "The sigma valve needs a gasket."));
				hidden = create(STATEMENT, Map.of("text", "The sigma valve of the hidden plant leaks."));
				return null;
			});
		}
	}

	@Override
	protected void tearDown() throws Exception {
		if (_index != null) {
			_index.stop();
			_index = null;
			IndexFixture.deleteRecursively(_dir);
		}
		super.tearDown();
	}

	/** An index of its own for the test that searches, holding every commit so far. */
	private AiIndex index() throws IOException {
		if (_index == null) {
			_dir = IndexFixture.tempDir("tl-ai-index-script");
			_index = SearchFixture.start(CONFIG, _dir);
		}
		return _index;
	}

	/** An enumeration value filters by its name, as the index stores a keyword. */
	public void testClassifierFiltersByItsName() {
		Map<String, Object> filters = Map.of("kind", List.of(kind("RISK"), "REQUIREMENT"));

		assertEquals(Map.of("kind", Set.of("RISK", "REQUIREMENT")),
			AiIndexScriptFunctions.request("pump", Map.of("filters", filters)).filters());
	}

	/**
	 * In a run, {@code aiIndexSearch} does not return an object that the run may not read, also where
	 * the account may read it. Outside a run, it reads with the rights of the account, as before.
	 */
	public void testSearchReadsWithTheModelAccessOfTheRun() throws IOException {
		AiIndex index = index();
		List<TLObject> inRun = asRoot(() -> inRun(() -> AiIndexScriptFunctions.search(index, QUERY, ALL)));
		List<TLObject> outside = asRoot(() -> AiIndexScriptFunctions.search(index, QUERY, ALL));

		assertEquals(List.of(shown), inRun);
		// Other tests of the module share the knowledge base, so the account finds their statements too.
		assertTrue(outside.containsAll(List.of(shown, hidden)));
	}

	/**
	 * In a run, {@code aiIndexSimilar} does not return an object that the run may not read. Outside a
	 * run, it reads with the rights of the account, as before.
	 */
	public void testSimilarReadsWithTheModelAccessOfTheRun() throws IOException {
		AiIndex index = index();
		List<TLObject> inRun = asRoot(() -> inRun(() -> AiIndexScriptFunctions.similar(index, shown, ALL)));
		List<TLObject> outside = asRoot(() -> AiIndexScriptFunctions.similar(index, shown, ALL));

		assertFalse(inRun.contains(hidden));
		assertTrue(outside.contains(hidden));
	}

	/**
	 * Runs the given search as the administrator, who may read every object: what it does not
	 * return, it left out for the run, not for the account.
	 */
	private static List<TLObject> asRoot(Callable<List<TLObject>> search) {
		Person root = PersonManager.getManager().getRoot();
		return SearchFixture.asUser(root, search);
	}

	/** Runs the given search in a run that may read {@link #shown} and not {@link #hidden}. */
	private static List<TLObject> inRun(Callable<List<TLObject>> search) throws Exception {
		ModelSecurity runRights = new SearchFixture.Rights().read(List.of(shown));
		SecurityContext run = new SecurityContextProxy(SecurityContext.UNRESTRICTED) {
			@Override
			public ModelSecurity modelSecurity() {
				return runRights;
			}
		};
		try (RunSecurityBinding.Binding bound = RunSecurityBinding.bind(run)) {
			return search.call();
		}
	}

	/** The knowledge base with the test model, the accounts and the model access rights. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestAiIndexScriptFunctions.class),
				ModelService.Module.INSTANCE, SecurityConfigurationService.Module.INSTANCE));
	}

}
