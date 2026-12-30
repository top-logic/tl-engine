/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DerivedViewChannel;
import com.top_logic.layout.view.channel.ObservingChannels;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.DisplaySwitchElement;
import com.top_logic.model.listen.ModelScope;

/**
 * Tests that a {@link DisplaySwitchElement} shows the content of the window's current
 * {@link DisplayClass} and swaps it when the display class changes.
 */
public class TestDisplaySwitchElement extends TestCase {

	/** A display switch with a {@link DisplayProbe} in each of its two branches. */
	private static final String BOTH_FIXTURE = "test-display-switch.xml";

	/** A display switch with content for the regular display class only. */
	private static final String REGULAR_ONLY_FIXTURE = "test-display-switch-regular-only.xml";

	/** Name of the channel of the enclosing view that the probes read. */
	private static final String VALUE_CHANNEL = "value";

	/** The {@link DisplayProbe#NAME} of the probe in the regular branch of the fixtures. */
	private static final String REGULAR = "regular";

	/** The {@link DisplayProbe#NAME} of the probe in the compact branch of the fixtures. */
	private static final String COMPACT = "compact";

	/** Every {@link DisplayProbe} built, in build order. */
	static final List<Probed> PROBED = new ArrayList<>();

	private DisplayClassModel _display;

	private DefaultViewChannel _value;

	private ViewContext _viewContext;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		PROBED.clear();
		_display = new DisplayClassModel();
		_value = new DefaultViewChannel(VALUE_CHANNEL);
	}

	@Override
	protected void tearDown() throws Exception {
		PROBED.clear();
		_display = null;
		_value = null;
		_viewContext = null;
		super.tearDown();
	}

	/**
	 * Tests that only the content of the current display class is built.
	 */
	public void testOnlyActiveBranchIsBuilt() throws Exception {
		ReactControl control = createSwitch(BOTH_FIXTURE);

		assertEquals(List.of(REGULAR), probedNames());
		assertFalse(control.isHidden());
		assertFalse(PROBED.get(0)._control().isDisposed());
	}

	/**
	 * Tests that the content of a narrow window is built from the start when the window is already
	 * narrow.
	 */
	public void testStartsCompact() throws Exception {
		_display.setDisplayClass(DisplayClass.COMPACT);
		createSwitch(BOTH_FIXTURE);

		assertEquals(List.of(COMPACT), probedNames());
	}

	/**
	 * Tests that every change of the display class builds the content of the new display class and
	 * disposes the content shown before.
	 */
	public void testSwapRebuildsAndDisposes() throws Exception {
		ReactControl control = createSwitch(BOTH_FIXTURE);
		ReactControl firstRegular = PROBED.get(0)._control();

		_display.setDisplayClass(DisplayClass.COMPACT);
		assertEquals(List.of(REGULAR, COMPACT), probedNames());
		assertTrue("The regular content is disposed when the window gets narrow.", firstRegular.isDisposed());
		ReactControl compact = PROBED.get(1)._control();
		assertFalse(compact.isDisposed());

		_display.setDisplayClass(DisplayClass.REGULAR);
		assertEquals(List.of(REGULAR, COMPACT, REGULAR), probedNames());
		assertTrue("The compact content is disposed when the window gets wide.", compact.isDisposed());
		ReactControl secondRegular = PROBED.get(2)._control();
		assertNotSame("The regular content is built anew.", firstRegular, secondRegular);
		assertFalse(secondRegular.isDisposed());
		assertFalse(control.isDisposed());
	}

	/**
	 * Tests that the branches get personalization keys of their own.
	 */
	public void testBranchPersonalizationKeys() throws Exception {
		createSwitch(BOTH_FIXTURE);
		_display.setDisplayClass(DisplayClass.COMPACT);

		assertEquals("view.display-switch.regular", PROBED.get(0)._personalizationKey());
		assertEquals("view.display-switch.compact", PROBED.get(1)._personalizationKey());
	}

	/**
	 * Tests that a value of a channel of the enclosing view survives a swap and is seen by the
	 * content built for the new display class.
	 */
	public void testChannelValueSurvivesSwap() throws Exception {
		createSwitch(BOTH_FIXTURE);
		assertSame(_value, PROBED.get(0)._channel());

		Object selection = "selected";
		_value.set(selection);
		_display.setDisplayClass(DisplayClass.COMPACT);

		Probed compact = PROBED.get(1);
		assertSame("The compact content reads the channel of the enclosing view.", _value, compact._channel());
		assertSame("The compact content sees the value set before the swap.", selection, compact._valueAtBuild());
	}

	/**
	 * Tests that a display class without content hides the switch.
	 */
	public void testMissingBranchHides() throws Exception {
		ReactControl control = createSwitch(REGULAR_ONLY_FIXTURE);
		assertFalse(control.isHidden());

		_display.setDisplayClass(DisplayClass.COMPACT);
		assertTrue("Without compact content, the switch is hidden in a narrow window.", control.isHidden());

		_display.setDisplayClass(DisplayClass.REGULAR);
		assertFalse("The regular content is shown again.", control.isHidden());
	}

	/**
	 * Tests that setting the display class already shown builds nothing.
	 */
	public void testSameDisplayClassDoesNotRebuild() throws Exception {
		createSwitch(BOTH_FIXTURE);

		_display.setDisplayClass(DisplayClass.REGULAR);

		assertEquals(List.of(REGULAR), probedNames());
	}

	/**
	 * Tests that a disposed switch stops listening to the display class.
	 */
	public void testDisposedSwitchIgnoresDisplayClass() throws Exception {
		ReactControl control = createSwitch(BOTH_FIXTURE);
		control.cleanupTree();
		assertTrue(PROBED.get(0)._control().isDisposed());

		_display.setDisplayClass(DisplayClass.COMPACT);
		assertEquals(List.of(REGULAR), probedNames());
	}

	/**
	 * Tests that a switch on a page that is not displayed builds nothing when the display class
	 * changes, and builds the other content exactly once when the page is displayed again.
	 */
	public void testCoveredSwitchIsBuiltWhenDisplayedAgain() throws Exception {
		ReactControl control = createSwitch(BOTH_FIXTURE);
		ReactControl regular = PROBED.get(0)._control();

		control.detach();
		_display.setDisplayClass(DisplayClass.COMPACT);
		assertEquals("Nothing is built while the page is covered.", List.of(REGULAR), probedNames());
		assertFalse(regular.isDisposed());

		control.attach();
		assertEquals(List.of(REGULAR, COMPACT), probedNames());
		assertTrue(regular.isDisposed());
		assertTrue(PROBED.get(1)._control().isAttached());

		control.detach();
		control.attach();
		assertEquals("Without a change, the content stays.", List.of(REGULAR, COMPACT), probedNames());

		_display.setDisplayClass(DisplayClass.REGULAR);
		assertEquals("A displayed switch follows at once.", List.of(REGULAR, COMPACT, REGULAR), probedNames());
	}

	/**
	 * Tests that a window that has its former width again when the page is displayed keeps the content.
	 */
	public void testCoveredSwitchKeepsContentForFormerWidth() throws Exception {
		ReactControl control = createSwitch(BOTH_FIXTURE);

		control.detach();
		_display.setDisplayClass(DisplayClass.COMPACT);
		_display.setDisplayClass(DisplayClass.REGULAR);
		control.attach();

		assertEquals(List.of(REGULAR), probedNames());
		assertTrue(PROBED.get(0)._control().isAttached());
	}

	/**
	 * Tests that a switch built for a page that is not displayed yet follows the display class when
	 * the page is displayed for the first time.
	 */
	public void testSwitchNotDisplayedYet() throws Exception {
		ReactControl control = newSwitch(BOTH_FIXTURE, _value);

		_display.setDisplayClass(DisplayClass.COMPACT);
		assertEquals(List.of(REGULAR), probedNames());

		control.attach();
		assertEquals(List.of(REGULAR, COMPACT), probedNames());
	}

	/**
	 * Tests that the content built when the page is displayed again reads the current value of a
	 * channel observing the model, whether the switch is the outermost control of the view declaring
	 * the channel or stands inside of it.
	 */
	public void testCoveredSwitchReadsCurrentChannelValue() throws Exception {
		for (boolean outermost : new boolean[] { true, false }) {
			PROBED.clear();
			_display.setDisplayClass(DisplayClass.REGULAR);
			String[] stored = { "old" };
			DerivedViewChannel observing = new DerivedViewChannel(VALUE_CHANNEL);
			observing.bind(List.of(), values -> stored[0]);
			ReactControl control = newSwitch(BOTH_FIXTURE, observing);
			ReactControl root = outermost ? control : new ReactStackControl(_viewContext, List.of(control));
			ObservingChannels.observeWhileDisplayed(root, List.of(observing), _viewContext);
			root.attach();

			root.detach();
			stored[0] = "new";
			_display.setDisplayClass(DisplayClass.COMPACT);
			root.attach();

			assertEquals(List.of(REGULAR, COMPACT), probedNames());
			assertEquals("Outermost: " + outermost, "new", PROBED.get(1)._valueAtBuild());
			root.cleanupTree();
		}
	}

	private static List<String> probedNames() {
		return PROBED.stream().map(Probed::_name).toList();
	}

	/** The displayed control of the given fixture. */
	private ReactControl createSwitch(String resource) throws Exception {
		ReactControl result = newSwitch(resource, _value);
		result.attach();
		return result;
	}

	/** The control of the given fixture, not displayed yet. */
	private ReactControl newSwitch(String resource, ViewChannel value) throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestDisplaySwitchElement.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(
			"display-switch", TypedConfiguration.getConfigurationDescriptor(DisplaySwitchElement.Config.class)));
		reader.setSource(new ClassRelativeBinaryContent(TestDisplaySwitchElement.class, resource));
		DisplaySwitchElement.Config config = (DisplaySwitchElement.Config) reader.read();
		context.checkErrors();
		UIElement element = context.getInstance(config);
		context.checkErrors();

		_viewContext = new DefaultViewContext(new DefaultReactContext("", "test", new SSEUpdateQueue(),
			new ReactWindowRegistry("test")) {
			@Override
			public DisplayClassModel getDisplayClassModel() {
				return _display;
			}

			@Override
			public ModelScope getModelScope() {
				return null;
			}
		});
		_viewContext.registerChannel(VALUE_CHANNEL, value);
		return (ReactControl) element.createControl(_viewContext);
	}

	/**
	 * What a {@link DisplayProbe} saw when it was built.
	 *
	 * @param _name
	 *        The {@link DisplayProbe.Config#getName() name} of the probe.
	 * @param _personalizationKey
	 *        The personalization key of the context the probe was built in.
	 * @param _channel
	 *        The channel {@link #VALUE_CHANNEL} resolved to in that context.
	 * @param _valueAtBuild
	 *        The value of that channel when the probe was built.
	 * @param _control
	 *        The control built by the probe.
	 */
	record Probed(String _name, String _personalizationKey, Object _channel, Object _valueAtBuild,
			ReactControl _control) {
	}

	/**
	 * Element recording the context it is built in, see {@link Probed}.
	 */
	public static class DisplayProbe implements UIElement {

		/** Configuration name for {@link Config#getName()}. */
		public static final String NAME = "name";

		/**
		 * Configuration of a {@link DisplayProbe}.
		 */
		@TagName("test-display-probe")
		public interface Config extends UIElement.Config {

			@Override
			@ClassDefault(DisplayProbe.class)
			Class<? extends UIElement> getImplementationClass();

			/**
			 * The name the probe records its build under.
			 */
			@Name(NAME)
			@Mandatory
			String getName();
		}

		private final String _name;

		/**
		 * Creates a {@link DisplayProbe}.
		 */
		@CalledByReflection
		public DisplayProbe(InstantiationContext context, Config config) {
			_name = config.getName();
		}

		@Override
		public IReactControl createControl(ViewContext context) {
			var channel = context.resolveChannel(new ChannelRef(VALUE_CHANNEL));
			ReactStackControl result = new ReactStackControl(context, List.of());
			PROBED.add(new Probed(_name, context.getPersonalizationKey(), channel, channel.get(), result));
			return result;
		}
	}

	/**
	 * Test suite requiring the {@link TypeIndex} module, through which the elements are found.
	 */
	public static Test suite() {
		return ServiceTestSetup.createSetup(TestDisplaySwitchElement.class, TypeIndex.Module.INSTANCE);
	}
}
