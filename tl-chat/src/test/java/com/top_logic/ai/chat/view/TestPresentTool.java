/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.tools.ChatPresentTool;
import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.react.control.table.SelectRowArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ComputedColumn;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.impl.TransientModelFactory;
import com.top_logic.model.search.expr.config.operations.TransientModuleFunctions;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.present.ChartKind;
import com.top_logic.ai.core.tools.present.ChartSpec;
import com.top_logic.ai.core.tools.present.PresentAs;
import com.top_logic.ai.core.tools.present.Presentation;
import com.top_logic.ai.core.tools.script.TLScriptExecutor;
import com.top_logic.table.Row;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * What the {@code present} tool does with a page, and what it refuses.
 *
 * <p>
 * The test drives the real path: a real sub-session displayed by a live browser window of a
 * logged-in session, and a channel offered on a {@link ChatWindowOffers} registered in the window
 * the way {@code <chat-conversation present="…">} offers one. What stands in for the browser is the
 * {@link ReactWindowRegistry} - the tool only ever asks it for an interaction - and what stands in
 * for the page is a listener on the channel.
 * </p>
 *
 */
public class TestPresentTool extends BasicTestCase {

	/** A children function a model would write: the account a chat belongs to. */
	private static final String OWNER = "s -> $s.get(`tl.ai.execution:AgentSession#owner`)";

	/** A children function creating two transient accounts below a chat, and nothing below them. */
	private static final String TRANSIENT_CHILDREN = "s -> ifElse($s.instanceOf(`tl.ai.execution:AgentSession`), "
		+ "list(1, 2).map(i -> new(`tl.accounts:Person`, transient: true)), list())";

	/**
	 * A children function creating one restricted transient account below an account that is not
	 * restricted, and nothing below a restricted one: the rows of a tree of transient objects, two
	 * levels deep.
	 */
	private static final String TRANSIENT_PERSON_CHILDREN = "p -> ifElse($p.get(`tl.accounts:Person#restrictedUser`) == true, list(), "
		+ "list(1).map(i -> {c = new(`tl.accounts:Person`, transient: true); "
		+ "$c.set(`tl.accounts:Person#restrictedUser`, true); $c;}))";

	/** The type of the fixture's top-level objects. */
	private static final String SESSION_TYPE = "tl.ai.execution:AgentSession";

	/** The type of the fixture's children. */
	private static final String PERSON_TYPE = "tl.accounts:Person";

	/** The channel the fixture's page offers. */
	private static final String PANE = "paneObject";

	/**
	 * A query a model would write. That a query finds the objects it names is the eval's to show -
	 * it runs against data committed the way an application's is (tl-ai-eval, show-scenarios); here
	 * it is only the shape of what comes back that counts.
	 */
	private static final String PERSONS = "all(`tl.accounts:Person`)";

	private static Person user;

	private static TLObject first;

	private static TLObject second;

	private ChatPresentTool _tool;

	private ViewChannel _channel;

	/** The offers {@link #offers()} registered, <code>null</code> before. */
	private ChatWindowOffers _offers;

	private List<Object> _written;

	/** The browser window displaying the test's sub-session, <code>null</code> for none. */
	private LiveWindow _window;

	/** The account on the sub-session before the test made it root, restored afterwards. */
	private Person _previousAccount;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		// A query of the tool is evaluated secured, so all() delivers the objects the acting account
		// may discover. The test asks about every person and every session, so it acts as root; the
		// rights check under test is the one ModelSecurity makes.
		_previousAccount = subSession().getPerson();
		subSession().setPerson(PersonManager.getManager().getRoot());
		if (user == null) {
			user = TestPerson.createPerson("presenter");
			// Any persisted object will do: what is under test is the identifier, the rights check
			// and the write, none of which know what an invoice is.
			first = ChatHistoryService.createSession("First", user);
			second = ChatHistoryService.createSession("Second", user);
			// The store commits on its writer thread; the ids resolve at this thread's revision.
			HistoryUtils.updateSessionRevision();
		}
		_tool = new ChatPresentTool();
		_written = new ArrayList<>();
		_channel = new DefaultViewChannel(PANE);
		_channel.addListener((sender, oldValue, newValue) -> _written.add(newValue));
	}

	@Override
	protected void tearDown() throws Exception {
		if (_offers != null) {
			ChatWindowOffers.unregister(subSession(), _offers);
			_offers = null;
		}
		if (_window != null) {
			_window.close();
			_window = null;
		}
		subSession().setPerson(_previousAccount);
		super.tearDown();
	}

	/**
	 * The tool is offered to a run only where it can show something (#649): a run without a window
	 * is not offered it, nor is a run on a page that names no channel - its model answers a request
	 * to see objects in text, instead of with a call that is refused.
	 */
	public void testTheToolIsOfferedOnlyWhereThePageHasAPlace() throws Exception {
		Tool tool = toolOf(_tool);
		ToolContext run = context(ModelSecurity.UNCHECKED);

		assertSays("No page is attached", tool.unavailableReason(run));

		withWindow();
		assertSays("offers no place", tool.unavailableReason(run));

		allow();
		assertNull("A page that names a channel is offered the tool.", tool.unavailableReason(run));
	}

	/**
	 * A page's channel counts while the conversation that names it is displayed (#649): a page of
	 * the shell the user left, a classic tab that is not selected, the React page a browser tab
	 * showed before the classic UI - each is detached, offers nothing, and is not where a run puts a
	 * table nobody sees.
	 */
	public void testAChannelCountsWhileItsConversationIsDisplayed() throws Exception {
		String window = "displayedWindow";
		_window = LiveWindow.open(user, window, subSession());
		ReactWindowRegistry registry = _window.registry();
		DefaultViewContext view = new DefaultViewContext(
			new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry));
		view.registerChannel(PANE, _channel);
		ChatConversationControl conversation = new ChatConversationControl(view, (ChatConversationElement.Config)
			TypedConfiguration.parse(CharacterContents.newContent(
				"<chat-conversation xmlns:config='http://www.top-logic.com/ns/config/6.0'"
					+ " config:interface='" + ChatConversationElement.Config.class.getName() + "'"
					+ " present='" + PANE + "' " + ChatCommandDriver.ownInput(view) + "/>")));
		Tool tool = toolOf(_tool);
		ToolContext run = context(ModelSecurity.UNCHECKED);
		try {
			assertEquals("Built but not displayed yet.", Set.of(), ChatWindowOffers.presentableNames(subSession(), null));
			assertSays("offers no place", tool.unavailableReason(run));

			conversation.attach();
			assertEquals(Set.of(PANE), ChatWindowOffers.presentableNames(subSession(), null));
			assertNull(tool.unavailableReason(run));

			conversation.detach();
			assertEquals("Left, not gone.", Set.of(), ChatWindowOffers.presentableNames(subSession(), null));
			assertSays("offers no place", tool.unavailableReason(run));

			conversation.attach();
			assertEquals("Displayed again.", Set.of(PANE), ChatWindowOffers.presentableNames(subSession(), null));
		} finally {
			conversation.cleanupTree();
		}
		assertEquals("Gone.", Set.of(), ChatWindowOffers.presentableNames(subSession(), null));
	}

	/** A run with no browser window has no page, and says so rather than blaming the allow list. */
	public void testWithoutAWindowNothingIsPresented() {
		allow();

		String result = present(List.of(tid(first)), PANE);

		assertSays("No page is attached", result);
		assertEquals("Nothing reached the channel.", List.of(), _written);
	}

	/**
	 * The model need not know the channel's name: a page that offers one place is written without
	 * one (#616), which is what makes "show me" a single call.
	 */
	public void testAPageWithOnePlaceNeedsNoChannelName() throws Exception {
		withWindow();
		allow();

		assertSays("The user now sees the form", present(List.of(tid(first)), "  "));
		assertEquals(List.of(first), _written);
	}

	/** A page that offers several places makes the model choose, and names them. */
	public void testAPageWithSeveralPlacesNeedsAChannelName() throws Exception {
		withWindow();
		allow();
		ViewChannel other = new DefaultViewChannel("dockPane");
		offers().allowPresenting("dockPane", other);
		try {
			String result = present(List.of(tid(first)), "");

			assertSays("several places", result);
			assertSays(PANE, result);
			assertSays("dockPane", result);
			assertEquals(List.of(), _written);
		} finally {
			offers().denyPresenting("dockPane", other);
		}
	}

	/** A call that names neither a query nor an object is answered before anything is resolved. */
	public void testWithoutIdsOrQueryNothingHappens() throws Exception {
		withWindow();
		allow();

		assertSays("nothing to show", present(List.of(), PANE));
		assertSays("nothing to show", present(null, PANE));
		assertEquals(List.of(), _written);
	}

	/** Deny by default: a page that opened no channel is not writable, window or no window. */
	public void testAPageThatOpensNothingIsNotWritable() throws Exception {
		withWindow();

		String result = present(List.of(tid(first)), PANE);

		assertSays("offers no place", result);
		assertEquals(List.of(), _written);
	}

	/** A channel the page did not name is refused, and the refusal says which ones exist. */
	public void testAnotherChannelIsRefused() throws Exception {
		withWindow();
		allow();

		String result = present(List.of(tid(first)), "secretChannel");

		assertSays("cannot be written here", result);
		assertSays(PANE, result);
		assertEquals(List.of(), _written);
	}

	/**
	 * An object the acting user may not read is refused - and is refused exactly like one that does
	 * not exist, because saying which of the two it is discloses that it exists.
	 */
	public void testAnObjectTheUserMayNotSeeIsRefused() throws Exception {
		withWindow();
		allow();

		String result = _tool.present(null, List.of(tid(first)), null, null, null, null, null, PANE, context(new NoReadSecurity()));

		assertSays("Nothing was presented", result);
		assertSays("not found", result);
		assertEquals(List.of(), _written);
	}

	/** An id that names nothing refuses the call the same way. */
	public void testAnUnknownIdIsRefused() throws Exception {
		withWindow();
		allow();

		assertSays("Nothing was presented", present(List.of("GenericObject:no-such-object"), PANE));
		assertEquals(List.of(), _written);
	}

	/** All or nothing: one bad id among good ones presents none of them. */
	public void testOneBadIdRefusesTheWholeCall() throws Exception {
		withWindow();
		allow();

		String result = present(List.of(tid(first), "GenericObject:no-such-object"), PANE);

		assertSays("Nothing was presented", result);
		assertEquals("A page showing half of what was asked for would be a page that lies.",
			List.of(), _written);
	}

	/**
	 * One object stands on the channel as itself - what every element reading "the open object"
	 * understands - and the answer names it the way every tool does.
	 */
	public void testOneObjectReachesTheChannel() throws Exception {
		withWindow();
		allow();

		String result = present(List.of(tid(first)), PANE);

		assertSays("The user now sees the form", result);
		assertSays("\"" + ReadFilter.TID + "\":\"" + tid(first) + "\"", result);
		assertEquals(List.of(first), _written);
		assertEquals(first, _channel.get());
	}

	/**
	 * A chat run works in a sub-session derived from the window's, on a thread of its own, while the
	 * window goes on serving its requests. Through that sub-session it finds the window's channels
	 * and writes into the window.
	 */
	public void testARunInADerivedSubSessionPresentsInItsWindow() throws Exception {
		withWindow();
		allow();
		TLSubSessionContext window = subSession();

		AtomicReference<String> unavailable = new AtomicReference<>();
		AtomicReference<String> result = new AtomicReference<>();
		Thread run = new Thread(() -> ThreadContextManager.inDerivedContext(window, () -> {
			assertNotSame(window, subSession());
			unavailable.set(toolOf(_tool).unavailableReason(context(ModelSecurity.UNCHECKED)));
			result.set(present(List.of(tid(first)), ""));
		}), "derived-run");
		run.start();
		run.join(60_000);

		assertNull("The run's window offers a place.", unavailable.get());
		assertSays("The user now sees the form", result.get());
		assertEquals(List.of(first), _written);
	}

	/** Several stand on it as a table, in the order the model named them. */
	public void testSeveralObjectsReachTheChannelAsATable() throws Exception {
		withWindow();
		allow();

		String result = present(List.of(tid(second), tid(first)), PANE);

		assertSays("a table of 2 objects", result);
		Presentation shown = (Presentation) _channel.get();
		assertEquals(PresentAs.TABLE, shown.as());
		assertEquals(List.of(second, first), shown.objects());
	}

	/** A query that fails, or finds something other than objects, says so and shows nothing. */
	public void testABrokenQueryIsAnsweredWithItsError() throws Exception {
		withWindow();
		allow();

		assertSays("the query failed", present("all(`no.such:Type`)"));
		assertSays("the query returned a number", present(PERSONS + ".size()"));
		assertSays("either 'query' or 'ids'", _tool.present(PERSONS, List.of(tid(first)), null, null, null, null, null, "",
			context(ModelSecurity.UNCHECKED)));
		assertEquals(List.of(), _written);
	}

	/** A form shows one object, and a request for a form of several is refused, not guessed at. */
	public void testAFormOfSeveralIsRefused() throws Exception {
		withWindow();
		allow();

		assertSays("a FORM shows exactly one object", _tool.present(null, List.of(tid(first), tid(second)),
			PresentAs.FORM, null, null, null, null, "", context(ModelSecurity.UNCHECKED)));
		assertEquals(List.of(), _written);
	}

	/**
	 * A chart's functions are tried on every object before anything is shown, so a mistake is the
	 * model's to correct rather than an empty chart in front of the user.
	 */
	public void testAChartIsCheckedBeforeItIsShown() throws Exception {
		withWindow();
		allow();

		String label = "s -> \"row\"";
		assertSays("a CHART needs 'chart'", chart(null));
		assertSays("value function does not compile", chart(new ChartSpec(ChartKind.BAR, label, "s -> $s.(")));
		assertSays("which is not a number", chart(new ChartSpec(ChartKind.BAR, label, "s -> \"x\"")));
		assertEquals(List.of(), _written);

		String result = chart(new ChartSpec(ChartKind.BAR, label, "s -> 7"));

		assertSays("a bar chart of", result);
		assertSays("\"" + ReadFilter.TID + "\":\"" + tid(first) + "\"", result);
		assertSays("\"label\":\"row\",\"value\":7}", result);
		Presentation shown = (Presentation) _channel.get();
		assertEquals(PresentAs.CHART, shown.as());
	}

	/** A point of a chart of objects opens its object, which is what its dataset's metadata says. */
	public void testAChartOfObjectsOpensItsPoints() throws Exception {
		withWindow();
		allow();

		chart(new ChartSpec(ChartKind.BAR, "s -> \"row\"", "s -> 7"));

		Presentation shown = (Presentation) _channel.get();
		Map<String, Object> config = PaneCharts.config(shown.chartData(), "open");
		Map<?, ?> dataset = (Map<?, ?>) ((List<?>) ((Map<?, ?>) config.get("data")).get("datasets")).get(0);
		assertEquals("open", dataset.get("onClick"));
		assertEquals(List.of(first, second), dataset.get("metadata"));
		assertEquals(List.of("row", "row"), shown.chartData().labels());
	}

	/**
	 * "How many per group" is one call (#655): the query computes the numbers, and they stand on the
	 * channel as a chart of data - labels and values, no object behind a point.
	 */
	public void testACountPerGroupIsOneChart() throws Exception {
		withWindow();
		allow();

		String result = present("{\"Open\": 3, \"Closed\": 5}");

		assertSays("The user now sees a bar chart of 2 labels:", result);
		assertSays("Open: 3\nClosed: 5", result);
		Presentation shown = (Presentation) _channel.get();
		assertTrue(shown.isData());
		assertEquals(PresentAs.CHART, shown.as());
		assertEquals(List.of("Open", "Closed"), shown.chartData().labels());
		assertEquals(List.of(), shown.objects());

		String grouped = present(PERSONS + ".groupBy(p -> \"all\", g -> $g.size())");
		assertSays("a bar chart of 1 label:", grouped);
		assertSays("all: ", grouped);
	}

	/** Several numbers per label are several series, and a table shows them as columns. */
	public void testSeveralSeriesAsATable() throws Exception {
		withWindow();
		allow();

		String result = _tool.present("list({\"label\": \"Jan\", \"planned\": 5, \"actual\": 3}, "
			+ "{\"label\": \"Feb\", \"planned\": 4, \"actual\": 6})", null, PresentAs.TABLE, null, null, null,
			"Plan und Ist", "", context(ModelSecurity.UNCHECKED));

		assertSays("The user now sees a table of 2 labels in 2 series:", result);
		assertSays("Jan: planned 5, actual 3\nFeb: planned 4, actual 6", result);
		Presentation shown = (Presentation) _channel.get();
		assertEquals(PresentAs.TABLE, shown.as());
		assertEquals("Plan und Ist", shown.title());
	}

	/**
	 * A query may return a whole Chart.js configuration, as a chart component's script does - which
	 * is what draws a chart no short form can say, a line over stacked bars.
	 */
	public void testAWholeChartConfigurationIsShown() throws Exception {
		withWindow();
		allow();

		String result = present("{'type': 'bar', 'data': {'labels': list('Q1', 'Q2'), 'datasets': list("
			+ "{'label': 'A', 'data': list(1, 2), 'stack': 's'}, {'label': 'B', 'data': list(3, 4), 'stack': 's'},"
			+ " {'label': 'Total', 'data': list(4, 6), 'type': 'line'})},"
			+ " 'options': {'scales': {'x': {'stacked': true}, 'y': {'stacked': true}}}}");

		assertSays("a bar chart of 2 labels in 3 series:", result);
		assertSays("Q1: A 1, B 3, Total 4", result);
		Map<String, Object> config = ((Presentation) _channel.get()).chartData().config();
		assertEquals(Map.of("x", Map.of("stacked", true), "y", Map.of("stacked", true)),
			((Map<?, ?>) config.get("options")).get("scales"));
	}

	/** Data that cannot be shown as asked is refused with a sentence the model can act on. */
	public void testDataIsRefusedWhereItCannotBeShown() throws Exception {
		withWindow();
		allow();
		ToolContext run = context(ModelSecurity.UNCHECKED);

		assertSays("a FORM shows one object", _tool.present("{\"a\": 1}", null, PresentAs.FORM, null, null, null, null, "", run));
		assertSays("'label' and 'value' are functions of one object", _tool.present("{\"a\": 1}", null,
			PresentAs.CHART, new ChartSpec(ChartKind.BAR, "x -> $x", "x -> 1"), null, null, null, "", run));
		assertSays("The value for 'a' is the text 'x', not a number", present("{\"a\": \"x\"}"));
		assertSays("the query returned a list containing a number", present("list(1, {\"a\": 1})"));
		assertSays("a TABLE shows a label and numbers per row", _tool.present("{'type': 'scatter', 'data':"
			+ " {'datasets': list({'data': list({'x': 1, 'y': 2})})}}", null, PresentAs.TABLE, null, null, null, null, "", run));
		assertEquals(List.of(), _written);
	}

	/**
	 * The pane builds a step for data, chart and table alike. It swallows what it cannot build - a
	 * page must not break over one presentation - so only a test sees a step that is never built.
	 */
	public void testThePaneShowsData() throws Exception {
		withWindow();
		allow();
		ReactWindowRegistry registry = new ReactWindowRegistry("test-session");
		String window = "paneWindow";
		DefaultReactContext react = new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry);
		DefaultViewContext view = new DefaultViewContext(react);
		ViewChannel input = new DefaultViewChannel("paneInput");
		PresentationPane pane = new PresentationPane(view, input, new ReactControl(react, null, "TLTest"), () -> {
			// Nothing to tell a browser.
		});
		try {
			present("{\"Open\": 3, \"Closed\": 5}");
			input.set(_channel.get());
			_tool.present("{\"Open\": {\"count\": 3, \"sum\": 2.5}}", null, PresentAs.TABLE, null, null, null, null, "",
				context(ModelSecurity.UNCHECKED));
			input.set(_channel.get());

			List<Map<String, Object>> steps = pane.state();
			assertEquals(2, steps.size());
			assertEquals("chart", steps.get(0).get("kind"));
			assertEquals("table", steps.get(1).get("kind"));

			// A table offers its export in the header of its step, once it is displayed; a chart has
			// no commands.
			assertNull(steps.get(0).get("toolbar"));
			ReactToolbarControl toolbar = (ReactToolbarControl) steps.get(1).get("toolbar");
			assertTrue(toolbar.isEmpty());
			((ReactControl) steps.get(1).get("control")).attach();
			assertFalse("The export is offered.", toolbar.isEmpty());
		} finally {
			pane.dispose();
		}
	}

	/**
	 * Objects of a class of a transient module (see {@link TransientModuleFunctions}), which no name
	 * resolves in the application model, are shown as a table whose columns are the attributes of
	 * the class.
	 */
	public void testThePaneShowsObjectsOfATransientModule() throws Exception {
		withWindow();
		ReactWindowRegistry registry = new ReactWindowRegistry("test-session");
		String window = "transientWindow";
		DefaultReactContext react = new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry);
		DefaultViewContext view = new DefaultViewContext(react);
		ViewChannel input = new DefaultViewChannel("paneInput");
		PresentationPane pane = new PresentationPane(view, input, new ReactControl(react, null, "TLTest"), () -> {
			// Nothing to tell a browser.
		});
		try {
			TLModule module = TransientModuleFunctions.instantiateModule("<module name=\"tmp.figures\">"
				+ "<class name=\"Figure\"><attributes>"
				+ "<property name=\"figureName\" type=\"tl.core:String\"/>"
				+ "<property name=\"figureNumber\" type=\"tl.core:Double\"/>"
				+ "</attributes></class></module>");
			TLClass type = (TLClass) module.getType("Figure");
			assertFalse(PresentationPane.isApplicationType(type));
			List<TLObject> rows = new ArrayList<>();
			for (int n = 1; n <= 3; n++) {
				TLObject row = TransientModelFactory.createTransientObject(type);
				row.tUpdateByName("figureName", "Entry " + n);
				row.tUpdateByName("figureNumber", Double.valueOf(n * 1.5));
				rows.add(row);
			}
			input.set(rows);

			List<Map<String, Object>> steps = pane.state();
			assertEquals("The table of a transient module's class is built.", 1, steps.size());
			assertEquals("table", steps.get(0).get("kind"));
			String table = ((ReactControl) steps.get(0).get("control")).stateAsJSON();
			assertTrue("No column for the first attribute: " + table, table.contains("figureName"));
			assertTrue("No column for the second attribute: " + table, table.contains("figureNumber"));
		} finally {
			pane.dispose();
		}
	}

	/**
	 * The {@code <presentation-pane>} shows the steps of its channel; its back button returns to the
	 * step below and writes its value back, its close button empties the channel and the pane.
	 */
	public void testThePaneControlGoesBackAndCloses() throws Exception {
		withWindow();
		allow();
		ReactWindowRegistry registry = new ReactWindowRegistry("test-session");
		String window = "paneControlWindow";
		DefaultReactContext react = new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry);
		ViewChannel input = new DefaultViewChannel("paneInput");
		PresentationPaneControl control = new PresentationPaneControl(new DefaultViewContext(react), input, null);
		try {
			assertFalse(control.isOpen());
			present("{\"Open\": 3, \"Closed\": 5}");
			Object chart = _channel.get();
			input.set(chart);
			_tool.present("{\"Open\": {\"count\": 3, \"sum\": 2.5}}", null, PresentAs.TABLE, null, null, null, null, "",
				context(ModelSecurity.UNCHECKED));
			input.set(_channel.get());
			assertEquals(2, steps(control).size());

			control.executeCommand(PresentationPaneControl.CMD_BACK, Map.of());
			assertEquals(1, steps(control).size());
			assertSame("The channel follows the step shown.", chart, input.get());

			control.executeCommand(PresentationPaneControl.CMD_CLOSE, Map.of());
			assertNull("Closing empties the channel.", input.get());
			assertEquals(0, steps(control).size());
			assertFalse(control.isOpen());
		} finally {
			control.cleanupTree();
		}
	}

	/**
	 * Transient objects a query creates - the rows of an evaluation that is not stored - are shown by
	 * the pane as a table, and one of them as a form.
	 */
	public void testThePaneShowsTransientObjects() throws Exception {
		withWindow();
		allow();
		ReactWindowRegistry registry = new ReactWindowRegistry("test-session");
		String window = "transientWindow";
		DefaultReactContext react = new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry);
		ViewChannel input = new DefaultViewChannel("paneInput");
		PresentationPaneControl control = new PresentationPaneControl(new DefaultViewContext(react), input, null);
		String type = "`" + TLModelUtil.qualifiedName(first.tType()) + "`";
		try {
			String table = present("list(1, 2).map(n -> new(" + type + ", transient: true))");
			assertSays("a table of 2 objects", table);
			Presentation rows = (Presentation) _channel.get();
			assertTrue(rows.objects().stream().allMatch(TLObject::tTransient));
			input.set(rows);

			String form = present("new(" + type + ", transient: true)");
			assertSays("the form of this object", form);
			Object object = _channel.get();
			assertTrue(((TLObject) object).tTransient());
			input.set(object);

			List<?> steps = steps(control);
			assertEquals(2, steps.size());
			assertEquals("table", ((Map<?, ?>) steps.get(0)).get("kind"));
			assertEquals("form", ((Map<?, ?>) steps.get(1)).get("kind"));
		} finally {
			control.cleanupTree();
		}
	}

	/**
	 * The title of a table names its export: as a TL-Script string, whatever it contains, and as a
	 * file name without the characters a file system forbids.
	 */
	public void testTheExportIsNamedByTheTitle() {
		assertEquals("'It\\'s a \\\\ test\\n'", PresentationPane.literal("It's a \\ test\n"));
		assertEquals("Orders_ 2026_Q1", PresentationPane.fileName("Orders: 2026/Q1"));
	}

	private static List<?> steps(ReactControl control) throws Exception {
		Map<?, ?> state = (Map<?, ?>) JSON.fromString(control.stateAsJSON());
		return (List<?>) state.get(PresentationPaneControl.STEPS);
	}

	/**
	 * A tree table shows the named objects as its top level; the rows below each are what the
	 * children function computes, when the row is opened.
	 */
	public void testATreeTableShowsChildren() throws Exception {
		withWindow();
		allow();

		String result = tree(PresentAs.TREE_TABLE, OWNER, context(ModelSecurity.UNCHECKED));

		assertSays("a tree table of 1 top-level object", result);
		Presentation shown = (Presentation) _channel.get();
		assertEquals(PresentAs.TREE_TABLE, shown.as());
		assertEquals(List.of(first), shown.objects());
		assertEquals(OWNER, shown.childrenFunction());
		assertEquals(List.of(user), shown.children(first));
	}

	/** A children function without 'as' asks for a tree table. */
	public void testChildrenAloneAskForATreeTable() throws Exception {
		withWindow();
		allow();

		assertSays("a tree table of 1 top-level object", tree(null, OWNER, context(ModelSecurity.UNCHECKED)));
		assertEquals(PresentAs.TREE_TABLE, ((Presentation) _channel.get()).as());
	}

	/**
	 * A tree table without a children function, a children function for something else and a
	 * children function that fails or computes no objects are refused, and nothing is shown.
	 */
	public void testATreeTableIsCheckedBeforeItIsShown() throws Exception {
		withWindow();
		allow();
		ToolContext run = context(ModelSecurity.UNCHECKED);

		assertSays("a TREE_TABLE needs 'children'", tree(PresentAs.TREE_TABLE, null, run));
		assertSays("'children' is for as=TREE_TABLE only", tree(PresentAs.TABLE, OWNER, run));
		assertSays("The children function returned a number", tree(PresentAs.TREE_TABLE, "s -> 1", run));
		assertSays("the children function does not compile", tree(PresentAs.TREE_TABLE, "s -> $s.(", run));
		assertSays("a TREE_TABLE shows objects and their children", _tool.present("{\"a\": 1}", null,
			PresentAs.TREE_TABLE, null, OWNER, null, null, "", run));
		assertEquals(List.of(), _written);
	}

	/**
	 * Like the query, the children function may create transient objects: the rows below an object
	 * are then computed anew whenever the row is opened.
	 */
	public void testATreeTableShowsTransientChildren() throws Exception {
		withWindow();
		allow();

		assertSays("a tree table of 1 top-level object",
			tree(PresentAs.TREE_TABLE, TRANSIENT_CHILDREN, context(ModelSecurity.UNCHECKED)));

		Presentation shown = (Presentation) _channel.get();
		List<TLObject> children = shown.children(first);
		assertEquals(2, children.size());
		assertTrue(children.stream().allMatch(TLObject::tTransient));
		assertEquals("A transient row has no children of its own here.", List.of(), shown.children(children.get(0)));
		assertFalse("Every opening creates the children anew.", shown.children(first).contains(children.get(0)));
	}

	/**
	 * A children function that writes stored data, or acts outside the database, is refused before
	 * anything is shown.
	 */
	public void testATreeTableRefusesChildrenThatChangeData() throws Exception {
		withWindow();
		allow();
		ToolContext run = context(ModelSecurity.UNCHECKED);

		assertSays(TLScriptExecutor.CHANGES_STORED_DATA, tree(PresentAs.TREE_TABLE,
			"s -> {$s.set(`tl.ai.execution:AgentSession#title`, \"changed\"); list();}", run));
		assertSays("'log'", tree(PresentAs.TREE_TABLE, "s -> {log(\"from children\"); list();}", run));
		assertEquals(List.of(), _written);
		assertEquals("First", first.tValueByName("title"));
	}

	/**
	 * The types the agent names for the levels of a tree table reach the page, whose column selection
	 * offers their attributes; a name that is no class, and types for anything but a tree table, are
	 * refused.
	 */
	public void testATreeTableNamesTheTypesOfItsLevels() throws Exception {
		withWindow();
		allow();
		ToolContext run = context(ModelSecurity.UNCHECKED);

		assertSays("a tree table of 1 top-level object",
			treeOf(PresentAs.TREE_TABLE, List.of(SESSION_TYPE, PERSON_TYPE, SESSION_TYPE), run));
		Presentation shown = (Presentation) _channel.get();
		assertEquals(List.of(first.tType(), user.tType()), shown.types());

		_written.clear();
		assertSays("there is no type 'my.module:Nothing'", treeOf(PresentAs.TREE_TABLE, List.of("my.module:Nothing"), run));
		assertSays("'tl.core:String' in 'types' is no class", treeOf(PresentAs.TREE_TABLE, List.of("tl.core:String"), run));
		assertSays("'types' is for as=TREE_TABLE only", _tool.present(null, List.of(tid(first)), PresentAs.TABLE, null,
			null, List.of(SESSION_TYPE), null, "", run));
		assertEquals(List.of(), _written);
	}

	/** A child the user may not discover is no row of the tree table. */
	public void testChildrenAreReducedToWhatTheUserMayDiscover() throws Exception {
		withWindow();
		allow();

		assertSays("a tree table of 1 top-level object",
			tree(PresentAs.TREE_TABLE, OWNER, context(new NoPersonSecurity())));

		assertEquals(List.of(), ((Presentation) _channel.get()).children(first));
	}

	/** The pane shows a tree table, its rows computed by the presentation. */
	public void testThePaneShowsATreeTable() throws Exception {
		withWindow();
		allow();
		ReactWindowRegistry registry = new ReactWindowRegistry("test-session");
		String window = "paneTreeWindow";
		DefaultReactContext react = new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry);
		ViewChannel input = new DefaultViewChannel("paneInput");
		PresentationPane pane = new PresentationPane(new DefaultViewContext(react), input,
			new ReactControl(react, null, "TLTest"), () -> {
				// Nothing to tell a browser.
			});
		try {
			tree(PresentAs.TREE_TABLE, OWNER, context(ModelSecurity.UNCHECKED));
			Presentation presented = (Presentation) _channel.get();
			input.set(presented);

			List<Map<String, Object>> steps = pane.state();
			assertEquals(1, steps.size());
			assertEquals("tree_table", steps.get(0).get("kind"));
			assertNotNull("A tree table is exported as well.", steps.get(0).get("toolbar"));

			// With the types of its levels named, the tree table offers their attributes.
			treeOf(PresentAs.TREE_TABLE, List.of(SESSION_TYPE, PERSON_TYPE), context(ModelSecurity.UNCHECKED));
			input.set(_channel.get());
			assertEquals("tree_table", pane.state().get(pane.state().size() - 1).get("kind"));
			assertEquals(2, pane.state().size());

			PaneTreeChildren children = new PaneTreeChildren();
			InputValues inputs = InputValues.of(List.of(PaneTreeChildren.PRESENTATION), new Object[] { presented });
			assertEquals(List.of(first), children.apply(inputs, presented));
			assertEquals(List.of(user), children.apply(inputs, first));
			assertEquals("A row that is no chat has no children.", List.of(), children.apply(inputs, user));

			// The levels differ in type - a chat, its owner -, so the column carrying the tree shows
			// what the application calls each row, whatever its type.
			List<?> columns = PresentationPane.treeColumns(null, List.of(first, user)).getColumns();
			assertEquals(1, columns.size());
			assertEquals("label", ((ComputedColumn.Config) columns.get(0)).getName());
		} finally {
			pane.dispose();
		}
	}

	/**
	 * A click on any row of a tree table in the pane opens the row's object in a form, as in a flat
	 * table: a top-level row as well as a row below it.
	 */
	public void testAClickOnATreeTableRowOpensItsObject() throws Exception {
		withWindow();
		allow();
		ReactWindowRegistry registry = new ReactWindowRegistry("test-session");
		String window = "paneTreeClickWindow";
		DefaultReactContext react = new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry);
		ViewChannel input = new DefaultViewChannel("paneInput");
		PresentationPane pane = new PresentationPane(new DefaultViewContext(react), input,
			new ReactControl(react, null, "TLTest"), () -> {
				// Nothing to tell a browser.
			});
		try {
			tree(PresentAs.TREE_TABLE, OWNER, context(ModelSecurity.UNCHECKED));
			Presentation presented = (Presentation) _channel.get();

			input.set(presented);
			click(treeTable(pane), first);
			assertEquals("A top-level row opens its object.", first, input.get());
			assertEquals("form", topKind(pane));

			input.set(presented);
			click(treeTable(pane), user);
			assertEquals("A row below another one opens its object.", user, input.get());
			assertEquals("form", topKind(pane));
		} finally {
			pane.dispose();
		}
	}

	/**
	 * A click on a row of a tree table of transient objects opens the row's object in a form, as in
	 * a flat table: a top-level row as well as a row below it.
	 */
	public void testAClickOnATransientTreeTableRowOpensItsObject() throws Exception {
		withWindow();
		allow();
		ReactWindowRegistry registry = new ReactWindowRegistry("test-session");
		String window = "paneTransientTreeClickWindow";
		DefaultReactContext react = new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry);
		ViewChannel input = new DefaultViewChannel("paneInput");
		PresentationPane pane = new PresentationPane(new DefaultViewContext(react), input,
			new ReactControl(react, null, "TLTest"), () -> {
				// Nothing to tell a browser.
			});
		try {
			String query = "list(1, 2).map(i -> new(`tl.accounts:Person`, transient: true))";
			assertSays("a tree table of 2 top-level objects", _tool.present(query, null, PresentAs.TREE_TABLE, null,
				TRANSIENT_PERSON_CHILDREN, null, null, "", context(ModelSecurity.UNCHECKED)));
			Presentation presented = (Presentation) _channel.get();
			TLObject top = presented.objects().get(0);

			input.set(presented);
			click(treeTable(pane), top);
			assertSame("A transient top-level row opens its object.", top, input.get());
			assertEquals("form", topKind(pane));

			input.set(presented);
			TableViewControl<?> table = treeTable(pane);
			Object child = rowObjects(table).stream().filter(o -> !presented.objects().contains(o)).findFirst()
				.orElseThrow(() -> new AssertionError("No row below a top-level row: " + rowObjects(table)));
			click(table, child);
			assertSame("A transient row below another one opens its object.", child, input.get());
			assertEquals("form", topKind(pane));
		} finally {
			pane.dispose();
		}
	}

	/**
	 * The tree table of the top step of the given pane, displayed: attached, as in a browser window
	 * showing the pane.
	 */
	private static TableViewControl<?> treeTable(PresentationPane pane) {
		List<Map<String, Object>> steps = pane.state();
		Map<String, Object> top = steps.get(steps.size() - 1);
		assertEquals("tree_table", top.get("kind"));
		Object control = top.get("control");
		assertTrue("Not a table: " + control, control instanceof TableViewControl);
		TableViewControl<?> table = (TableViewControl<?>) control;
		if (!table.isAttached()) {
			table.attach();
		}
		return table;
	}

	/** The kind of the top step of the given pane. */
	private static Object topKind(PresentationPane pane) {
		List<Map<String, Object>> steps = pane.state();
		return steps.get(steps.size() - 1).get("kind");
	}

	/** Clicks the displayed row of the given object, as the browser does. */
	private static void click(TableViewControl<?> table, Object object) {
		int index = rowObjects(table).indexOf(object);
		assertTrue("No row displayed for " + object + " among " + rowObjects(table), index >= 0);
		table.executeCommand(TableViewControl.CMD_SELECT, Map.of(SelectRowArguments.ROW_ID, table.rowIdAt(index)));
	}

	/** The objects of the displayed rows of the given table, in display order. */
	private static List<Object> rowObjects(TableViewControl<?> table) {
		List<Object> result = new ArrayList<>();
		for (Row<?> row : table.getView().rows(0, table.getView().rowCount())) {
			result.add(row.key());
		}
		return result;
	}

	/**
	 * The pane shows a tree table whose levels are classes of a transient module, which no name
	 * resolves in the application model: the agent names them in 'types', and the rows below an
	 * object follow a reference between them.
	 */
	public void testThePaneShowsATreeTableOfATransientModule() throws Exception {
		withWindow();
		allow();
		ReactWindowRegistry registry = new ReactWindowRegistry("test-session");
		String window = "paneTransientTreeWindow";
		DefaultReactContext react = new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry);
		ViewChannel input = new DefaultViewChannel("paneInput");
		PresentationPane pane = new PresentationPane(new DefaultViewContext(react), input,
			new ReactControl(react, null, "TLTest"), () -> {
				// Nothing to tell a browser.
			});
		try {
			String query = "{m = modelInstantiateModule('<module name=\"tmp.report\">"
				+ "<class name=\"Month\"><attributes><property name=\"monthName\" type=\"tl.core:String\"/>"
				+ "<reference name=\"entries\" type=\"Entry\" multiple=\"true\" ordered=\"true\"/>"
				+ "</attributes></class>"
				+ "<class name=\"Entry\"><attributes><property name=\"entryAmount\" type=\"tl.core:Double\"/>"
				+ "</attributes></class></module>'); "
				+ "t = $m.get(`tl.model:TLModule#types`).indexBy(x -> $x.get(`tl.model:TLType#name`)); "
				+ "list('2026-06', '2026-07').map(n -> {o = new($t['Month'], transient: true); "
				+ "$o.set($t['Month'].attribute('monthName'), $n); "
				+ "$o.set($t['Month'].attribute('entries'), list(1, 2).map(i -> {"
				+ "e = new($t['Entry'], transient: true); $e.set($t['Entry'].attribute('entryAmount'), $i * 1.5); $e;}));"
				+ " $o;})}";
			assertSays("a tree table of 2 top-level objects", _tool.present(query, null, PresentAs.TREE_TABLE, null,
				"o -> $o.get($o.type().attribute('entries'))", List.of("tmp.report:Month", "tmp.report:Entry"), null,
				"", context(ModelSecurity.UNCHECKED)));
			Presentation presented = (Presentation) _channel.get();
			assertFalse(presented.types().stream().anyMatch(PresentationPane::isApplicationType));
			input.set(presented);

			List<Map<String, Object>> steps = pane.state();
			assertEquals(1, steps.size());
			assertEquals("tree_table", steps.get(0).get("kind"));
			assertNotNull(((ReactControl) steps.get(0).get("control")).stateAsJSON());

			PaneTreeChildren children = new PaneTreeChildren();
			InputValues inputs = InputValues.of(List.of(PaneTreeChildren.PRESENTATION), new Object[] { presented });
			List<?> entries = (List<?>) children.apply(inputs, presented.objects().get(0));
			assertEquals(2, entries.size());
			assertEquals("Entry", ((TLObject) entries.get(0)).tType().getName());
		} finally {
			pane.dispose();
		}
	}

	/** The same object named twice is one object: the page shows what the model meant. */
	public void testADuplicateIdIsOneObject() throws Exception {
		withWindow();
		allow();

		present(List.of(tid(first), tid(first)), PANE);

		assertEquals(List.of(first), _written);
	}

	// --- Fixture ---

	/** Opens the browser window the run belongs to, displaying the test's sub-session. */
	private void withWindow() throws Exception {
		_window = LiveWindow.open(user, windowName(), subSession());
	}

	/**
	 * The offers of a chat control of the test's window, registered on first use, as a displayed
	 * {@code <chat-conversation>} registers its own.
	 */
	private ChatWindowOffers offers() {
		if (_offers == null) {
			_offers = new ChatWindowOffers(user);
			ChatWindowOffers.register(subSession(), _offers);
		}
		return _offers;
	}

	/** Opens the fixture's channel to the agent, as {@code <chat-conversation present="…">} does. */
	private void allow() {
		offers().allowPresenting(PANE, _channel);
	}

	private String present(List<String> ids, String channel) {
		return _tool.present(null, ids, null, null, null, null, null, channel, context(ModelSecurity.UNCHECKED));
	}

	private String present(String query) {
		return _tool.present(query, null, null, null, null, null, null, "", context(ModelSecurity.UNCHECKED));
	}

	private String chart(ChartSpec spec) {
		return _tool.present(null, List.of(tid(first), tid(second)), PresentAs.CHART, spec, null, null, null, "",
			context(ModelSecurity.UNCHECKED));
	}

	private String treeOf(PresentAs as, List<String> types, ToolContext run) {
		return _tool.present(null, List.of(tid(first)), as, null, OWNER, types, null, "", run);
	}

	private String tree(PresentAs as, String children, ToolContext run) {
		return _tool.present(null, List.of(tid(first)), as, null, children, null, null, "", run);
	}

	private static ToolContext context(ModelSecurity security) {
		return new ToolContext(new RunAs(security), ApprovalCallback.AUTO_APPROVE);
	}

	/** The tool as the agent's catalog holds it: what the schema filter asks before every request. */
	private static Tool toolOf(ChatPresentTool provider) {
		List<Tool> tools = AnnotatedTools.from(provider);
		assertEquals(1, tools.size());
		return tools.get(0);
	}

	private static TLSubSessionContext subSession() {
		return TLContextManager.getSubSession();
	}

	private static String windowName() {
		return "presentWindow";
	}

	private static String tid(TLObject object) {
		return object.tId().asString();
	}

	private static void assertSays(String expected, String actual) {
		assertTrue("Expected '" + expected + "' in: " + actual, actual.contains(expected));
	}

	/** A run acting with the given model rights and no tool restrictions. */
	static class RunAs implements SecurityContext {

		private final ModelSecurity _security;

		RunAs(ModelSecurity security) {
			_security = security;
		}

		@Override
		public boolean hasToolPermission(Tool tool) {
			return true;
		}

		@Override
		public ExecutionMode executionMode() {
			return ExecutionMode.DEVELOPMENT;
		}

		@Override
		public ModelSecurity modelSecurity() {
			return _security;
		}
	}

	/** Rights that read nothing; everything else is the unchecked answer, which is not under test. */
	static class NoReadSecurity implements ModelSecurity {

		@Override
		public boolean canDiscover(TLObject obj) {
			return canRead(obj);
		}

		@Override
		public boolean canRead(TLObject obj) {
			return false;
		}

		@Override
		public boolean canRead(TLObject obj, TLStructuredTypePart attribute) {
			return false;
		}

		@Override
		public boolean canWrite(TLObject obj) {
			return false;
		}

		@Override
		public boolean canWrite(TLObject obj, TLStructuredTypePart attribute) {
			return false;
		}

		@Override
		public boolean canDelete(TLObject obj) {
			return false;
		}

		@Override
		public boolean canCreate(TLClass type, TLObject context) {
			return false;
		}

		@Override
		public boolean canCreate(TLObject parent, TLStructuredTypePart compositionAttribute, TLClass type) {
			return false;
		}

		@Override
		public boolean canSetInitial(TLObject draft, TLStructuredTypePart attribute) {
			return false;
		}

		@Override
		public boolean canPerform(TLObject obj, BoundCommandGroup operation) {
			return false;
		}

		@Override
		public <T extends TLObject> List<T> filterReadable(Collection<T> objects) {
			return List.of();
		}

		@Override
		public Set<TLClass> accessibleTypes(BoundCommandGroup operation) {
			return Set.of();
		}
	}

	/** Rights that discover everything but accounts. */
	static class NoPersonSecurity extends NoReadSecurity {

		@Override
		public boolean canDiscover(TLObject obj) {
			return !(obj instanceof Person);
		}
	}

	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestPresentTool.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ChatWindowService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE));
	}
}
