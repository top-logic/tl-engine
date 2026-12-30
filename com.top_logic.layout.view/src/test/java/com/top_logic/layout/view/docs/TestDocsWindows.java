/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.docs;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.MultiFileManager;
import com.top_logic.basic.docs.DocNode;
import com.top_logic.basic.docs.DocTreeCache;
import com.top_logic.basic.docs.HelpDocs;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.dnd.DraggedObject;
import com.top_logic.layout.react.control.html.FollowLinkArguments;
import com.top_logic.layout.react.control.html.ReactHtmlControl;
import com.top_logic.layout.react.control.tree.ActivateNodeArguments;
import com.top_logic.layout.react.control.tree.ExpandNodeArguments;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.react.control.tree.SelectNodeArguments;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.ReactAdaptiveDetailControl;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Tests the table of contents of the help window (<code>app-help.view.xml</code>) and of the
 * documentation window (<code>dev-docs.view.xml</code>): the home page as its first entry, the
 * marked entry on a wide and on a narrow screen, the search and the address of the window.
 */
public class TestDocsWindows extends AbstractModelAccessTest {

	private static final String HELP_VIEW = "app-help.view.xml";

	private static final String DOCS_VIEW = "dev-docs.view.xml";

	private static final ChannelRef DOC = new ChannelRef("doc");

	private static final ChannelRef SEARCH = new ChannelRef("search");

	private static final ChannelRef PAGE_TITLE = new ChannelRef("pageTitle");

	private static final ChannelRef PAGE_HTML = new ChannelRef("pageHtml");

	/** The address of the home page. */
	private static final String HOME_URL = "doc/" + DocsFunctions.ROOT_ROUTE_KEY;

	private static final String HOME = "Home";

	private static final String ORDERS = "1 Orders";

	private static final String EDITING = "1.1 Editing";

	private static final String SETTINGS = "2 Settings";

	/** The chapter in the chapter {@link #ORDERS} written by {@link #writeApproval()}. */
	private static final String APPROVAL = "1.1 Approval";

	/** The page in the chapter {@link #APPROVAL}. */
	private static final String LIMITS = "1.1.1 Limits";

	private File _webapp;

	/** The folder of the help pages. */
	private Path _help;

	private FileManager _fileManagerBefore;

	private DisplayClassModel _display;

	private SSEUpdateQueue _queue;

	private RouteManager _routeManager;

	private ViewContext _context;

	private ReactControl _window;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_webapp = Files.createTempDirectory("docs-windows").toFile();
		for (String language : HelpDocs.languages(ResourcesModule.getInstance().getDefaultLocale())) {
			_help = _webapp.toPath().resolve(HelpDocs.HELP_DIR.substring(1)).resolve(language);
			write(_help, "index.md", "# Home\n\nWelcome. See [orders](doc:orders).\n");
			write(_help, "orders/index.md", "---\norder: 1\n---\n\n# Orders\n\nBack to [the start](doc:).\n");
			write(_help, "orders/editing.md", "# Editing\n\nPositions.\n");
			write(_help, "settings.md", "---\norder: 2\n---\n\n# Settings\n");
		}
		// Only the views of the module, not the help pages it ships.
		Path views = _webapp.toPath().resolve(ViewLoader.VIEW_BASE_PATH.substring(1));
		Files.createDirectories(views);
		try (var files = Files.list(Path.of("src/main/webapp" + ViewLoader.VIEW_BASE_PATH))) {
			for (Path file : files.filter(Files::isRegularFile).toList()) {
				Files.copy(file, views.resolve(file.getFileName()));
			}
		}
		_fileManagerBefore = FileManager.getInstance();
		FileManager.setInstance(MultiFileManager.createMultiFileManager(_webapp.toPath()));
		_display = new DisplayClassModel();
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	@Override
	protected void tearDown() throws Exception {
		close();
		FileManager.setInstance(_fileManagerBefore);
		FileUtilities.deleteR(_webapp);
		super.tearDown();
	}

	/**
	 * On a wide screen, a window without a chosen page shows the home page and marks its entry,
	 * the first one; the address names no page.
	 */
	public void testHomePageMarkedOnWideScreen() throws Exception {
		open(HELP_VIEW, "");
		assertEquals(List.of(HOME, ORDERS, EDITING, SETTINGS), entries());
		assertEquals(List.of(HOME), marked());
		assertEquals(HOME, value(PAGE_TITLE));
		assertNull(value(DOC));
		assertEquals("", _routeManager.currentUrl());
	}

	/**
	 * On a narrow screen, a window without a chosen page shows the contents without a marked
	 * entry, and each entry opens its page, the home page included.
	 */
	public void testHomePageOpensOnNarrowScreen() throws Exception {
		_display.setDisplayClass(DisplayClass.COMPACT);
		open(HELP_VIEW, "");
		assertEquals(List.of(HOME, ORDERS, EDITING, SETTINGS), entries());
		assertEquals(List.of(), marked());

		click(HOME);
		assertEquals("", pageName());
		assertEquals(HOME_URL, _routeManager.currentUrl());

		// The link back to the contents.
		channel(DOC).set(null);
		assertEquals(List.of(), marked());
		assertEquals("", _routeManager.currentUrl());
	}

	/**
	 * The home page is chosen like any other page, and the address names it.
	 */
	public void testChoosingHomePage() throws Exception {
		open(HELP_VIEW, "doc/orders~editing");
		assertEquals(List.of(EDITING), marked());

		click(HOME);
		assertEquals(HOME, value(PAGE_TITLE));
		assertEquals(List.of(HOME), marked());
		assertEquals(HOME_URL, _routeManager.currentUrl());
	}

	/**
	 * Going back and forward between a page, the home page and the address without a page marks the
	 * displayed page each time.
	 */
	public void testHistory() throws Exception {
		open(HELP_VIEW, "doc/settings");
		moveTo(HOME_URL);
		assertEquals("", pageName());
		assertEquals(List.of(HOME), marked());

		moveTo("doc/settings");
		assertEquals(List.of(SETTINGS), marked());

		moveTo("");
		assertNull(value(DOC));
		assertEquals(List.of(HOME), marked());
	}

	/**
	 * A reload shows the page the address names, also the home page on a narrow screen; an address
	 * without a page key shows the contents there.
	 */
	public void testReload() throws Exception {
		for (DisplayClass displayClass : DisplayClass.values()) {
			_display.setDisplayClass(displayClass);
			open(HELP_VIEW, HOME_URL);
			assertEquals("", pageName());
			assertEquals(HOME_URL, _routeManager.currentUrl());

			open(HELP_VIEW, "doc/");
			assertNull(value(DOC));
			assertEquals(HOME, value(PAGE_TITLE));
			assertEquals(displayClass == DisplayClass.COMPACT ? List.of() : List.of(HOME), marked());
		}
	}

	/**
	 * A link to the root of the help and a view naming it as its help page lead to the home page.
	 */
	public void testLinkToHomePage() throws Exception {
		open(HELP_VIEW, "doc/orders");
		DocNode orders = (DocNode) value(DOC);
		String html = DocsFunctions.html(orders);
		assertTrue(html, html.contains(ReactHtmlControl.LINK_ATTRIBUTE + "=\"\""));

		followLink("");
		assertEquals("", pageName());
		assertEquals(List.of(HOME), marked());
		assertEquals(HOME_URL, _routeManager.currentUrl());

		// What the help button opens for <view help="doc:">.
		open(HELP_VIEW, "");
		channel(DOC).set(DocsFunctions.get("doc:", DocsFunctions.helpRoot()));
		assertEquals(List.of(HOME), marked());
		assertEquals(HOME_URL, _routeManager.currentUrl());
	}

	/**
	 * The search finds the home page by its own text, and keeps the displayed page.
	 */
	public void testSearch() throws Exception {
		open(HELP_VIEW, "doc/settings");
		channel(SEARCH).set("welcome");
		assertEquals(List.of(HOME), entries());
		assertEquals("settings", pageName());

		click(HOME);
		assertEquals("", pageName());

		channel(SEARCH).set("positions");
		assertEquals("Not the home page.", List.of(ORDERS, EDITING), entries());
		assertEquals("", pageName());
		assertEquals(List.of(), marked());

		channel(SEARCH).set("");
		assertEquals(List.of(HOME), marked());
	}

	/**
	 * A search shows its hits also below a chapter that is closed, and clearing it opens and closes
	 * the chapters as they were before.
	 */
	public void testSearchShowsHitsInClosedChapters() throws Exception {
		writeApproval();
		open(HELP_VIEW, "");
		assertEquals(List.of(HOME, ORDERS, APPROVAL, "1.2 Editing", SETTINGS), entries());

		channel(SEARCH).set("amount");
		assertEquals(List.of(ORDERS, APPROVAL, LIMITS), entries());
		channel(SEARCH).set("");
		assertEquals("The chapter is closed again.",
			List.of(HOME, ORDERS, APPROVAL, "1.2 Editing", SETTINGS), entries());

		toggle(ReactTreeControl.EXPAND_COMMAND, APPROVAL);
		toggle(ReactTreeControl.COLLAPSE_COMMAND, ORDERS);
		channel(SEARCH).set("am");
		channel(SEARCH).set("amount");
		assertEquals(List.of(ORDERS, APPROVAL, LIMITS), entries());
		toggle(ReactTreeControl.COLLAPSE_COMMAND, APPROVAL);
		channel(SEARCH).set("");
		assertEquals("The chapter the user closed is closed.", List.of(HOME, ORDERS, SETTINGS), entries());
	}

	/**
	 * A chapter opened in one that was closed afterwards is open again when the outer one is opened
	 * after a search.
	 */
	public void testSearchKeepsChaptersOpenBelowClosedOne() throws Exception {
		writeApproval();
		open(HELP_VIEW, "");
		toggle(ReactTreeControl.EXPAND_COMMAND, APPROVAL);
		toggle(ReactTreeControl.COLLAPSE_COMMAND, ORDERS);

		channel(SEARCH).set("amount");
		channel(SEARCH).set("");
		assertEquals(List.of(HOME, ORDERS, SETTINGS), entries());
		toggle(ReactTreeControl.EXPAND_COMMAND, ORDERS);
		assertEquals(List.of(HOME, ORDERS, APPROVAL, LIMITS, "1.2 Editing", SETTINGS), entries());
	}

	/**
	 * A hit opened during the search stays visible once the search is cleared.
	 */
	public void testOpenedHitStaysVisible() throws Exception {
		writeApproval();
		open(HELP_VIEW, "");
		channel(SEARCH).set("amount");
		click(LIMITS);
		channel(SEARCH).set("");
		assertEquals(List.of(HOME, ORDERS, APPROVAL, LIMITS, "1.2 Editing", SETTINGS), entries());
		assertEquals(List.of(LIMITS), marked());
	}

	/**
	 * A window that becomes narrow and wide again during a search keeps showing the hits, and the
	 * page the user has opened.
	 */
	public void testWidthChangeDuringSearch() throws Exception {
		writeApproval();
		open(HELP_VIEW, "");
		channel(SEARCH).set("amount");

		_display.setDisplayClass(DisplayClass.COMPACT);
		assertEquals(List.of(ORDERS, APPROVAL, LIMITS), entries());
		click(LIMITS);

		_display.setDisplayClass(DisplayClass.REGULAR);
		assertEquals(List.of(ORDERS, APPROVAL, LIMITS), entries());
		assertEquals(List.of(LIMITS), marked());
		channel(SEARCH).set("");
		assertEquals(List.of(HOME, ORDERS, APPROVAL, LIMITS, "1.2 Editing", SETTINGS), entries());
	}

	/**
	 * A wide window that becomes narrow and wide again shows the same tree: the chapters the user
	 * opened and closed and the keyboard cursor stay, also while the narrow window hides the tree
	 * behind the opened page.
	 */
	public void testWidthChangeKeepsTree() throws Exception {
		writeApproval();
		open(HELP_VIEW, "doc/settings");
		ReactTreeControl tree = tree();
		toggle(ReactTreeControl.EXPAND_COMMAND, APPROVAL);
		moveCursor(LIMITS);
		List<String> opened = List.of(HOME, ORDERS, APPROVAL, LIMITS, "1.2 Editing", SETTINGS);

		_display.setDisplayClass(DisplayClass.COMPACT);
		assertTree(tree, opened, List.of(SETTINGS), LIMITS);
		_display.setDisplayClass(DisplayClass.REGULAR);
		assertTree(tree, opened, List.of(SETTINGS), LIMITS);

		toggle(ReactTreeControl.COLLAPSE_COMMAND, ORDERS);
		moveCursor(ORDERS);
		_display.setDisplayClass(DisplayClass.COMPACT);
		_display.setDisplayClass(DisplayClass.REGULAR);
		assertTree(tree, List.of(HOME, ORDERS, SETTINGS), List.of(SETTINGS), ORDERS);
	}

	/**
	 * A narrow window that becomes wide and narrow again shows the same tree, with the chapters the
	 * user opened, the cursor on the page opened there, and that page marked.
	 */
	public void testWidthChangeOfNarrowWindowKeepsTree() throws Exception {
		writeApproval();
		_display.setDisplayClass(DisplayClass.COMPACT);
		open(HELP_VIEW, "");
		ReactTreeControl tree = tree();
		toggle(ReactTreeControl.EXPAND_COMMAND, APPROVAL);
		List<String> opened = List.of(HOME, ORDERS, APPROVAL, LIMITS, "1.2 Editing", SETTINGS);
		click(LIMITS);

		_display.setDisplayClass(DisplayClass.REGULAR);
		assertTree(tree, opened, List.of(LIMITS), LIMITS);

		_display.setDisplayClass(DisplayClass.COMPACT);
		channel(DOC).set(null);
		assertTree(tree, opened, List.of(), LIMITS);
	}

	/**
	 * A window without an opened page that becomes narrow keeps the cursor and no longer marks the
	 * home page. Becoming wide again, it marks the home page, and the cursor goes to the marked
	 * entry.
	 */
	public void testWidthChangeWithoutPage() throws Exception {
		writeApproval();
		open(HELP_VIEW, "");
		ReactTreeControl tree = tree();
		toggle(ReactTreeControl.EXPAND_COMMAND, APPROVAL);
		List<String> opened = entries();
		moveCursor(LIMITS);

		_display.setDisplayClass(DisplayClass.COMPACT);
		assertTree(tree, opened, List.of(), LIMITS);
		assertNull(value(DOC));

		_display.setDisplayClass(DisplayClass.REGULAR);
		assertTree(tree, opened, List.of(HOME), HOME);
		assertNull("Marking the entry opens no page.", value(DOC));
		assertEquals("", _routeManager.currentUrl());
	}

	/**
	 * Search, hits and cursor survive a change of the width in both directions.
	 */
	public void testWidthChangeKeepsSearch() throws Exception {
		writeApproval();
		for (DisplayClass before : DisplayClass.values()) {
			_display.setDisplayClass(before);
			open(HELP_VIEW, "");
			ReactTreeControl tree = tree();
			channel(SEARCH).set("amount");
			moveCursor(LIMITS);

			for (DisplayClass next : List.of(other(before), before)) {
				_display.setDisplayClass(next);
				assertEquals("amount", value(SEARCH));
				assertTree(tree, List.of(ORDERS, APPROVAL, LIMITS), List.of(), LIMITS);
			}
			channel(SEARCH).set("");
			assertEquals(List.of(HOME, ORDERS, APPROVAL, "1.2 Editing", SETTINGS), entries());
		}
	}

	/**
	 * The documentation window keeps its tree like the help window.
	 */
	public void testWidthChangeKeepsDocumentationTree() throws Exception {
		open(DOCS_VIEW, "");
		ReactTreeControl tree = tree();
		List<String> before = entries();

		_display.setDisplayClass(DisplayClass.COMPACT);
		assertSame(tree, tree());
		assertEquals(before, entries());
		assertEquals(List.of(), marked());

		click(before.get(0));
		_display.setDisplayClass(DisplayClass.REGULAR);
		assertSame(tree, tree());
		assertEquals(before.subList(0, 1), marked());
	}

	private void assertTree(ReactTreeControl tree, List<String> entries, List<String> marked, String cursor)
			throws Exception {
		assertSame("The window keeps its tree.", tree, tree());
		assertEquals(entries, entries());
		assertEquals(marked, marked());
		assertEquals(cursor, cursor());
	}

	private static DisplayClass other(DisplayClass displayClass) {
		return displayClass == DisplayClass.COMPACT ? DisplayClass.REGULAR : DisplayClass.COMPACT;
	}

	/**
	 * The tooltip of an entry shows the inline code of its description as code, and a tag it names as
	 * text.
	 */
	public void testTooltip() throws Exception {
		write(_help, "settings.md", "---\ndescription: The `list` of <b>.\n---\n\n# Settings\n");
		assertEquals("The <code>list</code> of &lt;b&gt;.",
			DocResourceProvider.INSTANCE.getTooltip(DocsFunctions.helpRoot().getTree().find("settings")));
	}

	/**
	 * A search without a hit is told to the tree, which then shows a text in place of its entries.
	 */
	public void testSearchWithoutHit() throws Exception {
		open(HELP_VIEW, "");
		assertEquals(Boolean.FALSE, treeState().get(ReactTreeControl.FILTERED));
		channel(SEARCH).set("nothing like this");
		assertEquals(List.of(), entries());
		assertEquals(Boolean.TRUE, treeState().get(ReactTreeControl.FILTERED));
		channel(SEARCH).set("");
		assertEquals(Boolean.FALSE, treeState().get(ReactTreeControl.FILTERED));
	}

	/**
	 * Returning to the address without a page while the search hides the home page leaves no other
	 * entry marked.
	 */
	public void testHiddenHomePage() throws Exception {
		open(HELP_VIEW, "doc/orders~editing");
		channel(SEARCH).set("positions");
		assertEquals(List.of(EDITING), marked());

		moveTo("");
		assertEquals(HOME, value(PAGE_TITLE));
		assertEquals(List.of(), marked());
	}

	/**
	 * Following a link to a page the search hides shows that page and leaves no other entry marked;
	 * its entry is marked once the search shows it again.
	 */
	public void testLinkToHiddenPage() throws Exception {
		open(HELP_VIEW, "doc/orders~editing");
		channel(SEARCH).set("positions");
		assertEquals(List.of(EDITING), marked());

		followLink("settings");
		assertEquals("settings", pageName());
		assertEquals(List.of(ORDERS, EDITING), entries());
		assertEquals(List.of(), marked());

		channel(SEARCH).set("");
		assertEquals("settings", pageName());
		assertEquals(List.of(SETTINGS), marked());

		channel(SEARCH).set("positions");
		assertEquals("settings", pageName());
		assertEquals(List.of(), marked());

		followLink("");
		assertEquals("", pageName());
		assertEquals(List.of(), marked());

		channel(SEARCH).set("");
		assertEquals("", pageName());
		assertEquals(List.of(HOME), marked());
	}

	/**
	 * An edited page shows its current text when it is selected again, and when the window is
	 * loaded again.
	 */
	public void testEditedPage() throws Exception {
		open(HELP_VIEW, "doc/settings");
		click(EDITING);
		edit("# Settings\n\nEdited once.\n");
		click(SETTINGS);
		assertTrue(html(), html().contains("Edited once."));

		edit("# Preferences\n\nEdited once more.\n");
		_window.detach();
		_window.attach();
		assertTrue(html(), html().contains("Edited once more."));
		assertEquals("Preferences", value(PAGE_TITLE));
		assertEquals("doc/settings", _routeManager.currentUrl());
	}

	/**
	 * A page with the separator of the URL keys in its name is addressed like any other page.
	 */
	public void testPageNameWithSeparator() throws Exception {
		write(_help, "a~b.md", "# Tilde\n");
		open(HELP_VIEW, "");
		click("3 Tilde");
		String url = _routeManager.currentUrl();

		open(HELP_VIEW, url);
		assertEquals("a~b", pageName());
		assertEquals(List.of("3 Tilde"), marked());
		assertEquals(url, _routeManager.currentUrl());
	}

	/**
	 * Where a page replaces the contents, the contents say so to the client, whose arrow keys then
	 * only move the cursor; where both are visible, the selection follows the cursor. Moving the
	 * cursor opens no page and keeps the contents.
	 */
	public void testArrowKeysOpenNoPageOnNarrowScreen() throws Exception {
		open(HELP_VIEW, "");
		assertEquals(Boolean.FALSE, detailState().get(ReactAdaptiveDetailControl.REPLACING));

		_display.setDisplayClass(DisplayClass.COMPACT);
		assertEquals(Boolean.TRUE, detailState().get(ReactAdaptiveDetailControl.REPLACING));
		moveCursor(SETTINGS);
		assertNull(value(DOC));
		assertEquals(SETTINGS, cursor());
		assertEquals("", _routeManager.currentUrl());

		tree().executeClientCommand(ReactTreeControl.ACTIVATE_COMMAND,
			Map.of(ActivateNodeArguments.NODE_ID, nodeId(SETTINGS)));
		assertEquals("settings", pageName());
	}

	private Map<?, ?> detailState() throws Exception {
		return (Map<?, ?>) JSON.fromString(find(_window, ReactAdaptiveDetailControl.class).stateAsJSON());
	}

	/**
	 * The documentation window has no entry for the root of a documentation without home page.
	 */
	public void testDocumentationWithoutHomePage() throws Exception {
		open(DOCS_VIEW, "");
		assertNull(DocsFunctions.devRoot().getText());
		List<String> chapters = DocsFunctions.devRoot().getChildren().stream()
			.map(DocResourceProvider.INSTANCE::getLabel).toList();
		assertFalse(chapters.isEmpty());
		assertEquals(chapters.get(0), entries().get(0));
		assertTrue(entries().containsAll(chapters));
		assertEquals(List.of(), marked());

		click(chapters.get(0));
		assertEquals(List.of(chapters.get(0)), marked());
	}

	/** Displays the given view in a window of its own, opened at the given address. */
	private void open(String view, String url) throws Exception {
		close();
		_queue = new SSEUpdateQueue();
		GlobalModelEventForwarder scope = GlobalModelEventForwarder.createForWindow();
		DefaultReactContext window = new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test")) {
			@Override
			public ModelScope getModelScope() {
				return scope;
			}

			@Override
			public DisplayClassModel getDisplayClassModel() {
				return _display;
			}
		};
		_routeManager = window.getRouteManager();
		_queue.setRouteManager(_routeManager);

		String path = ViewLoader.fullPath(view);
		_context = new DefaultViewContext(window, path);
		_window = (ReactControl) _context.createControl(ViewLoader.getOrLoadView(path));
		_queue.setRootControl(_window);
		_routeManager.adoptUrl(url);
		_window.attach();
		_routeManager.resolvePending();
		_window.write(new TagWriter());
		_routeManager.finishAdoption();
	}

	/** Goes back or forward to the given address. */
	private void moveTo(String url) {
		_routeManager.navigateToRoute(url);
		_routeManager.finishAdoption();
	}

	private void close() {
		if (_window != null) {
			_window.detach();
			_window.cleanupTree();
			_window = null;
			_queue.shutdown();
		}
	}

	private ViewChannel channel(ChannelRef name) {
		return _context.resolveChannel(name);
	}

	private Object value(ChannelRef name) {
		return channel(name).get();
	}

	/** The name of the chosen page, empty for the home page. */
	private String pageName() {
		return ((DocNode) value(DOC)).getName();
	}

	private void followLink(String link) {
		find(_window, ReactHtmlControl.class).executeClientCommand(ReactHtmlControl.FOLLOW_LINK_COMMAND,
			Map.of(FollowLinkArguments.LINK, link));
	}

	/** Writes the page "settings" anew and waits until the change is noticed. */
	private void edit(String content) throws Exception {
		write(_help, "settings.md", "---\norder: 2\n---\n\n" + content);
		Thread.sleep(DocTreeCache.DEFAULT_CHECK_INTERVAL + 100);
	}

	/** Writes a chapter with a page of its own into the chapter {@link #ORDERS}. */
	private void writeApproval() throws IOException {
		write(_help, "orders/approval/index.md", "# Approval\n");
		write(_help, "orders/approval/limits.md", "# Limits\n\nThe amount.\n");
	}

	private String html() {
		return (String) value(PAGE_HTML);
	}

	private void click(String entry) throws Exception {
		tree().executeClientCommand(ReactTreeControl.SELECT_COMMAND,
			Map.of(SelectNodeArguments.NODE_ID, nodeId(entry)));
	}

	/** Opens or closes the given chapter in the tree. */
	private void toggle(String command, String chapter) throws Exception {
		tree().executeClientCommand(command, Map.of(ExpandNodeArguments.NODE_ID, nodeId(chapter)));
	}

	/** Moves the keyboard cursor of the tree to the given entry without opening its page. */
	private void moveCursor(String entry) throws Exception {
		tree().executeClientCommand(ReactTreeControl.MOVE_CURSOR_COMMAND,
			Map.of(ReactTreeControl.CURSOR_NODE, nodeId(entry)));
	}

	/** The entry carrying the keyboard cursor. */
	private String cursor() throws Exception {
		Map<?, ?> cursor = (Map<?, ?>) treeState().get(ReactTreeControl.CURSOR);
		return entries().get(nodeIds().indexOf(cursor.get(ReactTreeControl.CURSOR_NODE)));
	}

	private String nodeId(String entry) throws Exception {
		int index = entries().indexOf(entry);
		assertTrue("No entry '" + entry + "' in " + entries(), index >= 0);
		return nodeIds().get(index);
	}

	/** The labels of the displayed entries. */
	private List<String> entries() throws Exception {
		return labels(tree().dragObjects(nodeIds()));
	}

	/** The labels of the entries marked as selected. */
	private List<String> marked() {
		return labels(tree().dragSelection());
	}

	private static List<String> labels(List<DraggedObject> entries) {
		return entries.stream().map(entry -> DocResourceProvider.INSTANCE.getLabel(entry.object())).toList();
	}

	private Map<?, ?> treeState() throws Exception {
		return (Map<?, ?>) JSON.fromString(tree().stateAsJSON());
	}

	private List<String> nodeIds() throws Exception {
		List<String> result = new ArrayList<>();
		for (Object node : (List<?>) treeState().get(ReactTreeControl.NODES)) {
			result.add((String) ((Map<?, ?>) node).get(ReactTreeControl.NODE_ID));
		}
		return result;
	}

	private ReactTreeControl tree() {
		ReactTreeControl result = find(_window, ReactTreeControl.class);
		assertNotNull("The contents are displayed.", result);
		return result;
	}

	private static <T extends ReactControl> T find(ReactControl control, Class<T> kind) {
		if (kind.isInstance(control)) {
			return kind.cast(control);
		}
		for (ReactControl child : control.displayedChildren()) {
			T result = find(child, kind);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private static void write(Path dir, String name, String content) throws IOException {
		Path file = dir.resolve(name);
		Files.createDirectories(file.getParent());
		Files.writeString(file, content, StandardCharsets.UTF_8);
	}

	/** The test suite. */
	public static Test suite() {
		return suiteWith(TestDocsWindows.class, ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			CommandCliqueService.Module.INSTANCE);
	}

}
