/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.admin.system.EnvironmentEntry;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.RowKeyConfig;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.Row;
import com.top_logic.util.model.ModelService;

/**
 * Tests that a {@link TableElement table} with a {@link RowKeyConfig#getRowKey() row key} keeps its
 * selection when its rows are computed anew, which happens each time it is displayed again.
 */
public class TestRowKey extends BasicTestCase {

	/** Name of the channel whose value every row holds, so that a new value makes new rows. */
	private static final String VERSION = "version";

	/** Name of the selection channel. */
	private static final String SELECTED = "selected";

	private static final String ROW_KEY = "row-key=\"$row['id']\"";

	private static final String SELECTION = "selection=\"" + SELECTED + "\"";

	private static final String ENVIRONMENT_VIEW = "admin/system/environment.view.xml";

	private ViewContext _context;

	private ViewChannel _version;

	private ViewChannel _selected;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_version = register(VERSION);
		_selected = register(SELECTED);
		_version.set("1");
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		_version = null;
		_selected = null;

		super.tearDown();
	}

	private ViewChannel register(String name) {
		ViewChannel channel = new DefaultViewChannel(name);
		_context.registerChannel(name, channel);
		return channel;
	}

	/**
	 * Tests a table without selection channel, whose selection only the table itself knows.
	 */
	public void testWithoutSelectionChannel() throws Exception {
		TableViewControl<?> table = table(ROW_KEY);
		table.attach();
		table.selectRows(List.of(row("b", "1")));

		_version.set("2");
		assertEquals("The displayed table follows its rows.", Set.of(row("b", "2")), table.getSelectedKeys());

		table.detach();
		_version.set("3");
		table.attach();
		assertEquals("The table displayed again shows the same row selected.", Set.of(row("b", "3")),
			table.getSelectedKeys());
	}

	/**
	 * Tests that every selected row is followed, and one whose key no row has leaves the selection.
	 */
	public void testSeveralWithoutSelectionChannel() throws Exception {
		TableViewControl<?> table = table(ROW_KEY + " selection-mode=\"multi\"");
		table.attach();
		table.selectRows(List.of(row("a", "1"), row("b", "1"), row("only-1", "1")));

		_version.set("2");

		assertEquals(Set.of(row("a", "2"), row("b", "2")), table.getSelectedKeys());
	}

	/**
	 * Tests that the selection channel receives the row computed anew when the table is displayed
	 * again.
	 */
	public void testSelectionChannel() throws Exception {
		TableViewControl<?> table = table(ROW_KEY + " " + SELECTION);
		table.attach();
		_selected.set(row("b", "1"));

		table.detach();
		_version.set("2");
		table.attach();

		assertEquals(row("b", "2"), _selected.get());
		assertEquals(Set.of(row("b", "2")), table.getSelectedKeys());
	}

	/**
	 * Tests that without a key, a row computed anew is another row.
	 */
	public void testWithoutKey() throws Exception {
		TableViewControl<?> table = table("");
		table.attach();
		table.selectRows(List.of(row("b", "1")));

		_version.set("2");

		assertEquals(Set.of(), table.getSelectedKeys());
	}

	/**
	 * Tests that the view of the configuration and environment keeps the selected entry when it is
	 * left and displayed again, and that its commands act on the entry read then.
	 */
	public void testEnvironmentView() throws Exception {
		ViewElement view = ViewLoader.loadView(ViewLoader.fullPath(ENVIRONMENT_VIEW));
		ReactControl control = (ReactControl) view.createControl(_context);
		control.attach();
		TableViewControl<?> table = findTable(control);
		EnvironmentEntry selected = (EnvironmentEntry) table.getView().allRows().get(0).data();
		table.selectRows(List.of(selected));

		control.detach();
		control.attach();

		assertEquals("The entry is still selected.", 1, table.getSelectedKeys().size());
		EnvironmentEntry current = (EnvironmentEntry) table.getSelectedKeys().iterator().next();
		assertEquals(selected.getSection(), current.getSection());
		assertEquals(selected.getName(), current.getName());
		assertNotSame("The selection is the entry read when the view was displayed again.", selected, current);
		assertTrue(table.getView().allRows().stream().map(Row::data).anyMatch(row -> row == current));
	}

	private static TableViewControl<?> findTable(ReactControl control) {
		if (control instanceof TableViewControl<?> table) {
			return table;
		}
		for (ReactControl child : control.visibleChildren()) {
			TableViewControl<?> result = findTable(child);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/** A row as the table computes it for the given value of the {@link #VERSION} channel. */
	private static Map<String, Object> row(String id, String version) {
		return Map.of("id", id, "version", version);
	}

	private TableViewControl<?> table(String attributes) throws Exception {
		String view = """
			<view>
				<table inputs="%s" %s>
					<rows>["a", "b", "only-" + $version].map(id -> {"id": $id, "version": $version})</rows>
					<columns>
						<computed-column name="id" type="tl.core:String">
							<value>$row["id"]</value>
						</computed-column>
					</columns>
				</table>
			</view>
			""".formatted(VERSION, attributes);
		ViewElement.Config config =
			ViewLoader.parseConfig(List.of(CharacterContents.newContent(view, "inline-row-key.view.xml")));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestRowKey.class);
		TableElement element = (TableElement) instantiation.getInstance(config.getContent());
		instantiation.checkErrors();
		return (TableViewControl<?>) element.createControl(_context);
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The rows, the columns and the row key are TL-Script expressions, whose compilation
	 *           and evaluation need the application model and the
	 *           {@link com.top_logic.knowledge.service.KnowledgeBase} they are executed against.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestRowKey.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE, ThemeFactory.Module.INSTANCE));
	}

}
