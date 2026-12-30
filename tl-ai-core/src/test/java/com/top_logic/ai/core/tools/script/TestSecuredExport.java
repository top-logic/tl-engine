/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.script;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.document.DocumentFunctions;
import com.top_logic.ai.core.execution.model.DocumentKind;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.DiscoverScenario;
import com.top_logic.ai.core.tools.present.ChartKind;
import com.top_logic.ai.core.tools.present.ChartSpec;
import com.top_logic.ai.core.tools.present.PresentAs;
import com.top_logic.ai.core.tools.present.PresentTool;
import com.top_logic.ai.core.tools.present.Presentation;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Tests that an agent cannot read with an exporting TL-Script function what its user may not read.
 *
 * <p>
 * The tests run with a real account that reads each {@link #LETTER} except its confidential text,
 * and has no right on any {@link #SECRET}, nor on the document of another account.
 * </p>
 *
 * @see DocumentFunctions
 */
public class TestSecuredExport extends BasicTestCase {

	private static final String LETTER = "test.reactions:Letter";

	private static final String SECRET = "test.reactions:Secret";

	private static final String HIDDEN_TEXT = "confidential-merger";

	private static final String EXPORT = "instanceExport().binaryText()";

	private static Person _account;

	private ToolContext _context;

	private TLObject _letter;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (_account == null) {
			_account = TestPerson.createPerson("secured-export");
		}
		_context = DiscoverScenario.context(ModelSecurity.forAccount(_account));
		_letter = asRoot(() -> {
			TLObject secret = create(SECRET);
			secret.tUpdateByName("name", HIDDEN_TEXT);
			TLObject letter = create(LETTER);
			letter.tUpdateByName("name", "visible-letter");
			letter.tUpdateByName("confidential", HIDDEN_TEXT);
			letter.tUpdateByName("about", secret);
			BoundedRole.assignRole((BoundObject) letter, _account, BoundedRole.getRoleByName("TestChatReader"));
			return letter;
		});
	}

	@Override
	protected void runTest() throws Throwable {
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(_account, () -> {
			super.runTest();
			return null;
		});
	}

	/** The query tool answers with the readable part of the export. */
	public void testQuery() {
		String answer = new QueryTool().query(object(_letter) + "." + EXPORT, _context);

		assertContains("visible-letter", answer);
		assertHidden(answer);
		assertHidden(new QueryTool().query("all(`" + SECRET + "`)." + EXPORT, _context));
	}

	/** An administrator gets the complete export. */
	public void testQueryOfAdministrator() {
		Person root = PersonManager.getManager().getRoot();
		String answer = TLContextManager.inPersonContext(root, () -> new QueryTool().query(
			object(_letter) + ".instanceExport(excludes: [`" + LETTER + "#about`]).binaryText()",
			DiscoverScenario.context(ModelSecurity.forAccount(root))));

		assertContains(HIDDEN_TEXT, answer);
	}

	/** What is presented contains only the readable part of the export. */
	public void testPresent() {
		List<Presentation> shown = new ArrayList<>();
		PresentTool tool = new PresentTool() {
			@Override
			protected String deliver(Presentation presentation, String channel, ToolContext context) {
				shown.add(presentation);
				return null;
			}
		};
		ChartSpec chart = new ChartSpec(ChartKind.BAR, "x -> $x." + EXPORT, "x -> 1");

		String answer = tool.present("list(" + object(_letter) + ")", null, PresentAs.CHART, chart, null, null, null,
			null, _context);

		assertHidden(answer);
		assertEquals(answer, 1, shown.size());
		String labels = shown.get(0).chartData().labels().toString();
		assertContains("visible-letter", labels);
		assertHidden(labels);
	}

	/** The document of another account is not exported, the own one is. */
	public void testDocument() {
		GeneratedDocument foreign = asRoot(() -> document(PersonManager.getManager().getRoot()));
		GeneratedDocument own = asRoot(() -> document(_account));

		assertContains(HIDDEN_TEXT, new QueryTool().query(object(own) + ".aiDocumentExport().binaryText()", _context));
		assertContains("md", new QueryTool().query(object(own) + ".aiDocumentFormats()", _context));

		for (String call : List.of("aiDocumentExport().binaryText()", "aiDocumentFormats()", "aiDocumentFormatLabel()")) {
			String answer = new QueryTool().query(object(foreign) + "." + call, _context);
			assertHidden(answer);
			assertFalse(answer, answer.contains("Markdown") || answer.contains("\"md\""));
		}
		assertEquals(List.of(), DocumentFunctions.formats(foreign, true));
		assertNull(DocumentFunctions.formatLabel(foreign, null, true));
		assertNull(DocumentFunctions.export(foreign, null, true));
		assertNotNull(DocumentFunctions.export(foreign, null, false));
		assertNotNull(TLContextManager.inPersonContext(PersonManager.getManager().getRoot(),
			() -> DocumentFunctions.export(foreign, null, true)));
	}

	private static GeneratedDocument document(Person owner) {
		GeneratedDocument result = TlAiExecutionFactory.getInstance().createGeneratedDocument();
		result.setTitle("Notes");
		result.setKind(DocumentKind.markdownClassifier());
		result.setSource(HIDDEN_TEXT);
		result.setOwner(owner);
		return result;
	}

	private static void assertHidden(String text) {
		assertFalse(text, text.contains(HIDDEN_TEXT));
	}

	private static String object(TLObject object) {
		return "\"" + ReadFilter.idOf(object) + "\".objectResolveKey()";
	}

	private static TLObject create(String type) {
		return ModelService.getInstance().getFactory().createObject((TLClass) TLModelUtil.findType(type), null);
	}

	private static <T> T asRoot(Supplier<T> change) {
		return TLContextManager.inPersonContext(PersonManager.getManager().getRoot(), () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				T result = change.get();
				tx.commit();
				return result;
			}
		});
	}

	/** The knowledge base, the model, real accounts and their rights. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestSecuredExport.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE));
	}
}
