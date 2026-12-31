/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.tiles;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.view.tiles.TestTileStackBindings.ContextProbe;

import com.top_logic.basic.DefaultFileManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.routing.RouteMatch;
import com.top_logic.layout.react.routing.RoutePattern;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormParticipant;
import com.top_logic.layout.view.tiles.FrameRoute;
import com.top_logic.layout.view.tiles.FrameRouteConfig;
import com.top_logic.layout.view.tiles.ReactTileStackControl;
import com.top_logic.layout.view.tiles.TileFrame;
import com.top_logic.layout.view.tiles.TileFrameRouteParticipant;
import com.top_logic.layout.view.tiles.TileStackScope;
import com.top_logic.model.TransientObject;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;

/**
 * Tests the {@link FrameRouteConfig#getFollow() following} of a channel by a frame of a tile stack:
 * the path follows the channel, and the channel follows the path.
 *
 * <p>
 * The stack of the tests opens a document frame for the value of the channel {@link #DOCUMENT}, an
 * item frame for the value of the channel {@link #SELECTION}, and on top of a document frame either
 * a page frame for the value of the channel {@link #PAGE} or a version frame for the value of the
 * channel {@link #VERSION}, which takes the document from the frame below.
 * </p>
 */
public class TestTileStackFollow extends TestCase {

	private static final String DOCUMENT = "document";

	private static final String PAGE = "page";

	private static final String VERSION = "version";

	private static final String ITEM = "item";

	private static final String SELECTION = "selection";

	private static final String FRAME = "frame";

	/** The declaration of the document frame, with the page and version frames that may follow it. */
	private static final String DOCUMENT_FRAME = "<frame id='document' route='doc/:document' view='doc.view.xml'"
		+ " follow='document'>"
		+ "<frame id='page' route='page/:page' view='page.view.xml' follow='page'/>"
		+ "<frame id='version' route='version/:version' view='version.view.xml' follow='version'>"
		+ "<param name='document'/>"
		+ "</frame>"
		+ "</frame>";

	/** The declaration of the item frame, which receives the selection as its item. */
	private static final String ITEM_FRAME =
		"<frame id='item' route='item/:item' view='item.view.xml' follow='selection as item'/>";

	/** The view of the displayed stack of {@link #testDisplayFollows()}. */
	private static final String STACK_VIEW = "follow-stack.view.xml";

	/** The view of every frame of {@link #STACK_VIEW}. */
	private static final String FRAME_VIEW = "bindings-frame.view.xml";

	/** The view of the displayed stack whose document frame carries a form frame. */
	private static final String DIRTY_VIEW = "follow-dirty.view.xml";

	/** The view of the initial view and of the document frame of {@link #DIRTY_VIEW}. */
	private static final String DIRTY_FRAME_VIEW = "dirty-frames-initial.view.xml";

	/** The view of the form frame of {@link #DIRTY_VIEW}. */
	private static final String DIRTY_FORM_VIEW = "dirty-frames-form.view.xml";

	/** The id of the declaration of the form frame of {@link #DIRTY_VIEW}. */
	private static final String FORM = "form";

	/** The parameter of the form frame of {@link #DIRTY_VIEW}, the object its form displays. */
	private static final String EDITED = "edited";

	private ViewContext _view;

	private ViewChannel _path;

	/** The directory the views of a displayed stack are served from, {@code null} without display. */
	private File _webapp;

	private FileManager _fileManagerBefore;

	private SSEUpdateQueue _sseQueue;

	/** The control of the displayed view. */
	private ReactControl _root;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_view = new DefaultViewContext(null);
		for (String name : List.of(DOCUMENT, PAGE, VERSION, SELECTION)) {
			_view.registerChannel(name, new DefaultViewChannel(name));
		}
		_path = new DefaultViewChannel("navPath");
		_path.set(List.of());
	}

	/** A value of the channel opens the frame with the value as its parameter. */
	public void testValueOpensFrame() throws Exception {
		TileStackScope scope = stack();

		channel(DOCUMENT).set("A");

		assertEquals(List.of(DOCUMENT), frameIds(scope));
		assertEquals(Map.of(DOCUMENT, "A"), scope.getPath().get(0).getParams());
	}

	/** Another value replaces the frame on top instead of opening a second one. */
	public void testOtherValueReplacesFrame() throws Exception {
		TileStackScope scope = stack();

		channel(DOCUMENT).set("A");
		channel(DOCUMENT).set("B");

		assertEquals(List.of(DOCUMENT), frameIds(scope));
		assertEquals(Map.of(DOCUMENT, "B"), scope.getPath().get(0).getParams());
	}

	/** Leaving the frame by a shorter path empties the channel. */
	public void testLeavingFrameEmptiesChannel() throws Exception {
		TileStackScope scope = stack();
		channel(DOCUMENT).set("A");

		scope.popTo(0);

		assertNull(channel(DOCUMENT).get());
		assertEquals(List.of(), scope.getPath());
	}

	/** A path replacing the frame by another one empties the channel. */
	public void testReplacedFrameEmptiesChannel() throws Exception {
		TileStackScope scope = stack();
		channel(DOCUMENT).set("A");

		channel(SELECTION).set("X");

		assertEquals("The item frame follows the initial view, as the document frame did.", List.of(ITEM),
			frameIds(scope));
		assertEquals("The selection is handed to the parameter it is bound to.", Map.of(ITEM, "X"),
			scope.getPath().get(0).getParams());
		assertNull("The document frame was left.", channel(DOCUMENT).get());
	}

	/** An empty channel leaves the frame and the frames above it. */
	public void testEmptyChannelLeavesFrame() throws Exception {
		TileStackScope scope = stack();
		channel(DOCUMENT).set("A");
		channel(PAGE).set("3");
		assertEquals(List.of(DOCUMENT, PAGE), frameIds(scope));

		channel(DOCUMENT).set(null);

		assertEquals(List.of(), scope.getPath());
		assertNull("The page frame above was left as well.", channel(PAGE).get());
	}

	/** An empty channel leaves only its own frame, not the one below it. */
	public void testEmptyNestedChannelKeepsFrameBelow() throws Exception {
		TileStackScope scope = stack();
		channel(DOCUMENT).set("A");
		channel(PAGE).set("3");

		channel(PAGE).set(null);

		assertEquals(List.of(DOCUMENT), frameIds(scope));
		assertEquals("A", channel(DOCUMENT).get());
	}

	/** A stack displayed while the channels are empty shows its initial view. */
	public void testNoFrameForEmptyChannelAtStart() throws Exception {
		TileStackScope scope = stack();

		assertEquals(List.of(), scope.getPath());
	}

	/** A stack displayed while the channels hold values opens their frames right away. */
	public void testValueAtStartOpensFrame() throws Exception {
		channel(DOCUMENT).set("A");
		channel(PAGE).set("3");

		TileStackScope scope = stack();

		assertEquals(List.of(DOCUMENT, PAGE), frameIds(scope));
		assertEquals(Map.of(PAGE, "3"), scope.getPath().get(1).getParams());
	}

	/** A stack displayed while a channel is empty leaves a frame following it the path holds. */
	public void testEmptyChannelAtStartLeavesFrame() throws Exception {
		_path.set(List.of(new TileFrame(DOCUMENT, "doc.view.xml", null, Map.of(DOCUMENT, "A"))));

		TileStackScope scope = stack();

		assertEquals(List.of(), scope.getPath());
	}

	/** A nested frame is opened only on top of the frame it may follow. */
	public void testNestedFrameFollowsNesting() throws Exception {
		TileStackScope scope = stack();

		channel(PAGE).set("3");
		assertEquals("No document is displayed that the page could be opened on.", List.of(), scope.getPath());
		assertEquals("A value that opened nothing stays.", "3", channel(PAGE).get());

		channel(DOCUMENT).set("A");
		channel(PAGE).set("4");
		assertEquals(List.of(DOCUMENT, PAGE), frameIds(scope));

		channel(PAGE).set("5");
		assertEquals("The page on top is replaced.", List.of(DOCUMENT, PAGE), frameIds(scope));
		assertEquals(Map.of(PAGE, "5"), scope.getPath().get(1).getParams());

		channel(VERSION).set("2");
		assertEquals("The version takes the place of the page on the document it may follow.",
			List.of(DOCUMENT, VERSION), frameIds(scope));
		assertEquals("The document is taken from the frame below.", Map.of(VERSION, "2", DOCUMENT, "A"),
			scope.getPath().get(1).getParams());
		assertNull("The page frame was left.", channel(PAGE).get());

		channel(DOCUMENT).set("B");
		assertEquals(List.of(DOCUMENT), frameIds(scope));
		assertNull("The version of the document left was left.", channel(VERSION).get());
	}

	/** A value opening a frame below the one on top leaves the frames above it. */
	public void testValueBelowTopLeavesFramesAbove() throws Exception {
		TileStackScope scope = stack();
		channel(DOCUMENT).set("A");
		channel(PAGE).set("3");

		channel(SELECTION).set("X");

		assertEquals(List.of(ITEM), frameIds(scope));
		assertNull(channel(DOCUMENT).get());
		assertNull(channel(PAGE).get());
	}

	/** A frame restored from a URL writes its parameter value into the channel it follows. */
	public void testRestoredFrameWritesChannel() throws Exception {
		TileStackScope scope = stack();
		RouteManager routeManager = new RouteManager();
		TileFrameRouteParticipant participant = new TileFrameRouteParticipant(scope, routeManager);

		routeManager.adoptUrl("doc/A/page/3");
		participant.activateRoute(match(participant, "doc/A"));
		participant.activateRoute(match(participant, "page/3"));

		assertEquals(List.of(DOCUMENT, PAGE), frameIds(scope));
		assertEquals("A", channel(DOCUMENT).get());
		assertEquals("3", channel(PAGE).get());

		// A URL naming no frame of the stack.
		routeManager.adoptUrl("elsewhere");
		participant.resetRoute();
		assertEquals(List.of(), scope.getPath());
		assertNull(channel(DOCUMENT).get());
		assertNull(channel(PAGE).get());
	}

	/** A disposed stack neither follows the channels nor writes them. */
	public void testDisposedStackStopsFollowing() throws Exception {
		TileStackScope scope = stack();
		channel(DOCUMENT).set("A");

		scope.dispose();
		channel(DOCUMENT).set("B");
		assertEquals(Map.of(DOCUMENT, "A"), scope.getPath().get(0).getParams());

		scope.popTo(0);
		assertEquals("B", channel(DOCUMENT).get());
	}

	/**
	 * A followed channel is bound to the only parameter of the frame that is not taken from the
	 * frames below.
	 */
	public void testFollowedParameterIsChecked() throws Exception {
		for (String wrong : List.of(
			"<frame id='doc' route='doc/:document' view='doc.view.xml' follow='other'/>",
			"<frame id='doc' route='doc/:document/:version' view='doc.view.xml' follow='document'/>",
			"<frame id='doc' route='doc/:document' view='doc.view.xml' follow='selection as other'/>",
			"<frame id='doc' view='doc.view.xml' follow='document'/>")) {
			DefaultInstantiationContext context = new DefaultInstantiationContext(TestTileStackFollow.class);
			FrameRoute.createGraph(context, "initial.view.xml", List.of(parse(wrong)));
			assertTrue("Must be rejected: " + wrong, context.hasErrors());
		}
		for (String right : List.of(
			"<frame id='doc' route='doc/:document' view='doc.view.xml' follow='selection as document'/>",
			"<frame id='doc' view='doc.view.xml' follow='document'><param name='document'/></frame>",
			"<frame id='doc' route='doc/:document' view='doc.view.xml' follow='document'>"
				+ "<param name='project'/></frame>")) {
			DefaultInstantiationContext context = new DefaultInstantiationContext(TestTileStackFollow.class);
			FrameRoute.createGraph(context, "initial.view.xml", List.of(parse(right)));
			assertFalse("Must be accepted: " + right, context.hasErrors());
		}
	}

	/**
	 * The displayed stack builds the frame a value of the channel opens, and empties the channel
	 * when the user returns to the initial view.
	 */
	public void testDisplayFollows() throws Exception {
		ContextProbe.CONTEXTS.clear();
		ViewContext outer = display(STACK_VIEW, FRAME_VIEW);
		assertEquals("The initial view is displayed.", 1, ContextProbe.CONTEXTS.size());

		ViewChannel document = outer.resolveChannel(new ChannelRef(DOCUMENT));
		document.set("A");

		assertEquals("The frame of the document is displayed.", 2, ContextProbe.CONTEXTS.size());
		TileStackScope scope = ContextProbe.CONTEXTS.get(1).getScope(TileStackScope.class);
		assertEquals(List.of(Map.of(DOCUMENT, "A")), scope.getPath().stream().map(TileFrame::getParams).toList());

		scope.popTo(0);
		assertNull(document.get());

		_root.cleanupTree();
		document.set("B");
		assertEquals("A disposed stack opens nothing.", 2, ContextProbe.CONTEXTS.size());
	}

	/**
	 * A frame that a selection covers with the next one is declared to the client as replaced by it, a
	 * frame at the end of the path is not.
	 */
	public void testFramesReplacedBySelection() throws Exception {
		ViewContext outer = display(STACK_VIEW, FRAME_VIEW);
		assertEquals(List.of(Boolean.TRUE), replaced());

		outer.resolveChannel(new ChannelRef(DOCUMENT)).set("A");
		assertEquals(List.of(Boolean.TRUE, Boolean.FALSE), replaced());
	}

	/**
	 * No page offers to minimize its panel, neither the initial one nor one opened later: the stack
	 * shows one page at a time.
	 */
	public void testPagesAreNotMinimizable() throws Exception {
		ViewContext outer = display("minimizable-stack.view.xml", "minimizable-frame.view.xml");
		outer.resolveChannel(new ChannelRef(DOCUMENT)).set("A");

		List<ReactPanelControl> panels = new ArrayList<>();
		collectPanels(_root, panels);
		assertEquals("The initial page and the one of the document.", 2, panels.size());
		for (ReactPanelControl panel : panels) {
			assertEquals(Boolean.FALSE, ((Map<?, ?>) JSON.fromString(panel.stateAsJSON())).get("showMinimize"));
		}
	}

	private static void collectPanels(ReactControl control, List<ReactPanelControl> result) {
		if (control instanceof ReactPanelControl panel) {
			result.add(panel);
		}
		for (ReactControl child : control.displayedChildren()) {
			collectPanels(child, result);
		}
	}

	private Object replaced() throws Exception {
		return ((Map<?, ?>) JSON.fromString(stackControl().stateAsJSON())).get(ReactTileStackControl.REPLACED);
	}

	/**
	 * Another value of the channel is refused while a frame above the followed one holds unsaved
	 * input, and leaves channel and path as they are.
	 */
	public void testDirtyFrameRefusesOtherValue() throws Exception {
		ViewContext outer = display(DIRTY_VIEW, DIRTY_FRAME_VIEW, DIRTY_FORM_VIEW);
		ViewChannel document = openDocumentWithForm(outer);
		FormControl form = editForm(2);
		Object pathBefore = path(outer).get();

		try {
			document.set("B");
			fail("The frame holding unsaved input must not be left silently.");
		} catch (ChannelVetoException ex) {
			assertEquals(List.of(form), ex.getDirtyHandlers());
		}
		assertEquals("A", document.get());
		assertSame(pathBefore, path(outer).get());
	}

	/**
	 * Emptying the channel is refused while a frame above the followed one holds unsaved input.
	 */
	public void testDirtyFrameRefusesEmptyValue() throws Exception {
		ViewContext outer = display(DIRTY_VIEW, DIRTY_FRAME_VIEW, DIRTY_FORM_VIEW);
		ViewChannel document = openDocumentWithForm(outer);
		FormControl form = editForm(2);
		Object pathBefore = path(outer).get();

		try {
			document.set(null);
			fail("The frame holding unsaved input must not be left silently.");
		} catch (ChannelVetoException ex) {
			assertEquals(List.of(form), ex.getDirtyHandlers());
		}
		assertEquals("A", document.get());
		assertSame(pathBefore, path(outer).get());
	}

	/**
	 * Without unsaved input, another value of the channel replaces the followed frame and leaves the
	 * frame above it.
	 */
	public void testCleanFrameLetsValueThrough() throws Exception {
		ViewContext outer = display(DIRTY_VIEW, DIRTY_FRAME_VIEW, DIRTY_FORM_VIEW);
		ViewChannel document = openDocumentWithForm(outer);

		document.set("B");

		assertEquals(List.of(Map.of(DOCUMENT, "B")),
			asPath(path(outer).get()).stream().map(TileFrame::getParams).toList());
		assertEquals("Initial view and document frame are displayed.", 2, stackControl().displayedChildren().size());
	}

	/**
	 * The channel reports the unsaved input of a frame above the followed one, which any value
	 * would drop.
	 */
	public void testDirtyFrameIsReported() throws Exception {
		ViewContext outer = display(DIRTY_VIEW, DIRTY_FRAME_VIEW, DIRTY_FORM_VIEW);
		ViewChannel document = openDocumentWithForm(outer);
		assertEquals(List.of(), document.dirtyHandlers());

		FormControl form = editForm(2);

		assertEquals(List.of(form), document.dirtyHandlers());
	}

	/**
	 * Opens the document frame through its channel and the form frame on top of it.
	 *
	 * @return The channel the document frame follows.
	 */
	private ViewChannel openDocumentWithForm(ViewContext outer) {
		ViewChannel document = outer.resolveChannel(new ChannelRef(DOCUMENT));
		document.set("A");
		ViewChannel path = path(outer);
		List<TileFrame> frames = asPath(path.get());
		assertEquals(1, frames.size());
		path.set(List.of(frames.get(0),
			new TileFrame(FORM, DIRTY_FORM_VIEW, ResKey.text("Form"), Map.of(EDITED, new TransientObject() {
				// Nothing but the identity of the object is used.
			}))));
		assertEquals("Initial view, document and form frame are displayed.", 3, stackControl().displayedChildren().size());
		return document;
	}

	/**
	 * Enters input into the form of the frame at the given position of the stack, the initial view
	 * being position 0.
	 */
	private FormControl editForm(int position) {
		FormControl form = find(stackControl().displayedChildren().get(position), FormControl.class);
		assertNotNull("The frame displays a form.", form);
		form.enterEditMode();
		form.registerParticipant(new UnsavedInput());
		form.updateDirtyState();
		assertTrue("The form holds unsaved input.", form.isDirty());
		return form;
	}

	private ReactTileStackControl stackControl() {
		return find(_root, ReactTileStackControl.class);
	}

	private static <T> T find(ReactControl control, Class<T> kind) {
		if (kind.isInstance(control)) {
			return kind.cast(control);
		}
		for (ReactControl child : control.displayedChildren()) {
			T found = find(child, kind);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	private static ViewChannel path(ViewContext outer) {
		return outer.resolveChannel(new ChannelRef("navPath"));
	}

	@SuppressWarnings("unchecked")
	private static List<TileFrame> asPath(Object value) {
		return (List<TileFrame>) value;
	}

	/**
	 * Displays the given view, with the given further views available to its stack.
	 *
	 * @return The context of the displayed view.
	 */
	private ViewContext display(String viewName, String... frameViews) throws Exception {
		_webapp = Files.createTempDirectory("tl-tile-stack-follow").toFile();
		File views = new File(_webapp, ViewLoader.VIEW_BASE_PATH.substring(1));
		views.mkdirs();
		copyFixture(viewName, new File(views, viewName));
		for (String fixture : frameViews) {
			copyFixture(fixture, new File(views, fixture));
		}
		_fileManagerBefore = FileManager.getInstanceOrNull();
		FileManager.setInstance(new DefaultFileManager(_webapp));

		_sseQueue = new SSEUpdateQueue();
		DefaultReactContext reactContext =
			new DefaultReactContext("", "test", _sseQueue, new ReactWindowRegistry("test")) {
				@Override
				public ModelScope getModelScope() {
					return null;
				}
			};
		ViewElement view = ViewLoader.getOrLoadView(ViewLoader.fullPath(viewName));
		ViewContext outer = new DefaultViewContext(reactContext, ViewLoader.fullPath(viewName));
		outer.setDirtyChannel(new DirtyChannel());
		_root = (ReactControl) view.createControl(outer);
		_root.attach();
		_root.write(new TagWriter());
		return outer;
	}

	@Override
	protected void tearDown() throws Exception {
		if (_sseQueue != null) {
			_sseQueue.shutdown();
		}
		if (_webapp != null) {
			FileManager.setInstance(_fileManagerBefore);
			FileUtilities.deleteR(_webapp);
		}
		super.tearDown();
	}

	/**
	 * Input the user typed into a form and has not saved.
	 */
	private static class UnsavedInput implements FormParticipant {

		@Override
		public boolean validate() {
			return true;
		}

		@Override
		public void persist(Transaction tx) {
			// Nothing to persist.
		}

		@Override
		public void cancel() {
			// Nothing to cancel.
		}

		@Override
		public void revealAll() {
			// No hidden errors.
		}

		@Override
		public boolean isDirty() {
			return true;
		}
	}

	private TileStackScope stack() throws ConfigurationException {
		FrameRoute root = FrameRoute.createGraph(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			"initial.view.xml", List.of(parse(DOCUMENT_FRAME), parse(ITEM_FRAME)));
		return new TileStackScope(_path, root, null, null, null, _view);
	}

	private ViewChannel channel(String name) {
		return _view.resolveChannel(new ChannelRef(name));
	}

	private static List<String> frameIds(TileStackScope scope) {
		return scope.getPath().stream().map(TileFrame::getFrameId).toList();
	}

	private static RouteMatch match(TileFrameRouteParticipant participant, String url) {
		for (RoutePattern pattern : participant.declaredRoutes()) {
			RouteMatch match = pattern.match(url);
			if (match != null) {
				return match;
			}
		}
		throw new AssertionError("No route of the participant matches '" + url + "'.");
	}

	private static FrameRouteConfig parse(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestTileStackFollow.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(FRAME, TypedConfiguration.getConfigurationDescriptor(FrameRouteConfig.class)));
		reader.setSource(CharacterContents.newContent(xml));
		FrameRouteConfig result = (FrameRouteConfig) reader.read();
		context.checkErrors();
		return result;
	}

	private static void copyFixture(String name, File target) throws IOException {
		try (InputStream in = TestTileStackFollow.class.getResourceAsStream(name)) {
			assertNotNull("Missing fixture: " + name, in);
			Files.copy(in, Path.of(target.toURI()), StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/**
	 * Test suite requiring the {@link TypeIndex}, plus the {@link SchedulerService} the event
	 * stream's heartbeat is scheduled on.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestTileStackFollow.class,
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE,
				SchedulerService.Module.INSTANCE, CommandCliqueService.Module.INSTANCE,
				CommandGroupRegistry.Module.INSTANCE));
	}
}
