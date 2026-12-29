/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import jakarta.servlet.http.Part;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.react.control.TextPart;
import test.com.top_logic.layout.view.command.ArgumentsProbe;
import test.com.top_logic.layout.view.dnd.FileDrops;

import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener.MenuRenderer;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.control.table.RowContextMenuArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.layout.react.control.upload.FileRequest;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.I18NConstants;
import com.top_logic.layout.view.command.MenuRegionControl;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.layout.view.element.ContextMenuElement;
import com.top_logic.layout.view.model.TableSelectionBinding;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.table.Column;
import com.top_logic.table.Selection;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.SortSpec;
import com.top_logic.table.TableViewState;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;
import com.top_logic.tool.execution.ExecutableState;

/**
 * Tests that a {@link ContextMenuElement} tells its commands what it was opened on, through its
 * {@link ContextMenuElement.Config#getTargetChannel() target} and
 * {@link ContextMenuElement.Config#getClickedChannel() clicked} channel.
 *
 * <p>
 * The menu surrounds a table. A gesture arrives as the client sends it: the table names the row
 * first, the menu is asked to open afterwards.
 * </p>
 */
public class TestContextMenuTarget extends TestCase {

	/** The selection channel of the tables, declared by the view. */
	private static final String SELECTION = "selection";

	private static final String TARGETS = "targets";

	private static final String CLICKED = "clicked";

	private static final String R1 = "r1";

	private static final String R2 = "r2";

	private static final String R3 = "r3";

	/** Both channels, as attributes of the menu. */
	private static final String BOTH = "target-channel='" + TARGETS + "' clicked-channel='" + CLICKED + "'";

	/** Every {@link TableProbe} built, in build order. */
	private static final List<TableProbe.Built> BUILT = new ArrayList<>();

	/** The objects {@link LockedRule} refuses. */
	private static final Set<Object> LOCKED = new HashSet<>();

	private DefaultViewChannel _selection;

	private Renderer _renderer;

	private MenuRegionControl _region;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		BUILT.clear();
		LOCKED.clear();
		ArgumentsProbe.reset();
		_selection = new DefaultViewChannel(SELECTION);
		_renderer = new Renderer();
	}

	/** A row outside the selection is the target alone, and the selection stays. */
	public void testUnselectedRow() throws Exception {
		show(menu(BOTH, probe(true)));
		_selection.set(Set.of(R1, R2));

		rightClick(R3);

		assertEquals(R3, targets());
		assertEquals(R3, clicked());
		assertEquals("Opening a menu selects nothing.", Set.of(R1, R2), _selection.get());
		assertEquals(Set.of(R1, R2), table().getSelectedKeys());
		assertTrue(_renderer._open);
	}

	/** A row of a multiple selection stands for the whole selection, and stays the clicked one. */
	public void testRowOfMultipleSelection() throws Exception {
		show(menu(BOTH, probe(true)));
		_selection.set(Set.of(R1, R2));

		rightClick(R2);

		assertEquals(Set.of(R1, R2), targets());
		assertEquals(R2, clicked());
	}

	/** The single selected row is the target as itself, not as a set. */
	public void testSingleSelectedRow() throws Exception {
		show(menu(BOTH, probe(true)));
		_selection.set(R1);

		rightClick(R1);

		assertEquals(R1, targets());
		assertEquals(R1, clicked());
	}

	/** A menu opened on no row has no target, whatever it was opened on before. */
	public void testEmptyAreaAfterRow() throws Exception {
		show(menu(BOTH, probe(true)));
		_selection.set(R1);
		rightClick(R1);

		openMenu();

		assertNull(targets());
		assertNull(clicked());
		assertEquals(R1, _selection.get());
	}

	/** An id of no displayed row names nothing. */
	public void testUnknownRow() throws Exception {
		show(menu(BOTH, probe(true)));

		report(table(), "unknown");
		openMenu();

		assertNull(targets());
	}

	/** Without a selection channel, the clicked row is the target. */
	public void testTableWithoutSelectionChannel() throws Exception {
		show(menu(BOTH, probe(false)));
		table().selectRows(List.of(R1, R2));

		rightClick(R1);

		assertEquals(R1, targets());
		assertEquals(R1, clicked());
	}

	/**
	 * A menu opened twice on the same row offers its commands for the state the row has the second
	 * time, although the channel holds the same object.
	 */
	public void testReopenedOnChangedRow() throws Exception {
		show(menu(BOTH, probe(true)));

		rightClick(R1);
		assertFalse(_renderer._items.get(0).disabled());

		LOCKED.add(R1);
		rightClick(R1);
		assertTrue("The command decides anew for the changed row.", _renderer._items.get(0).disabled());

		LOCKED.clear();
		rightClick(R1);
		assertFalse(_renderer._items.get(0).disabled());
	}

	/** Each of the two channels can stand alone. */
	public void testSingleChannel() throws Exception {
		show(menu("target-channel='" + TARGETS + "'", probe(true)));

		rightClick(R1);

		assertEquals(R1, targets());
		assertFalse("A channel without a name does not exist.", BUILT.get(0).context().hasChannel(CLICKED));
	}

	/** The channels of a menu are unknown outside of it. */
	public void testChannelsAreLocal() throws Exception {
		ViewContext outer = show(menu(BOTH, probe(true)));

		assertFalse(outer.hasChannel(TARGETS));
		assertFalse(outer.hasChannel(CLICKED));
	}

	/** Without channels, the content is told not to report. */
	public void testMenuWithoutChannels() throws Exception {
		show(menu("", probe(true)));

		assertNull(BUILT.get(0).context().getContextMenuTargetSink());
		assertEquals(ExecutableState.NOT_EXEC_HIDDEN,
			table().scriptingCommandState(TableViewControl.CMD_CONTEXT_MENU));
	}

	/** Content outside every menu has nobody to report to. */
	public void testNoMenu() throws Exception {
		show(probe(true));

		assertNull(BUILT.get(0).context().getContextMenuTargetSink());
		rightClickRowOnly(R1);
		assertFalse(_renderer._open);
	}

	/** A nested menu gets the report, the one around it does not. */
	public void testNestedMenus() throws Exception {
		show(menu("target-channel='outer'", probe(true) + menu("target-channel='inner'", probe(true))));

		report(BUILT.get(1)._table, BUILT.get(1)._table.rowIdAt(0));
		openMenu();

		assertNull("The outer menu was opened on no element of its own.", channel(1, "outer").get());
	}

	/** A menu without channels keeps the reports of its content from the menu around it. */
	public void testMenuWithoutChannelsShieldsOuterMenu() throws Exception {
		show(menu(BOTH, menu("", probe(true))));

		assertNull(BUILT.get(0).context().getContextMenuTargetSink());
	}

	/** Content displayed in a window of its own has no enclosing menu. */
	public void testWindowLeavesMenu() throws Exception {
		show(menu(BOTH, probe(true)));

		ViewContext inside = BUILT.get(0).context();
		assertNotNull(inside.getContextMenuTargetSink());
		assertNotNull("A context around that of the content passes it on.",
			new DefaultViewContext(inside).getContextMenuTargetSink());
		assertNull(inside.inWindow(new PageContext()).getContextMenuTargetSink());
	}

	/** A menu takes no target from outside: naming a channel it should read one from is refused. */
	public void testInputRefused() throws Exception {
		assertRefused("<context-menu input='" + SELECTION + "'>" + probe(true) + "</context-menu>");
		assertRefused("<menu input='" + SELECTION + "'><text/></menu>");
	}

	private void assertRefused(String elementXml) {
		try {
			show(elementXml);
		} catch (ConfigurationException ex) {
			assertContains("input", ex.getMessage());
			return;
		}
		fail("Must be refused: " + elementXml);
	}

	private static void assertContains(String expected, String message) {
		assertTrue("Expected '" + expected + "' in: " + message, message.contains(expected));
	}

	/** One name cannot serve both channels. */
	public void testSameNameRefused() throws Exception {
		try {
			show(menu("target-channel='x' clicked-channel='x'", probe(true)));
		} catch (AbortExecutionException ex) {
			return;
		}
		fail("Two channels of the same name must be refused.");
	}

	/** The files chosen for an entry are uploaded for the target the menu was opened on. */
	public void testUploadForTheTarget() throws Exception {
		show(uploadMenu());
		rightClick(R1);
		assertEquals(new FileChooserDisplay(".txt", true), _renderer._items.get(0).fileChooser());

		FileRequest request = chooseEntry();
		assertFalse("Choosing the entry closes the menu.", _renderer._open);
		assertEquals("Nothing runs before the files arrive.", List.of(), ArgumentsProbe.SEEN);

		upload(request, "a.txt", "b.txt");

		assertEquals(List.of("a.txt", "b.txt"), FileDrops.processed());
		assertEquals(List.of(R1, R1), uploadTargets());
	}

	/** A menu opened on another row meanwhile does not redirect the files, and keeps its own target. */
	public void testUploadWhileMenuShowsAnotherTarget() throws Exception {
		show(uploadMenu());
		rightClick(R1);
		FileRequest first = chooseEntry();
		rightClick(R2);

		upload(first, "a.txt");

		assertEquals(List.of(R1), uploadTargets());
		assertTrue(_renderer._open);
		assertEquals("The open menu has its target back.", R2, targets());
		assertEquals(R2, clicked());

		upload(chooseEntry(), "b.txt");
		assertEquals(List.of(R1, R2), uploadTargets());
	}

	/** The rules decide once more when the files arrive. */
	public void testUploadForTargetLockedMeanwhile() throws Exception {
		show(uploadMenu());
		rightClick(R1);
		FileRequest request = chooseEntry();
		LOCKED.add(R1);

		CommandFailures.failure("The row is locked by now.", () -> upload(request, "a.txt"));

		assertEquals(List.of(), ArgumentsProbe.SEEN);
	}

	/** An entry disabled meanwhile asks for no files. */
	public void testDisabledEntryAsksForNoFiles() throws Exception {
		show(uploadMenu());
		rightClick(R1);
		LOCKED.add(R1);

		try (FileRequest.Collector collector = new FileRequest.Collector()) {
			CommandFailures.outcome(() -> _renderer._select.accept(_renderer._items.get(0).id()));
			assertNull(collector.getRequest());
		}
	}

	/** The files of a view no longer displayed are refused, not processed unseen. */
	public void testUploadForViewGone() throws Exception {
		show(uploadMenu());
		rightClick(R1);
		FileRequest request = chooseEntry();
		_region.cleanupTree();

		assertEquals(I18NConstants.ERROR_UPLOAD_NOT_DISPLAYED,
			CommandFailures.failure(() -> upload(request, "a.txt")).getErrorKey());
		assertEquals(List.of(), ArgumentsProbe.SEEN);
	}

	private static String uploadMenu() {
		return "<context-menu " + BOTH + ">" + probe(true)
			+ "<commands><upload-command name='upload' placement='CONTEXT_MENU' accept='.txt' inputs='" + TARGETS + "'>"
			+ "<executability><rule class='" + LockedRule.class.getName() + "'/></executability>"
			+ "<action class='" + ArgumentsProbe.class.getName() + "'/>"
			+ "</upload-command></commands></context-menu>";
	}

	/** Chooses the only entry of the menu, as a client command does. */
	private FileRequest chooseEntry() {
		try (FileRequest.Collector collector = new FileRequest.Collector()) {
			_renderer._select.accept(_renderer._items.get(0).id());
			assertNotNull("The command asks for files.", collector.getRequest());
			return collector.getRequest();
		}
	}

	private static void upload(FileRequest request, String... names) {
		request.handleUpload(new DummyDisplayContext(),
			Stream.of(names).<Part> map(name -> new TextPart(UploadSupport.FILE_PART, name, "content")).toList());
	}

	/** The targets of the menu the files were processed for. */
	private static List<Object> uploadTargets() {
		return ArgumentsProbe.SEEN.stream().map(arguments -> arguments.get(TARGETS)).toList();
	}

	private static String menu(String attributes, String content) {
		String inputs = attributes.contains(TARGETS) ? "inputs='" + TARGETS + "'" : "";
		return "<context-menu " + attributes + ">" + content
			+ "<commands><generic-command name='act' placement='CONTEXT_MENU' " + inputs + ">"
			+ "<executability><rule class='" + LockedRule.class.getName() + "'/></executability>"
			+ "</generic-command></commands></context-menu>";
	}

	private static String probe(boolean bound) {
		return "<test-menu-table bound='" + bound + "'/>";
	}

	/** Displays the given element. */
	private ViewContext show(String elementXml) throws ConfigurationException {
		ViewElement.Config view = ViewLoader.parseConfig(
			List.of(CharacterContents.newContent("<view>" + elementXml + "</view>", "test-menu.view.xml")));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestContextMenuTarget.class);
		PolymorphicConfiguration<? extends UIElement> content = view.getContent();
		UIElement element = instantiation.getInstance(content);
		instantiation.checkErrors();

		ViewContext context = new DefaultViewContext(new PageContext())
			.withContextMenuOpener(new ContextMenuOpener(_renderer));
		context.registerChannel(SELECTION, _selection);
		IReactControl control = element.createControl(context);
		if (control instanceof MenuRegionControl region) {
			_region = region;
			region.attach();
		}
		return context;
	}

	private void rightClick(String row) {
		rightClickRowOnly(row);
		openMenu();
	}

	private void rightClickRowOnly(String row) {
		report(table(), table().rowIdAt(List.of(R1, R2, R3).indexOf(row)));
	}

	private static void report(TableViewControl<String> table, String rowId) {
		table.executeClientCommand(TableViewControl.CMD_CONTEXT_MENU, Map.of(RowContextMenuArguments.ROW_ID, rowId));
	}

	private void openMenu() {
		_region.executeClientCommand(MenuRegionControl.CMD_OPEN_MENU,
			Map.of(MenuRegionControl.ARG_X, 1, MenuRegionControl.ARG_Y, 2));
	}

	private static TableViewControl<String> table() {
		return BUILT.get(0)._table;
	}

	private static Object targets() {
		return channel(0, TARGETS).get();
	}

	private static Object clicked() {
		return channel(0, CLICKED).get();
	}

	private static ViewChannel channel(int probe, String name) {
		return BUILT.get(probe).context().resolveChannel(new ChannelRef(name));
	}

	/** Refuses the {@link #LOCKED} objects. */
	public static class LockedRule implements ViewExecutabilityRule {

		@Override
		public ExecutableState isExecutable(Object input) {
			return LOCKED.contains(input) ? ExecutableState.NO_EXEC_NO_MODEL : ExecutableState.EXECUTABLE;
		}
	}

	/**
	 * Element displaying a table of the rows {@link #R1}, {@link #R2} and {@link #R3}.
	 */
	public static class TableProbe implements UIElement {

		/** A built table and the context it was built in. */
		record Built(ViewContext context, TableViewControl<String> _table) {
			// Pure data.
		}

		/**
		 * Configuration of a {@link TableProbe}.
		 */
		@TagName("test-menu-table")
		public interface Config extends UIElement.Config {

			@Override
			@ClassDefault(TableProbe.class)
			Class<? extends UIElement> getImplementationClass();

			/**
			 * Whether the selection is bound to the {@link #SELECTION} channel.
			 */
			@Name("bound")
			boolean isBound();
		}

		private final boolean _bound;

		/**
		 * Creates a {@link TableProbe}.
		 */
		@CalledByReflection
		public TableProbe(InstantiationContext context, Config config) {
			_bound = config.isBound();
		}

		@Override
		public IReactControl createControl(ViewContext context) {
			List<Column<String, ?>> columns =
				List.<Column<String, ?>> of(DefaultColumn.<String, String> builder("value", row -> row).build());
			TableViewState state = DefaultTableView.initialState(columns, SortSpec.NONE, Set.of());
			state.setSelection(Selection.none(SelectionMode.MULTI));
			ListRowSource<String> rows = new ListRowSource<>(new ArrayList<>(List.of(R1, R2, R3)), columns);
			TableViewControl<String> table =
				new TableViewControl<>(context, new DefaultTableView<>(columns, rows, state), false);
			if (_bound) {
				new TableSelectionBinding(table, context.resolveChannel(new ChannelRef(SELECTION)));
			}
			BUILT.add(new Built(context, table));
			return table;
		}
	}

	/** A page whose objects nobody observes. */
	private static final class PageContext extends DefaultReactContext {

		PageContext() {
			super("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		}

		@Override
		public ModelScope getModelScope() {
			return null;
		}
	}

	/** Remembers the menu shown last. */
	private static final class Renderer implements MenuRenderer {

		List<MenuEntry> _items = List.of();

		Consumer<String> _select;

		boolean _open;

		@Override
		public void show(int x, int y, List<MenuEntry> items, Consumer<String> selectHandler,
				Runnable closeHandler) {
			_items = items;
			_select = selectHandler;
			_open = true;
		}

		@Override
		public void hide() {
			_open = false;
		}
	}

	/**
	 * Suite requiring the {@link TypeIndex} for the tags of the view, the resources of the table, and the
	 * types of uploaded files.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(ServiceTestSetup.createSetup(TestContextMenuTarget.class,
			TypeIndex.Module.INSTANCE, ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
			MimeTypesModule.Module.INSTANCE));
	}

}
