/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.web;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.tool.api.ReadSource;
import com.top_logic.ai.tool.api.RunInfo;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.citation.ArchivedPageView;
import com.top_logic.ai.core.citation.CitationKinds;
import com.top_logic.ai.core.citation.CitationValidator;
import com.top_logic.ai.core.citation.PageArchive;
import com.top_logic.ai.core.citation.ReadingList;
import com.top_logic.ai.core.citation.ReadingListBinding;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentRunner;
import com.top_logic.ai.core.execution.ExecutionRecorder;
import com.top_logic.ai.core.execution.RunInfoBinding;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.ArchivedPage;
import com.top_logic.ai.core.pdf.FixturePdf;
import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.session.Citation;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.model.InstanceBrowserTool;
import com.top_logic.ai.core.tools.script.QueryTool;
import com.top_logic.ai.core.tools.web.FilteringProxy.Target;
import com.top_logic.ai.core.tools.web.RecordingServer.Reply;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.TLContext;
import com.top_logic.util.model.ModelService;

/**
 * An answer cites what its run read without a citation tool, and a cited web page can still be
 * looked at after it changed (#617).
 *
 * <p>
 * The real loop, the real runner, the real read tools - {@code getInstance} on three objects of the
 * knowledge base, {@code webFetch} on a page a local fixture server serves - and the real archive
 * and its page. Only the model is scripted: it reads, then writes its answer with links, and calls
 * nothing to cite.
 * </p>
 */
public class TestCitationsFromReadingList extends BasicTestCase {

	@Override
	protected void tearDown() throws Exception {
		TestResources.closeAll();
		super.tearDown();
	}

	/** A globally routable address, so the fetch's SSRF check has nothing to refuse. */
	private static final byte[] PUBLIC = { 93, (byte) 184, (byte) 216, 34 };

	private static final String PAGE = "http://fixture.invalid/sommerfest";

	private static final String BEFORE = "Das Sommerfest findet am 4. Juli im Stadtpark statt.";

	private static final String AFTER = "Das Sommerfest ist abgesagt.";

	private static Person anna;

	private static Person ben;

	private static Person carla;

	/** What the fixture server answers at the moment. */
	private final AtomicReference<String> _live = new AtomicReference<>(BEFORE);

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-who-reads");
			ben = TestPerson.createPerson("ben-who-does-not");
			carla = TestPerson.createPerson("carla-the-third");
		}
		TLContext.getContext().setPerson(anna);
		_live.set(BEFORE);
	}

	/**
	 * The acceptance case: an answer resting on three objects and a web page needs no citation call
	 * and shows exactly these four sources - the objects by their ids, the page by its address and
	 * its archived copy. A link to an object nobody read loses its link.
	 */
	public void testThreeObjectsAndAPageAreCitedWithoutACiteCall() throws Exception {
		List<String> ids = List.of(ReadFilter.idOf(anna), ReadFilter.idOf(ben), ReadFilter.idOf(carla));
		String answer = "[Anna](tl:" + ids.get(0) + "), [Ben](tl:" + ids.get(1) + ") und [Carla](tl:" + ids.get(2)
			+ ") kommen; das Fest ist [im Stadtpark](" + PAGE + "). [Dora](tl:Person:does-not-exist) fehlt.";

		try (RecordingServer origin = startOrigin(); FilteringProxy egress = egressTo(origin)) {
			ConversationLog log = new ConversationLog();
			Conversation conversation = run(egress, log, Script.of(
				ScriptedModel.Reply.of(new TextContent("Ich lese nach."),
					new ToolCall("c1", "getInstance", "{\"tids\": [\"" + String.join("\", \"", ids) + "\"]}"),
					new ToolCall("c2", "webFetch", "{\"url\": \"" + PAGE + "\"}")),
				ScriptedModel.Reply.text(answer)));

			assertEquals("The run read with two tools and cited with none.", List.of("getInstance", "webFetch"),
				toolsCalled(conversation));
			Turn turn = log.turns().get(log.turns().size() - 1);
			Part.TextPart text = lastText(turn);
			assertEquals("Anna[1], Ben[2] und Carla[3] kommen; das Fest ist im Stadtpark[4]. Dora fehlt.",
				text.text());
			List<Citation> citations = text.citations();
			List<String> cited = new ArrayList<>(ids);
			cited.add(PAGE);
			assertEquals(cited, citations.stream().map(Citation::id).toList());
			assertEquals(CitationKinds.OBJECT, citations.get(0).kind());
			assertEquals("The label is the object's own.", MetaLabelProvider.INSTANCE.getLabel(anna),
				citations.get(0).label());
			Citation page = citations.get(3);
			assertEquals(CitationKinds.WEB, page.kind());
			assertEquals(PAGE, page.url());
			assertTrue("The page's footnote offers its archived copy: " + page.archiveUrl(),
				page.archiveUrl().contains(PageArchive.REFERENCE_PREFIX));
			assertTrue("Everything read is on the transcript's reading list.",
				turn.sources().stream().map(ReadSource::id).toList().containsAll(cited));
		}
	}

	/**
	 * An object a {@code query} answered with is a source as well: the query discloses it as its
	 * identity, and that disclosure puts it on the reading list.
	 * Found in the live check, where a model linked the events a query had listed and every link was
	 * dropped.
	 */
	public void testAnObjectAQueryListedIsCitable() throws Exception {
		String id = ReadFilter.idOf(anna);
		try (RecordingServer origin = startOrigin(); FilteringProxy egress = egressTo(origin)) {
			ConversationLog log = new ConversationLog();
			Conversation conversation = run(egress, log, Script.of(
				ScriptedModel.Reply.of(new ToolCall("q1", "query",
					"{\"expression\": \"all(`tl.accounts:Person`).filter(p -> $p.get(`tl.accounts:Person#name`) == 'anna-who-reads')\"}")),
				ScriptedModel.Reply.text("Es kommt [Anna](tl:" + id + ").")));

			Part.TextPart text = lastText(log.turns().get(log.turns().size() - 1));
			assertEquals("The query answered: " + toolResults(conversation), "Es kommt Anna[1].", text.text());
			assertEquals(id, text.citations().get(0).id());
		}
	}

	/**
	 * The page changed after the agent read it: its citation's archived copy still shows what the
	 * agent read, to the account whose run read it and to nobody else.
	 */
	public void testTheArchivedCopyShowsThePageAsItWasRead() throws Exception {
		try (RecordingServer origin = startOrigin(); FilteringProxy egress = egressTo(origin)) {
			WebFetchTool fetch = TestResources.closeAfterTest(new WebFetchTool(publicAnswer(), egress));
			ReadingList first = new ReadingList();
			try (ReadingListBinding.Binding bound = ReadingListBinding.bind(first)) {
				assertTrue(fetch.webFetch(PAGE, null).contains(BEFORE));
			}
			String archived = first.find(PAGE).archiveUrl();

			_live.set(AFTER);
			ReadingList second = new ReadingList();
			try (ReadingListBinding.Binding bound = ReadingListBinding.bind(second)) {
				assertTrue("The live page has changed.", fetch.webFetch(PAGE, null).contains(AFTER));
			}

			String owner = copyFor(PageArchive.handleOf(archived), anna);
			assertNotNull(owner);
			assertTrue("The copy shows the page as it was read: " + owner, owner.contains(BEFORE));
			assertFalse("not as it is now", owner.contains(AFTER));
			assertTrue("and says where it came from", owner.contains(PAGE));
			assertTrue("The newer reading has a copy of its own.",
				copyFor(PageArchive.handleOf(second.find(PAGE).archiveUrl()), anna).contains(AFTER));

			assertNull("Another account does not get it.", copyFor(PageArchive.handleOf(archived), ben));
		}
	}

	/**
	 * A page a run reads belongs to the conversation of the run, so that whoever may read the
	 * conversation can open the copy. A run without a recorded conversation archives the page as well.
	 */
	public void testAPageBelongsToTheConversationThatReadIt() throws Exception {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession chat = store.createSession(SessionKind.CHAT, anna, "chat");
		AgentSession other = store.createSession(SessionKind.CHAT, anna, "other chat");
		HistoryUtils.updateSessionRevision();
		_live.set("Das Sommerfest beginnt um " + System.nanoTime() + ".");
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			BoundedRole role = BoundedRole.getRoleByName("TestChatReader");
			BoundedRole.assignRole(chat, ben, role);
			BoundedRole.assignRole(other, carla, role);
			tx.commit();
		}

		try (RecordingServer origin = startOrigin(); FilteringProxy egress = egressTo(origin)) {
			WebFetchTool fetch = TestResources.closeAfterTest(new WebFetchTool(publicAnswer(), egress));

			String handle = readIn(fetch, null);
			assertNotNull(copyFor(handle, anna));
			assertNull("No conversation is recorded.", copyFor(handle, ben));

			assertEquals("The page is stored once.", handle, readIn(fetch, chat));
			assertNotNull(copyFor(handle, ben));
			assertNull(copyFor(handle, carla));

			assertEquals(handle, readIn(fetch, other));
			assertEquals("Read again.", handle, readIn(fetch, other));
			assertNotNull(copyFor(handle, ben));
			assertNotNull(copyFor(handle, carla));
			ArchivedPage page = PageArchive.find(handle).get();
			assertEquals(Set.of(page), chat.getArchivedPages());
			assertEquals(Set.of(page), other.getArchivedPages());

			store.deleteSession(other);
			HistoryUtils.updateSessionRevision();
			assertTrue("Deleting a conversation keeps the page.", page.tValid());
			assertNull(copyFor(handle, carla));
			assertNotNull(copyFor(handle, ben));

			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				page.tDelete();
				tx.commit();
			}
			assertEquals("Deleting the page takes it out of the conversation.", Set.of(), chat.getArchivedPages());
		}
		store.deleteSession(chat);
		HistoryUtils.updateSessionRevision();
	}

	/**
	 * A copy that belongs to two conversations is not extended by one of them, whose readers read on
	 * alone: the readers of the other would see it. That also holds when the archive was started anew
	 * in between.
	 */
	public void testACopyOfTwoConversationsIsNotExtended() throws Exception {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession chat = store.createSession(SessionKind.CHAT, anna, "chat");
		AgentSession other = store.createSession(SessionKind.CHAT, anna, "other chat");
		HistoryUtils.updateSessionRevision();
		String chatId = ExecutionRecorder.conversationIdOf(chat);
		String otherId = ExecutionRecorder.conversationIdOf(other);

		for (boolean restarted : new boolean[] { false, true }) {
			String url = "https://example.com/two-" + restarted;
			String handle = archive(url, "First window.", null, chatId);
			assertEquals(handle, archive(url, "First window.", null, otherId));
			if (restarted) {
				ModuleUtil.INSTANCE.restart(PageArchive.Module.INSTANCE);
			}

			String extended = archive(url, "First window. Second window.", handle, chatId);
			PageArchive.getInstance().flush(List.of(extended));
			HistoryUtils.updateSessionRevision();
			assertFalse(extended.equals(handle));
			assertEquals("First window.", PageArchive.text(PageArchive.find(handle).get()));
			assertEquals("First window. Second window.", PageArchive.text(PageArchive.find(extended).get()));
			assertTrue(chat.getArchivedPages().contains(PageArchive.find(extended).get()));
			assertFalse(other.getArchivedPages().contains(PageArchive.find(extended).get()));

			assertEquals("A copy of one conversation is extended.", extended,
				archive(url, "First window. Second window. Third window.", extended, chatId));
		}
		store.deleteSession(chat);
		store.deleteSession(other);
		HistoryUtils.updateSessionRevision();
	}

	private static String archive(String url, String text, String previousHandle, String conversationId) {
		String handle = PageArchive.getInstance().archive(url, "Page", text, anna, previousHandle, conversationId).handle();
		HistoryUtils.updateSessionRevision();
		return handle;
	}

	/** Reads {@link #PAGE} in a run of the given conversation; answers the handle of the copy. */
	private static String readIn(WebFetchTool fetch, AgentSession conversation) {
		ReadingList list = new ReadingList();
		RunInfo run = RunInfo.NONE.withRunId("run").withConversationId(ExecutionRecorder.conversationIdOf(conversation));
		try (ReadingListBinding.Binding bound = ReadingListBinding.bind(list);
				RunInfoBinding.Binding running = RunInfoBinding.bind(run)) {
			fetch.webFetch(PAGE, null);
		}
		return PageArchive.handleOf(list.find(PAGE).archiveUrl());
	}

	/** A long report, read in windows: 60 pages of some 5,000 characters, about 300,000 in all. */
	private static final String REPORT = "http://fixture.invalid/annual-report.pdf";

	/**
	 * A run that reads a long report through to its end can quote its last page: the reading list
	 * holds every window read, and the archived copy shows them - one copy, extended as the run reads
	 * on. Both used to stop at the first 200,000 characters, so the end of a long report was neither
	 * checkable nor archived.
	 */
	public void testTheLastPageOfALongReportReadThroughIsCitable() throws Exception {
		try (RecordingServer origin = serveReport(); FilteringProxy egress = egressTo(origin)) {
			WebFetchTool fetch = TestResources.closeAfterTest(new WebFetchTool(publicAnswer(), egress));
			ReadingList list = new ReadingList();
			List<String> copies = new ArrayList<>();
			try (ReadingListBinding.Binding bound = ReadingListBinding.bind(list)) {
				Integer offset = null;
				do {
					String answer = fetch.webFetch(REPORT, offset);
					copies.add(list.find(REPORT).archiveUrl());
					offset = nextOffset(answer);
				} while (offset != null);
			}

			ReadSource report = list.find(REPORT);
			assertTrue("more than the old bound was read: " + report.text().length(),
				report.text().length() > 200_000);
			assertEquals("one copy, extended window by window", 1, copies.stream().distinct().count());
			String lastPage = finding(60);
			CitationValidator.Result cited = CitationValidator.validate(
				"Es steht [im Bericht](" + REPORT + " \"" + lastPage + "\").", list, List.of());
			assertEquals("the last page is citable by its words", lastPage, cited.citations().get(0).passage());
			String copy = copyFor(PageArchive.handleOf(report.archiveUrl()), anna);
			assertNotNull(copy);
			assertTrue("and the archived copy shows it", copy.contains(lastPage));
		}
	}

	/**
	 * The copy of a long report is not written again for every window: the windows after the first
	 * are written once, when the run is done with them - a report read in 60 windows used to be
	 * committed 60 times, each time with everything read so far.
	 */
	public void testTheCopyOfALongReportIsExtendedOnceNotPerWindow() throws Exception {
		try (RecordingServer origin = serveReport(); FilteringProxy egress = egressTo(origin)) {
			WebFetchTool fetch = TestResources.closeAfterTest(new WebFetchTool(publicAnswer(), egress));
			ReadingList list = new ReadingList();
			try (ReadingListBinding.Binding bound = ReadingListBinding.bind(list)) {
				Integer offset = null;
				do {
					offset = nextOffset(fetch.webFetch(REPORT, offset));
				} while (offset != null);
			}
			String handle = PageArchive.handleOf(list.find(REPORT).archiveUrl());

			HistoryUtils.updateSessionRevision();
			String stored = PageArchive.text(PageArchive.find(handle).get());
			assertTrue("the first window is stored at once", stored.contains(finding(1)));
			assertFalse("the windows after it are not written per window", stored.contains(finding(60)));

			PageArchive.flush(list);
			HistoryUtils.updateSessionRevision();
			String extended = PageArchive.text(PageArchive.find(handle).get());
			assertEquals("when the run is done, the copy holds all it read", list.find(REPORT).text(), extended);
		}
	}

	/**
	 * A run that read the first window and the last one has not read the middle: a passage from it
	 * is not shown as the report's words, and the copy marks the part that was left out.
	 */
	public void testAPartThatWasNotReadIsNotCitable() throws Exception {
		try (RecordingServer origin = serveReport(); FilteringProxy egress = egressTo(origin)) {
			WebFetchTool fetch = TestResources.closeAfterTest(new WebFetchTool(publicAnswer(), egress));
			ReadingList list = new ReadingList();
			try (ReadingListBinding.Binding bound = ReadingListBinding.bind(list)) {
				String first = fetch.webFetch(REPORT, null);
				int length = totalLength(first);
				fetch.webFetch(REPORT, length - 8_000);
			}

			ReadSource report = list.find(REPORT);
			assertTrue(report.text().contains(finding(1)));
			assertTrue(report.text().contains(finding(60)));
			assertFalse(report.text().contains(finding(30)));
			assertTrue("the gap is marked", report.text().contains("[...]"));
			CitationValidator.Result cited = CitationValidator.validate(
				"Es steht [im Bericht](" + REPORT + " \"" + finding(30) + "\").", list, List.of());
			assertEquals("a page the run did not read is not quoted", "", cited.citations().get(0).passage());
		}
	}

	private static RecordingServer serveReport() throws java.io.IOException {
		String filler = " The committee reviewed the figures of the quarter and found them consistent with the plan.";
		byte[] pdf = FixturePdf.of(60, page -> finding(page) + filler.repeat(50));
		return RecordingServer.start(target -> Reply.binary("application/pdf", pdf));
	}

	/** The one sentence of a report page that is only on that page. */
	private static String finding(int page) {
		return "Finding " + page + ": the measured output of plant " + page + " was " + (1000 + page * 7) + " MWh.";
	}

	/** The offset a {@code webFetch} answer names for reading on, or {@code null} at the end. */
	private static Integer nextOffset(String answer) {
		java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("offset=(\\d+)\\.\\]$").matcher(answer);
		return matcher.find() ? Integer.valueOf(matcher.group(1)) : null;
	}

	/** The length of the whole document a {@code webFetch} answer names. */
	private static int totalLength(String answer) {
		java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(" to \\d+ of (\\d+)").matcher(answer);
		assertTrue(answer, matcher.find());
		return Integer.parseInt(matcher.group(1));
	}

	/** Runs a scripted model over the two read tools, recording into {@code log}. */
	private Conversation run(FilteringProxy egress, ConversationLog log, Script script) {
		ToolCatalog catalog = new ToolCatalog();
		catalog.register(new InstanceBrowserTool());
		catalog.register(new QueryTool());
		catalog.register(TestResources.closeAfterTest(new WebFetchTool(publicAnswer(), egress)));
		catalog.freeze();
		AgentLoop loop = new AgentLoop(new AgentParams("test-model", "You cite with links.", 5,
			AgentParams.DEFAULT_MAX_OUTPUT_TOKENS), new ScriptedModel(script), catalog);

		String question = "Wer kommt zum Sommerfest, und wo ist es?";
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage(UUID.randomUUID().toString(), Instant.now(), List.of(new TextContent(question))));
		log.startTurn().setUserParts(List.of(new Part.TextPart(UUID.randomUUID().toString(), Instant.now(), question)));
		AgentRunner.run(loop, "citing-agent", conversation, ToolContext.unrestricted(), event -> {
			// Only the outcome matters.
		}, log, null, null);
		return conversation;
	}

	private RecordingServer startOrigin() {
		return RecordingServer.start(target -> Reply.html("<html><head><title>Sommerfest 2026</title></head>"
			+ "<body><h1>Sommerfest</h1><p>" + _live.get() + "</p></body></html>"));
	}

	private static FilteringProxy egressTo(RecordingServer origin) {
		return FilteringProxy.start(host -> null,
			(host, port) -> Target.to(new InetSocketAddress(InetAddress.getLoopbackAddress(), origin.port())));
	}

	private static UrlSafety.NameLookup publicAnswer() {
		return name -> new InetAddress[] { InetAddress.getByAddress(name, PUBLIC) };
	}

	private static List<String> toolsCalled(Conversation conversation) {
		List<String> result = new ArrayList<>();
		for (Message message : conversation.messages()) {
			if (message instanceof ToolResultMessage toolResult) {
				result.add(toolResult.toolName());
			}
		}
		return result;
	}

	private static String toolResults(Conversation conversation) {
		StringBuilder result = new StringBuilder();
		for (Message message : conversation.messages()) {
			if (message instanceof ToolResultMessage toolResult) {
				result.append(toolResult.toolName()).append(": ").append(toolResult.state()).append('\n');
			}
		}
		return result.toString();
	}

	private static Part.TextPart lastText(Turn turn) {
		Part.TextPart result = null;
		for (Part part : turn.assistantParts()) {
			if (part instanceof Part.TextPart text) {
				result = text;
			}
		}
		assertNotNull("The turn has an answer.", result);
		return result;
	}

	/**
	 * The archived copy under the handle as the chat window shows it to the caller, or
	 * <code>null</code> when the caller may not see it.
	 *
	 * <p>
	 * Reads at the newest revision first, as the chat control's data request does: the archive
	 * writes the copy on its own thread.
	 * </p>
	 */
	private static String copyFor(String handle, Person caller) throws IOException {
		HistoryUtils.updateSessionRevision();
		Optional<ArchivedPage> page = PageArchive.getInstance().findByHandle(handle);
		boolean mayRead = ThreadContext.<Boolean, RuntimeException, RuntimeException> withSecurityChecks(true,
			() -> Boolean.valueOf(PageArchive.mayRead(page.orElse(null), caller)));
		if (!mayRead) {
			return null;
		}
		try (InputStream in = ArchivedPageView.file(page.get()).getStream()) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	/**
	 * The services an agent run and the archive use: accounts, the model, the archive and the
	 * declared kinds.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestCitationsFromReadingList.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				PageArchive.Module.INSTANCE,
				CitationKinds.Module.INSTANCE));
	}
}
