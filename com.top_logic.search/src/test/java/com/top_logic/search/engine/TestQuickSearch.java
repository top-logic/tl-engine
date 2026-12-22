/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.engine;

import static com.top_logic.search.config.IndexTestModel.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.services.SearchFactory;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.dsa.util.MimeTypes;
import com.top_logic.element.layout.meta.search.quick.AbstractSearchCommand;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.Document;
import com.top_logic.knowledge.wrap.WebFolder;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.DisplayContext;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassPart;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.search.SearchIndexService;
import com.top_logic.search.query.SearchFixture;
import com.top_logic.tool.boundsec.HandlerResult;
import com.top_logic.util.model.ModelService;

/**
 * The quick search ({@link AbstractSearchCommand}) over the {@link IndexSearchEngine}: what the
 * user types finds the object, the configured search attributes restrict the texts that find an
 * object, a document counts for the object holding its folder, and the list is filled up although
 * some hits cannot be shown.
 */
public class TestQuickSearch extends BasicTestCase {

	/** The configured number of results of the cases that fill up the list. */
	private static final int MAX_RESULTS = 3;

	/** Words that make a text long, none of them a query word. */
	private static final String FILLER =
		" alpha beta gamma delta epsilon zeta eta theta iota kappa lambda mu nu xi pi rho sigma tau"
			+ " upsilon phi chi psi omega";

	/**
	 * The beginning of the last word finds the object, as typed into the search field.
	 */
	public void testPrefixOfNameFindsObject() {
		TLObject project = committed(() -> create(PROJECT, Map.of("name", "Quasselstrippe Nord")));
		await();

		assertEquals(List.of(project), search(config(), "Quasselstr", all()));
	}

	/**
	 * Of two words, the quick search finds only the objects holding both.
	 */
	public void testAllWordsMustOccur() {
		List<TLObject> projects = committed(() -> List.of(
			create(PROJECT, Map.of("name", "Fliederbusch Gartenhaus")),
			create(PROJECT, Map.of("name", "Fliederbusch alone")),
			create(PROJECT, Map.of("name", "Gartenhaus alone"))));
		await();

		assertEquals(List.of(projects.get(0)), search(config(), "Fliederbusch Gartenh", all()));
	}

	/**
	 * The words of the quick search may occur in different attributes of an object, unless search
	 * attributes restrict its texts to one of them.
	 */
	public void testAllWordsAcrossAttributes() {
		TLObject statement = committed(() -> create(STATEMENT,
			Map.of("title", "Holunderblüte", "text", "Notes on the Schwalbennest.")));
		await();

		assertEquals(List.of(statement), search(config(), "Holunderblüte Schwalbennest", all()));

		AbstractSearchCommand.SearchConfig byTitle = config();
		TLClass type = (TLClass) TLModelUtil.findType(STATEMENT);
		byTitle.getSearchAttributes().put(type, List.of((TLClassPart) type.getPartOrFail("title")));
		assertEquals(List.of(), search(byTitle, "Holunderblüte Schwalbennest", all()));
		assertEquals(List.of(statement), search(byTitle, "Holunderblüte", all()));
	}

	/**
	 * Words in double quotes find only the objects holding them one after the other in this order,
	 * each as a whole word.
	 */
	public void testPhrase() {
		List<TLObject> projects = committed(() -> List.of(
			create(PROJECT, Map.of("name", "Mandelblüte Kardamomzweig")),
			create(PROJECT, Map.of("name", "Kardamomzweig Mandelblüte"))));
		await();

		assertEquals(Set.copyOf(projects), new HashSet<>(search(config(), "Mandelblüte Kardamomzweig", all())));
		assertEquals(List.of(projects.get(0)), search(config(), "\"Mandelblüte Kardamomzweig\"", all()));
		assertEquals(List.of(projects.get(1)), search(config(), "\"Kardamomzweig Mandelblüte\"", all()));
		assertEquals(List.of(), search(config(), "\"blüte Kardamom\"", all()));
	}

	/**
	 * A name with separators is found by itself, best first.
	 */
	public void testNameWithSeparators() {
		List<TLObject> projects = committed(() -> List.of(
			create(PROJECT, Map.of("name", "C-dialog-1")),
			create(PROJECT, Map.of("name", "Other C-dialog-2"))));
		await();

		List<Object> found = search(config(), "C-dialog-1", all());
		assertTrue(found.toString(), found.contains(projects.get(0)));
		assertEquals(projects.get(0), found.get(0));
	}

	/**
	 * With search attributes for a type, only the texts of these attributes find its objects.
	 */
	public void testSearchAttributesRestrictTheTexts() {
		List<TLObject> statements = committed(() -> List.of(
			create(STATEMENT, Map.of("title", "Zwiebelturm", "text", "Nothing of interest.")),
			create(STATEMENT, Map.of("title", "Something else", "text", "A Zwiebelturm in the text."))));
		await();

		assertEquals(Set.copyOf(statements), new HashSet<>(search(config(), "Zwiebelturm", all())));

		AbstractSearchCommand.SearchConfig byTitle = config();
		TLClass statement = (TLClass) TLModelUtil.findType(STATEMENT);
		byTitle.getSearchAttributes().put(statement, List.of((TLClassPart) statement.getPartOrFail("title")));
		assertEquals(List.of(statements.get(0)), search(byTitle, "Zwiebelturm", all()));
	}

	/**
	 * A hit on a document counts for the object holding the document's folder.
	 */
	public void testDocumentCountsForFolderHolder() {
		TLObject dossier = committed(() -> {
			WebFolder folder =
				WebFolder.createFolder(PersistencyLayer.getKnowledgeBase(), "dossier-files");
			byte[] content = "The Quetzalcoatlus was a large flying reptile.".getBytes(StandardCharsets.UTF_8);
			folder.createOrUpdateDocument("reptile.txt",
				BinaryDataFactory.createBinaryData(content, "text/plain", "reptile.txt"));
			return create(DOSSIER, Map.of("name", "Dossier of the reptiles", "files", folder));
		});
		await();

		Predicate<Object> noFolderContent = object -> !(object instanceof Document || object instanceof WebFolder);
		assertEquals(List.of(dossier), search(config(), "Quetzalcoatlus", noFolderContent));
	}

	/**
	 * Hits that cannot be shown rank first; the search fetches on until the list holds the
	 * configured number of results.
	 */
	public void testListIsFilledUp() {
		Data data = data("kumquatfill", MAX_RESULTS);

		List<Object> found = search(config(), data.word(), data::canShow);
		assertEquals(found.toString(), Set.copyOf(data.shown()), new HashSet<>(found));
	}

	/**
	 * When more results can be shown than the list holds, the list ends with
	 * {@link AbstractSearchCommand#MORE_RESULTS_REFINE_SEARCH}.
	 */
	public void testMoreResults() {
		Data data = data("kumquatmore", MAX_RESULTS + 1);

		List<Object> found = search(config(), data.word(), data::canShow);
		assertEquals(found.toString(), MAX_RESULTS + 1, found.size());
		assertEquals(AbstractSearchCommand.MORE_RESULTS_REFINE_SEARCH, found.get(MAX_RESULTS));
		assertTrue(found.toString(), data.shown().containsAll(found.subList(0, MAX_RESULTS)));
	}

	/**
	 * Statements of a query word: many with a short text, which rank first and cannot be shown, and
	 * the given number behind them with a long text, which can be shown.
	 */
	private static Data data(String word, int shownCount) {
		Data data = committed(() -> {
			List<TLObject> hidden = new ArrayList<>();
			for (int i = 0; i < 4 * MAX_RESULTS; i++) {
				hidden.add(create(STATEMENT, Map.of("text", "The " + word + " note.")));
			}
			List<TLObject> shown = new ArrayList<>();
			for (int i = 0; i < shownCount; i++) {
				shown.add(create(STATEMENT, Map.of("text", "A " + word + " remark" + FILLER + FILLER + ".")));
			}
			return new Data(word, shown);
		});
		await();
		return data;
	}

	/** The objects of a case: its query word and the statements that can be shown. */
	private record Data(String word, List<TLObject> shown) {

		boolean canShow(Object object) {
			return shown.contains(object);
		}
	}

	private static AbstractSearchCommand.SearchConfig config() {
		AbstractSearchCommand.SearchConfig result = new AbstractSearchCommand.SearchConfig();
		result.setMaxResults(MAX_RESULTS);
		return result;
	}

	private static Predicate<Object> all() {
		return object -> true;
	}

	private static List<Object> search(AbstractSearchCommand.SearchConfig config, String text,
			Predicate<Object> navigable) {
		SearchCommand command = new SearchCommand(config, navigable);
		return SearchFixture.asUser(PersonManager.getManager().getRoot(), () -> command.search(text));
	}

	private static void await() {
		SearchFixture.await(SearchIndexService.getInstance().index());
	}

	/**
	 * The quick search with a given notion of the objects that can be shown, in the order of the
	 * search.
	 */
	private static final class SearchCommand extends AbstractSearchCommand {

		private final Predicate<Object> _navigable;

		SearchCommand(SearchConfig config, Predicate<Object> navigable) {
			super(() -> null, config);
			_navigable = navigable;
		}

		@Override
		protected boolean canShow(Object result) {
			return _navigable.test(result);
		}

		@Override
		protected void sortResult(List<Object> rawResult) {
			// In the order of the search.
		}

		@Override
		protected HandlerResult displayResult(DisplayContext context, List<Object> searchResult) {
			throw new UnsupportedOperationException();
		}
	}

	/** The knowledge base with the test model, accounts, documents and the search service. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(SearchFixture.withEmptyServiceIndex(
			ServiceTestSetup.createSetup(new TestSuite(TestQuickSearch.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, MimeTypes.Module.INSTANCE,
			SearchIndexService.Module.INSTANCE, SearchFactory.Module.INSTANCE)));
	}

}
