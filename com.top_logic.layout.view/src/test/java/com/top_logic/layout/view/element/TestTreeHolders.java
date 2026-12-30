/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.dnd.DragSourceControl;
import com.top_logic.layout.react.control.table.ExpandArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.control.tree.ExpandNodeArguments;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests a <code>&lt;tree&gt;</code> and a <code>&lt;tree-table&gt;</code> whose function
 * {@link TreeStructureConfig#getParents()} yields all objects holding an object.
 *
 * <p>
 * The parts know the parts they are used in, and the children of a part are found by the backwards
 * reference. So only the change of a child tells that a child list changed. Displayed are the parts
 * {@link #_a} with the child {@link #_a1}, which is closed and holds {@link #_a2}, and {@link #_b}
 * with the child {@link #_b1}. The part {@link #_loop} is used in itself only and therefore
 * nowhere in the tree.
 * </p>
 */
public class TestTreeHolders extends AbstractModelAccessTest {

	private static final String PART = "TestViewTreeHolders" + TLModelUtil.QUALIFIED_NAME_SEPARATOR + "Part";

	private static final String USED_IN = "usedIn";

	private static final String SELECTED = "selected";

	private static final String KIND = "part";

	/** The part of the element that the tree and the tree table have in common. */
	private static final String VIEW = """
		<view>
			<%s observed-types="PART" selection="selected" root="`PART`">
				<children><![CDATA[
					if($node == `PART`, all(`PART`).filter(p -> $p.get(`PART#usedIn`).isEmpty()), $node.get(`PART#parts`))
						.sort(a -> b -> compare($a.get(`PART#name`), $b.get(`PART#name`)))
				]]></children>
				<parents><![CDATA[
					if($node == `PART`, null, if($node.get(`PART#usedIn`).isEmpty(), `PART`, $node.get(`PART#usedIn`)))
				]]></parents>
				<drag kind="KIND"/>
				%s
			</%s>
		</view>
		""".replace("PART", PART).replace("KIND", KIND);

	private static final String TREE = VIEW.formatted("tree", "", "tree");

	private static final String TREE_TABLE = VIEW.formatted("tree-table",
		"<columns><column attribute=\"name\"/></columns>", "tree-table").replace(" root=", " types=\"" + PART + "\" root=");

	private GlobalModelEventForwarder _scope;

	private ViewContext _context;

	private DefaultViewChannel _selected;

	private ReactControl _control;

	private TLObject _a;

	private TLObject _a1;

	private TLObject _a2;

	private TLObject _b;

	private TLObject _b1;

	private TLObject _loop;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_a = part("a");
		_a1 = part("a1", _a);
		_a2 = part("a2", _a1);
		_b = part("b");
		_b1 = part("b1", _b);
		_loop = part("loop");
		use(_loop, _loop);
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	@Override
	protected void tearDown() throws Exception {
		hide();
		super.tearDown();
	}

	/** A created object appears below each of the displayed objects holding it. */
	public void testCreated() throws Exception {
		for (String view : List.of(TREE, TREE_TABLE)) {
			show(view);
			TLObject x = part("x", _a, _b);
			_scope.synthesizeModelEvents();
			assertPlaces("a", "a/a1", "a/x", "b", "b/b1", "b/x");
			remove(x);
		}
	}

	/** A changed object appears below each holder it has now, and vanishes below the others. */
	public void testChanged() throws Exception {
		for (String view : List.of(TREE, TREE_TABLE)) {
			show(view);
			use(_a1, _a, _b);
			_scope.synthesizeModelEvents();
			assertPlaces("a", "a/a1", "b", "b/a1", "b/b1");

			use(_a1, _b);
			_scope.synthesizeModelEvents();
			assertPlaces("a", "b", "b/a1", "b/b1");

			use(_a1, _a);
			_scope.synthesizeModelEvents();
			assertPlaces("a", "a/a1", "b", "b/b1");
		}
	}

	/** An object that had no node appears below each holder when it is changed. */
	public void testUndisplayedChanged() throws Exception {
		for (String view : List.of(TREE, TREE_TABLE)) {
			TLObject x = part("x", _loop);
			show(view);
			assertPlaces("a", "a/a1", "b", "b/b1");
			use(x, _a, _b);
			_scope.synthesizeModelEvents();
			assertPlaces("a", "a/a1", "a/x", "b", "b/b1", "b/x");
			remove(x);
		}
	}

	/** A holder without a node in the tree does not keep the object from appearing below the others. */
	public void testHolderNotInTree() throws Exception {
		for (String view : List.of(TREE, TREE_TABLE)) {
			show(view);
			TLObject x = part("x", _loop, _b);
			_scope.synthesizeModelEvents();
			assertPlaces("a", "a/a1", "b", "b/b1", "b/x");

			_selected.set(x);
			assertEquals(List.of("b/x"), selectedPlaces());
			remove(x);
		}
	}

	/** Below a closed node, the object appears when that node is opened; the other place is displayed at once. */
	public void testHolderBelowClosedNode() throws Exception {
		for (String view : List.of(TREE, TREE_TABLE)) {
			show(view);
			TLObject x = part("x", _a1, _a2, _b);
			_scope.synthesizeModelEvents();
			assertPlaces("a", "a/a1", "b", "b/b1", "b/x");

			expand("a/a1");
			assertPlaces("a", "a/a1", "a/a1/a2", "a/a1/x", "b", "b/b1", "b/x");
			expand("a/a1/a2");
			assertPlaces("a", "a/a1", "a/a1/a2", "a/a1/a2/x", "a/a1/x", "b", "b/b1", "b/x");
			remove(x);
		}
	}

	/** An object written to the selection channel is revealed below its first holder in the tree. */
	public void testSelection() throws Exception {
		for (String view : List.of(TREE, TREE_TABLE)) {
			TLObject x = part("x", _loop, _a1, _b);
			show(view);
			_selected.set(x);
			assertPlaces("a", "a/a1", "a/a1/a2", "a/a1/x", "b", "b/b1", "b/x");
			assertEquals(List.of("a/a1/x"), selectedPlaces());
			remove(x);
		}
	}

	/** An object whose holders lead nowhere but to themselves is not in the tree. */
	public void testCycle() throws Exception {
		for (String view : List.of(TREE, TREE_TABLE)) {
			show(view);
			TLObject x = part("x", _loop);
			TLObject y = part("y", x, _loop);
			use(x, y, _loop);
			_scope.synthesizeModelEvents();
			assertPlaces("a", "a/a1", "b", "b/b1");
			_selected.set(_b);
			_selected.set(y);
			assertEquals("The tree keeps its selection.", List.of("b"), selectedPlaces());
			assertEquals(y, _selected.get());
			hide();
			delete(y);
			delete(x);
		}
	}

	private TLObject part(String name, TLObject... usedIn) {
		TLObject result = newObject(PART, name);
		if (usedIn.length > 0) {
			use(result, usedIn);
		}
		return result;
	}

	private void use(TLObject part, TLObject... usedIn) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			part.tUpdateByName(USED_IN, List.of(usedIn));
			tx.commit();
		}
	}

	private void remove(TLObject part) {
		hide();
		delete(part);
	}

	/** Displays the given view in a window of its own. */
	private void show(String view) throws Exception {
		hide();
		_scope = GlobalModelEventForwarder.createForWindow();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")) {
				@Override
				public ModelScope getModelScope() {
					return _scope;
				}
			});
		_selected = new DefaultViewChannel(SELECTED);
		_context.registerChannel(SELECTED, _selected);

		ViewElement.Config config =
			ViewLoader.parseConfig(List.of(CharacterContents.newContent(view, "tree-holders.view.xml")));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestTreeHolders.class);
		UIElement element = instantiation.getInstance(config.getContent());
		instantiation.checkErrors();
		_control = (ReactControl) element.createControl(_context);
		_control.attach();
	}

	private void hide() {
		if (_control != null) {
			_control.detach();
			_control.cleanupTree();
			_control = null;
		}
	}

	private void expand(String place) throws Exception {
		String id = ids().get(places().indexOf(place));
		if (_control instanceof ReactTreeControl) {
			_control.executeClientCommand(ReactTreeControl.EXPAND_COMMAND, Map.of(ExpandNodeArguments.NODE_ID, id));
		} else {
			_control.executeClientCommand(TableViewControl.CMD_EXPAND,
				Map.of(ExpandArguments.ROW_ID, id, ExpandArguments.EXPANDED, Boolean.TRUE));
		}
	}

	private void assertPlaces(String... expected) throws Exception {
		assertEquals(_control.getClass().getSimpleName(), List.of(expected), places());
	}

	/** The displayed places in their order, each as the names of the parts on its path. */
	private List<String> places() throws Exception {
		return ((DragSourceControl) _control).dragObjects(ids()).stream().map(dragged -> place(dragged.path()))
			.toList();
	}

	private List<String> selectedPlaces() {
		return ((DragSourceControl) _control).dragSelection().stream().map(dragged -> place(dragged.path())).toList();
	}

	private static String place(List<?> path) {
		return path.stream().map(part -> (String) ((TLObject) part).tValueByName(NAME))
			.collect(Collectors.joining("/"));
	}

	/** The client-side ids of the displayed nodes. */
	private List<String> ids() throws Exception {
		List<String> result = new ArrayList<>();
		if (_control instanceof TableViewControl<?> table) {
			for (int n = 0; n < table.getView().rowCount(); n++) {
				result.add(table.rowIdAt(n));
			}
		} else {
			Map<?, ?> state = (Map<?, ?>) JSON.fromString(_control.stateAsJSON());
			for (Object node : (List<?>) state.get(ReactTreeControl.NODES)) {
				result.add((String) ((Map<?, ?>) node).get(ReactTreeControl.NODE_ID));
			}
		}
		return result;
	}

	/** The test suite. */
	public static Test suite() {
		return suiteWith(TestTreeHolders.class, ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ColumnProviderService.Module.INSTANCE,
			FieldControlService.Module.INSTANCE);
	}

}
