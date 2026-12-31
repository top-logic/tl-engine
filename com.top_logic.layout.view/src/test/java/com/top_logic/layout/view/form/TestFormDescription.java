/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.view.navigation.FixtureViews;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.react.control.overlay.I18NConstants;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.TitleScope;
import com.top_logic.model.TransientObject;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.util.Resources;

/**
 * Tests the {@link FormControl#getDescription() description} naming a form in the confirmation
 * about unsaved changes: the title of the enclosing window or panel ({@link TitleScope}), followed by
 * the label of the edited object, never an empty text.
 */
public class TestFormDescription extends TestCase {

	/**
	 * A form in a titled window, one in an untitled panel of a titled window, one in a titled panel
	 * of a titled window, and one in an untitled panel.
	 */
	private static final String VIEW = "form-description.view.xml";

	/** The channel delivering the object the forms display. */
	private static final String EDITED = "edited";

	private static final String WINDOW_TITLE = "Edit window";

	private static final String OUTER_TITLE = "Outer window";

	private static final String INNER_TITLE = "Inner panel";

	/** The label of the accordion section displaying the fifth form. */
	private static final String ACCORDION_SECTION_TITLE = "Accordion section";

	/** The label of the side rail section displaying the sixth form. */
	private static final String RAIL_SECTION_TITLE = "Rail section";

	private static final String OBJECT_LABEL = "Foo";

	private SSEUpdateQueue _sseQueue;

	private ViewContext _window;

	private List<FormControl> _forms;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_sseQueue = new SSEUpdateQueue();
		ViewElement view = new FixtureViews(TestFormDescription.class).getView(VIEW);
		_window = new DefaultViewContext(new PageContext(_sseQueue));
		ReactControl root = (ReactControl) view.createControl(_window);
		root.attach();
		root.write(new TagWriter());

		_forms = new ArrayList<>();
		collectForms(root, _forms);
		assertEquals("The view displays six forms.", 6, _forms.size());
	}

	@Override
	protected void tearDown() throws Exception {
		_sseQueue.shutdown();
		_forms = null;
		_window = null;
		super.tearDown();
	}

	/**
	 * Tests that a form displaying a new object without a label is named after its window.
	 */
	public void testWindowTitleForUnnamedObject() {
		display(new LabeledObject(""));

		assertEquals(WINDOW_TITLE, _forms.get(0).getDescription());
	}

	/**
	 * Tests that a form displaying a named object is named after its window and the object.
	 */
	public void testWindowTitleAndObjectLabel() {
		display(new LabeledObject(OBJECT_LABEL));

		assertEquals(WINDOW_TITLE + ": " + OBJECT_LABEL, _forms.get(0).getDescription());
	}

	/**
	 * Tests that a panel without a title leaves the form named after the window around it.
	 */
	public void testUntitledPanelInheritsWindowTitle() {
		display(new LabeledObject(""));

		assertEquals(OUTER_TITLE, _forms.get(1).getDescription());
	}

	/**
	 * Tests that the title of the nearest enclosing element names the form.
	 */
	public void testNearestTitleWins() {
		display(new LabeledObject(OBJECT_LABEL));

		assertEquals(INNER_TITLE + ": " + OBJECT_LABEL, _forms.get(2).getDescription());
	}

	/**
	 * Tests that a form in a section of an accordion or a side rail is named after the section, not
	 * after the window displaying all sections.
	 */
	public void testSectionTitle() {
		display(new LabeledObject(OBJECT_LABEL));

		assertEquals(ACCORDION_SECTION_TITLE + ": " + OBJECT_LABEL, _forms.get(4).getDescription());
		assertEquals(RAIL_SECTION_TITLE + ": " + OBJECT_LABEL, _forms.get(5).getDescription());
	}

	/**
	 * Tests that a form without an enclosing title is named after its object.
	 */
	public void testObjectLabelWithoutTitle() {
		display(new LabeledObject(OBJECT_LABEL));

		assertEquals(OBJECT_LABEL, _forms.get(3).getDescription());
	}

	/**
	 * Tests that a form with neither an enclosing title nor an object label is described by the
	 * replacement text, never by an empty one.
	 */
	public void testNeitherTitleNorLabel() {
		display(new LabeledObject(""));

		String unnamed = Resources.getInstance().getString(I18NConstants.DIRTY_CONFIRM_UNNAMED);
		assertFalse("The replacement text is not empty.", unnamed.isEmpty());
		assertEquals(unnamed, _forms.get(3).getDescription());
	}

	/**
	 * Tests that a form displaying no object is still named after its window.
	 */
	public void testWindowTitleWithoutObject() {
		display(null);

		assertEquals(WINDOW_TITLE, _forms.get(0).getDescription());
	}

	/**
	 * Tests that the confirmation names a handler describing itself with no text by the replacement
	 * text.
	 */
	public void testConfirmationNeverShowsEmptyEntry() {
		display(new LabeledObject(""));
		FormControl form = _forms.get(3);

		String unnamed = Resources.getInstance().getString(I18NConstants.DIRTY_CONFIRM_UNNAMED);
		assertEquals(unnamed, DirtyConfirmDialogControl.label(form));
		assertEquals(unnamed, DirtyConfirmDialogControl.label(new EmptyDescription(form)));
		assertEquals(WINDOW_TITLE, DirtyConfirmDialogControl.label(_forms.get(0)));
	}

	private void display(Object object) {
		_window.resolveChannel(new ChannelRef(EDITED)).set(object);
	}

	private static void collectForms(ReactControl control, List<FormControl> result) {
		// A side rail holds its sections twice: for the column and for the drawer.
		if (control instanceof FormControl form && !result.contains(form)) {
			result.add(form);
		}
		for (ReactControl child : control.displayedChildren()) {
			collectForms(child, result);
		}
	}

	/**
	 * A transient object with a fixed label.
	 *
	 * <p>
	 * Without the label provider service, an object is labeled with its {@link #toString()}.
	 * </p>
	 */
	private static class LabeledObject extends TransientObject {

		private final String _label;

		LabeledObject(String label) {
			_label = label;
		}

		@Override
		public String toString() {
			return _label;
		}
	}

	/**
	 * A handler describing itself with an empty text.
	 */
	private static class EmptyDescription implements com.top_logic.layout.react.dirty.StateHandler {

		private final FormControl _form;

		EmptyDescription(FormControl form) {
			_form = form;
		}

		@Override
		public boolean isDirty() {
			return _form.isDirty();
		}

		@Override
		public boolean hasErrors() {
			return _form.hasErrors();
		}

		@Override
		public boolean canSave() {
			return _form.canSave();
		}

		@Override
		public void executeSave() {
			_form.executeSave();
		}

		@Override
		public void executeDiscard() {
			_form.executeDiscard();
		}

		@Override
		public String getDescription() {
			return "";
		}
	}

	/**
	 * The context of the displayed page.
	 *
	 * <p>
	 * The objects the forms display are transient and observed by nobody, so the page reports no
	 * {@link ModelScope}.
	 * </p>
	 */
	private static final class PageContext extends DefaultReactContext {

		PageContext(SSEUpdateQueue sseQueue) {
			super("", "test", sseQueue, new ReactWindowRegistry("test"));
		}

		@Override
		public ModelScope getModelScope() {
			return null;
		}
	}

	/**
	 * Test suite requiring the {@link TypeIndex} and the session resources the labels are resolved
	 * with, plus the {@link SchedulerService} the event stream's heartbeat is scheduled on, and the
	 * {@link CommandCliqueService} the toolbars of the windows and panels are built from.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestFormDescription.class,
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE,
				SchedulerService.Module.INSTANCE,
				CommandGroupRegistry.Module.INSTANCE, CommandCliqueService.Module.INSTANCE));
	}

}
