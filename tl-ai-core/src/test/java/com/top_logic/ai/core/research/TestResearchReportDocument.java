/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.research;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.environment.RunEnvironment;
import com.top_logic.ai.core.citation.CitationKinds;
import com.top_logic.ai.core.citation.ReadingList;
import com.top_logic.ai.core.citation.ReadingListBinding;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.RunInfoBinding;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.ai.core.security.ModelAccessRightsSecurity;
import com.top_logic.ai.core.tools.research.FindingTools;
import com.top_logic.ai.tool.api.ReadSource;
import com.top_logic.ai.tool.api.RunInfo;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.document.DocumentKinds;
import com.top_logic.model.search.document.DocumentType;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * A research report is kept as a Markdown document of the lead run's chat, the way
 * {@code research.saveReport} keeps it: in a chat created like the one of a research without a chat
 * window, by a lead run whose reading list holds the sources and the findings of its workers.
 *
 * <p>
 * The document is read back after the test's interaction is moved to the newest commit, because
 * the store writes on its own thread. The access is asserted against the policy this module ships,
 * nothing stubbed.
 * </p>
 */
public class TestResearchReportDocument extends BasicTestCase {

	private static final String CITED = "https://energy.example/report-2026";

	private static final String NOT_CITED = "https://grid.example/outlook";

	private static final String CITED_TEXT = "Installed battery storage reached 41 GWh at the end of 2025.";

	private static Person owner;

	private static Person stranger;

	private static int runs;

	private AgentSession _chat;

	private AgentExecution _lead;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = TestPerson.createPerson("report-owner");
			stranger = TestPerson.createPerson("report-stranger");
		}
		runs++;
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		_chat = store.createSession(SessionKind.CHAT, owner, "Research: " + runs);
		_lead = store.beginExecution(_chat, "report-lead-" + runs, "TL_SingleAgent", "test-model", null, null);
		HistoryUtils.updateSessionRevision();
	}

	/** Runs each test as the owner of the research, as a research without a chat window runs. */
	@Override
	protected void runTest() throws Throwable {
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(owner, () -> {
			super.runTest();
			return null;
		});
	}

	/**
	 * The report is a Markdown document of the chat: the question as its title, the report with a
	 * footnote for the source it cites, the list of sources with the quoted passage, and the findings.
	 */
	public void testTheReportIsADocumentOfTheChat() {
		ReadingList list = readingList();
		String answer = keep(list, "How much storage was installed in 2025?",
			"# How much storage was installed in 2025?\n\nStorage grew to 41 GWh [laut Bericht](" + CITED + " \""
				+ CITED_TEXT + "\"). A claim [nowhere](https://never.example/).");

		assertTrue(answer, answer.startsWith("Kept the report as a document of this chat"));
		assertTrue(answer, answer.contains("1 cited sources, 1 findings"));

		GeneratedDocument document = theDocument();
		assertEquals("How much storage was installed in 2025?", document.getName());
		assertEquals("markdown", document.getKind());
		String markdown = DocumentType.ofOrFail(document).source(document);
		assertTrue(markdown, markdown.startsWith("# How much storage was installed in 2025?\n"));
		assertEquals("the question is the title once: " + markdown, 1,
			markdown.split("How much storage was installed", -1).length - 1);
		assertTrue(markdown, markdown.contains("Storage grew to 41 GWh laut Bericht[1]"));
		assertTrue(markdown, markdown.contains("\n## " + label(I18NConstants.SOURCES) + "\n\n1. [Energy report 2026](<"
			+ CITED + ">)"));
		assertTrue("the quoted passage: " + markdown, markdown.contains("   > " + CITED_TEXT));
		assertTrue(markdown, markdown.contains("\n## " + label(I18NConstants.FINDINGS)
			+ "\n\n- 41 GWh at the end of 2025. [1]"));
		assertFalse("a link to nothing the run read is not a link: " + markdown, markdown.contains("never.example"));
		assertFalse("what was read and not cited is not a source of the report: " + markdown,
			markdown.contains(NOT_CITED));
	}

	/** A second report of the same run replaces the document of the first. */
	public void testKeepingTwiceInOneRunKeepsOneDocument() {
		ReadingList list = readingList();
		keep(list, "Twice?", "First [laut Bericht](" + CITED + ").");
		String answer = keep(list, "Twice, again?", "Second [laut Bericht](" + CITED + ").");

		assertTrue(answer, answer.startsWith("Replaced the report document of this run"));
		GeneratedDocument document = theDocument();
		assertEquals("Twice, again?", document.getName());
		String markdown = DocumentType.ofOrFail(document).source(document);
		assertTrue(markdown, markdown.contains("Second laut Bericht[1]"));
		assertFalse(markdown, markdown.contains("First"));
	}

	/** A document the user deleted meanwhile is created again. */
	public void testADeletedDocumentIsCreatedAgain() {
		ReadingList list = readingList();
		keep(list, "Deleted?", "First [laut Bericht](" + CITED + ").");
		AgentExecutionStore.getInstance().deleteDocument(theDocument());
		HistoryUtils.updateSessionRevision();

		String answer = keep(list, "Deleted?", "Second [laut Bericht](" + CITED + ").");

		assertTrue(answer, answer.startsWith("Kept the report as a document"));
		assertTrue(DocumentType.ofOrFail(theDocument()).source(theDocument()).contains("Second"));
	}

	/**
	 * The document belongs to the owner of the chat: the owner reads it through the shipped rule, a
	 * colleague does not.
	 */
	public void testTheOwnerOfTheChatReadsIt() {
		keep(readingList(), "Access?", "Storage grew [laut Bericht](" + CITED + ").");

		GeneratedDocument document = theDocument();
		assertEquals(owner, document.getOwner());
		assertTrue(new ModelAccessRightsSecurity(owner).canRead(document));
		assertFalse(new ModelAccessRightsSecurity(stranger).canRead(document));
	}

	/** An effort the run does not know is refused before anything is kept. */
	public void testAnUnknownEffortIsRefused() {
		try (ReadingListBinding.Binding bound = ReadingListBinding.bind(new ReadingList())) {
			assertEquals("Error: effort must be quick, standard or deep.",
				new FindingTools().saveReport("q", "r", "thorough", null, null));
		}
	}

	/** A run that keeps no documents is told to answer with the report. */
	public void testWithoutARecordedRunTheReportIsTheAnswer() {
		try (ReadingListBinding.Binding bound = ReadingListBinding.bind(new ReadingList())) {
			String answer = new FindingTools().saveReport("q", "r", null, null, ToolContext.unrestricted());
			assertTrue(answer, answer.startsWith("Error: this run keeps no documents."));
		}
	}

	/** A run tree that read two pages, and whose worker recorded a finding of the first. */
	private static ReadingList readingList() {
		ReadingList list = new ReadingList();
		Instant read = Instant.parse("2026-10-09T08:00:00Z");
		list.add(web(CITED, "Energy report 2026", "# Energy report 2026\n\n" + CITED_TEXT + " Costs fell.", read));
		list.add(web(NOT_CITED, "Grid outlook", "Grid operators plan 120 new substations until 2030.", read));
		try (ReadingListBinding.Binding bound = ReadingListBinding.bind(list);
				RunInfoBinding.Binding worker = RunInfoBinding.bind(run("report-worker", "TL_ResearchWorker"))) {
			new FindingTools().recordFinding("41 GWh at the end of 2025.", CITED, CITED_TEXT);
		}
		return list;
	}

	private String keep(ReadingList list, String question, String report) {
		ToolContext context = ToolContext.unrestricted();
		context.executionHandle().set(_lead);
		try (ReadingListBinding.Binding bound = ReadingListBinding.bind(list)) {
			return new FindingTools().saveReport(question, report, "standard", null, context);
		} finally {
			HistoryUtils.updateSessionRevision();
		}
	}

	private static ReadSource web(String url, String title, String text, Instant readAt) {
		return new ReadSource(CitationKinds.WEB, url, title, url, text, "", readAt);
	}

	private static RunInfo run(String runId, String agent) {
		return new RunInfo(runId, null, agent, "test-model", null, null, 0, null);
	}

	/** A heading of the document, in the language of the run. */
	private static String label(ResKey key) {
		return Resources.getInstance(RunEnvironment.localeOf(owner)).getString(key);
	}

	/** The one document of the test's chat. */
	private GeneratedDocument theDocument() {
		List<GeneratedDocument> documents = new ArrayList<>(_chat.getDocuments());
		assertEquals("one document in the chat", 1, documents.size());
		return documents.get(0);
	}

	/** The model, the access manager and the rights service the policy is made of, and the stores. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestResearchReportDocument.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				DocumentKinds.Module.INSTANCE));
	}
}
