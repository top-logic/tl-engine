/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.DefaultFileManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ReferenceElement;
import com.top_logic.layout.view.UnknownChannelException;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.model.ModelService;

/**
 * Test for the window channels: declared by the {@code <app-shell>}, referenced with
 * {@link ChannelRef#WINDOW_PREFIX} from every view of the window, and fed by {@code <feed-channel>}
 * ({@link FeedChannelElement}, {@link ChannelFeeds}).
 */
public class TestWindowChannels extends BasicTestCase {

	/** The window channel the shell declares, typed. */
	private static final String X = "x";

	/** A window channel the shell derives from {@link #X}. */
	private static final String X_LABEL = "xLabel";

	/** The channel of a page holding what the page shows. */
	private static final String SELECTED = "selected";

	/** The referenced view of the binding test, declaring the channel {@link #ITEM}. */
	private static final String CHILD_VIEW = "test/window-channels/child.view.xml";

	/** The channel {@link #CHILD_VIEW} declares. */
	private static final String ITEM = "item";

	/** A channel of the view containing the shell that reads the window channel {@link #X}. */
	private static final String SEEN = "seen";

	/**
	 * A shell declaring {@link #X} and {@link #X_LABEL}, beside a local channel {@link #X} and a
	 * local channel {@link #SEEN} reading the window channel.
	 */
	private static final String SHELL = "<view>"
		+ "<channels><channel name='" + X + "'/>"
		+ "<derived-channel name='" + SEEN + "' inputs='window:" + X + "' expr='$" + X + "'/></channels>"
		+ "<app-shell>"
		+ "<window-channels>"
		+ "<channel name='" + X + "' type='tl.accounts:Person'/>"
		+ "<derived-channel name='" + X_LABEL + "' inputs='window:" + X + "' expr='$" + X + "'/>"
		+ "</window-channels>"
		+ "<content><stack/></content>"
		+ "</app-shell>"
		+ "</view>";

	/** A page feeding the window channel {@link #X} from its channel {@link #SELECTED}. */
	private static final String PAGE = "<view>"
		+ "<channels><channel name='" + SELECTED + "'/></channels>"
		+ "<feed-channel channel='window:" + X + "' inputs='" + SELECTED + "'/>"
		+ "</view>";

	private SSEUpdateQueue _sseQueue;

	private File _webapp;

	private FileManager _fileManagerBefore;

	private final List<ReactControl> _controls = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_sseQueue = new SSEUpdateQueue();
		_webapp = Files.createTempDirectory("tl-window-channels").toFile();
		File child = new File(_webapp, ViewLoader.fullPath(CHILD_VIEW).substring(1));
		child.getParentFile().mkdirs();
		Files.writeString(child.toPath(),
			"<view><channels><channel name='" + ITEM + "'/></channels><stack/></view>", StandardCharsets.UTF_8);
		_fileManagerBefore = FileManager.getInstanceOrNull();
		FileManager.setInstance(new DefaultFileManager(_webapp));
	}

	@Override
	protected void tearDown() throws Exception {
		for (ReactControl control : _controls) {
			control.cleanupTree();
		}
		_controls.clear();
		FileManager.setInstance(_fileManagerBefore);
		FileUtilities.deleteR(_webapp);
		_sseQueue.shutdown();
		super.tearDown();
	}

	/**
	 * The shell declares a typed window channel; every view of the window reaches it, a local
	 * channel of the same name is another channel, and a derived window channel follows it.
	 */
	public void testTheShellDeclaresWindowChannels() throws Exception {
		ViewContext shellContext = context();
		ReactControl shell = build(SHELL, shellContext);

		ViewChannel window = context().resolveChannel(ChannelRef.window(X));
		assertNotNull(window.getValueType());
		assertEquals("Person", window.getValueType().getName());

		ViewChannel local = shellContext.resolveChannel(new ChannelRef(X));
		assertNotSame("Local names and window names are separate namespaces.", window, local);

		window.set("person");
		assertNull("The local channel is not touched.", local.get());
		assertEquals("person", context().resolveChannel(ChannelRef.window(X_LABEL)).get());

		assertEquals("The view containing the shell reads the window channel.", "person",
			shellContext.resolveChannel(new ChannelRef(SEEN)).get());

		local.set("other");
		assertEquals("person", window.get());

		shell.cleanupTree();
		_controls.remove(shell);
		assertUnknown(ChannelRef.window(X));
	}

	/** Every place that takes a channel name as text accepts a window channel. */
	public void testChannelNamedAsText() throws Exception {
		build(SHELL, context());
		context().resolveChannel(ChannelRef.window(X)).set("event");

		assertEquals("event", ViewContext.channelValue(context(), "window:" + X));
		assertNull("A local name is not a window name.", ViewContext.channelValue(context(), X));
		assertNull(ViewContext.channelValue(context(), "window:undeclared"));
	}

	/** Without a shell and for a name the shell does not declare, a window reference is unknown. */
	public void testUnknownWindowChannel() throws Exception {
		assertUnknown(ChannelRef.window(X));
		try {
			build(PAGE, context());
			fail("A feed into a window channel no shell declares must fail.");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Unknown channel: 'window:" + X + "'"));
		}

		build(SHELL, context());
		assertUnknown(ChannelRef.window("undeclared"));

		ViewContext local = context();
		local.registerChannel("undeclared", new DefaultViewChannel("undeclared"));
		assertUnknown(local, ChannelRef.window("undeclared"));
	}

	/**
	 * A page reached without a binding feeds the window channel: the value comes when the page is
	 * displayed and goes when it leaves the screen.
	 */
	public void testThePageFeedsWhileOnScreen() throws Exception {
		build(SHELL, context());
		ViewChannel window = context().resolveChannel(ChannelRef.window(X));

		ViewContext pageContext = context();
		ReactControl page = buildDetached(PAGE, pageContext);
		ViewChannel selected = pageContext.resolveChannel(new ChannelRef(SELECTED));
		selected.set("order 1");
		assertNull("Built, not displayed yet.", window.get());

		page.attach();
		assertEquals("order 1", window.get());

		selected.set("order 2");
		assertEquals("A new selection follows.", "order 2", window.get());

		selected.set(null);
		assertNull("Nothing selected on the page.", window.get());

		selected.set(Set.of("order 3"));
		assertEquals("A selection of one object is that object.", "order 3", window.get());

		page.detach();
		assertNull("Another nav item, or a frame over the page.", window.get());

		selected.set("order 4");
		assertNull("A page that is not on screen writes nothing.", window.get());

		page.attach();
		assertEquals("Back on screen.", "order 4", window.get());

		page.cleanupTree();
		_controls.remove(page);
		assertNull("Disposed.", window.get());
	}

	/**
	 * Two pages on screen: the most recent value wins, and a page that leaves gives the channel back
	 * to the other one.
	 */
	public void testTwoWriters() throws Exception {
		build(SHELL, context());
		ViewChannel window = context().resolveChannel(ChannelRef.window(X));

		ViewContext leftContext = context();
		ReactControl left = build(PAGE, leftContext);
		ViewContext rightContext = context();
		ReactControl right = build(PAGE, rightContext);

		leftContext.resolveChannel(new ChannelRef(SELECTED)).set("venue");
		rightContext.resolveChannel(new ChannelRef(SELECTED)).set("room");
		assertEquals("room", window.get());

		leftContext.resolveChannel(new ChannelRef(SELECTED)).set("other venue");
		assertEquals("other venue", window.get());

		left.detach();
		assertEquals("The page still on screen.", "room", window.get());

		right.detach();
		assertNull(window.get());
	}

	/** A writer that wrote nothing neither clears the value of another one nor removes it on leaving. */
	public void testAWriterWithoutValueClearsNothing() throws Exception {
		build(SHELL, context());
		ViewChannel window = context().resolveChannel(ChannelRef.window(X));

		ViewContext fullContext = context();
		build(PAGE, fullContext);
		fullContext.resolveChannel(new ChannelRef(SELECTED)).set("invoice");

		ViewContext emptyContext = context();
		ReactControl empty = build(PAGE, emptyContext);
		assertEquals("invoice", window.get());

		emptyContext.resolveChannel(new ChannelRef(SELECTED)).set(Set.of("a", "b"));
		assertEquals("Several objects are no value.", "invoice", window.get());

		empty.detach();
		assertEquals("invoice", window.get());
		empty.cleanupTree();
		_controls.remove(empty);
		assertEquals("invoice", window.get());
	}

	/** {@code <feed-channel>} writes a plain channel of its view as well. */
	public void testFeedALocalChannel() throws Exception {
		ViewContext context = context();
		ReactControl view = build("<view>"
			+ "<channels><channel name='target'/><channel name='" + SELECTED + "'/></channels>"
			+ "<feed-channel channel='target' inputs='" + SELECTED + "'/>"
			+ "</view>", context);
		ViewChannel target = context.resolveChannel(new ChannelRef("target"));

		context.resolveChannel(new ChannelRef(SELECTED)).set("event");
		assertEquals("event", target.get());

		view.detach();
		assertNull(target.get());
	}

	/** A {@code <bind>} on a {@code <view-ref>} gives the referenced view the window channel. */
	public void testBindAWindowChannel() throws Exception {
		build(SHELL, context());
		ViewChannel window = context().resolveChannel(ChannelRef.window(X));

		ReferenceElement viewRef = read(ReferenceElement.Config.class, "view-ref",
			"<view-ref view='" + CHILD_VIEW + "'><bind channel='" + ITEM + "' to='window:" + X + "'/></view-ref>");
		ReactControl control = (ReactControl) viewRef.createControl(context());
		_controls.add(control);
		assertSame(window, ((ViewContext) control.getReactContext()).resolveChannel(new ChannelRef(ITEM)));
	}

	/** The textual form of a reference names its namespace. */
	public void testChannelRefFormat() throws Exception {
		ChannelRef window = ChannelRefFormat.INSTANCE.getValue("channel", "window:" + X);
		assertTrue(window.isWindow());
		assertEquals(X, window.getChannelName());
		assertEquals("window:" + X, ChannelRefFormat.INSTANCE.getSpecification(window));
		assertFalse(window.equals(new ChannelRef(X)));

		List<ChannelRef> refs = CommaSeparatedChannelRefs.INSTANCE.getValue("inputs", "a, window:b");
		assertEquals(List.of(new ChannelRef("a"), ChannelRef.window("b")), refs);

		try {
			ChannelRefFormat.INSTANCE.getValue("channel", "window:");
			fail("A window reference without a name must be refused.");
		} catch (ConfigurationException ex) {
			// Expected.
		}
	}

	/**
	 * The first input that holds one object wins. A set of one object is that object, a set of
	 * several names no single object and is skipped - the fed channel never gets a list.
	 */
	public void testTheFirstInputThatHoldsOneObjectWins() {
		assertEquals("document", FeedChannelControl.singleValueOf(Arrays.asList(null, "document")));
		assertEquals("section", FeedChannelControl.singleValueOf(List.of("section", "document")));
		assertEquals("row", FeedChannelControl.singleValueOf(List.of(Set.of("row"), "document")));
		assertEquals("document", FeedChannelControl.singleValueOf(List.of(Set.of("a", "b"), "document")));
		assertNull(FeedChannelControl.singleValueOf(Arrays.asList(Set.of(), null)));
	}

	private void assertUnknown(ChannelRef ref) {
		assertUnknown(context(), ref);
	}

	private static void assertUnknown(ViewContext context, ChannelRef ref) {
		assertFalse(context.hasChannel(ref));
		try {
			context.resolveChannel(ref);
			fail("Must be unknown: " + ref);
		} catch (UnknownChannelException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().startsWith("Unknown channel: '" + ref + "'"));
		}
	}

	private ViewContext context() {
		return new DefaultViewContext(
			new DefaultReactContext("", "test", _sseQueue, new ReactWindowRegistry("test")));
	}

	/** Builds the view in the given context and displays it. */
	private ReactControl build(String xml, ViewContext context) throws ConfigurationException {
		ReactControl result = buildDetached(xml, context);
		if (!result.isAttached()) {
			result.attach();
		}
		return result;
	}

	/** Builds the view in the given context without displaying it. */
	private ReactControl buildDetached(String xml, ViewContext context) throws ConfigurationException {
		ViewElement view = read(ViewElement.Config.class, "view", xml);
		IReactControl control = view.createControl(context);
		ReactControl result = (ReactControl) control;
		_controls.add(result);
		return result;
	}

	@SuppressWarnings("unchecked")
	private static <T> T read(Class<? extends ConfigurationItem> configType, String tag,
			String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestWindowChannels.class);
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(configType);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(tag, descriptor));
		reader.setSource(CharacterContents.newContent(xml));
		PolymorphicConfiguration<?> config = (PolymorphicConfiguration<?>) reader.read();
		context.checkErrors();
		T result = (T) context.getInstance(config);
		context.checkErrors();
		return result;
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The window channels belong to the sub-session the test runs in. The channel scripts
	 *           are compiled against the application model.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestWindowChannels.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE, ThemeFactory.Module.INSTANCE, SchedulerService.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE));
	}
}
