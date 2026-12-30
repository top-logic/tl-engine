/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.json.JSON;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.dnd.DropArguments;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropZone;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.element.TreeElement;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of the tab "Paths" of the view <code>demo/dnd-demo.view.xml</code>: a part used at several
 * places is dropped with the place it was dragged from, which decides whether the drop is accepted.
 */
@SuppressWarnings("javadoc")
public class TestDragDropPaths extends AbstractSearchExpressionTest {

	private static final String VIEW = "demo/dnd-demo/paths.view.xml";

	private static final String MIXER = "Mixer";

	private static final String DRIVE_UNIT = "Drive unit";

	private static final String MOTOR = "Motor";

	private static final String STIRRING_HEAD = "Stirring head";

	private static final String BEARING = "Bearing";

	private static final String PUMP = "Pump";

	/** Part of the reason refusing a part inside the sealed {@link #DRIVE_UNIT}. */
	private static final String SEALED = "Nothing inside \"" + DRIVE_UNIT + "\"";

	/** Part of the reason refusing a place ordered already. */
	private static final String ORDERED = "\"" + MOTOR + "\" at this place is ordered already";

	private ReactTreeControl _tree;

	private TableViewControl<?> _treeTable;

	private TableViewControl<?> _replacements;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		clear();
		change("file -> $file.instanceImport()",
			FileManager.getInstance().getData("/WEB-INF/data/Z19-dnd-paths-demo.objects.xml"));

		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		for (String channel : List.of("treeSelection", "treeTableSelection", "replacement")) {
			context.registerChannel(channel, new DefaultViewChannel(channel));
		}
		ConfigurationItem view = ViewLoader.loadConfig(ViewLoader.fullPath(VIEW));
		_tree = (ReactTreeControl) control(context, view, TreeElement.Config.class);
		_treeTable = (TableViewControl<?>) control(context, view, TreeTableElement.Config.class);
		_replacements = (TableViewControl<?>) control(context, view, TableElement.Config.class);
	}

	@Override
	protected void tearDown() throws Exception {
		for (ReactControl control : new ReactControl[] { _tree, _treeTable, _replacements }) {
			if (control != null) {
				control.cleanupTree();
			}
		}
		clear();
		super.tearDown();
	}

	private void clear() throws Exception {
		change("x -> { all(`demo.dnd:Replacement`).delete(); all(`demo.dnd:Part`).delete(); }", null);
	}

	public void testView() throws Exception {
		assertNotNull(ViewLoader.loadView(ViewLoader.fullPath("demo/dnd-demo.view.xml")));
	}

	/** The bearing has two places in the opened tree, each of which is replaced on its own. */
	public void testPlacesOfAnObject() throws Exception {
		List<String> labels = names(_tree, ReactTreeControl.NODES);
		assertEquals(
			List.of(MIXER, DRIVE_UNIT, MOTOR, "Gearbox", STIRRING_HEAD, "Blade", BEARING, PUMP, MOTOR, "Rotor",
				BEARING, "Housing"),
			labels);
		assertEquals("The tree table shows the same places.", labels, names(_treeTable, "rows"));

		drop(_tree, treeNode(6));
		drop(_tree, treeNode(10));
		assertEquals(List.of("Mixer › Stirring head › Bearing", "Pump › Motor › Bearing"), locations());
	}

	/** The motor is refused inside the sealed drive unit only, which is itself replaced as a whole. */
	public void testRefusedByPath() throws Exception {
		assertRefused(_tree, treeNode(2), SEALED);
		drop(_tree, treeNode(8));
		drop(_treeTable, row(1));
		assertEquals(List.of("Mixer › Drive unit", "Pump › Motor"), locations());

		assertRefused(_treeTable, row(8), ORDERED);
		assertRefused(_treeTable, row(2), SEALED);
	}

	/** Two rows of the same part dragged together give one replacement for each of them. */
	public void testSeveralRowsOfAnObject() throws Exception {
		drop(_treeTable, row(6), row(10));
		assertEquals(List.of("Mixer › Stirring head › Bearing", "Pump › Motor › Bearing"), locations());
	}

	private String treeNode(int index) throws Exception {
		return id(_tree, ReactTreeControl.NODES, ReactTreeControl.NODE_ID, index);
	}

	private String row(int index) throws Exception {
		return id(_treeTable, "rows", "id", index);
	}

	private static String id(ReactControl control, String items, String id, int index) throws Exception {
		return (String) ((Map<?, ?>) ((List<?>) state(control).get(items)).get(index)).get(id);
	}

	private void drop(ReactControl source, String... keys) {
		_replacements.executeClientCommand(DropSupport.CMD_DROP, arguments(source, keys));
	}

	private void assertRefused(ReactControl source, String key, String reasonPart) throws Exception {
		List<?> before = locations();
		TopLogicException refusal = CommandFailures.failure(() -> drop(source, key));
		String reason = Resources.getInstance(Locale.ENGLISH).getString(refusal.getDetails());
		assertTrue(reason, reason.contains(reasonPart));
		assertEquals(before, locations());
	}

	private static Map<String, Object> arguments(ReactControl source, String... keys) {
		Map<String, Object> result = new HashMap<>();
		result.put(DropArguments.SOURCE, source.getID());
		result.put(DropArguments.KEYS, List.of(keys));
		result.put(DropArguments.SELECTION, Boolean.FALSE);
		result.put(DropArguments.ZONE, DropZone.NONE.wireName());
		return result;
	}

	/** The derived places of the replacements, sorted. */
	private List<?> locations() throws Exception {
		return new ArrayList<>((Collection<?>) execute(search(
			"x -> all(`demo.dnd:Replacement`).map(r -> $r.get(`demo.dnd:Replacement#location`)).sort()"),
			(Object) null));
	}

	/** The names of the displayed parts, resolved through the ids the client drags them by. */
	private List<String> names(ReactControl source, String items) throws Exception {
		List<String> result = new ArrayList<>();
		String idKey = source == _tree ? ReactTreeControl.NODE_ID : "id";
		for (int n = 0, size = ((List<?>) state(source).get(items)).size(); n < size; n++) {
			String id = id(source, items, idKey, n);
			TLObject part = (TLObject) (source == _tree ? _tree.dragObjects(List.of(id))
				: _treeTable.dragObjects(List.of(id))).get(0).object();
			result.add((String) part.tValueByName("name"));
		}
		return result;
	}

	private static Map<?, ?> state(ReactControl control) throws Exception {
		return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
	}

	private static ReactControl control(ViewContext context, ConfigurationItem view, Class<?> type) throws Exception {
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestDragDropPaths.class);
		UIElement element =
			(UIElement) instantiation.getInstance((PolymorphicConfiguration<?>) find(view, type));
		instantiation.checkErrors();
		ReactControl result = (ReactControl) element.createControl(context);
		result.attach();
		return result;
	}

	private static ConfigurationItem find(ConfigurationItem item, Class<?> type) {
		if (type.isInstance(item)) {
			return item;
		}
		for (PropertyDescriptor property : item.descriptor().getProperties()) {
			if (property.isDerived() || property.hasContainerAnnotation()) {
				continue;
			}
			Object value = item.value(property);
			for (Object entry : value instanceof Collection<?> entries ? entries : List.of(value == null ? "" : value)) {
				ConfigurationItem result = entry instanceof ConfigurationItem child ? find(child, type) : null;
				if (result != null) {
					return result;
				}
			}
		}
		return null;
	}

	private void change(String script, Object argument) throws Exception {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			execute(search(script), argument);
			tx.commit();
		}
	}

	public static Test suite() {
		return suite(TestDragDropPaths.class, ColumnProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE);
	}

}
