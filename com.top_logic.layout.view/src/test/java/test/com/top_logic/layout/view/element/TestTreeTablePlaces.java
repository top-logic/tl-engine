/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.react.control.InteractionWithoutSession;
import test.com.top_logic.layout.view.form.IdentifiedObject;
import test.com.top_logic.layout.view.form.RecordingScope;

import com.top_logic.base.office.excel.handler.POITypeProvider;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.dnd.DraggedObject;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.overlay.ContextMenuTargetSink;
import com.top_logic.layout.react.control.table.ExpandArguments;
import com.top_logic.layout.react.control.table.RowContextMenuArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.Row;
import com.top_logic.table.SortColumn;
import com.top_logic.table.SortSpec;
import com.top_logic.table.filter.TextFilterState;
import com.top_logic.table.filter.TextMatchMode;
import com.top_logic.util.model.ModelService;

/**
 * Tests a {@code <tree-table>} displaying an object at several places: each row stands for its
 * place, with an expansion, a selection, a client-side id and a dragged path of its own, and keeps
 * them when the tree changes.
 *
 * <p>
 * Below the root are {@link #_a}, {@link #_b} and {@link #_c}; {@link #_x} is a child of
 * {@link #_a} and of {@link #_b} and holds {@link #_x1}, {@link #_c} holds {@link #_y}, which holds
 * {@link #_y1}.
 * </p>
 */
public class TestTreeTablePlaces extends BasicTestCase {

	private static final String ROOT = "root";

	private static final String CHILD_LISTS = "childLists";

	private static final String SELECTED = "selected";

	private static final String COLUMN = "value";

	private static final String VIEW = """
		<view>
			<tree-table initial-expansion-depth="1" selection="selected" selection-mode="multi">
				<inputs>
					<input channel="childLists"/>
				</inputs>
				<root>'root'</root>
				<children>$childLists[$node]</children>
				<drag kind="item"/>
				<columns>
					<computed-column name="value" type="tl.core:String">
						<value>toString($row)</value>
					</computed-column>
				</columns>
			</tree-table>
		</view>
		""";

	private IdentifiedObject _a;

	private IdentifiedObject _b;

	private IdentifiedObject _c;

	private IdentifiedObject _x;

	private IdentifiedObject _x1;

	private IdentifiedObject _y;

	private IdentifiedObject _y1;

	private Map<Object, List<Object>> _childLists;

	private RecordingScope _scope;

	private ViewContext _context;

	private DefaultViewChannel _input;

	private DefaultViewChannel _selected;

	private TableViewControl<?> _table;

	/** What the table reported to the context menu around it. */
	private ContextMenuTarget _menuTarget;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		TLModelImpl model = new TLModelImpl();
		model.addCoreModule();
		TLClass type = TLModelUtil.addClass(TLModelUtil.addModule(model, "test"), "Node");
		_a = new IdentifiedObject(type);
		_b = new IdentifiedObject(type);
		_c = new IdentifiedObject(type);
		_x = new IdentifiedObject(type);
		_x1 = new IdentifiedObject(type);
		_y = new IdentifiedObject(type);
		_y1 = new IdentifiedObject(type);

		_scope = new RecordingScope();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")) {
				@Override
				public ModelScope getModelScope() {
					return _scope;
				}

				@Override
				public ContextMenuTargetSink getContextMenuTargetSink() {
					return target -> _menuTarget = target;
				}
			});
		_childLists = new HashMap<>();
		children(ROOT, _a, _b, _c);
		children(_a, _x);
		children(_b, _x);
		children(_c, _y);
		children(_x, _x1);
		children(_y, _y1);
		_input = register(CHILD_LISTS);
		_input.set(_childLists);
		_selected = register(SELECTED);
		_table = createTable();
		_table.attach();
		assertEquals(List.of(_a, _x, _b, _x, _c, _y), rows());
	}

	@Override
	protected void tearDown() throws Exception {
		_table.detach();
		_table = null;
		_context = null;
		_scope = null;
		super.tearDown();
	}

	/** Expanding one row of an object leaves its other row closed. */
	public void testOwnExpansion() {
		expand(3);
		assertEquals(List.of(_a, _x, _b, _x, _x1, _c, _y), rows());

		expand(1);
		assertEquals(List.of(_a, _x, _x1, _b, _x, _x1, _c, _y), rows());
	}

	/** Each row has an id of its own, is selected on its own and is dragged with its own path. */
	public void testOwnSelectionAndPath() {
		assertFalse(_table.rowIdAt(1).equals(_table.rowIdAt(3)));

		select(3);
		assertEquals(List.of(3), selectedRows());
		assertSame(_x, _selected.get());
		assertEquals(List.of(new DraggedObject(List.of(_b, _x))), _table.dragSelection());
		assertEquals(List.of(new DraggedObject(List.of(_b, _x))), _table.dragObjects(List.of(_table.rowIdAt(3))));
		assertEquals(List.of(new DraggedObject(List.of(_a, _x))), _table.dragObjects(List.of(_table.rowIdAt(1))));

		select(1, 3);
		assertEquals(List.of(1, 3), selectedRows());
		assertSame("The object is on the channel once.", _x, _selected.get());
		assertEquals(List.of(new DraggedObject(List.of(_a, _x)), new DraggedObject(List.of(_b, _x))),
			_table.dragSelection());
	}

	/**
	 * An object on the channel selects one of its rows; where one is selected already, it stays the
	 * selected one when further objects join.
	 */
	public void testChannelValue() {
		_selected.set(_x);
		assertEquals(List.of(1), selectedRows());

		select(3);
		_selected.set(Set.of(_x, _c));
		assertEquals(List.of(3, 4), selectedRows());

		_selected.set(_c);
		assertEquals(List.of(4), selectedRows());
		_selected.set(_x);
		assertEquals(List.of(1), selectedRows());
	}

	/** Every row keeps its id, its expansion and its selection when the tree is built anew. */
	public void testSurvivesRebuild() {
		expand(3);
		select(3);
		List<String> ids = ids();

		rebuild();

		assertEquals(List.of(_a, _x, _b, _x, _x1, _c, _y), rows());
		assertEquals(ids, ids());
		assertEquals(List.of(3), selectedRows());
	}

	/** Every row keeps its id, its expansion and its selection when the rows are sorted. */
	public void testSurvivesSort() {
		expand(3);
		select(3);
		String id = _table.rowIdAt(3);

		for (boolean ascending : new boolean[] { false, true }) {
			_table.getView().sort(new SortSpec(List.of(new SortColumn(COLUMN, ascending))));
			_table.refreshData();

			int row = ids().indexOf(id);
			assertEquals(List.of(row), selectedRows());
			assertEquals(List.of(new DraggedObject(List.of(_b, _x))), _table.dragSelection());
			assertTrue(_table.getView().rows(row, row + 1).get(0).expanded());
		}
	}

	/** Every row keeps its id, its expansion and its selection when a filter comes and goes. */
	public void testSurvivesFilter() throws ConfigurationException {
		displayTexts();
		expand(3);
		select(3);
		List<String> ids = ids();

		_table.getView().search(new TextFilterState("x", false, TextMatchMode.CONTAINS, true));
		_table.refreshData();
		assertEquals("The rows of c do not match.", List.of("a", "x", "b", "x"), rows());
		assertEquals(ids.subList(0, 4), ids());
		assertEquals(List.of(3), selectedRows());

		_table.getView().search(null);
		_table.refreshData();
		assertEquals(List.of("a", "x", "b", "x", "x1", "c", "y"), rows());
		assertEquals("The rows displayed throughout keep their ids.", ids.subList(0, 4), ids().subList(0, 4));
		assertEquals(List.of(3), selectedRows());
	}

	/** A row is recorded by the objects on its path, which name the row of the same place in another session. */
	public void testRecordedByPath() throws ConfigurationException {
		displayTexts();
		ModelName first = _table.objectIdentities().keyOf(_table.rowIdAt(1));
		ModelName second = _table.objectIdentities().keyOf(_table.rowIdAt(3));

		assertNotNull(first);
		assertNotNull(second);

		// The replaying session displays further rows above.
		children(ROOT, "z", "a", "b", "c");
		_table.detach();
		_table = createTable();
		_table.attach();
		assertEquals(List.of("z", "a", "x", "b", "x", "c", "y"), rows());

		// In a thread of its own, since the one of the test has a display context without a request.
		List<String> replayed = CompletableFuture.supplyAsync(() -> new InteractionWithoutSession().runWithContext(
			() -> List.of(_table.objectIdentities().idOfKey(first), _table.objectIdentities().idOfKey(second))))
			.join();
		assertEquals(_table.rowIdAt(4), replayed.get(1));
		assertEquals("The first row of the object is recorded by the object alone.", _table.rowIdAt(2), replayed.get(0));
	}

	/**
	 * A context menu on the selected row acts on the selection, one on the other row of the object on
	 * the object alone.
	 */
	public void testContextMenu() {
		select(3, 4);

		requestMenu(3);
		assertEquals(new ContextMenuTarget(_x, Set.of(_x, _c)), _menuTarget);

		requestMenu(1);
		assertEquals(ContextMenuTarget.only(_x), _menuTarget);
		assertEquals(List.of(3, 4), selectedRows());
	}

	private void requestMenu(int row) {
		_table.executeCommand(TableViewControl.CMD_CONTEXT_MENU, Map.of(RowContextMenuArguments.ROW_ID, _table.rowIdAt(row)));
	}

	/** Displays texts in the structure described at the class, which can be searched and recorded. */
	private void displayTexts() throws ConfigurationException {
		_table.detach();
		_childLists = new HashMap<>();
		children(ROOT, "a", "b", "c");
		children("a", "x");
		children("b", "x");
		children("c", "y");
		children("x", "x1");
		_input.set(_childLists);
		_table = createTable();
		_table.attach();
		assertEquals(List.of("a", "x", "b", "x", "c", "y"), rows());
	}

	/** An object displayed once keeps the id, the expansion and the selection of its row on a move. */
	public void testSingleRowSurvivesMove() {
		expand(5);
		select(5);
		String id = _table.rowIdAt(5);

		children(_c);
		children(_a, _x, _y);
		rebuild();

		assertEquals(List.of(_a, _x, _y, _y1, _b, _x, _c), rows());
		assertEquals(id, _table.rowIdAt(2));
		assertEquals(List.of(2), selectedRows());
		assertSame(_y, _selected.get());
	}

	/** One of two rows of an object keeps its id, its expansion and its selection on a move. */
	public void testSecondRowSurvivesMove() {
		expand(3);
		select(3);
		String first = _table.rowIdAt(1);
		String second = _table.rowIdAt(3);

		children(_b);
		children(_c, _y, _x);
		rebuild();

		assertEquals(List.of(_a, _x, _b, _c, _y, _x, _x1), rows());
		assertEquals(first, _table.rowIdAt(1));
		assertEquals(second, _table.rowIdAt(5));
		assertEquals(List.of(5), selectedRows());
	}

	/** A change of a displayed object updates the child lists of all its rows, keeping the selection. */
	public void testUpdateReachesAllRows() {
		expand(3);
		expand(1);
		select(4);
		List<String> ids = ids();

		children(_x, _x1, _y1);
		_scope.reportUpdate(_x);

		assertEquals(List.of(_a, _x, _x1, _y1, _b, _x, _x1, _y1, _c, _y), rows());
		assertEquals(ids.get(4), _table.rowIdAt(5));
		assertEquals(List.of(5), selectedRows());
	}

	/** A deleted object loses all its rows, the row above the selected one becomes the selection. */
	public void testDeletionRemovesAllRows() {
		_selected.attach(_scope);
		select(3);

		_x.delete();
		children(_a);
		children(_b);
		_scope.reportDeletion(_x);

		assertEquals(List.of(_a, _b, _c, _y), rows());
		assertEquals(List.of(1), selectedRows());
		assertSame(_b, _selected.get());
		_selected.detach();
	}

	private void children(Object parent, Object... children) {
		_childLists.put(parent, List.of(children));
	}

	/** Builds the tree anew from the {@link #_childLists}. */
	private void rebuild() {
		_childLists = new HashMap<>(_childLists);
		// A map equal to the one on the channel would be no change.
		_childLists.put("version" + _childLists.size(), List.of());
		_input.set(_childLists);
	}

	private void expand(int row) {
		_table.executeCommand(TableViewControl.CMD_EXPAND,
			Map.of(ExpandArguments.ROW_ID, _table.rowIdAt(row), ExpandArguments.EXPANDED, Boolean.TRUE));
	}

	private void select(int... rows) {
		List<Object> keys = new ArrayList<>();
		for (int row : rows) {
			keys.add(_table.getView().rows(row, row + 1).get(0).key());
		}
		_table.selectRows(keys);
	}

	private List<Integer> selectedRows() {
		List<Integer> result = new ArrayList<>();
		List<? extends Row<?>> rows = _table.getView().rows(0, _table.getView().rowCount());
		for (int n = 0; n < rows.size(); n++) {
			if (_table.getSelectedKeys().contains(rows.get(n).key())) {
				result.add(n);
			}
		}
		assertEquals("Each selected key is the one of a displayed row.", _table.getSelectedKeys().size(),
			result.size());
		return result;
	}

	private List<Object> rows() {
		List<Object> result = new ArrayList<>();
		for (Row<?> row : _table.getView().rows(0, _table.getView().rowCount())) {
			result.add(row.data());
		}
		return result;
	}

	private List<String> ids() {
		List<String> result = new ArrayList<>();
		for (int n = 0; n < _table.getView().rowCount(); n++) {
			result.add(_table.rowIdAt(n));
		}
		return result;
	}

	private DefaultViewChannel register(String name) {
		DefaultViewChannel channel = new DefaultViewChannel(name);
		_context.registerChannel(name, channel);
		return channel;
	}

	private TableViewControl<?> createTable() throws ConfigurationException {
		ViewElement.Config view = ViewLoader.parseConfig(
			List.of(CharacterContents.newContent(VIEW, "places.view.xml")));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestTreeTablePlaces.class);
		TreeTableElement element =
			(TreeTableElement) instantiation.getInstance((TreeTableElement.Config) view.getContent());
		instantiation.checkErrors();
		return (TableViewControl<?>) element.createControl(_context);
	}

	/**
	 * The suite of tests.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestTreeTablePlaces.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE, ModelResolver.Module.INSTANCE, POITypeProvider.Module.INSTANCE));
	}

}
