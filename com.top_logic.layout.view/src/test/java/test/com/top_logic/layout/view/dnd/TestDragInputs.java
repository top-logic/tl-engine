/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.dnd;

import java.util.Collections;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.dnd.DragSourceControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.dnd.DragConfig;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.element.TreeElement;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.list.DataGridElement;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.model.ModelService;

/**
 * Tests the {@link DragConfig#getInputs() inputs} of the {@code <drag>} of a {@code <tree>}, a
 * {@code <table>}, a {@code <tree-table>} and a {@code <data-grid>}: the rules for a single item see
 * them, a new value updates the displayed items, and names used twice are configuration errors.
 */
public class TestDragInputs extends BasicTestCase {

	/** Name of the channel that is the first input of the tested drags. */
	private static final String FIRST = "first";

	/** Name of the channel that is the second input of the tested drags. */
	private static final String SECOND = "second";

	/** The first displayed object. */
	private static final String A = "a";

	/** The second displayed object. */
	private static final String B = "b";

	private static final String COLUMNS = "<columns><computed-column name='value' type='tl.core:String'>"
		+ "<value>$row</value></computed-column></columns>";

	private ViewContext _context;

	private ViewChannel _second;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_second = new DefaultViewChannel(SECOND);
		_context.registerChannel(FIRST, new DefaultViewChannel(FIRST));
		_context.registerChannel(SECOND, _second);
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		_second = null;
		super.tearDown();
	}

	/** The nodes of a tree. */
	public void testTree() throws Exception {
		assertInputs("tree", TreeElement.Config.class, "node", "node-executability");
	}

	/** The rows of a table. */
	public void testTable() throws Exception {
		assertInputs("table", TableElement.Config.class, "row", "row-executability");
	}

	/** The rows of a tree table. */
	public void testTreeTable() throws Exception {
		assertInputs("tree-table", TreeTableElement.Config.class, "row", "row-executability");
	}

	/** The cards of a data grid. */
	public void testDataGrid() throws Exception {
		assertInputs("data-grid", DataGridElement.Config.class, "element", "card-executability");
	}

	private void assertInputs(String tag, Class<? extends UIElement.Config> type, String item, String property)
			throws Exception {
		String rules = "<" + property + "><disabled-if expr='$" + item + " == $locked'/></" + property + ">";

		ReactControl control = display(tag, type,
			"<drag inputs='" + FIRST + ", " + SECOND + " as locked'>" + rules + "</drag>");
		DragSourceControl source = (DragSourceControl) control;
		assertTrue(source.isDraggable(A));
		assertTrue(source.isDraggable(B));
		String unlocked = control.stateAsJSON();

		_second.set(A);
		assertFalse("The rules see the second input.", source.isDraggable(A));
		assertTrue(source.isDraggable(B));
		assertFalse("The displayed items are updated.", unlocked.equals(control.stateAsJSON()));

		_second.set(null);
		assertEquals("The displayed items are updated.", unlocked, control.stateAsJSON());

		control.cleanupTree();
		_second.set(A);
		assertEquals("A disposed control follows its rules no more.", unlocked, control.stateAsJSON());
		_second.set(null);

		assertError(tag, type, "<drag inputs='" + FIRST + ", " + SECOND + " as " + FIRST + "'/>", FIRST);
		assertError(tag, type, "<drag inputs='" + FIRST + " as " + item + "'><" + property
			+ "><null-input-disabled/></" + property + "></drag>", item);
		assertEquals("Without rules for an item, its name is free.", List.of(),
			errors(tag, type, "<drag inputs='" + FIRST + " as " + item + "'/>"));
	}

	private static void assertError(String tag, Class<? extends UIElement.Config> type, String drag, String name)
			throws ConfigurationException {
		List<String> errors = errors(tag, type, drag);
		assertEquals(errors.toString(), 1, errors.size());
		assertTrue(errors.toString(), errors.get(0).contains("<drag>") && errors.get(0).contains("'" + name + "'"));
	}

	private static List<String> errors(String tag, Class<? extends UIElement.Config> type, String drag)
			throws ConfigurationException {
		BufferingProtocol log = new BufferingProtocol();
		new DefaultInstantiationContext(log).getInstance(read(tag, type, drag));
		return log.getErrors();
	}

	private ReactControl display(String tag, Class<? extends UIElement.Config> type, String drag)
			throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestDragInputs.class);
		UIElement element = context.getInstance(read(tag, type, drag));
		context.checkErrors();
		ReactControl control = (ReactControl) element.createControl(_context);
		control.attach();
		return control;
	}

	/** The element of the given type displaying {@link #A} and {@link #B} with the given drag. */
	private static UIElement.Config read(String tag, Class<? extends UIElement.Config> type, String drag)
			throws ConfigurationException {
		String tree = " root=\"'root'\" children=\"if($node == 'root', ['a', 'b'], [])\">";
		String content = switch (tag) {
			case "tree" -> tree + drag;
			case "tree-table" -> tree + drag + COLUMNS;
			case "table" -> " rows=\"['a', 'b']\">" + drag + COLUMNS;
			default -> " columns=\"['a', 'b']\" items=\"['a', 'b']\" column=\"$element\">"
				+ "<card><text input='element'/></card>" + drag;
		};
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestDragInputs.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(tag, TypedConfiguration.getConfigurationDescriptor(type)));
		reader.setSource(CharacterContents.newContent("<" + tag + content + "</" + tag + ">"));
		UIElement.Config result = (UIElement.Config) reader.read();
		context.checkErrors();
		return result;
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The items and rules are TL-Script expressions, the tables need the services building
	 *           their columns.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestDragInputs.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE));
	}

}
