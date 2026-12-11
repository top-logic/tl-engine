/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.DefaultFileManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.BinaryContent;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactAlertControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.ReferenceElement;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelBindingConfig;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.util.Resources;

/**
 * Tests for {@link ReferenceElement} - the {@code <view-ref>} element: parsing, and the check that
 * the referenced view declares the bound channels.
 */
public class TestReferenceElement extends TestCase {

	/** The referenced view, declaring the channels {@code item} and {@code localOnly}. */
	private static final String CHILD_VIEW = "child-view.view.xml";

	/** The channel of the enclosing view. */
	private static final String PARENT_CHANNEL = "parentChannel";

	private File _webapp;

	private FileManager _fileManagerBefore;

	private SSEUpdateQueue _sseQueue;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_webapp = Files.createTempDirectory("tl-view-ref").toFile();
		File views = new File(_webapp, ViewLoader.VIEW_BASE_PATH.substring(1));
		views.mkdirs();
		try (InputStream in = TestReferenceElement.class.getResourceAsStream(CHILD_VIEW)) {
			assertNotNull("Missing fixture: " + CHILD_VIEW, in);
			Files.copy(in, Path.of(new File(views, CHILD_VIEW).toURI()), StandardCopyOption.REPLACE_EXISTING);
		}
		_fileManagerBefore = FileManager.getInstanceOrNull();
		FileManager.setInstance(new DefaultFileManager(_webapp));
		_sseQueue = new SSEUpdateQueue();
	}

	@Override
	protected void tearDown() throws Exception {
		_sseQueue.shutdown();
		FileManager.setInstance(_fileManagerBefore);
		FileUtilities.deleteR(_webapp);
		super.tearDown();
	}

	/**
	 * Tests that a channel the referenced view declares is bound to the channel of the enclosing
	 * view.
	 */
	public void testBindDeclaredChannel() throws Exception {
		ViewContext context = pageContext();
		ViewChannel parent = context.resolveChannel(new ChannelRef(PARENT_CHANNEL));

		ReactControl control =
			(ReactControl) viewRef("<bind channel='item' to='" + PARENT_CHANNEL + "'/>").createControl(context);
		assertNull("The view is shown.", find(control, ReactAlertControl.class));
		assertSame("The enclosing view's channel is shared.", parent,
			((ViewContext) control.getReactContext()).resolveChannel(new ChannelRef("item")));
	}

	/**
	 * Tests that a binding to a channel the referenced view does not declare shows the placeholder
	 * of a view that cannot be loaded.
	 */
	public void testBindUndeclaredChannel() throws Exception {
		ReactControl control =
			(ReactControl) viewRef("<bind channel='unknown' to='" + PARENT_CHANNEL + "'/>").createControl(pageContext());

		ReactAlertControl alert = find(control, ReactAlertControl.class);
		assertNotNull("A binding to an undeclared channel renders the error placeholder.", alert);
		String reason = Resources.getInstance().getString(
			I18NConstants.ERROR_UNDECLARED_CHANNEL__CHANNEL_VIEW.fill("unknown", ViewLoader.fullPath(CHILD_VIEW)));
		assertTrue("The placeholder names the channel and the view.", alert.getMessage().contains(reason));
	}

	private ViewContext pageContext() {
		ViewContext result = new DefaultViewContext(
			new DefaultReactContext("", "test", _sseQueue, new ReactWindowRegistry("test")));
		result.registerChannel(PARENT_CHANNEL, new DefaultViewChannel(PARENT_CHANNEL));
		return result;
	}

	private static ReferenceElement viewRef(String bindings) throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestReferenceElement.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap("view-ref",
			TypedConfiguration.getConfigurationDescriptor(ReferenceElement.Config.class)));
		reader.setSource(
			CharacterContents.newContent("<view-ref view='" + CHILD_VIEW + "'>" + bindings + "</view-ref>"));
		ReferenceElement.Config config = (ReferenceElement.Config) reader.read();
		context.checkErrors();
		ReferenceElement result = (ReferenceElement) context.getInstance(config);
		context.checkErrors();
		return result;
	}

	/**
	 * Tests that a view-ref element with bindings is parsed from XML.
	 */
	public void testParseViewRef() throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestReferenceElement.class);

		Map<String, ConfigurationDescriptor> descriptors = Collections.singletonMap(
			"view", TypedConfiguration.getConfigurationDescriptor(ViewElement.Config.class));

		BinaryContent source = new ClassRelativeBinaryContent(TestReferenceElement.class,
			"test-view-ref.view.xml");

		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		reader.setSource(source);
		ViewElement.Config config = (ViewElement.Config) reader.read();
		context.checkErrors();

		// The content should be a ReferenceElement.
		assertTrue("Content should be ReferenceElement config",
			config.getContent() instanceof ReferenceElement.Config);

		ReferenceElement.Config refConfig = (ReferenceElement.Config) config.getContent();
		assertEquals("View path", "child-view.view.xml", refConfig.getView().getPath());

		// Verify bindings.
		assertEquals("Should have one binding", 1, refConfig.getBindings().size());
		ChannelBindingConfig binding = refConfig.getBindings().get(0);
		assertEquals("Binding child channel", "item", binding.getChannel());
		assertEquals("Binding parent ref", new ChannelRef("parentChannel"), binding.getTo());

		// Verify instantiation.
		UIElement element = context.getInstance(config);
		context.checkErrors();
		assertNotNull("UIElement tree should be instantiated", element);
	}

	/**
	 * Tests that a view-ref without bindings is parsed.
	 */
	public void testParseViewRefNoBindings() throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestReferenceElement.class);

		Map<String, ConfigurationDescriptor> descriptors = Collections.singletonMap(
			"view", TypedConfiguration.getConfigurationDescriptor(ViewElement.Config.class));

		BinaryContent source = new ClassRelativeBinaryContent(TestReferenceElement.class,
			"test-view-ref-no-bindings.view.xml");

		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		reader.setSource(source);
		ViewElement.Config config = (ViewElement.Config) reader.read();
		context.checkErrors();

		ReferenceElement.Config refConfig = (ReferenceElement.Config) config.getContent();
		assertEquals("View path", "child-view.view.xml", refConfig.getView().getPath());
		assertTrue("Should have no bindings", refConfig.getBindings().isEmpty());
	}

	private static <T extends ReactControl> T find(ReactControl control, Class<T> type) {
		if (type.isInstance(control)) {
			return type.cast(control);
		}
		for (ReactControl child : control.displayedChildren()) {
			T result = find(child, type);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/**
	 * Test suite requiring the {@link TypeIndex}, the resources the messages are resolved with, the
	 * {@link ThemeFactory} the panel takes its icons from, and the {@link SchedulerService} the event
	 * stream's heartbeat is scheduled on.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestReferenceElement.class,
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE, SchedulerService.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE));
	}
}
