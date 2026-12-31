/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.Lock;
import com.top_logic.base.locking.LockService;
import com.top_logic.base.locking.handler.DefaultLockHandler;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ButtonState;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DerivedViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.AdaptiveDetailElement;
import com.top_logic.layout.view.form.AttributeFieldModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that a form in the detail of an {@link AdaptiveDetailElement} keeps its edit when the width
 * of the window changes: the detail moves between the split or the drawer and the narrow display.
 */
@SuppressWarnings("javadoc")
public class TestFormInAdaptiveDetail extends AbstractModelAccessTest {

	/** Counts the locks taken and released by the forms of a test. */
	public static class CountingLockHandler<C extends DefaultLockHandler.Config<?>> extends DefaultLockHandler<C> {

		static int _acquired;

		static int _released;

		/** Creates a {@link CountingLockHandler}. */
		public CountingLockHandler(InstantiationContext context, C config) {
			super(context, config);
		}

		@Override
		public Lock createLock(Object model) {
			Lock lock = super.createLock(model);
			return (Lock) Proxy.newProxyInstance(Lock.class.getClassLoader(), new Class<?>[] { Lock.class },
				(proxy, method, args) -> {
					switch (method.getName()) {
						case "lock", "tryLock" -> _acquired++;
						case "unlock" -> _released++;
						default -> {
							// Not counted.
						}
					}
					return method.invoke(lock, args);
				});
		}
	}

	private static final String ELEMENT = "adaptive-detail";

	private static final String OWN_CATEGORIES = "ownCategories";

	private static final String CHANGED = "Changed";

	private static final List<String> DISPLAYS = List.of("split", "drawer");

	/** The channel with the selected object. */
	private DefaultViewChannel _selection;

	/** The object the form edits: the selected one, otherwise {@link #_draft}. */
	private DerivedViewChannel _edited;

	private TLObject _draft;

	private ViewContext _context;

	private GlobalModelEventForwarder _scope;

	private ReactControl _control;

	@Override
	protected Person initialUser() {
		// Bypasses the model access rights: the tests are about the edit and the lock.
		return _root;
	}

	@Override
	protected void tearDown() throws Exception {
		close();
		super.tearDown();
	}

	/**
	 * Tests that a changed field, the edit mode and the lock are kept, that the form can be saved
	 * afterwards, and that this releases the lock.
	 */
	public void testChangedField() throws Exception {
		for (String display : DISPLAYS) {
			String changed = CHANGED + display;
			FormControl form = edit(display);
			field(form, _project).setValue(changed);
			List<String> commands = commandsOfDetail();
			assertFalse(commands.isEmpty());
			assertEquals("None twice.", Set.copyOf(commands).size(), commands.size());

			for (int n = 0; n < 5; n++) {
				width(DisplayClass.COMPACT);
				width(DisplayClass.REGULAR);
			}
			width(DisplayClass.COMPACT);
			checkEdit(form);
			assertEquals(changed, field(form, _project).getValue());
			assertTrue(_context.getDirtyChannel().hasDirtyHandlers());
			assertEquals(commands, commandsOfDetail());

			width(DisplayClass.REGULAR);
			checkEdit(form);
			assertEquals(changed, field(form, _project).getValue());
			assertEquals(commands, commandsOfDetail());

			form.executeSave();
			assertEquals(changed, _project.tValueByName(NAME));
			assertFalse(form.isEditMode());
			assertFalse(_context.getDirtyChannel().hasDirtyHandlers());
			checkReleased();
			close();
			checkReleased();
		}
	}

	/** Tests that a form can be saved on the narrow display it came to with its input. */
	public void testSaveOnTheNarrowDisplay() throws Exception {
		for (String display : DISPLAYS) {
			String changed = CHANGED + display;
			FormControl form = edit(display);
			field(form, _project).setValue(changed);
			width(DisplayClass.COMPACT);
			form.executeSave();
			assertEquals(changed, _project.tValueByName(NAME));
			TestFormLocking.assertNotLocked(_project);
			close();
		}
	}

	/** Tests that a form without changes stays in edit mode, and that disposing it releases the lock. */
	public void testUnchangedForm() throws Exception {
		for (String display : DISPLAYS) {
			FormControl form = edit(display);
			width(DisplayClass.COMPACT);
			checkEdit(form);
			width(DisplayClass.REGULAR);
			checkEdit(form);
			assertFalse(form.isDirty());

			close();
			checkReleased();
		}
	}

	/** Tests that an input the field has rejected is kept with its error, and still prevents saving. */
	public void testInvalidInput() throws Exception {
		ResKey error = com.top_logic.layout.react.I18NConstants.ERROR_COMMAND_FAILED;
		String invalid = "invalid";
		for (String display : DISPLAYS) {
			FormControl form = edit(display);
			field(form, _project).rejectInput(error, invalid);

			for (DisplayClass width : List.of(DisplayClass.COMPACT, DisplayClass.REGULAR)) {
				width(width);
				checkEdit(form);
				assertEquals(error, field(form, _project).getInputError());
				assertTrue(form.isDirty());
				try {
					form.executeSave();
					fail("The form has an invalid input.");
				} catch (TopLogicException ex) {
					assertTrue(form.isEditMode());
				}
			}

			field(form, _project).setValue(CHANGED + display);
			form.executeSave();
			assertEquals(CHANGED + display, _project.tValueByName(NAME));
			close();
		}
	}

	/** Tests that the input in a table edited in the form is kept and saved. */
	public void testTableInTheForm() throws Exception {
		TLObject part = newPart(_project, OWN_CATEGORIES, CATEGORY);
		for (String display : DISPLAYS) {
			String changed = CHANGED + display;
			FormControl form = edit(display);
			field(form, part).setValue(changed);

			width(DisplayClass.COMPACT);
			checkEdit(form);
			assertEquals(changed, field(form, part).getValue());
			width(DisplayClass.REGULAR);
			checkEdit(form);
			assertEquals(changed, field(form, part).getValue());

			form.executeSave();
			assertEquals(changed, part.tValueByName(NAME));
			close();
		}
	}

	/**
	 * Tests that the input for an object that is not selected survives the narrow display, which shows
	 * the list only, and that the page around still has unsaved changes.
	 */
	public void testUnsavedWithoutSelection() throws Exception {
		for (String display : DISPLAYS) {
			FormControl form = editDraft(display);

			width(DisplayClass.COMPACT);
			assertFalse(form.isDisposed());
			assertFalse(form.isAttached());
			assertTrue("Leaving the page asks.", _context.getDirtyChannel().hasDirtyHandlers());

			width(DisplayClass.REGULAR);
			assertTrue(form.isAttached());
			assertEquals(CHANGED, field(form, _draft).getValue());
			form.executeCancel();

			width(DisplayClass.COMPACT);
			assertTrue("Nothing is left to keep.", form.isDisposed());
			assertFalse(_context.getDirtyChannel().hasDirtyHandlers());
			close();
		}
	}

	/**
	 * Tests that selecting an object while such an input is hidden asks for it, keeps it unless it is
	 * discarded, and displays the object afterwards.
	 */
	public void testSelectingAsksForHiddenInput() throws Exception {
		for (String display : DISPLAYS) {
			FormControl form = editDraft(display);
			width(DisplayClass.COMPACT);

			ChannelVetoException question = selectionRefused();
			assertNull(_selection.get());
			assertEquals(List.of(form), question.getDirtyHandlers());
			assertTrue(form.isDirty());

			// Not discarded: a second attempt asks again.
			question = selectionRefused();
			question.getDirtyHandlers().forEach(handler -> handler.executeDiscard());
			question.getContinuation().run();

			assertSame(_project, _selection.get());
			assertTrue(form.isAttached());
			assertSame(_project, form.getCurrentObject());
			assertFalse(form.isDirty());
			close();
		}
	}

	/**
	 * Tests that hidden input for an object that does not follow the selection is displayed again with
	 * the object selected next: nothing is asked, because nothing is lost.
	 */
	public void testInputIndependentOfTheSelection() throws Exception {
		for (String display : DISPLAYS) {
			open(display, null, "independent");
			FormControl form = find(_control, FormControl.class);
			assertTrue(form.enterEditMode());
			field(form, _draft).setValue(CHANGED);

			width(DisplayClass.COMPACT);
			assertFalse(form.isAttached());
			_selection.set(_project);
			assertTrue(form.isAttached());
			assertEquals(CHANGED, field(form, _draft).getValue());
			_selection.set(null);
			assertFalse("Going back keeps it, too.", form.isDisposed());
			assertTrue(_context.getDirtyChannel().hasDirtyHandlers());
			close();
		}
	}

	/** Tests that a hidden detail is disposed with the page. */
	public void testHiddenDetailIsDisposedWithThePage() throws Exception {
		FormControl form = editDraft(DISPLAYS.get(0));
		width(DisplayClass.COMPACT);
		_control.cleanupTree();
		assertTrue(form.isDisposed());
		assertFalse(_context.getDirtyChannel().hasDirtyHandlers());
	}

	private ChannelVetoException selectionRefused() {
		try {
			_selection.set(_project);
		} catch (ChannelVetoException ex) {
			return ex;
		}
		throw new AssertionError("The unsaved input is not asked for.");
	}

	/** The form editing the selected project on the wide display. */
	private FormControl edit(String display) throws Exception {
		open(display, _project);
		FormControl form = find(_control, FormControl.class);
		assertTrue(form.enterEditMode());
		checkEdit(form);
		return form;
	}

	/** The form with an input for a new object, without a selection. */
	private FormControl editDraft(String display) throws Exception {
		open(display, null);
		FormControl form = find(_control, FormControl.class);
		assertSame(_draft, form.getCurrentObject());
		assertTrue(form.enterEditMode());
		field(form, _draft).setValue(CHANGED);
		assertTrue(form.isDirty());
		return form;
	}

	/** The labels of the buttons in the panel around the form. */
	private List<String> commandsOfDetail() throws Exception {
		for (ReactControl child : allBelow(_control)) {
			if (child instanceof ReactPanelControl panel && findOrNull(panel, FormControl.class) != null) {
				List<String> result = new ArrayList<>();
				for (ReactControl toolbar : panel.visibleChildren()) {
					if (toolbar instanceof ReactToolbarControl) {
						for (ReactControl button : allBelow(toolbar)) {
							if (button instanceof ReactButtonControl) {
								result.add(String.valueOf(button.scriptingScalarState().get(ButtonState.LABEL__PROP)));
							}
						}
					}
				}
				return result;
			}
		}
		throw new AssertionError("No panel around the form.");
	}

	private static List<ReactControl> allBelow(ReactControl root) {
		List<ReactControl> result = new ArrayList<>();
		for (ReactControl child : root.visibleChildren()) {
			result.add(child);
			result.addAll(allBelow(child));
		}
		return result;
	}

	private void checkEdit(FormControl form) {
		assertSame("The form is taken along.", form, find(_control, FormControl.class));
		assertTrue(form.isAttached());
		assertTrue(form.isEditMode());
		TestFormLocking.assertLocked(_project);
		assertEquals(1, CountingLockHandler._acquired);
		assertEquals(0, CountingLockHandler._released);
	}

	private void checkReleased() {
		TestFormLocking.assertNotLocked(_project);
		assertEquals(1, CountingLockHandler._acquired);
		assertEquals(1, CountingLockHandler._released);
	}

	private void width(DisplayClass width) throws Exception {
		_context.getDisplayClassModel().setDisplayClass(width);
		_control.write(new TagWriter());
	}

	private void open(String display, TLObject selected) throws Exception {
		open(display, selected, "edited");
	}

	/** Displays the element with a form for the object in the given channel. */
	private void open(String display, TLObject selected, String input) throws Exception {
		CountingLockHandler._acquired = 0;
		CountingLockHandler._released = 0;
		_scope = CommittedModelChanges.modelScope();
		_context = new DefaultViewContext(new CommittedModelChanges.ScopedReactContext(_scope, new SSEUpdateQueue()));
		_draft = TransientObjectFactory.INSTANCE.createObject(type(PROJECT));
		_selection = new DefaultViewChannel("selected");
		_selection.set(selected);
		_edited = new DerivedViewChannel("edited");
		_edited.bind(List.of(_selection), values -> values[0] == null ? _draft : values[0]);
		_context.registerChannel("selected", _selection);
		_context.registerChannel("edited", _edited);
		DefaultViewChannel independent = new DefaultViewChannel("independent");
		independent.set(_draft);
		_context.registerChannel("independent", independent);
		_control = (ReactControl) element(
			"<adaptive-detail selection='selected' detail-display='" + display + "'>"
				+ "<selector><panel title='List'/></selector>"
				+ "<detail><panel title='Detail'><form input='" + input + "'>"
				+ "<lockHandler class='" + CountingLockHandler.class.getName() + "'/>"
				+ "<field attribute='" + NAME + "'/><field attribute='" + OWN_CATEGORIES + "'/>"
				+ "</form></panel></detail>"
				+ "</adaptive-detail>").createControl(_context);
		_control.attach();
		width(DisplayClass.REGULAR);
	}

	private void close() {
		if (_control != null) {
			_control.cleanupTree();
			_control = null;
		}
	}

	private static UIElement element(String xml) throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestFormInAdaptiveDetail.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(ELEMENT,
			TypedConfiguration.getConfigurationDescriptor(AdaptiveDetailElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		UIElement result = context.getInstance((UIElement.Config) reader.read());
		context.checkErrors();
		return result;
	}

	/** The model of the displayed input for the name of the given object. */
	private static AbstractFieldModel field(ReactControl root, TLObject object) {
		AbstractFieldModel result = fieldOrNull(root, object);
		assertNotNull("No input displayed.", result);
		return result;
	}

	private static AbstractFieldModel fieldOrNull(ReactControl root, TLObject object) {
		if (root instanceof ReactFormFieldControl input && input.getFieldModel() instanceof AttributeFieldModel model
			&& NAME.equals(model.getPart().getName()) && base(model.getObject()) == object) {
			return model;
		}
		for (ReactControl child : root.visibleChildren()) {
			AbstractFieldModel result = fieldOrNull(child, object);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private static Object base(TLObject edited) {
		return edited instanceof TLObjectOverlay overlay ? overlay.getBase() : edited;
	}

	private static <T extends ReactControl> T find(ReactControl root, Class<T> type) {
		T result = findOrNull(root, type);
		assertNotNull("No " + type.getSimpleName() + " displayed.", result);
		return result;
	}

	private static <T extends ReactControl> T findOrNull(ReactControl root, Class<T> type) {
		for (ReactControl child : root.displayedChildren()) {
			T result = type.isInstance(child) ? type.cast(child) : findOrNull(child, type);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/** The test suite. */
	public static Test suite() {
		return suiteWith(TestFormInAdaptiveDetail.class, TypeIndex.Module.INSTANCE, LockService.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			CommandCliqueService.Module.INSTANCE, SearchBuilder.Module.INSTANCE);
	}
}
