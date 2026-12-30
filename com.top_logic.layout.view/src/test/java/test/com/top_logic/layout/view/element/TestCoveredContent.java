/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.element.BuildProbe.Built;
import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.model.CommittedModelChanges.ScopedReactContext;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.reveal.ChildRevealer;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.DynamicViewElement;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelVetoException;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DerivedViewChannel;
import com.top_logic.layout.view.channel.ObservingChannels;
import com.top_logic.layout.view.channel.ViewChannel.VetoListener;
import com.top_logic.layout.view.element.StackElement;
import com.top_logic.layout.view.element.SwitchElement;
import com.top_logic.layout.view.element.TabBarElement;
import com.top_logic.layout.view.element.VisibleIfElement;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.layout.view.slot.control.SlotPlaceholderControl;
import com.top_logic.layout.view.wizard.ReactWizardControl;
import com.top_logic.layout.view.wizard.WizardElement;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;

/**
 * Tests that the elements choosing their content by a channel - {@code <switch>},
 * {@code <visible-if>}, {@code <dynamic-view>} and {@code <wizard>} - build nothing while their page
 * is covered by another one, and build what is needed once when it is displayed again.
 */
public class TestCoveredContent extends AbstractModelAccessTest {

	private static final Map<String, Class<? extends UIElement.Config>> TAGS = Map.of(
		"stack", StackElement.Config.class,
		"switch", SwitchElement.Config.class,
		"visible-if", VisibleIfElement.Config.class,
		DynamicViewElement.Config.TAG_NAME, DynamicViewElement.Config.class,
		"tab-bar", TabBarElement.Config.class,
		"wizard", WizardElement.Config.class);

	private static final String SWITCH = """
		<switch input="value">
			<case test="$value == 'a'">
				<test-build-probe name="a" input="stored"/>
			</case>
			<case test="$value == 'b'">
				<test-build-probe name="b" input="stored"/>
			</case>
		</switch>
		""";

	private static final String REBUILD = """
		<switch input="value" rebuild="true">
			<default>
				<test-build-probe name="content" input="value"/>
			</default>
		</switch>
		""";

	private static final String VISIBLE_IF = """
		<visible-if input="value" expr="$value != null">
			<test-build-probe name="content" input="stored"/>
		</visible-if>
		""";

	private static final String DYNAMIC_VIEW = """
		<dynamic-view inputs="value" view="$value">
			<bind channel="item" to="stored"/>
		</dynamic-view>
		""";

	private static final String WIZARD = """
		<wizard current-step="value" progress="false">
			<step id="a" label="wizard.welcome">
				<test-build-probe name="a" input="stored"/>
			</step>
			<dynamic-steps steps="questions">
				<test-build-probe name="question" input="element"/>
			</dynamic-steps>
			<step id="b" label="wizard.summary">
				<test-build-probe name="b" input="stored"/>
			</step>
		</wizard>
		""";

	private GlobalModelEventForwarder _scope;

	private ViewContext _context;

	private DefaultViewChannel _value;

	private DefaultViewChannel _questions;

	/** The value the channel {@code stored} computes, which nobody announces while it is covered. */
	private Object _stored;

	private ReactControl _page;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		BuildProbe.BUILT.clear();
		_scope = CommittedModelChanges.modelScope();
		_context = new DefaultViewContext(new ScopedReactContext(_scope));
		_value = new DefaultViewChannel("value");
		_questions = new DefaultViewChannel("questions");
		_context.registerChannel("value", _value);
		_context.registerChannel("questions", _questions);
		_context.registerChannel("inner", new DefaultViewChannel("inner"));
		_stored = "old";
	}

	@Override
	protected void tearDown() throws Exception {
		if (_page != null) {
			_page.cleanupTree();
			_page = null;
		}
		BuildProbe.BUILT.clear();
		_context = null;
		_scope = null;
		_value = null;
		_questions = null;
		_stored = null;
		super.tearDown();
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	/**
	 * Tests that a covered {@code <switch>} builds nothing, and builds the content of the matching
	 * case once when it is displayed again, over the current values of the channels.
	 */
	public void testSwitch() throws Exception {
		assertWaits(SWITCH, "a", "b");
	}

	/**
	 * Tests that a covered {@code <visible-if>} builds nothing, and shows its content when it is
	 * displayed again.
	 */
	public void testVisibleIf() throws Exception {
		ReactControl control = display(VISIBLE_IF);
		assertTrue(control.isHidden());

		_page.detach();
		_stored = "new";
		_value.set("x");
		assertEquals(List.of(), BuildProbe.names());

		_page.attach();
		assertFalse(control.isHidden());
		assertEquals(List.of("content"), BuildProbe.names());
		assertEquals("new", BuildProbe.last().value());
	}

	/**
	 * Tests that a covered {@code <dynamic-view>} builds nothing, and builds the view needed once when
	 * it is displayed again, over the current values of the channels.
	 */
	public void testDynamicView() throws Exception {
		assertWaits(DYNAMIC_VIEW, view("a"), view("b"));
	}

	/**
	 * Tests that a covered {@code <wizard>} builds nothing, and builds the step needed once when it
	 * is displayed again, over the current values of the channels.
	 */
	public void testWizard() throws Exception {
		assertWaits(WIZARD, "a", "b");
	}

	/**
	 * Switches from a content named <code>a</code> to one named <code>b</code> while the element is
	 * covered, both as the outermost control of its view and inside of another control.
	 */
	private void assertWaits(String xml, Object a, Object b) throws Exception {
		for (boolean outermost : new boolean[] { true, false }) {
			BuildProbe.BUILT.clear();
			_stored = "old";
			_value.set(a);
			display(xml, outermost);
			assertEquals(List.of("a"), BuildProbe.names());
			Built former = BuildProbe.last();

			_page.detach();
			_stored = "new";
			_value.set(b);
			_value.set(a);
			_value.set(b);
			assertEquals("Nothing is built while the page is covered.", List.of("a"), BuildProbe.names());

			_page.attach();
			assertEquals("The content needed is built once.", List.of("a", "b"), BuildProbe.names());
			assertEquals("The content is built over the current value, outermost: " + outermost, "new",
				BuildProbe.last().value());
			assertTrue(BuildProbe.last().control().isAttached());
			assertTrue(former.control().isDisposed());

			_page.detach();
			_page.attach();
			assertEquals("Without a change, the content stays.", List.of("a", "b"), BuildProbe.names());

			_value.set(a);
			assertEquals("A displayed element follows at once.", List.of("a", "b", "a"), BuildProbe.names());
			_page.cleanupTree();
		}
	}

	/**
	 * Tests that a value that is written while the page is covered, and is back when the page is
	 * displayed again, builds the content once over the current values: the former content was given up
	 * when it stopped fitting.
	 */
	public void testFormerValueWritten() throws Exception {
		assertBuildsOnce(SWITCH, "a", "b");
		assertBuildsOnce(DYNAMIC_VIEW, view("a"), view("b"));
		assertBuildsOnce(WIZARD, "a", "b");
	}

	private void assertBuildsOnce(String xml, Object a, Object b) throws Exception {
		BuildProbe.BUILT.clear();
		_stored = "old";
		_value.set(a);
		display(xml);

		_page.detach();
		_stored = "new";
		_value.set(b);
		_value.set(a);
		_page.attach();

		assertEquals(xml, List.of("a", "a"), BuildProbe.names());
		assertEquals("new", BuildProbe.last().value());
		assertTrue(BuildProbe.last().control().isAttached());
		_page.cleanupTree();
	}

	/**
	 * Tests that a change of the input object, which no channel announces, is compared when the page is
	 * displayed again: the content stays where it still fits then, and is exchanged otherwise.
	 */
	public void testInputObjectChanged() throws Exception {
		TLObject category = newObject(qualified(CATEGORY), "a");
		_value.set(category);
		display("""
			<switch input="value">
				<case test="$value.get(`TestViewModelAccess:Category#name`) == 'a'">
					<test-build-probe name="a" input="stored"/>
				</case>
				<default>
					<test-build-probe name="other" input="stored"/>
				</default>
			</switch>
			""");
		assertEquals(List.of("a"), BuildProbe.names());

		_page.detach();
		changeName(category, "b");
		changeName(category, "a");
		_page.attach();
		assertEquals("The content still fits.", List.of("a"), BuildProbe.names());

		_page.detach();
		_stored = "new";
		changeName(category, "b");
		_page.attach();
		assertEquals(List.of("a", "other"), BuildProbe.names());
		assertEquals("new", BuildProbe.last().value());
	}

	private void changeName(TLObject object, String name) {
		try (Transaction tx = kb().beginTransaction()) {
			object.tUpdateByName(NAME, name);
			tx.commit();
		}
		_scope.synthesizeModelEvents();
	}

	/**
	 * Tests that unsaved input in covered content objects to a value the content does not fit at the
	 * moment of the change, and that the content is kept until the user decided.
	 */
	public void testUnsavedInputVetoesWhileCovered() throws Exception {
		_value.set("a");
		display(SWITCH);
		Built content = BuildProbe.last();
		StateHandler unsaved = new UnsavedInput();
		VetoListener veto = (sender, oldValue, newValue) -> unsaved.isDirty() ? List.of(unsaved) : List.of();
		_value.addVetoListener(veto);

		_page.detach();
		try {
			_value.set("b");
			fail("The unsaved input vetoes the change.");
		} catch (ChannelVetoException ex) {
			assertFalse(content.control().isDisposed());
			_page.attach();
			assertEquals("The input is still displayed.", List.of("a"), BuildProbe.names());
			_page.detach();

			unsaved.executeDiscard();
			ex.getContinuation().run();
		}
		assertTrue(content.control().isDisposed());
		_page.attach();
		assertEquals(List.of("a", "b"), BuildProbe.names());
	}

	/** Unsaved input that is saved or discarded. */
	private static final class UnsavedInput implements StateHandler {

		private boolean _dirty = true;

		UnsavedInput() {
			// Dirty from the start.
		}

		@Override
		public boolean isDirty() {
			return _dirty;
		}

		@Override
		public boolean hasErrors() {
			return false;
		}

		@Override
		public void executeSave() {
			_dirty = false;
		}

		@Override
		public void executeDiscard() {
			_dirty = false;
		}

		@Override
		public String getDescription() {
			return "unsaved input";
		}
	}

	/**
	 * Tests that a container in content that was needed while its page was covered is found as soon as
	 * the page is revealed, as the walk to a displayed object does it.
	 */
	public void testRevealIntoCoveredContent() throws Exception {
		_value.set("a");
		_questions.set(List.of("q1", "q2"));
		ReactControl tabs = display("""
			<tab-bar>
				<tab id="first" label="wizard.welcome">
					<test-build-probe name="first" input="stored"/>
				</tab>
				<tab id="second" label="wizard.summary">
					<switch input="value">
						<case test="$value == 'b'">
							<wizard id="inner" current-step="inner" progress="false">
								<dynamic-steps steps="questions">
									<test-build-probe name="question" input="element"/>
								</dynamic-steps>
							</wizard>
						</case>
					</switch>
				</tab>
			</tab-bar>
			""");
		((ChildRevealer) tabs).revealChild("second");
		((ChildRevealer) tabs).revealChild("first");

		_value.set("b");
		assertEquals(List.of("first"), BuildProbe.names());

		((ChildRevealer) tabs).revealChild("second");
		ReactWizardControl inner = find(tabs, ReactWizardControl.class);
		assertNotNull("The container is there once the page is revealed.", inner);
		inner.revealChild("q2");
		assertEquals("q2", BuildProbe.last().value());
		assertTrue(BuildProbe.last().control().isAttached());
	}

	/**
	 * Tests that a slot shows what content chosen while its page was covered contributes to it from the
	 * moment the page is displayed, and nothing of content that was given up.
	 */
	public void testSlotContributionOfCoveredContent() throws Exception {
		_value.set("a");
		ReactControl stack = display("""
			<stack>
				<slot name="actions"/>
				<tab-bar>
					<tab id="first" label="wizard.welcome"/>
					<tab id="second" label="wizard.summary">
						<switch input="value">
							<case test="$value == 'a'">
								<slot-content to="actions"><test-build-probe name="a" input="stored"/></slot-content>
							</case>
							<case test="$value == 'b'">
								<slot-content to="actions"><test-build-probe name="b" input="stored"/></slot-content>
							</case>
						</switch>
					</tab>
				</tab-bar>
			</stack>
			""");
		SlotPlaceholderControl slot = find(stack, SlotPlaceholderControl.class);
		ChildRevealer tabs = find(stack, ReactTabBarControl.class);

		tabs.revealChild("second");
		assertEquals(List.of(BuildProbe.last().control()), contributed(slot));
		assertEquals(List.of("a"), BuildProbe.names());

		tabs.revealChild("first");
		_value.set("b");
		assertEquals("Hidden content contributes nothing.", List.of(), contributed(slot));

		tabs.revealChild("second");
		assertEquals(List.of("a", "b"), BuildProbe.names());
		assertEquals(List.of(BuildProbe.last().control()), contributed(slot));
	}

	private static List<ReactControl> contributed(SlotPlaceholderControl slot) {
		slot.createDisplayedContent();
		return slot.visibleChildren();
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
	 * Tests that the content of a unit with an access check is built when its page is displayed again,
	 * where the object the user may see arrived while the page was covered, and that content the user
	 * may not see anymore is given up at once.
	 */
	public void testAccessCheckedUnit() throws Exception {
		becomeUser(_responsible);
		_value.set(_project);
		display("""
			<tab-bar>
				<tab id="guarded" label="wizard.welcome">
					<access-control
						denied="placeholder"
						inputs="value"
						object="$value"
						operation="Finish"
						type="TestViewModelAccess:Project"
					/>
					<test-build-probe name="content" input="stored"/>
				</tab>
			</tab-bar>
			""");
		assertEquals(List.of("content"), BuildProbe.names());
		Built content = BuildProbe.last();

		_page.detach();
		_value.set(_otherProject);
		assertTrue(content.control().isDisposed());
		_stored = "new";
		_value.set(_project);
		assertEquals("Nothing is built while the page is covered.", List.of("content"), BuildProbe.names());

		_page.attach();
		assertEquals(List.of("content", "content"), BuildProbe.names());
		assertEquals("new", BuildProbe.last().value());
		assertTrue(BuildProbe.last().control().isAttached());
	}

	/**
	 * Tests that content which does not fit the value anymore is not told this value while it is
	 * covered: it must not evaluate anything over a value it is not built for.
	 */
	public void testFormerContentMissesOtherValue() throws Exception {
		_value.set("former");
		display(REBUILD);
		Built former = BuildProbe.last();

		_page.detach();
		_value.set("other");

		assertEquals(List.of(), former.heard());
	}

	/**
	 * Tests that a wizard whose displayed step is deleted while its page is covered builds no step of
	 * the deleted object, and shows its first step when the page is displayed again.
	 */
	public void testWizardStepDeletedWhileCovered() throws Exception {
		TLObject kept = newObject(qualified(CATEGORY), "kept");
		TLObject deleted = newObject(qualified(CATEGORY), "deleted");
		_questions.set(List.of(kept, deleted));
		_value.set(deleted);
		ReactWizardControl wizard = (ReactWizardControl) display(WIZARD);
		assertEquals(4, wizard.steps().size());
		assertSame(deleted, BuildProbe.last().value());

		_page.detach();
		try (Transaction tx = kb().beginTransaction()) {
			deleted.tDelete();
			tx.commit();
		}
		_scope.synthesizeModelEvents();
		assertEquals(List.of("question"), BuildProbe.names());

		_page.attach();
		assertEquals(3, wizard.steps().size());
		assertEquals(List.of("question", "a"), BuildProbe.names());
	}

	/**
	 * Tests that a wizard keeps offering its steps as they are now while its page is covered, without
	 * building any of them.
	 */
	public void testWizardSequenceWhileCovered() throws Exception {
		_questions.set(List.of("q1"));
		_value.set("q1");
		ReactWizardControl wizard = (ReactWizardControl) display(WIZARD);

		_page.detach();
		_questions.set(List.of("q1", "q2"));
		wizard.getScope().next();
		assertEquals("The action moves to the step it created.", "q2", _value.get());
		assertEquals("Nothing is built while the page is covered.", List.of("question"), BuildProbe.names());

		_page.attach();
		assertEquals(List.of("question", "question"), BuildProbe.names());
		assertEquals("q2", BuildProbe.last().value());
	}

	/**
	 * Tests that the elements follow their channel at once before their page is displayed for the first
	 * time: revealing an object there walks through the content built for it.
	 */
	public void testFollowsBeforeFirstDisplay() throws Exception {
		assertFollowsBeforeFirstDisplay(SWITCH, "a", "b");
		assertFollowsBeforeFirstDisplay(DYNAMIC_VIEW, view("a"), view("b"));
		assertFollowsBeforeFirstDisplay(WIZARD, "a", "b");
	}

	private void assertFollowsBeforeFirstDisplay(String xml, Object a, Object b) throws Exception {
		BuildProbe.BUILT.clear();
		_value.set(a);
		ReactControl control = create(xml, true);

		_value.set(b);

		assertEquals(xml, List.of("a", "b"), BuildProbe.names());
		control.cleanupTree();
	}

	private static ViewElement.Config view(String name) throws Exception {
		return ViewLoader.parseConfig(List.of(CharacterContents.newContent("""
			<view>
				<channels>
					<channel name="item"/>
				</channels>
				<test-build-probe name="%s" input="item"/>
			</view>
			""".formatted(name))));
	}

	private ReactControl display(String xml) throws Exception {
		return display(xml, false);
	}

	/**
	 * Displays the given element in a view of its own.
	 */
	private ReactControl display(String xml, boolean outermost) throws Exception {
		ReactControl result = create(xml, outermost);
		_page.attach();
		return result;
	}

	/**
	 * Creates the control of the given element in a view declaring the channel <code>stored</code>.
	 *
	 * @param outermost
	 *        Whether the control is the outermost one of the view.
	 */
	private ReactControl create(String xml, boolean outermost) throws Exception {
		DerivedViewChannel stored = new DerivedViewChannel("stored");
		stored.bind(List.of(), values -> _stored);
		ViewContext context = _context.childContext("view").withLocalChannel("stored", stored);

		ReactControl result = (ReactControl) element(xml).createControl(context);
		_page = outermost ? result : new ReactStackControl(context, List.of(result));
		ObservingChannels.observeWhileDisplayed(_page, List.of(stored, _questions), context);
		return result;
	}

	private static UIElement element(String xml) throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestCoveredContent.class);
		Map<String, ConfigurationDescriptor> tags = new HashMap<>();
		TAGS.forEach((tag, config) -> tags.put(tag, TypedConfiguration.getConfigurationDescriptor(config)));
		ConfigurationReader reader = new ConfigurationReader(context, tags);
		reader.setSource(CharacterContents.newContent(xml));
		PolymorphicConfiguration<?> config = (PolymorphicConfiguration<?>) reader.read();
		context.checkErrors();
		UIElement result = (UIElement) context.getInstance(config);
		context.checkErrors();
		return result;
	}

	/**
	 * Test suite with the test model of {@link AbstractModelAccessTest}.
	 */
	public static Test suite() {
		return suite(TestCoveredContent.class);
	}

}
