/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.react.control.CommandFailures;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactCommand;
import com.top_logic.layout.react.control.ScriptingModelKey;
import com.top_logic.layout.react.control.identity.ObjectIdTranslation;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.overlay.ContextMenuTargetSink;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.scripting.ScriptRecorder;
import com.top_logic.layout.react.scripting.ScriptingSession;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ChildControl;
import com.top_logic.layout.react.state.DataListState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DerivedViewChannel;
import com.top_logic.layout.view.channel.VetoFixture;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.table.RowKeyConfig;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLNamed;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests the rows of a {@link DataListElement} that are no stored objects - dictionaries, texts,
 * transient objects -, and how they are recognized after an update, with and without a
 * {@link RowKeyConfig#getRowKey() row key}.
 */
@SuppressWarnings("javadoc")
public class TestDataListRows extends BasicTestCase {

	/** The channel holding the rows of the list. */
	private static final String ROWS = "rows";

	/** An input of the list besides the rows. */
	private static final String LOCKED = "locked";

	private static final String SELECTED = "selected";

	private static final String COUNT = "count";

	private static final String BOUND = "selection='" + SELECTED + "'";

	private static final String ROW_KEY = "row-key=\"$row['id']\"";

	private static final String TEXT_LINE = "<lines><line value=\"row -> $row['text']\"/></lines>";

	private static final String ROW_COMMAND = "<row-commands><generic-command name='open' inputs='row' label='Open'"
		+ " label-expr=\"'Open ' + $row['text']\"/></row-commands>";

	private static final String ROW_COMMAND_BY_LABEL = "<row-commands><generic-command name='open' inputs='row'"
		+ " label='Open' label-expr=\"toString('Open ', $row)\"/></row-commands>";

	private ViewContext _context;

	private ViewChannel _rows;

	private ViewChannel _locked;

	private ViewChannel _selected;

	private ViewChannel _count;

	/** The labels a menu opened on a row showed, one after the other. */
	private List<List<String>> _menus;

	private TLModule _module;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_menus = new ArrayList<>();
		ContextMenuOpener opener = new ContextMenuOpener(new ContextMenuOpener.MenuRenderer() {
			@Override
			public void show(int x, int y, List<MenuEntry> items, Consumer<String> selectHandler,
					Runnable closeHandler) {
				_menus.add(items.stream().map(MenuEntry::label).toList());
			}

			@Override
			public void update(List<MenuEntry> items) {
				_menus.add(items.stream().map(MenuEntry::label).toList());
			}

			@Override
			public void hide() {
				// Nothing shown.
			}
		});
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"))) {
			@Override
			public ContextMenuOpener getContextMenuOpener() {
				return opener;
			}
		};
		_rows = register(ROWS, new DefaultViewChannel(ROWS));
		_locked = register(LOCKED, new DefaultViewChannel(LOCKED));
		_selected = register(SELECTED, new DefaultViewChannel(SELECTED));
		_count = register(COUNT, new DefaultViewChannel(COUNT));

		try (Transaction tx = kb().beginTransaction()) {
			_module = TLModelUtil.addModule(ModelService.getApplicationModel(), "test.rows.stored");
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		if (_module.tValid()) {
			try (Transaction tx = kb().beginTransaction()) {
				TLModelUtil.deleteRecursive(_module);
				tx.commit();
			}
		}
		_module = null;
		_context = null;
		_rows = null;
		_locked = null;
		_selected = null;
		_count = null;
		_menus = null;
		super.tearDown();
	}

	private ViewChannel register(String name, ViewChannel channel) {
		_context.registerChannel(name, channel);
		return channel;
	}

	/** Rows of every kind stand in their order, by their labels where the list has no lines. */
	public void testMixedRows() throws Exception {
		TLObject draft = draft("test.rows.draft");
		_rows.set(Arrays.asList("text", _module, draft, 42, row("a", "A")));
		DataListControl list = list(BOUND + " count='count'", "");

		List<String> texts = texts(list);
		assertEquals(5, texts.size());
		assertEquals("text", texts.get(0));
		assertEquals("42", texts.get(3));
		assertTrue("The label of the dictionary: " + texts, texts.get(4).contains("A"));
		assertEquals(5, _count.get());
		assertEquals("A stored object is known by its name.", _module.tHandle().getObjectName().toExternalForm(),
			ids(list).get(1));
		assertEquals("Every row has an id of its own.", 5, new HashSet<>(ids(list)).size());

		for (int n = 0; n < 5; n++) {
			select(list, n);
			assertEquals(List.of(n), selected(list));
			assertEquals(((List<?>) _rows.get()).get(n), _selected.get());
		}
		_selected.set(draft);
		assertEquals("Written by another element.", List.of(2), selected(list));
	}

	/** Of equal rows, the one clicked is shown as selected, also after a question about unsaved input. */
	public void testEqualRowsAfterQuestion() throws Exception {
		VetoFixture window = new VetoFixture();
		_context = window.context;
		_rows = register(ROWS, new DefaultViewChannel(ROWS));
		register(LOCKED, _locked);
		_selected = register(SELECTED, window.channel(SELECTED, null));
		_rows.set(List.of("a", "b", "b"));
		DataListControl list = list(BOUND, "");

		select(list, 2);
		assertNull(_selected.get());
		window.dialogs.discard();
		assertEquals("b", _selected.get());
		assertEquals(ids(list).get(2), state(list).get(DataListState.SELECTED_ID__PROP));
	}

	/** All functions of an entry compute from the value of the row. */
	public void testFunctions() throws Exception {
		_rows.set(List.of(row("a", "Anna"), row("b", "Bert")));
		DataListControl list = list("group-by=\"row -> $row['id']\" row-css-class=\"row -> 'is-' + $row['id']\"",
			TEXT_LINE + "<leading name=\"row -> $row['text']\" image=\"row -> 'css:bi bi-' + $row['id']\"/>"
				+ "<trailing display='badge' value=\"row -> $row['text'].length()\"/>");

		Map<?, ?> bert = rows(list).get(1);
		assertEquals(List.of("Anna", "Bert"), texts(list));
		assertEquals("b", bert.get(DataListState.Row.GROUP__PROP));
		assertEquals("is-b", bert.get(DataListState.Row.CSS_CLASS__PROP));
		Map<?, ?> leading = (Map<?, ?>) bert.get(DataListState.Row.LEADING__PROP);
		assertEquals("Bert", leading.get(DataListState.Leading.NAME__PROP));
		assertEquals("css:bi bi-b", leading.get(DataListState.Leading.ICON__PROP));
		assertEquals("4", ((Map<?, ?>) bert.get(DataListState.Row.TRAILING__PROP)).get(DataListState.Trailing.TEXT__PROP));
	}

	/** An attribute line shows the attribute of a transient object. */
	public void testAttributeOfTransientObject() throws Exception {
		_rows.set(List.of(draft("test.rows.draft"), _module));
		assertEquals(List.of("test.rows.draft", "test.rows.stored"),
			texts(list("", "<lines><line attribute='name'/></lines>")));
	}

	/** An attribute of a row that is no model object is an error naming both, in a line and behind the lines. */
	public void testAttributeOfValue() throws Exception {
		_rows.set(List.of("Anna"));
		for (String content : List.of("<lines><line attribute='email'/></lines>", "<trailing attribute='email'/>")) {
			try {
				list("", content);
				fail("Error expected: " + content);
			} catch (TopLogicException ex) {
				assertEquals(I18NConstants.ERROR_ROW_WITHOUT_ATTRIBUTES__ROW_ATTRIBUTE.fill("Anna", "email"),
					ex.getErrorKey());
			}
		}
	}

	/** A list that cannot display new rows keeps the ones it has, which stay selectable. */
	public void testFailingUpdate() throws Exception {
		_rows.set(List.of(_module));
		DataListControl list = list(BOUND, "<lines><line attribute='name'/></lines>");
		try {
			_rows.set(List.of("Anna"));
			fail("Error expected.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_ROW_WITHOUT_ATTRIBUTES__ROW_ATTRIBUTE.fill("Anna", "name"),
				ex.getErrorKey());
		}
		assertEquals(List.of("test.rows.stored"), texts(list));
		select(list, 0);
		assertEquals(_module, _selected.get());
	}

	/** An empty row is left out, which the log says once, until the number of them changes. */
	public void testNullRow() throws Exception {
		CollectingLogListener log = new CollectingLogListener(Set.of(Level.WARN), true);
		try {
			_rows.set(Arrays.asList(null, "a", null));
			DataListControl list = list("count='count'", "");
			assertEquals(List.of("a"), texts(list));
			assertEquals(1, _count.get());
			_rows.set(Arrays.asList(null, "b", null));
			List<String> messages = log.getAndClearLogEntries().stream().map(entry -> entry.getMessage())
				.filter(message -> message.contains("<data-list>")).toList();
			assertEquals(messages.toString(), 1, messages.size());
			assertTrue(messages.get(0), messages.get(0).contains("null 2 time(s)")
				&& messages.get(0).contains("inline-list.view.xml"));

			_rows.set(List.of("b"));
			assertEquals(List.of(), log.getAndClearLogEntries());
		} finally {
			log.deactivate();
		}
	}

	/** A locked row cannot be selected; the condition sees the value of the row and the inputs. */
	public void testLockedRow() throws Exception {
		_rows.set(List.of(row("a", "A"), row("b", "B")));
		_locked.set("b");
		DataListControl list =
			list(BOUND + " selectable=\"row -> rows -> locked -> $row['id'] != $locked\"", TEXT_LINE);
		assertEquals(Boolean.TRUE, rows(list).get(1).get(DataListState.Row.LOCKED__PROP));
		assertFalse(rows(list).get(0).containsKey(DataListState.Row.LOCKED__PROP));

		select(list, 1);
		assertNull(_selected.get());
		select(list, 0);
		assertEquals(row("a", "A"), _selected.get());
		_locked.set("a");
		assertNull(_selected.get());
	}

	/** The row menu and an enclosing context menu work on the value of the row. */
	public void testMenus() throws Exception {
		List<ContextMenuTarget> reported = new ArrayList<>();
		_rows.set(List.of(row("a", "A"), row("b", "B")));
		DataListControl list = list(BOUND, TEXT_LINE + ROW_COMMAND);

		openRowMenu(list, 1);
		assertEquals(List.of(List.of("Open B")), _menus);

		_context = _context.withScope(ContextMenuTargetSink.class, reported::add);
		list = list(BOUND, TEXT_LINE);
		list.executeCommand(DataListControl.CMD_CONTEXT_MENU, Map.of(DataListControl.ARG_ID, ids(list).get(0)));
		assertEquals(List.of(ContextMenuTarget.only(row("a", "A"))), reported);
		assertNull(_selected.get());
	}

	/** Equal rows are entries with ids of their own, which are selected together, as in a table. */
	public void testEqualRows() throws Exception {
		for (String selection : List.of(BOUND, "")) {
			_rows.set(List.of(row("a", "A"), row("b", "B"), row("a", "A")));
			DataListControl list = list(selection, TEXT_LINE);
			assertEquals(List.of("A", "B", "A"), texts(list));
			List<String> ids = ids(list);
			assertEquals(3, new HashSet<>(ids).size());

			select(list, 2);
			assertEquals(List.of(0, 2), selected(list));
			assertEquals("The entry clicked.", ids.get(2), state(list).get(DataListState.SELECTED_ID__PROP));

			_rows.set(List.of(row("a", "A"), row("c", "C"), row("b", "B"), row("a", "A")));
			assertEquals(List.of(ids.get(0), ids.get(1), ids.get(2)),
				List.of(ids(list).get(0), ids(list).get(2), ids(list).get(3)));
			assertEquals(List.of(0, 3), selected(list));
			assertEquals(ids.get(2), state(list).get(DataListState.SELECTED_ID__PROP));

			_rows.set(List.of(row("a", "A")));
			assertEquals("The entry clicked is gone, an equal one is left.", List.of(0), selected(list));
			assertEquals(ids.get(0), state(list).get(DataListState.SELECTED_ID__PROP));

			_rows.set(List.of(row("b", "B")));
			assertEquals(List.of(), selected(list));
			assertNull(_selected.get());
			assertFalse("The id of a row that left the list is given up.", ids.contains(ids(list).get(0)));
			list.detach();
		}
	}

	/** The same stored object twice is one entry; its versions, which have the same name, are several. */
	public void testStoredObjects() throws Exception {
		Revision before = HistoryUtils.getLastRevision();
		try (Transaction tx = kb().beginTransaction()) {
			_module.setName("test.rows.renamed");
			tx.commit();
		}
		TLObject version = WrapperHistoryUtils.getWrapper(before, _module);
		_rows.set(List.of(_module, version, _module, version));
		DataListControl list = list(BOUND, "<lines><line attribute='name'/></lines>");

		assertEquals(List.of("test.rows.renamed", "test.rows.stored"), texts(list));
		select(list, 1);
		assertEquals(version, _selected.get());
		assertEquals(List.of(1), selected(list));
	}

	/** Every entry has an instance of the template of its own, also equal ones. */
	public void testTemplateOfEqualRows() throws Exception {
		_rows.set(List.of(row("a", "A"), row("a", "A")));
		DataListControl list =
			list("", TEXT_LINE + "<trailing><text input='element' value=\"$element['text']\"/></trailing>");
		List<Object> before = controls(list);
		assertEquals(2, new HashSet<>(before).size());

		_rows.set(List.of(row("b", "B"), row("a", "A")));
		assertEquals("The entry that stays keeps its instance.", before.get(0), controls(list).get(1));
		assertFalse(before.contains(controls(list).get(0)));

		_rows.set(List.of(row("a", "A"), row("a", "A"), row("a", "A")));
		assertEquals(3, new HashSet<>(controls(list)).size());
		assertEquals(before.get(0), controls(list).get(0));
	}

	/** Without a key, a changed row is another row, and an equal one the same. */
	public void testWithoutRowKey() throws Exception {
		_rows.set(List.of(row("a", "A"), row("b", "B")));
		DataListControl list = list(BOUND, TEXT_LINE);
		String id = ids(list).get(1);
		select(list, 1);

		_rows.set(List.of(row("c", "C"), row("b", "B")));
		assertEquals(row("b", "B"), _selected.get());
		assertEquals(List.of(1), selected(list));
		assertEquals(id, ids(list).get(1));

		_rows.set(List.of(row("c", "C"), row("b", "changed")));
		assertNull(_selected.get());
		assertEquals(List.of(), selected(list));
		assertFalse(id.equals(ids(list).get(1)));
	}

	/** With a key, a changed row is the same row: it keeps its id and stays selected, with the new value. */
	public void testRowKey() throws Exception {
		for (String selection : List.of(BOUND, "")) {
			_rows.set(List.of(row("a", "A"), row("b", "B")));
			DataListControl list = list(selection + " " + ROW_KEY, TEXT_LINE);
			String id = ids(list).get(1);
			select(list, 1);

			_rows.set(List.of(row("c", "C"), row("a", "A"), row("b", "changed")));
			assertEquals(List.of(2), selected(list));
			assertEquals(id, ids(list).get(2));
			assertEquals(selection.isEmpty() ? null : row("b", "changed"), _selected.get());

			_rows.set(List.of(row("a", "A")));
			assertEquals(List.of(), selected(list));
			assertNull(_selected.get());
			list.detach();
		}
	}

	/** Rows of the same key are entries of their own; the selection follows to the first one. */
	public void testSeveralRowsOfOneKey() throws Exception {
		_rows.set(List.of(row("a", "first"), row("a", "second")));
		DataListControl list = list(BOUND + " " + ROW_KEY, TEXT_LINE);
		assertEquals(2, new HashSet<>(ids(list)).size());
		select(list, 1);
		assertEquals(List.of(1), selected(list));

		_rows.set(List.of(row("a", "second")));
		assertEquals("The row has the id of the first one now.", List.of(0), selected(list));
		assertEquals(row("a", "second"), _selected.get());
	}

	/** A list built for new rows shows the row selected before, and the channel receives it. */
	public void testRowKeyOfNewList() throws Exception {
		_selected.set(row("b", "B"));
		_rows.set(List.of(row("a", "A"), row("b", "changed")));
		DataListControl list = list(BOUND + " " + ROW_KEY, TEXT_LINE);
		assertEquals(List.of(1), selected(list));
		assertEquals(row("b", "changed"), _selected.get());
	}

	/** A channel that cannot be written keeps its value. */
	public void testRowKeyWithReadOnlyChannel() throws Exception {
		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(_selected), values -> values[0]);
		register("derived", derived);
		_rows.set(List.of(row("a", "A")));
		_selected.set(row("a", "A"));
		DataListControl list = list("selection='derived' " + ROW_KEY, TEXT_LINE);
		assertEquals(List.of(0), selected(list));
		_rows.set(List.of(row("a", "changed")));
		assertEquals(List.of(), selected(list));
		assertEquals(row("a", "A"), derived.get());
	}

	/** A deleted object has no key, not even that of a row without a name, and leaves the selection. */
	public void testRowKeyWithDeletedObject() throws Exception {
		_rows.set(List.of(_module, "text"));
		DataListControl list = list("row-key=\"'key:' + if($row == 'text', '', $row.get(`tl.model:TLNamedPart#name`))\"", "");
		select(list, 0);
		assertEquals(List.of(0), selected(list));
		try (Transaction tx = kb().beginTransaction()) {
			TLModelUtil.deleteRecursive(_module);
			tx.commit();
		}
		_rows.set(List.of("text"));
		assertEquals(List.of(), selected(list));
	}

	/** The menu of a row works on the new value of the row. */
	public void testRowMenuFollowsKey() throws Exception {
		_rows.set(List.of(row("a", "A")));
		DataListControl list = list(ROW_KEY, TEXT_LINE + ROW_COMMAND);
		openRowMenu(list, 0);
		_rows.set(List.of(row("a", "changed")));
		assertEquals("The open menu shows the row computed anew.", List.of("Open changed"),
			_menus.get(_menus.size() - 1));
	}

	/** The key sees the inputs by name and the row by the name given with <code>row-as</code>. */
	public void testVariablesOfRowKey() throws Exception {
		_locked.set("x");
		_rows.set(List.of(row("a", "A"), row("b", "B")));
		DataListControl list =
			list(BOUND + " row-as='entry' row-key=\"$locked + $entry['id']\"", TEXT_LINE);
		select(list, 1);
		_rows.set(List.of(row("a", "A"), row("b", "changed")));
		assertEquals(row("b", "changed"), _selected.get());
	}

	/** An input named like the row is an error of the key only. */
	public void testInputNamedLikeRow() throws Exception {
		register("row", new DefaultViewChannel("row"));
		String view = "<data-list %s><inputs><input channel='row'/></inputs><rows>row -> ['a']</rows></data-list>";
		assertEquals(List.of("a"), texts(control(view.formatted(""))));
		try {
			control(view.formatted("row-key='$row'"));
			fail("Error expected.");
		} catch (ConfigurationException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("row-as"));
		}
		assertEquals(List.of("a"), texts(control(view.formatted("row-as='entry' row-key='$entry'"))));
	}

	/**
	 * A recorded selection, row menu and context menu name the business key of the row, and find the
	 * row of that key in another session.
	 */
	public void testRecordAndReplay() throws Exception {
		List<ContextMenuTarget> reported = new ArrayList<>();
		ViewContext enclosed = _context.withScope(ContextMenuTargetSink.class, reported::add);
		for (Object row : List.of(_module, "text", 42)) {
			replayed(row, DataListControl.CMD_SELECT, Map.of());
			assertEquals(row, _selected.get());

			replayed(row, DataListControl.CMD_ROW_MENU, Map.of(DataListControl.ARG_X, 1, DataListControl.ARG_Y, 2));
			assertEquals("Recorded and replayed.", 2, _menus.size());
			assertEquals(_menus.get(0), _menus.get(1));
			_menus.clear();

			ViewContext context = _context;
			_context = enclosed;
			replayed(row, DataListControl.CMD_CONTEXT_MENU, Map.of());
			assertEquals(List.of(row, row), reported.stream().map(ContextMenuTarget::clicked).toList());
			reported.clear();
			_context = context;
		}
	}

	/** Records the command on the given row, and replays it on a list showing the row elsewhere. */
	private void replayed(Object row, String command, Map<String, Object> arguments) throws Exception {
		_rows.set(List.of("first", row, "last"));
		DataListControl recording = list(BOUND, ROW_COMMAND_BY_LABEL);
		String id = ids(recording).get(1);
		Map<String, Object> dispatched = new HashMap<>(arguments);
		dispatched.put(DataListControl.ARG_ID, id);
		ReactCommand step = record(recording, command, dispatched);
		String recorded = ((ListRowArguments) step).getId();
		assertNotNull("A key in place of the id: " + recorded, ObjectIdTranslation.parseKey(recorded));
		recording.detach();

		_selected.set(null);
		_rows.set(List.of("other"));
		DataListControl replay = list(BOUND, ROW_COMMAND_BY_LABEL);
		ScriptingSession session = ScriptingSession.forRoot(replay);
		assertEquals(com.top_logic.layout.react.I18NConstants.ERROR_OBJECT_NOT_DISPLAYED__KEY.getKey(),
			CommandFailures.failure("The row is not displayed.", () -> session.replay(step)).getErrorKey().plain()
				.getKey());
		_rows.set(List.of("other", "last", row));
		session.replay(step);
		replay.detach();
	}

	/** Equal rows have the same key, so the first one is taken; a cleared selection has none. */
	public void testReplayOfEqualRow() throws Exception {
		_rows.set(List.of("a", "b", "b"));
		DataListControl recording = list(BOUND, "");
		ReactCommand select = record(recording, DataListControl.CMD_SELECT,
			Map.of(DataListControl.ARG_ID, ids(recording).get(2)));
		ReactCommand clear = record(recording, DataListControl.CMD_SELECT, Map.of(DataListControl.ARG_ID, ""));
		assertNull(_selected.get());
		recording.detach();

		DataListControl replay = list(BOUND, "");
		ScriptingSession session = ScriptingSession.forRoot(replay);
		session.replay(select);
		assertEquals(ids(replay).get(1), state(replay).get(DataListState.SELECTED_ID__PROP));
		assertEquals(List.of(1, 2), selected(replay));
		session.replay(clear);
		assertNull(_selected.get());
	}

	/** A step recorded with the id of a row is replayed as it is. */
	public void testReplayOfId() throws Exception {
		_rows.set(List.of("a", _module));
		DataListControl list = list(BOUND, "");
		SelectListRowArguments step = TypedConfiguration.newConfigItem(SelectListRowArguments.class);
		step.update(step.descriptor().getProperty(ListRowArguments.ID), ids(list).get(1));
		list.executeCommand(DataListControl.CMD_SELECT,
			ObjectIdTranslation.keysToIds(step, list, ScriptingSession.forRoot(list)));
		assertEquals(_module, _selected.get());
	}

	/** An agent sees the rows by their ids and labels, an assertion by their business keys. */
	public void testProjection() throws Exception {
		_rows.set(List.of("a", "b", "a"));
		DataListControl list = list(BOUND, "");
		select(list, 2);

		Map<String, Object> agent = list.scriptingScalarState(ProjectionMode.AGENT);
		assertEquals(ids(list), values(agent, ScriptingModelKey.ID));
		assertEquals(List.of("a", "b", "a"), values(agent, ScriptingModelKey.LABEL));
		assertEquals(ids(list).get(2), agent.get(DataListState.SELECTED_ID__PROP));
		assertEquals(List.of(ids(list).get(0)), agent.get(DataListState.ALSO_SELECTED_IDS__PROP));

		Map<String, Object> state = list.scriptingScalarState(ProjectionMode.KEY);
		Object a = ScriptingModelKey.toKey(null, "a");
		assertNotNull(a);
		assertEquals(List.of(a, ScriptingModelKey.toKey(null, "b"), a), values(state, ScriptingModelKey.KEY));
		assertEquals(Arrays.asList(null, null, null), values(state, ScriptingModelKey.ID));
		assertEquals(a, state.get(DataListState.SELECTED_ID__PROP));
		assertEquals(List.of(a), state.get(DataListState.ALSO_SELECTED_IDS__PROP));
	}

	private static List<Object> values(Map<String, Object> projection, String property) {
		List<Object> result = new ArrayList<>();
		for (Object row : (List<?>) projection.get(DataListState.ROWS__PROP)) {
			result.add(((Map<?, ?>) row).get(property));
		}
		return result;
	}

	/** Dispatches a command as the browser does and returns the recorded step. */
	private static ReactCommand record(DataListControl list, String command, Map<String, Object> arguments) {
		ScriptRecorder recorder = new ScriptRecorder();
		recorder.start();
		recorder.capture(list, list, command, arguments);
		list.executeClientCommand(command, arguments);
		recorder.stop();
		assertEquals(1, recorder.steps().size());
		return recorder.steps().get(0);
	}

	private static Map<String, Object> row(String id, String text) {
		return Map.of("id", id, "text", text);
	}

	/** A transient object with the given name. */
	private TLObject draft(String name) {
		TLObject result = TransientObjectFactory.INSTANCE.createObject((TLClass) _module.tType(), null);
		result.tUpdateByName(TLNamed.NAME_ATTRIBUTE, name);
		return result;
	}

	/** A displayed list of the rows in the {@link #ROWS} channel. */
	private DataListControl list(String attributes, String content) throws Exception {
		return control("<data-list " + attributes + "><inputs><input channel='" + ROWS + "'/><input channel='" + LOCKED
			+ "'/></inputs><rows>rows -> $rows</rows>" + content + "</data-list>");
	}

	private DataListControl control(String xml) throws Exception {
		ViewElement.Config config = ViewLoader.parseConfig(
			List.of(CharacterContents.newContent("<view>" + xml + "</view>", "inline-list.view.xml")));
		BufferingProtocol log = new BufferingProtocol();
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(log);
		DataListElement element = (DataListElement) instantiation.getInstance(config.getContent());
		if (log.hasErrors()) {
			throw new ConfigurationException(String.join("\n", log.getErrors()));
		}
		DataListControl result = (DataListControl) element.createControl(_context);
		result.attach();
		return result;
	}

	private static void select(DataListControl list, int index) throws Exception {
		list.executeCommand(DataListControl.CMD_SELECT, Map.of(DataListControl.ARG_ID, ids(list).get(index)));
	}

	private static void openRowMenu(DataListControl list, int index) throws Exception {
		list.executeCommand(DataListControl.CMD_ROW_MENU, Map.of(DataListControl.ARG_ID, ids(list).get(index),
			DataListControl.ARG_X, 1, DataListControl.ARG_Y, 1));
	}

	private static List<String> ids(DataListControl list) throws Exception {
		return rows(list).stream().map(row -> (String) row.get(DataListState.Row.ID__PROP)).toList();
	}

	/** The indices of the entries displayed as selected. */
	private static List<Integer> selected(DataListControl list) throws Exception {
		List<Object> selected = new ArrayList<>((List<?>) state(list).get(DataListState.ALSO_SELECTED_IDS__PROP));
		selected.add(state(list).get(DataListState.SELECTED_ID__PROP));
		List<Integer> result = new ArrayList<>();
		List<String> ids = ids(list);
		for (int n = 0; n < ids.size(); n++) {
			if (selected.contains(ids.get(n))) {
				result.add(n);
			}
		}
		return result;
	}

	/** The first line of each entry. */
	private static List<String> texts(DataListControl list) throws Exception {
		return rows(list).stream()
			.map(row -> (String) ((Map<?, ?>) ((List<?>) row.get(DataListState.Row.LINES__PROP)).get(0))
				.get(DataListState.Line.TEXT__PROP))
			.toList();
	}

	/** The IDs of the controls after the lines. */
	private static List<Object> controls(DataListControl list) throws Exception {
		List<Object> result = new ArrayList<>();
		for (Map<?, ?> row : rows(list)) {
			Map<?, ?> trailing = (Map<?, ?>) row.get(DataListState.Row.TRAILING__PROP);
			result.add(((Map<?, ?>) trailing.get(DataListState.Trailing.CONTROL__PROP)).get(ChildControl.CONTROL_ID__PROP));
		}
		return result;
	}

	@SuppressWarnings("unchecked")
	private static List<Map<?, ?>> rows(DataListControl list) throws Exception {
		return (List<Map<?, ?>>) state(list).get(DataListState.ROWS__PROP);
	}

	private static Map<?, ?> state(DataListControl list) throws Exception {
		return (Map<?, ?>) JSON.fromString(list.stateAsJSON());
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The expressions are compiled and evaluated against the application model.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestDataListRows.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ModelResolver.Module.INSTANCE));
	}

}
