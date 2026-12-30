/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.function.Consumer;

import junit.framework.Test;

import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.model.TLReference;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.base.locking.Lock;
import com.top_logic.base.locking.LockService;
import com.top_logic.base.locking.handler.DefaultLockHandler;
import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.base.locking.token.Token;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ReactValueColor;
import com.top_logic.layout.react.control.ScriptingItem;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl.EditorSession;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.form.ReactValueListControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.table.ScrollArguments;
import com.top_logic.layout.react.field.FieldControlRegistry;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.element.AttributeViewControl;
import com.top_logic.layout.view.element.AttributeViewEditing;
import com.top_logic.layout.view.element.AttributeTableElement;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.AttributeFieldModel;
import com.top_logic.layout.view.form.AttributeModeTracker;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.CompositionEditing;
import com.top_logic.layout.view.form.DialogCellModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.ComputedObjectSource;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.ObjectFieldsControl;
import com.top_logic.layout.view.form.QueryRowSetBinding;
import com.top_logic.layout.view.form.RowEditPolicy;
import com.top_logic.layout.view.form.RowPlace;
import com.top_logic.layout.view.form.RowSetBinding;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetOwner;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.form.TLAttributeView;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.layout.view.table.AttributeColumn;
import com.top_logic.layout.view.table.ColumnDeclaration;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnResolution;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.layout.view.table.ComputedColumn;
import com.top_logic.layout.view.table.RowFunction;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.GroupSpec;
import com.top_logic.table.SelectionMode;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that the inputs of a form follow the rights of the user while the form is edited: an input
 * the user may still write is kept and saved, also while it is not displayed; an input the user may
 * not write any longer is dropped; and no input is offered that the save would refuse.
 *
 * @see TestAttributeTableVisibility The display of a composition.
 * @see TestAttributeFieldAccessRights The field of an attribute.
 */
@SuppressWarnings("javadoc")
public class TestInputsFollowRights extends AbstractModelAccessTest {

	/** Composition of tasks whose set the responsible and the viewer may change, read by both. */
	private static final String OPEN_TASKS = "openTasks";

	/** Like {@link #OPEN_TASKS}, but read by the responsible only. */
	private static final String CLOSED_TASKS = "closedTasks";

	/** Ordinary reference to a task. */
	private static final String MAIN_TASK = "mainTask";

	/** Ordinary reference to a category, whose value may be a new object. */
	private static final String TOPIC = "topic";

	/** Composition of categories written by the responsible of the project only. */
	private static final String OWN_CATEGORIES = "ownCategories";

	/** Like {@link #OWN_CATEGORIES}, shown by a view holding a table and the field {@link #PLACE}. */
	private static final String VIEWED_CATEGORIES = "viewedCategories";

	/** Reference to a category hidden while the project is not {@link #APPROVED}. */
	private static final String APPROVED_SPONSOR = "approvedSponsor";

	/** The unordered composition of a category. */
	private static final String ATTACHMENTS = "attachments";

	private static final String ATTACHMENT = "Attachment";

	private static final String PLACE = "place";

	/** Composition of the objects with the attributes with fallback {@link #HEADING} and so on. */
	private static final String SECTIONS = "sections";

	private static final String SECTION = "Section";

	/** Attribute with fallback declared after its storage attribute {@link #OWN_HEADING}. */
	private static final String HEADING = "heading";

	private static final String OWN_HEADING = "ownHeading";

	/** Attribute with fallback declared before its storage attribute {@code ownFooter}. */
	private static final String FOOTER = "footer";

	/** Attribute with fallback whose storage attribute has a fallback itself. */
	private static final String SUMMARY = "summary";

	/** The attribute holding the explicit value of each attribute with fallback of a section. */
	private static final Map<String, String> SECTION_STORAGE =
		Map.of(HEADING, OWN_HEADING, FOOTER, "ownFooter", SUMMARY, "innerSummary");

	private static final List<String> SECTION_FALLBACKS =
		List.of("defaultHeading", "defaultFooter", "innerDefaultSummary");

	/** Composition of a single report of a task. */
	private static final String MAIN_REPORT = "mainReport";

	/** Composition of reports of a task. */
	private static final String REPORTS = "reports";

	/** Type whose objects decide for themselves, not by the task holding them. */
	private static final String REPORT = "Report";

	private static final String INHERITED = "inherited";

	private static final String ENTERED = "entered";

	/** Attribute of a category its reader may write, but not read. */
	private static final String VALUATION_NAME = "valuation";

	/** The {@link #VALUATION_NAME} attribute in a script. */
	private static final String VALUATION = "`" + qualified(CATEGORY) + "#" + VALUATION_NAME + "`";

	/** The {@link #OWN_CATEGORIES} of a project in a script. */
	private static final String PARTS = "`" + qualified(PROJECT) + "#" + OWN_CATEGORIES + "`";

	/** The stored {@link #VALUATION_NAME}. */
	private static final String STORED = "confidential";

	/** The error of an input whose text is no value of the field. */
	private static final ResKey REJECTED = com.top_logic.layout.react.I18NConstants.ERROR_COMMAND_FAILED;

	private ReactContext _reactContext;

	private GlobalModelEventForwarder _scope;

	private FormControl _form;

	private RecordingErrorSink _messages;

	private final List<ReactControl> _controls = new ArrayList<>();

	/** The updates sent to the client since {@link #editProject()}. */
	private final List<SSEEvent> _sent = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_reactContext = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	@Override
	protected void tearDown() throws Exception {
		try {
			for (ReactControl control : _controls) {
				control.cleanupTree();
			}
			if (_form != null) {
				if (_form.isEditMode()) {
					_form.executeCancel();
				}
				_form.cleanupTree();
			}
		} finally {
			_controls.clear();
			_sent.clear();
			_form = null;
			_scope = null;
			_reactContext = null;
			super.tearDown();
		}
	}

	// -- The fields of a referenced object --

	/**
	 * Losing the right to read the reference takes the fields of the referenced object from the
	 * client, but not the input the user may still write there.
	 */
	public void testObjectFieldsReadLost() {
		set(_project, SPONSOR, _category);
		editProject();
		ObjectFieldsControl sponsor = objectFields(_form, SPONSOR);
		AttributeFieldControl name = nameOf(sponsor);
		enter(name, ENTERED);

		setRoles(_outsider, _responsible);
		assertTrue(sponsor.isHidden());
		assertNull(sponsor.getDisplayedObject());
		assertTrue("Nothing of the object is displayed.", sponsor.visibleChildren().isEmpty());
		assertTrue("The input is kept.", _form.isDirty());

		setRoles(_responsible, null);
		assertFalse(sponsor.isHidden());
		assertFalse(sponsor.visibleChildren().isEmpty());
		assertEquals(ENTERED, model(name).getValue());
		assertTrue(model(name).isEditable());

		setRoles(_outsider, _responsible);
		_form.executeSave();
		assertEquals(ENTERED, _category.tValueByName(NAME));
	}

	/**
	 * Without the right to write a computed object, only its fields are read-only.
	 */
	public void testComputedObjectNotWritable() {
		editProject();
		AttributeFieldControl projectName = field(_form, NAME);
		setRoles(_responsible, _responsible);
		TLObject viewed = newOwnProject("viewed");
		set(viewed, RESPONSIBLE, null);
		set(viewed, VIEWER, _responsible);
		ObjectFieldsControl fields = computedFields(new DefaultViewChannel("viewed"), viewed);
		AttributeFieldControl name = nameOf(fields);

		assertFalse(fields.isHidden());
		assertEquals("viewed", model(name).getValue());
		assertFalse(model(name).isEditable());
		enter(projectName, ENTERED);
		_form.executeSave();
		assertEquals(ENTERED, _project.tValueByName(NAME));
		assertEquals("viewed", viewed.tValueByName(NAME));
	}

	/**
	 * Nothing is displayed of a computed object the user may not discover, or may only discover, or
	 * whose computation reads something the user must not read.
	 */
	public void testComputedObjectNotReadable() {
		setRoles(_responsible, _responsible);
		setReader(_category, _outsider);
		editProject();
		assertTrue(ModelAccessRights.getInstance().isDiscoverAllowed(_category));
		for (TLObject object : List.of(_hiddenCategory, _category)) {
			assertNothingShown(computedFields(new DefaultViewChannel("object"), object));
		}
		assertNothingShown(new ObjectFieldsControl(_reactContext, _form,
			new ComputedObjectSource(List.of(), () -> {
				throw ReadDenied.INSTANCE;
			}), false, _scope));
	}

	/**
	 * An object the user selects in the reference is shown only if the user may discover it, and
	 * follows this right while it is shown.
	 */
	public void testSelectedObjectNotDiscoverable() {
		setReader(_category, _outsider);
		set(_project, SPONSOR, null);
		editProject();
		AttributeFieldControl reference = field(_form, SPONSOR);
		ObjectFieldsControl sponsor = objectFields(_form, SPONSOR);
		AttributeFieldControl name = nameOf(sponsor);
		for (TLObject object : List.of(_hiddenCategory, _category)) {
			enter(reference, object);
			assertTrue(sponsor.isHidden());
			assertNull(sponsor.getDisplayedObject());
			assertNull(sponsor.getCurrentObject());
		}

		setReader(_category, _responsible);
		assertFalse(sponsor.isHidden());
		assertEquals("category", model(name).getValue());
		setReader(_category, _outsider);
		assertTrue(sponsor.isHidden());
		assertNull(sponsor.getDisplayedObject());
	}

	/**
	 * An object the user may discover but not read is displayed in the same way when it is selected
	 * and when it is stored: with the attributes the user may read.
	 */
	public void testSelectedObjectShownAsStored() {
		setRoles(_responsible, _responsible);
		setReader(_category, _outsider);
		set(_category, VALUATION_NAME, STORED);
		set(_project, SPONSOR, null);
		editProject();
		assertTrue(ModelAccessRights.getInstance().isDiscoverAllowed(_category));
		assertFalse(ModelAccessRights.getInstance().isReadAllowed(_category));
		AttributeFieldControl reference = field(_form, SPONSOR);
		ObjectFieldsControl sponsor = objectFields(_form, SPONSOR);
		AttributeFieldControl name = new AttributeFieldControl(_reactContext, sponsor, _form, NAME, null, false, null);
		AttributeFieldControl valuation =
			new AttributeFieldControl(_reactContext, sponsor, _form, VALUATION_NAME, null, false, null);
		sponsor.setContent(List.of(name.createChromeControl(), valuation.createChromeControl()));

		enter(reference, _category);
		assertShownPartly(sponsor);
		_form.executeSave();
		_scope.synthesizeModelEvents();
		assertSame(_category, _project.tValueByName(SPONSOR));
		assertShownPartly(sponsor);
		assertTrue(_form.enterEditMode());
		assertShownPartly(sponsor);
	}

	private void assertShownPartly(ObjectFieldsControl fields) {
		assertFalse(fields.isHidden());
		assertSame(_category, fields.getDisplayedObject());
		assertTrue(state(fields), state(fields).contains(STORED));
		assertFalse(state(fields), state(fields).contains("category"));
	}

	/** An object created in the form is shown to the user who created it. */
	public void testNewObjectSelectedWithRights() {
		editProject();
		TLObject created = TransientObjectFactory.INSTANCE.createObject(type(CATEGORY));
		created.tUpdateByName(NAME, "created");
		AttributeFieldControl reference = field(_form, SPONSOR);
		ObjectFieldsControl sponsor = objectFields(_form, SPONSOR);
		AttributeFieldControl name = nameOf(sponsor);
		enter(reference, created);
		assertFalse(sponsor.isHidden());
		assertEquals("created", model(name).getValue());
	}

	/**
	 * Fields that only display an object edited elsewhere in the form check the rights on its
	 * attributes: a value the user may not read is not shown, also when it is edited.
	 */
	public void testReadOnlyFieldsCheckRights() {
		editProject();
		TLObject own = newOwnProject("own");
		ObjectFieldsControl edited = computedFields(new DefaultViewChannel("edited"), own);
		enter(nameOf(edited), ENTERED);
		DefaultViewChannel channel = new DefaultViewChannel("shown");
		channel.set(own);
		ObjectFieldsControl shown = new ObjectFieldsControl(_reactContext, _form,
			new ComputedObjectSource(List.of(channel), channel::get), true, _scope);
		shown.attach();
		_controls.add(shown);
		AttributeFieldControl name = nameOf(shown);
		AttributeFieldControl classified =
			new AttributeFieldControl(_reactContext, shown, _form, CLASSIFIED, null, false, null);
		shown.setContent(List.of(name.createChromeControl(), classified.createChromeControl()));
		assertEquals(ENTERED, model(name).getValue());
		assertFalse(model(name).isEditable());

		edited.getCurrentObject().tUpdateByName(CLASSIFIED, "concealed");
		assertTrue(state(shown), state(shown).contains(ENTERED));
		assertFalse(state(shown), state(shown).contains("concealed"));
	}

	private void assertNothingShown(ObjectFieldsControl fields) {
		nameOf(fields);
		assertTrue(fields.isHidden());
		assertNull(fields.getDisplayedObject());
		assertNull(fields.getCurrentObject());
	}

	/**
	 * A computed object follows the right to read it; the input the user may still write is kept
	 * while the object is not displayed.
	 */
	public void testComputedObjectReadLost() {
		DefaultViewChannel channel = new DefaultViewChannel("object");
		editProject();
		ObjectFieldsControl fields = computedFields(channel, _task);
		AttributeFieldControl name = nameOf(fields);
		enter(name, ENTERED);

		setRoles(_outsider, null);
		assertTrue(fields.isHidden());
		assertNull(fields.getDisplayedObject());
		assertTrue("Nothing of the object is displayed.", fields.visibleChildren().isEmpty());

		setRoles(_responsible, null);
		assertFalse(fields.isHidden());
		assertFalse(fields.visibleChildren().isEmpty());
		assertTrue(model(name).isEditable());
	}

	/**
	 * An object that is not displayed any longer is not locked, unless its fields hold input.
	 */
	public void testComputedObjectLockedWhileDisplayed() {
		editProject();
		_form.executeCancel();
		_form.cleanupTree();
		_form = lockingForm();
		ObjectFieldsControl fields = computedFields(new DefaultViewChannel("object"), _task);
		AttributeFieldControl name = nameOf(fields);
		assertTrue(_form.enterEditMode());
		TestFormLocking.assertLocked(_task);

		// Without input.
		setRoles(_outsider, null);
		assertTrue(fields.isHidden());
		assertTrue("Nothing of the object is displayed.", fields.visibleChildren().isEmpty());
		TestFormLocking.assertNotLocked(_task);
		setRoles(_responsible, null);
		assertTrue(model(name).isEditable());
		TestFormLocking.assertLocked(_task);
	}

	/** The same for fields nested in the ones of a reference that is hidden dynamically. */
	public void testNestedObjectLockedWithInput() {
		set(_project, APPROVED_SPONSOR, _category);
		set(_project, APPROVED, Boolean.TRUE);
		editProject();
		_form.executeCancel();
		_form.cleanupTree();
		_form = lockingForm();
		AttributeFieldControl approved = field(_form, APPROVED);
		ObjectFieldsControl sponsor = objectFields(_form, APPROVED_SPONSOR);
		DefaultViewChannel channel = new DefaultViewChannel("object");
		channel.set(_task);
		ObjectFieldsControl fields = new ObjectFieldsControl(_reactContext, sponsor,
			new ComputedObjectSource(List.of(channel), channel::get), false, _scope);
		AttributeFieldControl name = nameOf(fields);
		sponsor.setContent(List.of(fields));
		assertTrue(_form.enterEditMode());
		TestFormLocking.assertLocked(_task);

		enter(approved, Boolean.FALSE);
		TestFormLocking.assertNotLocked(_task);
		enter(approved, Boolean.TRUE);
		TestFormLocking.assertLocked(_task);

		enter(name, ENTERED);
		TLObjectOverlay buffer = (TLObjectOverlay) fields.getCurrentObject();
		enter(approved, Boolean.FALSE);
		assertTrue(sponsor.isHidden());
		TestFormLocking.assertLocked(_task);

		buffer.revert(_task.tType().getPartOrFail(NAME));
		TestFormLocking.assertNotLocked(_task);

		// The save stores the input that is hidden, and releases the lock.
		enter(approved, Boolean.TRUE);
		enter(name, ENTERED);
		enter(approved, Boolean.FALSE);
		_form.executeSave();
		assertEquals(ENTERED, _task.tValueByName(NAME));
		TestFormLocking.assertNotLocked(_task);
	}

	/**
	 * A computed object the user may only read is not locked, and the lock of someone else does not
	 * keep the user from editing. When the right to write appears or disappears, the lock follows.
	 */
	public void testReaderDoesNotLockComputedObject() {
		editProject();
		_form.executeCancel();
		_form.cleanupTree();
		// A viewer of a project may read its open tasks.
		TLObject viewed = newPart(_project, "openTasks", TASK);
		setRoles(_outsider, _responsible);
		_form = lockingForm(newOwnProject("own"));
		ObjectFieldsControl fields = computedFields(new DefaultViewChannel("object"), viewed);
		AttributeFieldControl name = nameOf(fields);

		Lock foreign = LockService.getInstance().createLock(Token.DEFAULT_OPERATION, viewed);
		foreign.lock();
		assertTrue(_form.enterEditMode());
		assertFalse(fields.isHidden());
		assertFalse(model(name).isEditable());
		foreign.unlock();
		TestFormLocking.assertNotLocked(viewed);

		// The lock follows the right.
		setRoles(_responsible, null);
		assertTrue(model(name).isEditable());
		TestFormLocking.assertLocked(viewed);
		enter(name, ENTERED);
		setRoles(_outsider, _responsible);
		assertFalse(model(name).isEditable());
		assertFalse("The input is dropped.", _form.isDirty());
		TestFormLocking.assertNotLocked(viewed);

		// Someone else has locked the object when the right appears.
		foreign.lock();
		setRoles(_responsible, null);
		assertFalse(model(name).isEditable());
		foreign.unlock();
		_form.executeCancel();
		assertTrue(_form.enterEditMode());
		TestFormLocking.assertLocked(viewed);
		assertTrue(model(name).isEditable());
	}

	/** A computed object is locked for an attribute the user may write, also if it is not displayed. */
	public void testAttributeNotDisplayedLocksComputedObject() {
		editProject();
		_form.executeCancel();
		_form.cleanupTree();
		TLObject viewed = newOwnProject("viewed");
		_form = lockingForm();
		// A viewer may write some attributes only, the name is none of them.
		set(viewed, RESPONSIBLE, null);
		set(viewed, VIEWER, _responsible);
		AttributeFieldControl name = nameOf(computedFields(new DefaultViewChannel("object"), viewed));
		assertTrue(_form.enterEditMode());
		assertFalse(model(name).isEditable());
		TestFormLocking.assertLocked(viewed);
	}

	/**
	 * A user who may write no attribute of the computed object, but a part of it shown in the fields of
	 * its composition, locks the object: the edit of another user is refused. The lock follows the
	 * right on the part.
	 */
	public void testWritablePartLocksComputedObject() {
		TLObject viewed = newViewedTask();
		TLObject report = newMainReport(viewed);
		ObjectFieldsControl fields = computedFields(new DefaultViewChannel("object"), viewed);
		AttributeFieldControl name = new AttributeFieldControl(_reactContext, fields, _form, NAME, null, false, null);
		ObjectFieldsControl nested = new ObjectFieldsControl(_reactContext, fields, MAIN_REPORT, false, _scope);
		AttributeFieldControl reportName = nameOf(nested);
		fields.setContent(List.of(name.createChromeControl(), nested));

		// The part may only be read.
		assignRole(report, ROLE_VIEWER);
		assertTrue(_form.enterEditMode());
		assertFalse(model(name).isEditable());
		TestFormLocking.assertNotLocked(viewed);
		_form.executeCancel();

		assignRole(report, ROLE_RESPONSIBLE);
		assertTrue(_form.enterEditMode());
		assertFalse(model(name).isEditable());
		assertTrue(model(reportName).isEditable());
		TestFormLocking.assertLocked(viewed);

		// The other user, who may write the object itself, edits it in a form of their own.
		becomeUser(_outsider);
		FormControl other = lockingForm(viewed);
		try {
			other.enterEditMode();
			fail("The computed object is locked.");
		} catch (TopLogicException ex) {
			assertFalse(other.isEditMode());
		} finally {
			other.cleanupTree();
			becomeUser(_responsible);
		}

		enter(reportName, ENTERED);
		_form.executeSave();
		assertEquals(ENTERED, report.tValueByName(NAME));
		TestFormLocking.assertNotLocked(viewed);

		// The other user was first.
		Lock foreign = LockService.getInstance().createLock(Token.DEFAULT_OPERATION, viewed);
		foreign.lock();
		try {
			_form.enterEditMode();
			fail("The computed object is locked.");
		} catch (TopLogicException ex) {
			assertFalse(_form.isEditMode());
		}
		foreign.unlock();

		// The right disappears during the edit.
		assertTrue(_form.enterEditMode());
		TestFormLocking.assertLocked(viewed);
		revokeRole(report, ROLE_RESPONSIBLE);
		TestFormLocking.assertNotLocked(viewed);
		assignRole(report, ROLE_RESPONSIBLE);
		TestFormLocking.assertLocked(viewed);
	}

	/** Writable parts that are not displayed, or displayed read-only, do not lock the object. */
	public void testPartNotEditedDoesNotLockComputedObject() {
		TLObject viewed = newViewedTask();
		assignRole(newMainReport(viewed), ROLE_RESPONSIBLE);
		ObjectFieldsControl fields = computedFields(new DefaultViewChannel("object"), viewed);
		nameOf(fields);
		assertTrue(_form.enterEditMode());
		TestFormLocking.assertNotLocked(viewed);

		// Content added during the edit.
		ObjectFieldsControl readOnly = new ObjectFieldsControl(_reactContext, fields, MAIN_REPORT, true, _scope);
		TestFormLocking.assertNotLocked(viewed);
		ObjectFieldsControl edited = new ObjectFieldsControl(_reactContext, fields, MAIN_REPORT, false, _scope);
		TestFormLocking.assertLocked(viewed);
		fields.setContent(List.of(readOnly, edited));
		assertTrue(edited.isEditMode());
	}

	/**
	 * The same for parts in a table whose rows are computed: one that may be changed, one that may only
	 * be deleted, and one that may be created in another part.
	 */
	public void testPartInTableLocksComputedObject() {
		TLObject viewed = newViewedTask();
		TLObject report = newPart(viewed, REPORTS, REPORT);
		TLObject subtask = newPart(viewed, "subtasks", TASK);
		Supplier<List<TLObject>> reports = () -> List.of(report);
		Supplier<RowPlace> place = () -> new RowPlace(subtask, (TLReference) part(TASK, REPORTS));

		assertTableLocks(viewed, report, ROLE_RESPONSIBLE,
			new QueryRowSetBinding(reports, type(REPORT), List.of(), RowSetBinding.RemoveMode.NONE));
		assertTableLocks(viewed, report, MODULE + ".Finisher",
			new QueryRowSetBinding(reports, type(REPORT), List.of(), RowSetBinding.RemoveMode.DELETE));
		assertTableLocks(viewed, subtask, ROLE_RESPONSIBLE,
			new QueryRowSetBinding(List::of, type(REPORT), List.of(type(REPORT)), RowSetBinding.RemoveMode.NONE, place));
	}

	/** The computed object is locked once the user has the role on its part. */
	private void assertTableLocks(TLObject viewed, TLObject part, String role, RowSetBinding rows) {
		ObjectFieldsControl fields = computedFields(new DefaultViewChannel("object"), viewed);
		RowSetTableControl table = new RowSetTableControl(new DefaultViewContext(_reactContext), fields, rows,
			List.of(), RowEditPolicy.ALL);
		table.init();
		fields.setContent(List.of(table));

		assertTrue(_form.enterEditMode());
		TestFormLocking.assertNotLocked(viewed);
		_form.executeCancel();

		assignRole(part, role);
		assertTrue(_form.enterEditMode());
		TestFormLocking.assertLocked(viewed);
		_form.executeCancel();
		TestFormLocking.assertNotLocked(viewed);

		revokeRole(part, role);
		fields.cleanupTree();
		_controls.remove(fields);
	}

	/** A lock conflict does not name an object the user may not see. */
	public void testConflictNamesNoHiddenObject() {
		becomeUser(_responsible);
		TopLogicException conflict =
			new TopLogicException(com.top_logic.base.locking.token.I18NConstants.ERROR_LOCK_CONFLICT);
		assertSame(conflict, ViewMessages.namingObject(conflict, _hiddenCategory));
		String details =
			Resources.getInstance().getString(ViewMessages.namingObject(conflict, _category).getDetails());
		assertTrue(details, details.contains(MetaLabelProvider.INSTANCE.getLabel(_category)));
	}

	/**
	 * A task the user may only read, computed in a form on a project of their own.
	 */
	private TLObject newViewedTask() {
		editProject();
		_form.executeCancel();
		_form.cleanupTree();
		TLObject result = newPart(_project, OPEN_TASKS, TASK);
		setRoles(_outsider, _responsible);
		_form = lockingForm(newOwnProject("own"));
		return result;
	}

	private TLObject newMainReport(TLObject task) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(REPORT));
			result.tUpdateByName(NAME, REPORT);
			task.tUpdateByName(MAIN_REPORT, result);
			tx.commit();
			return result;
		}
	}

	/** Gives {@link #_responsible} the role on the given object alone. */
	private void assignRole(TLObject object, String role) {
		changeRole(() -> BoundedRole.assignRole(object, _responsible, BoundedRole.getRoleByName(role)));
	}

	private void revokeRole(TLObject object, String role) {
		changeRole(() -> BoundedRole.removeRoleForPerson(object, _responsible, BoundedRole.getRoleByName(role)));
	}

	private void changeRole(Runnable change) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			change.run();
			tx.commit();
		}
		_scope.synthesizeModelEvents();
	}

	private FormControl lockingForm() {
		return lockingForm(_project);
	}

	private FormControl lockingForm(TLObject object) {
		FormControl result = new FormControl(_reactContext, object, "no model",
			() -> DefaultLockHandler.newInstance(Token.DEFAULT_OPERATION));
		result.setModelScope(_scope);
		result.attach();
		return result;
	}

	private ObjectFieldsControl computedFields(DefaultViewChannel channel, TLObject object) {
		channel.set(object);
		ObjectFieldsControl result = new ObjectFieldsControl(_reactContext, _form,
			new ComputedObjectSource(List.of(channel), channel::get), false, _scope);
		result.attach();
		_controls.add(result);
		return result;
	}

	/**
	 * An input in the fields of a referenced object that is not displayed is dropped when the user
	 * may not write it any longer.
	 */
	public void testObjectFieldsWriteLostWhileHidden() {
		set(_project, SPONSOR, _category);
		editProject();
		ObjectFieldsControl sponsor = objectFields(_form, SPONSOR);
		AttributeFieldControl name = nameOf(sponsor);
		enter(name, ENTERED);
		setRoles(_outsider, _responsible);
		assertTrue(_form.isDirty());

		setReader(_category, _outsider);
		assertFalse("Nothing is left to save.", _form.isDirty());
		assertDiscarded();
		_form.executeSave();
		assertEquals("category", _category.tValueByName(NAME));
	}

	/**
	 * A reference hidden by its dynamic visibility keeps the input in the referenced object, as the
	 * field of a hidden attribute keeps its input.
	 */
	public void testObjectFieldsDynamicallyHidden() {
		set(_project, APPROVED_SPONSOR, _category);
		set(_project, APPROVED, Boolean.TRUE);
		editProject();
		AttributeFieldControl approved = field(_form, APPROVED);
		ObjectFieldsControl sponsor = objectFields(_form, APPROVED_SPONSOR);
		AttributeFieldControl name = nameOf(sponsor);
		enter(name, ENTERED);

		enter(approved, Boolean.FALSE);
		assertTrue(sponsor.isHidden());
		assertTrue(sponsor.visibleChildren().isEmpty());

		enter(approved, Boolean.TRUE);
		assertFalse(sponsor.isHidden());
		assertEquals(ENTERED, model(name).getValue());

		enter(approved, Boolean.FALSE);
		_form.executeSave();
		assertEquals(ENTERED, _category.tValueByName(NAME));
	}

	/**
	 * The hidden fields of a referenced object hold no input of an edit that was cancelled.
	 */
	public void testObjectFieldsCancelWhileHidden() {
		set(_project, SPONSOR, _category);
		editProject();
		ObjectFieldsControl sponsor = objectFields(_form, SPONSOR);
		AttributeFieldControl name = nameOf(sponsor);
		enter(name, ENTERED);
		setRoles(_outsider, _responsible);

		_form.executeCancel();
		assertTrue(sponsor.isHidden());
		setRoles(_responsible, null);
		assertFalse(sponsor.isHidden());
		assertEquals("category", model(name).getValue());
	}

	// -- The table of a composition shown by the field of the composition --

	/**
	 * Losing the right to write a composition makes its table view only, but keeps the value entered
	 * in a part the user may still write.
	 */
	public void testCompositionFieldWriteLost() {
		TLObject own = newCategory(OWN_CATEGORIES);
		editProject();
		checkCompositionField(own, compositionField(OWN_CATEGORIES));
	}

	/**
	 * Like {@link #testCompositionFieldWriteLost()} for a composition shown by a view of its own.
	 */
	public void testCompositionViewWriteLost() {
		TLObject viewed = newCategory(VIEWED_CATEGORIES);
		editProject();
		AttributeViewControl view = compositionField(VIEWED_CATEGORIES);
		AttributeFieldModel place = shownModel(view, PLACE);
		assertNotNull(place);
		assertTrue(place.isEditable());

		setRoles(_outsider, _responsible);
		assertFalse("The view of an attribute the user may not write is not edited.", place.isEditable());
		assertSame(place, shownModel(view, PLACE));

		setRoles(_responsible, null);
		assertTrue(place.isEditable());
		checkCompositionField(viewed, view);
	}

	private void checkCompositionField(TLObject part, AttributeViewControl field) {
		RowSetTableControl table = find(field, RowSetTableControl.class);
		RowSetEditSession session = table.session();
		TLObject row = session.findRow(part);
		enter(input(table, row), ENTERED);

		setRoles(_outsider, _responsible);
		assertSame("The table stays.", table, find(field, RowSetTableControl.class));
		assertSame("The edit goes on.", session, table.session());
		assertFalse(session.isEditable());
		assertNull(input(table, row));
		assertEquals(ENTERED, row.tValueByName(NAME));
		assertTrue(_form.isDirty());

		setRoles(_responsible, null);
		assertSame(session, table.session());
		assertTrue(session.isEditable());
		assertEquals(ENTERED, input(table, row).getValue());

		// The table is not displayed at all.
		setRoles(_outsider, null);
		assertNull("Nothing of the composition is displayed.", find(field, RowSetTableControl.class));
		assertTrue(_form.isDirty());

		setRoles(_responsible, null);
		assertSame(table, find(field, RowSetTableControl.class));
		assertEquals(ENTERED, input(table, row).getValue());

		setRoles(_outsider, null);
		_form.executeSave();
		assertEquals(ENTERED, part.tValueByName(NAME));
	}

	/**
	 * The value entered in a part is dropped when the user may not write the part, also while the
	 * composition is not displayed.
	 */
	public void testCompositionFieldPartWriteLost() {
		TLObject own = newCategory(OWN_CATEGORIES);
		editProject();
		AttributeViewControl field = compositionField(OWN_CATEGORIES);
		RowSetTableControl table = find(field, RowSetTableControl.class);
		enter(input(table, table.session().findRow(own)), ENTERED);
		setRoles(_outsider, null);
		assertTrue(_form.isDirty());

		setReader(own, _outsider);
		assertFalse("Nothing is left to save.", _form.isDirty());
		_form.executeSave();
		assertEquals(CATEGORY, own.tValueByName(NAME));
	}

	/**
	 * Losing the rights to read and to write a composition at once drops the changes of its field
	 * shown as table, and sends no row to the client, neither with its entered nor with its stored
	 * value. Given back, the rights show the stored rows, which are edited again.
	 */
	public void testCompositionFieldReadAndWriteLost() throws IOException {
		TLObject own = newCategory(OWN_CATEGORIES);
		set(own, NAME, STORED);
		editProject();
		AttributeViewControl field = compositionField(OWN_CATEGORIES);
		RowSetTableControl table = find(field, RowSetTableControl.class);
		RowSetEditSession session = table.session();
		TagWriter page = new TagWriter();
		field.write(page);
		assertTrue("The client displays the rows.", page.toString().contains(STORED));
		enter(input(table, session.findRow(own)), ENTERED);

		_sent.clear();
		setRights(own, _outsider);
		assertNull("Nothing of the composition is displayed.", find(field, RowSetTableControl.class));
		assertNull(table.session());
		assertFalse("Nothing is left to save.", _form.isDirty());
		assertNotSent(STORED);
		assertNotSent(ENTERED);
		assertFalse(field.stateAsJSON().contains(STORED));
		assertFalse(field.stateAsJSON().contains(ENTERED));

		setRights(own, _responsible);
		assertSame(table, find(field, RowSetTableControl.class));
		assertSame("The edit goes on.", session, table.session());
		assertTrue(session.isEditable());
		assertEquals(1, session.currentRows().size());
		assertEquals(STORED, input(table, session.findRow(own)).getValue());
		assertTrue("The client displays the rows again.",
			_sent.stream().anyMatch(event -> event.toString().contains(STORED)));
	}

	/** Makes the given person the only one with rights on the project and the given category. */
	private void setRights(TLObject category, Person person) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(RESPONSIBLE, person);
			_project.tUpdateByName(VIEWER, null);
			category.tUpdateByName(READER, person);
			tx.commit();
		}
		_scope.synthesizeModelEvents();
	}

	private void assertNotSent(String text) {
		for (SSEEvent event : _sent) {
			assertFalse(event.toString(), event.toString().contains(text));
		}
	}

	// -- Added and removed rows --

	/**
	 * Losing the rights to create and to delete the rows takes back the added and the removed rows,
	 * while the right to change the set of rows is kept.
	 */
	public void testCreateAndDeleteLost() {
		checkCreateAndDeleteLost(OPEN_TASKS, true);
	}

	/**
	 * Like {@link #testCreateAndDeleteLost()} for rows that are not displayed any longer.
	 */
	public void testCreateAndDeleteLostWhileHidden() {
		checkCreateAndDeleteLost(CLOSED_TASKS, false);
	}

	private void checkCreateAndDeleteLost(String composition, boolean displayed) {
		TLObject kept = newPart(_project, composition, TASK);
		TLObject removed = addPart(composition);
		editProject();
		RowSetTableControl table = table(composition);
		table.removeRow(table.session().findRow(removed));
		assertNotNull(table.addRow(row -> row.tUpdateByName(NAME, ENTERED)));

		setReader(_category, _outsider);
		assertEquals("Another right does not matter.", 2, table.session().currentRows().size());
		assertNull(table.session().findRow(removed));

		setRoles(_outsider, _responsible);
		assertEquals(!displayed, table.isHidden());
		assertFalse("Nothing is left to save.", _form.isDirty());
		if (displayed) {
			assertEquals(List.of(kept, removed), table.session().currentRows());
			assertTrue("The set of rows may be changed.", table.session().isEditable());
			assertFalse(table.isRemovable(table.session().findRow(removed)));
			assertFalse(table.getAddRowCommand().isExecutable());
		}

		setRoles(_responsible, null);
		assertEquals(List.of(kept, removed), table.session().currentRows());
		assertTrue(table.isRemovable(table.session().findRow(removed)));
		assertTrue(table.getAddRowCommand().isExecutable());

		table.removeRow(table.session().findRow(removed));
		table.addRow(row -> row.tUpdateByName(NAME, ENTERED));
		_form.executeSave();
		assertFalse(removed.tValid());
		List<?> stored = (List<?>) _project.tValueByName(composition);
		assertEquals(2, stored.size());
		assertEquals(ENTERED, ((TLObject) stored.get(1)).tValueByName(NAME));
	}

	/**
	 * An approval rule that begins to refuse the creation in the owner takes back the added rows,
	 * and one that begins to refuse the deletion of a removed row brings it back, as losing the right
	 * does.
	 */
	public void testCreateAndDeleteVetoed() {
		TLObject removed = newPart(_project, OPEN_TASKS, TASK);
		editProject();
		RowSetTableControl table = table(OPEN_TASKS);
		assertNotNull(table.addRow(row -> row.tUpdateByName(NAME, ENTERED)));
		assertEquals(2, table.session().currentRows().size());

		renameAndNotify(_project, COMPLETED);
		assertEquals(List.of(removed), table.session().currentRows());
		assertFalse(_form.isDirty());
		assertDiscarded(TASK, "The project is completed.");
		assertFalse(table.getAddRowCommand().isExecutable());

		assertTrue(table.isRemovable(table.session().findRow(removed)));
		table.removeRow(table.session().findRow(removed));
		assertEquals(List.of(), table.session().currentRows());

		renameAndNotify(removed, LOCKED_TASK);
		assertDiscarded(LOCKED_TASK, "The task is locked.");
		assertEquals(List.of(removed), table.session().currentRows());
		assertFalse(_form.isDirty());
		assertFalse(table.isRemovable(table.session().findRow(removed)));
	}

	/**
	 * A row that the edit moves to another composition is not deleted: losing the right to delete it
	 * does not bring it back.
	 */
	public void testMovedRowWithDeleteVetoed() {
		TLObject moved = newPart(_project, OPEN_TASKS, TASK);
		editProject();
		RowSetTableControl table = table(OPEN_TASKS);
		table.removeRow(table.session().findRow(moved));
		_form.getOverlay().tUpdateByName(CLOSED_TASKS, List.of(moved));

		renameAndNotify(moved, LOCKED_TASK);
		assertEquals(List.of(), _messages.shown());
		assertEquals(List.of(), table.session().currentRows());

		_form.executeSave();
		assertTrue(moved.tValid());
		assertEquals(List.of(), _project.tValueByName(OPEN_TASKS));
		assertEquals(List.of(moved), _project.tValueByName(CLOSED_TASKS));
	}

	/**
	 * Linking and unlinking an object in the table of an ordinary reference neither creates nor
	 * deletes it: a rule refusing the creation in the owner, or the deletion of the object, does not
	 * apply.
	 */
	public void testLinkNoCreationOrDeletion() {
		TLObject task = newPart(_project, OPEN_TASKS, TASK);
		set(_project, MAIN_TASK, task);
		rename(task, LOCKED_TASK);
		rename(_project, COMPLETED);
		set(_category, READER, _responsible);
		editProject();

		RowSetTableControl categories = table(CATEGORIES);
		assertTrue(categories.offersRowChoice());
		assertEquals(1, categories.session().chooseRows(List.of(_category)).size());

		RowSetTableControl mainTask = table(MAIN_TASK);
		TLObject row = mainTask.session().findRow(task);
		assertTrue(mainTask.isRemovable(row));
		mainTask.removeRow(row);
		assertFalse("Deleting the task is refused.", table(OPEN_TASKS).isRemovable(row));

		_form.executeSave();
		assertEquals(Set.of(_category), Set.copyOf((Collection<?>) _project.tValueByName(CATEGORIES)));
		assertNull(_project.tValueByName(MAIN_TASK));
		assertTrue(task.tValid());
	}

	/**
	 * Linking and unlinking an object modifies the object holding the reference: a rule that begins
	 * to refuse that takes back the rows, and nothing can be linked or unlinked any longer.
	 */
	public void testLinkVetoed() {
		TLObject linked = newObject(qualified(CATEGORY), "linked");
		set(linked, READER, _responsible);
		set(_category, READER, _responsible);
		set(_project, CATEGORIES, Set.of(linked));
		editProject();
		RowSetTableControl table = table(CATEGORIES);
		table.setSelectionMode(SelectionMode.MULTI);
		assertTrue(table.offersSelectedRowsRemoval());
		table.session().chooseRows(List.of(_category));
		table.removeRow(table.session().findRow(linked));

		renameAndNotify(_project, FROZEN);
		assertDiscarded(FROZEN, label(CATEGORIES), "The project is frozen.");
		assertEquals(List.of(linked), table.session().currentRows());
		assertFalse(_form.isDirty());
		assertFalse(table.offersRowChoice());
		assertFalse(table.offersSelectedRowsRemoval());
	}

	/**
	 * The save asks the rules for the modification of the object holding the reference also when the
	 * form did not learn about the refusal before.
	 */
	public void testLinkVetoedBySave() {
		set(_category, READER, _responsible);
		editProject();
		table(CATEGORIES).session().chooseRows(List.of(_category));

		rename(_project, FROZEN);
		assertVetoed("The project is frozen.", _form::executeSave);
		assertEquals(Set.of(), Set.copyOf((Collection<?>) _project.tValueByName(CATEGORIES)));
	}

	/**
	 * A new object in an ordinary reference is not created in the object holding the reference: a
	 * rule refusing the creation there neither takes back the row nor refuses the save.
	 */
	public void testNewObjectInReference() {
		editProject();
		// May create a category without a container.
		becomeUser(_root);
		RowSetTableControl table = table(TOPIC);
		TLObject topic = TransientObjectFactory.INSTANCE.createObject(type(CATEGORY));
		topic.tUpdateByName(NAME, ENTERED);
		_form.getOverlay().tUpdateByName(TOPIC, topic);
		assertEquals(1, table.session().currentRows().size());

		renameAndNotify(_project, COMPLETED);
		assertEquals(1, table.session().currentRows().size());
		assertEquals(List.of(), _messages.shown());

		_form.executeSave();
		TLObject stored = (TLObject) _project.tValueByName(TOPIC);
		assertEquals(ENTERED, stored.tValueByName(NAME));
		assertNull(stored.tContainer());
	}

	/**
	 * A new part of a composition that another reference of the object refers to as well is created
	 * once, as the part of the composition, whichever table is displayed first.
	 */
	public void testNewPartInReference() {
		editProject();
		RowSetTableControl mainTask = table(MAIN_TASK);
		RowSetTableControl tasks = table(OPEN_TASKS);
		TLObject added = tasks.addRow(row -> row.tUpdateByName(NAME, ENTERED));
		mainTask.session().chooseRows(List.of(added));
		assertEquals(List.of(added), mainTask.session().currentRows());

		_form.executeSave();
		List<?> stored = (List<?>) _project.tValueByName(OPEN_TASKS);
		assertEquals(1, stored.size());
		assertSame(stored.get(0), _project.tValueByName(MAIN_TASK));
	}

	/**
	 * Unlinking a new part from an ordinary reference leaves it in its composition, and the save
	 * creates it.
	 */
	public void testUnlinkNewPart() {
		editProject();
		RowSetTableControl mainTask = table(MAIN_TASK);
		RowSetTableControl tasks = table(OPEN_TASKS);
		TLObject added = tasks.addRow(row -> row.tUpdateByName(NAME, ENTERED));
		mainTask.session().chooseRows(List.of(added));
		mainTask.removeRow(added);
		assertEquals(List.of(), mainTask.session().currentRows());
		assertEquals(List.of(added), tasks.session().currentRows());

		_form.executeSave();
		assertEquals(1, ((List<?>) _project.tValueByName(OPEN_TASKS)).size());
		assertNull(_project.tValueByName(MAIN_TASK));
	}

	/**
	 * A new part that is taken out of its composition, by the user or because a rule begins to refuse
	 * its creation, also leaves the other reference of the object, and is not created by the save.
	 */
	public void testDroppedPartLeavesReference() {
		editProject();
		RowSetTableControl mainTask = table(MAIN_TASK);
		RowSetTableControl tasks = table(OPEN_TASKS);

		TLObject removed = tasks.addRow(row -> row.tUpdateByName(NAME, ENTERED));
		mainTask.session().chooseRows(List.of(removed));
		tasks.removeRow(removed);
		assertEquals(List.of(), mainTask.session().currentRows());

		TLObject refused = tasks.addRow(row -> row.tUpdateByName(NAME, ENTERED));
		mainTask.session().chooseRows(List.of(refused));
		renameAndNotify(_project, COMPLETED);
		assertDiscarded(TASK, "The project is completed.");
		assertEquals(List.of(), tasks.session().currentRows());
		assertEquals(List.of(), mainTask.session().currentRows());

		_form.executeSave();
		assertEquals(List.of(), _project.tValueByName(OPEN_TASKS));
		assertNull(_project.tValueByName(MAIN_TASK));
	}

	/**
	 * A part added to a composition of a row is taken back when an approval rule begins to refuse the
	 * creation in the row.
	 */
	public void testCreateInRowVetoed() {
		TLObject task = newPart(_project, OPEN_TASKS, TASK);
		editProject();
		RowSetTableControl table = table(OPEN_TASKS);
		TLObject row = table.session().findRow(task);
		row.tUpdateByName("reports", List.of(TransientObjectFactory.INSTANCE.createObject(type("Report"), task)));
		assertTrue(_form.isDirty());

		renameAndNotify(task, LOCKED_TASK);
		assertEquals(List.of(), row.tValueByName("reports"));
		assertFalse(_form.isDirty());
	}

	/**
	 * When an approval rule begins to refuse the modification of the object, its fields show the
	 * stored values, and the user is told once which inputs were discarded and why.
	 */
	public void testInputVetoed() {
		editProject();
		AttributeFieldControl name = field(_form, NAME);
		AttributeFieldControl approved = field(_form, APPROVED);
		enter(name, ENTERED);
		enter(approved, Boolean.TRUE);

		renameAndNotify(_project, FROZEN);
		assertFalse(_form.isDirty());
		assertFalse(model(name).isEditable());
		assertEquals(FROZEN, model(name).getValue());
		assertDiscarded(FROZEN, label(NAME), label(APPROVED), "The project is frozen.");
	}

	/**
	 * A text a field has rejected is discarded with a message like a value.
	 */
	public void testRejectedInputVetoed() {
		editProject();
		AttributeFieldControl name = field(_form, NAME);
		model(name).rejectInput(REJECTED, ENTERED);

		renameAndNotify(_project, FROZEN);
		assertNull(model(name).getInputError());
		assertDiscarded(label(NAME), "The project is frozen.");
	}

	/**
	 * Without an input there is nothing to tell, nor after an input was saved.
	 */
	public void testNoMessageWithoutInput() {
		editProject();
		AttributeFieldControl name = field(_form, NAME);
		renameAndNotify(_project, FROZEN);
		assertFalse(model(name).isEditable());
		renameAndNotify(_project, "project");
		enter(name, FROZEN);
		_form.executeSave();
		_scope.synthesizeModelEvents();
		assertEquals(List.of(), _messages.shown());
	}

	/**
	 * The value entered in an attribute with fallback is dropped with a message naming the attribute,
	 * when the user may not write it any longer. The field shows the inherited value again.
	 */
	public void testFallbackWriteLost() {
		editProject();
		AttributeFieldControl title = field(_form, TITLE);
		enter(title, ENTERED);
		assertEquals(ENTERED, _form.getOverlay().tValueByName(TITLE));

		setRoles(_outsider, _responsible);
		assertFalse("Nothing is left to save.", _form.isDirty());
		assertFalse(model(title).isEditable());
		assertEquals("project", model(title).getValue());
		assertDiscardedFallback(TITLE, EXPLICIT_TITLE);

		_form.executeSave();
		assertNull(_project.tValueByName(EXPLICIT_TITLE));
	}

	/**
	 * Like {@link #testFallbackWriteLost()} for a reference with fallback.
	 */
	public void testFallbackReferenceWriteLost() {
		set(_project, CATEGORIES, List.of(_otherCategory));
		editProject();
		AttributeFieldControl categories = field(_form, INHERITED_CATEGORIES);
		enter(categories, List.of(_category));
		assertEquals(Set.of(_category), values(_form.getOverlay(), INHERITED_CATEGORIES));

		setRoles(_outsider, _responsible);
		assertFalse("Nothing is left to save.", _form.isDirty());
		assertFalse(model(categories).isEditable());
		assertEquals(Set.of(_otherCategory), values(_form.getOverlay(), INHERITED_CATEGORIES));
		assertDiscardedFallback(INHERITED_CATEGORIES, EXPLICIT_CATEGORIES);

		_form.executeSave();
		assertEquals(Set.of(), values(_project, EXPLICIT_CATEGORIES));
	}

	/**
	 * Losing the right to write attributes with fallback is not reported, if nothing was entered or
	 * the stored value was entered again.
	 */
	public void testFallbackWriteLostWithoutInput() {
		editProject();
		AttributeFieldControl title = field(_form, TITLE);
		AttributeFieldControl categories = field(_form, INHERITED_CATEGORIES);
		setRoles(_outsider, _responsible);
		assertFalse(model(title).isEditable());
		assertFalse(model(categories).isEditable());
		assertEquals(List.of(), _messages.shown());

		setRoles(_responsible, null);
		enter(title, ENTERED);
		enter(title, null);
		enter(categories, List.of(_category));
		enter(categories, List.of());
		setRoles(_outsider, _responsible);
		assertFalse(model(title).isEditable());
		assertEquals(List.of(), _messages.shown());
	}

	/**
	 * A new object does not store the values it inherits as its own.
	 */
	public void testNewObjectInherits() {
		TLObject stored = saveNewSection(section -> {
			// Nothing entered.
		});
		for (Map.Entry<String, String> entry : SECTION_STORAGE.entrySet()) {
			assertNull(entry.getKey(), stored.tValueByName(entry.getValue()));
			assertEquals(entry.getKey(), INHERITED, stored.tValueByName(entry.getKey()));
		}
	}

	/**
	 * A new object stores the values entered in its attributes with fallback.
	 */
	public void testNewObjectStoresExplicitValues() {
		TLObject stored =
			saveNewSection(section -> SECTION_STORAGE.keySet().forEach(part -> section.tUpdateByName(part, ENTERED)));
		for (Map.Entry<String, String> entry : SECTION_STORAGE.entrySet()) {
			assertEquals(entry.getKey(), ENTERED, stored.tValueByName(entry.getValue()));
			assertEquals(entry.getKey(), ENTERED, stored.tValueByName(entry.getKey()));
		}
	}

	private TLObject saveNewSection(Consumer<TLObject> init) {
		editProject();
		TLObject section = TransientObjectFactory.INSTANCE.createObject(type(SECTION), _project);
		SECTION_FALLBACKS.forEach(part -> section.tUpdateByName(part, INHERITED));
		init.accept(section);
		_form.getOverlay().tUpdateByName(SECTIONS, List.of(section));
		_form.executeSave();
		return (TLObject) ((List<?>) _project.tValueByName(SECTIONS)).get(0);
	}

	/**
	 * A value entered in a row for an attribute with fallback is reported under this attribute, when
	 * it is dropped, also if the storage attribute has a fallback itself.
	 */
	public void testFallbackRowWriteLost() throws ConfigurationException {
		for (String attribute : List.of(HEADING, FOOTER, SUMMARY)) {
			checkRowWriteLost(attribute, attribute, attribute);
			// Entered in a detail of the row, the table shows other attributes only.
			checkRowWriteLost(attribute, attribute, NAME);
		}
	}

	/**
	 * A value entered in a row that shows the storage attribute itself is reported under the storage
	 * attribute.
	 */
	public void testFallbackStorageRowWriteLost() throws ConfigurationException {
		checkRowWriteLost(OWN_HEADING, OWN_HEADING, OWN_HEADING);
		checkRowWriteLost(OWN_HEADING, OWN_HEADING, HEADING, OWN_HEADING);
	}

	/**
	 * Enters a value in a row, and checks that it is reported under the expected attribute only.
	 *
	 * @param columns
	 *        The attributes the row shows.
	 */
	private void checkRowWriteLost(String entered, String expected, String... columns) throws ConfigurationException {
		TLObject section = newPart(_project, SECTIONS, SECTION);
		editProject();
		ColumnDeclaration[] declarations = new ColumnDeclaration[columns.length];
		for (int n = 0; n < columns.length; n++) {
			declarations[n] =
				column("column", AttributeColumn.Config.class, "<column attribute='" + columns[n] + "'/>");
		}
		RowSetTableControl table = table(SECTIONS, GroupSpec.NONE, declarations);
		TLObject row = row(table, section);
		AttributeFieldModel cell = cells(table, row).stream().map(control -> shownModel(control, entered))
			.filter(Objects::nonNull).findFirst().orElse(null);
		assertEquals(List.of(columns).contains(entered), cell != null);
		if (cell == null) {
			row.tUpdateByName(entered, ENTERED);
		} else {
			enter(cell, ENTERED);
		}
		assertTrue(_form.isDirty());

		setRoles(_outsider, _responsible);
		assertFalse(_form.isDirty());
		String message = String.join("", _messages.shown());
		assertDiscarded(SECTION, sectionLabel(expected) + ": You may not change this object.");
		for (String other : List.of(HEADING, OWN_HEADING, FOOTER, "ownFooter", SUMMARY, "ownSummary", "innerSummary")) {
			assertEquals(message, other.equals(expected), message.contains(", " + sectionLabel(other) + ":"));
		}
		setRoles(_responsible, null);
		_form.executeCancel();
	}

	private static String sectionLabel(String attribute) {
		return MetaLabelProvider.INSTANCE.getLabel(part(SECTION, attribute));
	}

	/** Checks that the message names the attribute with fallback, not its storage attribute. */
	private void assertDiscardedFallback(String attribute, String storageAttribute) {
		String message = String.join("", _messages.shown());
		assertDiscarded(label(attribute));
		assertFalse(message, message.contains(label(storageAttribute)));
	}

	private static Set<Object> values(TLObject object, String attribute) {
		return Set.copyOf((Collection<?>) object.tValueByName(attribute));
	}

	private static String label(String attribute) {
		return MetaLabelProvider.INSTANCE.getLabel(part(PROJECT, attribute));
	}

	/** Checks that a single message was shown since the last check, containing the given texts. */
	private void assertDiscarded(String... texts) {
		assertEquals(_messages.shown().toString(), 1, _messages.shown().size());
		String message = _messages.shown().remove(0);
		assertTrue(message, message.startsWith("warning: "
			+ RecordingErrorSink.text(Fragments.message(com.top_logic.layout.view.I18NConstants.INPUT_DISCARDED))));
		for (String text : texts) {
			assertTrue(message, message.contains(text));
		}
	}

	private void renameAndNotify(TLObject object, String name) {
		rename(object, name);
		_scope.synthesizeModelEvents();
	}

	/**
	 * A removed row that comes back does not bring the values the user may not write any longer.
	 */
	public void testRemovedRowComesBackWithoutInput() {
		TLObject task = newPart(_project, OPEN_TASKS, TASK);
		editProject();
		RowSetTableControl table = table(OPEN_TASKS);
		TLObject row = table.session().findRow(task);
		enter(input(table, row), ENTERED);
		table.removeRow(row);

		setRoles(_outsider, _responsible);
		assertSame(row, table.session().findRow(task));
		assertEquals(TASK, row.tValueByName(NAME));
		assertFalse(_form.isDirty());
	}

	/**
	 * A part added to the composition of a row without passing a table is dropped with the right to
	 * create it, the part removed from it comes back with the right to delete it.
	 */
	public void testPartsOfRow() {
		TLObject task = newPart(_project, OPEN_TASKS, TASK);
		TLObject subtask = newPart(task, SUBTASKS, TASK);
		editProject();
		RowSetTableControl table = table(OPEN_TASKS);
		TLObject row = table.session().findRow(task);
		TLObject created = table.session().level().create(type(TASK), row);
		row.tUpdateByName(SUBTASKS, List.of(created));
		assertTrue(_form.isDirty());

		setRoles(_outsider, _responsible);
		assertEquals(List.of(subtask), row.tValueByName(SUBTASKS));
		assertFalse(_form.isDirty());
	}

	/**
	 * The parts of an unordered composition written in another order are no input that could be lost
	 * with the right to write the composition.
	 */
	public void testOtherOrderOfParts() {
		TLObject own = newCategory(OWN_CATEGORIES);
		set(own, ATTACHMENTS,
			List.of(newObject(qualified(ATTACHMENT), "first"), newObject(qualified(ATTACHMENT), "second")));
		editProject();
		RowSetTableControl table = table(OWN_CATEGORIES);
		TLObject row = table.session().findRow(own);
		List<Object> parts = new ArrayList<>((Collection<?>) row.tValueByName(ATTACHMENTS));
		assertEquals(2, parts.size());
		Collections.reverse(parts);
		row.tUpdateByName(ATTACHMENTS, parts);
		assertFalse(_form.isDirty());
		assertTrue(AttributeModeTracker.isWritable(row, row.tType().getPart(ATTACHMENTS)));

		setReader(_category, _outsider);
		setReader(own, _outsider);
		assertFalse(AttributeModeTracker.isWritable(row, row.tType().getPart(ATTACHMENTS)));
		assertEquals(parts, new ArrayList<>((Collection<?>) row.tValueByName(ATTACHMENTS)));
	}

	/**
	 * The text rejected in one of the values of a field stays while the edit goes on, keeps the form
	 * from being saved, and is dropped when the edit ends.
	 */
	public void testRejectedTextInValueList() {
		editProject();
		AttributeFieldControl direct = field(_form, NAME);
		ReactValueListControl list = new ReactValueListControl(_reactContext, model(direct),
			FieldSpec.of(String.class, NAME), FieldControlRegistry.TEXT);
		_controls.add(list);
		AbstractFieldModel element =
			(AbstractFieldModel) ((ReactFormFieldControl) list.visibleChildren().iterator().next()).getFieldModel();
		element.setError(REJECTED);

		setRoles(_responsible, _outsider);
		assertEquals(REJECTED, element.getInputError());
		enter(field(_form, APPROVED), Boolean.TRUE);
		try {
			_form.executeSave();
			fail("The rejected text must not be ignored.");
		} catch (TopLogicException expected) {
			assertTrue(_form.isEditMode());
		}

		_form.executeCancel();
		assertNull(element.getInputError());
		assertNull(model(direct).getInputError());
	}

	/**
	 * A change that was refused from the start is not dropped: the save tells the user about it.
	 */
	public void testRefusedInputStays() {
		TLObject task = newPart(_project, OPEN_TASKS, TASK);
		editProject();
		RowSetTableControl table = table(OPEN_TASKS);
		TLObject row = table.session().findRow(task);
		row.tUpdateByName(SECRET, ENTERED);

		setReader(_category, _outsider);
		assertEquals(ENTERED, row.tValueByName(SECRET));
		try {
			_form.executeSave();
			fail("Nobody may write the secret.");
		} catch (TopLogicException expected) {
			assertTrue(_form.isEditMode());
		}
	}

	// -- The cells of a table --

	/**
	 * The cells of a row follow the rights on the row; those of another row stay as they are.
	 */
	public void testCellsFollowRights() {
		TLObject first = newCategory(OWN_CATEGORIES);
		TLObject second = newObject(qualified(CATEGORY), "second");
		setReader(second, _responsible);
		set(_project, OWN_CATEGORIES, List.of(first, second));
		editProject();
		RowSetTableControl table = table(OWN_CATEGORIES);
		TLObject firstRow = table.session().findRow(first);
		TLObject secondRow = table.session().findRow(second);
		AbstractFieldModel firstInput = input(table, firstRow);
		AbstractFieldModel secondInput = input(table, secondRow);
		ReactControl secondControl = inputs(table).get(secondRow);
		enter(firstInput, ENTERED);
		enter(secondInput, ENTERED);

		setReader(first, _outsider);
		assertNull("Not editable.", input(table, firstRow));
		assertEquals("Not saved.", CATEGORY, firstRow.tValueByName(NAME));
		assertSame("The other row is not touched.", secondControl, inputs(table).get(secondRow));
		assertSame(secondInput, input(table, secondRow));
		assertEquals(ENTERED, secondInput.getValue());
		assertTrue(_form.isDirty());

		setReader(first, _responsible);
		assertNotNull("Editable again.", input(table, firstRow));
		assertEquals(CATEGORY, input(table, firstRow).getValue());
		assertSame(secondControl, inputs(table).get(secondRow));

		setReader(first, _outsider);
		_form.executeSave();
		assertEquals(CATEGORY, first.tValueByName(NAME));
		assertEquals(ENTERED, second.tValueByName(NAME));
	}

	/**
	 * The cell of a composition, whose parts are edited in a dialog, displays the parts only when the
	 * user may not change them any longer; so does the dialog that is open.
	 */
	public void testDialogCellFollowsRights() {
		TLObject task = newPart(_project, OPEN_TASKS, TASK);
		TLObject subtask = newPart(task, SUBTASKS, TASK);
		editProject();
		RowSetEditSession session = table(OPEN_TASKS).session();
		TLObject row = session.findRow(task);
		ColumnSetup column = AttributeColumn.derived(type(TASK).getPartOrFail(SUBTASKS))
			.resolve(new ColumnResolution(type(TASK), null)).iterator().next();
		DialogCellModel cell = (DialogCellModel) session.cellModel(row, column);
		assertTrue(cell.isEditable());

		EditorSession dialog = new CompositionEditing(cell).open(cell, true);
		ReactControl content = dialog.createEditor(_reactContext, () -> fail("The dialog stays open."));
		_controls.add(content);
		RowSetEditSession parts = find(content, RowSetTableControl.class).session();
		assertNotNull(parts.addRow(type(TASK), null));

		setRoles(_outsider, _responsible);
		assertSame(cell, session.cellModel(row, column));
		assertFalse("The value is displayed only.", cell.isEditable());
		assertFalse(parts.isEditable());
		assertEquals("The new part is dropped.", List.of(subtask), parts.currentRows());

		setRoles(_responsible, null);
		assertTrue(cell.isEditable());
		assertTrue(parts.isEditable());
		enter(input(find(content, RowSetTableControl.class), parts.findRow(subtask)), ENTERED);
		dialog.apply();
		_form.executeSave();
		assertEquals(ENTERED, subtask.tValueByName(NAME));
	}

	/**
	 * The form in the dialog of a cell, showing the view of the attribute, follows the rights as well.
	 */
	public void testViewDialogFollowsRights() {
		TLObject task = newPart(_project, OPEN_TASKS, TASK);
		editProject();
		RowSetEditSession session = table(OPEN_TASKS).session();
		TLObject row = session.findRow(task);
		DialogCellModel cell =
			new DialogCellModel(row, type(TASK).getPartOrFail(NAME), session.owner(), session.level(), true);

		EditorSession dialog = new AttributeViewEditing(cell, nameView()).open(cell, true);
		ReactControl content =
			dialog.createEditor(new CommittedModelChanges.ScopedReactContext(_scope), () -> fail("The dialog stays open."));
		content.attach();
		_controls.add(content);
		enter(shownModel(content, NAME), ENTERED);

		setRoles(_outsider, _responsible);
		assertFalse(shownModel(content, NAME).isEditable());
		assertEquals(TASK, shownModel(content, NAME).getValue());
		assertTrue(dialog.apply());
		assertFalse("Nothing is left to save.", _form.isDirty());
	}

	/**
	 * The dialog of a cell edits the attribute the user may write, although the user may not write
	 * the object as a whole; another attribute in the dialog is displayed only.
	 */
	public void testViewDialogOfWritableAttribute() {
		TLObject own = newCategory(OWN_CATEGORIES);
		editProject();
		assertFalse("The object as a whole is not edited.",
			ModelAccessPolicy.onEdit(SimpleBoundCommandGroup.WRITE, own).isExecutable());
		RowSetEditSession session = table(OWN_CATEGORIES).session();
		TLObject row = session.findRow(own);
		DialogCellModel cell = new DialogCellModel(row, type(CATEGORY).getPartOrFail(NAME), session.owner(),
			session.level(), true);

		EditorSession dialog = new AttributeViewEditing(cell, nameView()).open(cell, true);
		ReactControl content = dialog.createEditor(new CommittedModelChanges.ScopedReactContext(_scope),
			() -> fail("The dialog stays open."));
		content.attach();
		_controls.add(content);
		AttributeFieldModel name = shownModel(content, NAME);
		assertTrue(name.isEditable());
		FormControl dialogForm = find(content, FormControl.class);
		assertFalse("Not writable.", model(field(dialogForm, READER)).isEditable());

		enter(name, ENTERED);
		assertTrue(dialog.apply());
		assertEquals(ENTERED, row.tValueByName(NAME));
		_form.executeSave();
		assertEquals(ENTERED, own.tValueByName(NAME));
	}

	/**
	 * A form on an object of which the user may write a single attribute only is not edited.
	 */
	public void testFormOfObjectWithWritableAttribute() {
		setReader(_category, _responsible);
		becomeUser(_responsible);
		assertTrue(AttributeModeTracker.isWritable(_category, type(CATEGORY).getPartOrFail(NAME)));
		_form = new FormControl(_reactContext, _category, "no model", NoTokenHandling.INSTANCE);
		assertFalse(_form.editPermission().isExecutable());
		assertFalse(_form.enterEditMode());

		_form.setEditedAttribute(type(CATEGORY).getPartOrFail(READER));
		assertFalse("The attribute is not writable.", _form.editPermission().isExecutable());
	}

	/**
	 * The text of a rejected input in the fields of a referenced object stays when the object of the
	 * form or the referenced object is changed, and while the fields are hidden - as in a field of the
	 * form itself.
	 */
	public void testRejectedTextStays() {
		set(_project, APPROVED_SPONSOR, _category);
		set(_project, APPROVED, Boolean.TRUE);
		editProject();
		AttributeFieldControl approved = field(_form, APPROVED);
		AttributeFieldControl direct = field(_form, NAME);
		ObjectFieldsControl sponsor = objectFields(_form, APPROVED_SPONSOR);
		AttributeFieldControl name = nameOf(sponsor);
		reject(direct);
		reject(name);

		setRoles(_responsible, _outsider);
		assertRejected(direct);
		assertRejected(name);

		set(_category, NAME, "renamed");
		_scope.synthesizeModelEvents();
		assertRejected(name);

		enter(approved, Boolean.FALSE);
		assertTrue(sponsor.isHidden());
		enter(approved, Boolean.TRUE);
		assertFalse(sponsor.isHidden());
		assertRejected(name);

		_form.executeCancel();
		assertNull("The edit is over.", model(name).getInputError());
		assertNull(model(direct).getInputError());
		assertTrue(_form.enterEditMode());
		assertNull(model(name).getInputError());
		assertEquals("renamed", model(name).getValue());
	}

	/**
	 * A rejected input keeps the edited object when the reference points to another one. The fields of
	 * the other object, shown when the input is corrected to the old value, have nothing of it.
	 */
	public void testRejectedTextOfOtherObject() {
		TLObject other = newObject(qualified(CATEGORY), "other");
		setReader(other, _responsible);
		set(_project, SPONSOR, _category);
		editProject();
		ObjectFieldsControl sponsor = objectFields(_form, SPONSOR);
		AttributeFieldControl name = nameOf(sponsor);
		reject(name);

		set(_project, SPONSOR, other);
		_scope.synthesizeModelEvents();
		assertSame(_category, sponsor.getDisplayedObject());
		assertRejected(name);

		model(name).discardRejectedInput();
		assertSame(other, sponsor.getDisplayedObject());
		assertNull(model(name).getInputError());
		assertEquals("other", model(name).getValue());
	}

	/**
	 * A reference shows the objects the user may discover now, whatever commit gives or takes the
	 * right on one of them: in the field choosing them, and in the preview of a cell edited in a
	 * dialog.
	 */
	public void testLabelsFollowRights() {
		TLObject category = newObject(qualified(CATEGORY), "shown");
		setReader(category, _responsible);
		set(_project, CATEGORIES, Set.of(category));
		editProject();
		AttributeFieldControl field = field(_form, CATEGORIES);
		field.getChromeControl().attach();
		_controls.add(field.getChromeControl());
		TLStructuredTypePart part = _project.tType().getPart(CATEGORIES);
		DialogCellModel cell =
			new DialogCellModel(_form.getOverlay(), part, RowSetOwner.ofForm(_form), null, true);
		ReactControl preview = AttributeViewEditing.createControl(_reactContext, cell, part, nameView());
		preview.attach();
		_controls.add(preview);
		assertShown(field.getChromeControl(), preview, "shown", MaskedValues.placeholder());

		setReader(category, _outsider);
		assertShown(field.getChromeControl(), preview, MaskedValues.placeholder(), "shown");

		setReader(category, _responsible);
		assertShown(field.getChromeControl(), preview, "shown", MaskedValues.placeholder());
		assertFalse(_form.isDirty());
	}

	private static void assertShown(ReactControl field, ReactControl preview, String shown, String hidden) {
		assertEquals(shown, ((ReactCompactFieldControl) preview).getPreviewText());
		String value = find(field, ReactDropdownSelectControl.class).scriptingScalarState().get("value").toString();
		assertTrue(value, value.contains("=" + shown));
		assertFalse(value, value.contains("=" + hidden));
	}

	/**
	 * An input that was rejected is an unsaved change, also as the only one: the save is refused
	 * naming the field, and only the end of the edit drops the input.
	 */
	public void testRejectedTextIsUnsavedChange() {
		editProject();
		AttributeFieldControl name = field(_form, NAME);
		reject(name);
		assertTrue("Marked as changed.", name.getChromeControl().stateAsJSON().contains("\"dirty\":true"));
		model(name).setError(null);
		assertFalse(name.getChromeControl().stateAsJSON().contains("\"dirty\":true"));
		checkRejectedInput(model(name));
		assertFalse(name.isDirty());
	}

	/** An input rejected in a cell is an unsaved change of the form. */
	public void testRejectedTextInCellIsUnsavedChange() {
		TLObject own = newCategory(OWN_CATEGORIES);
		editProject();
		RowSetTableControl table = table(OWN_CATEGORIES);
		TLObject row = table.session().findRow(own);
		assertFalse(table.session().isRowDirty(row));
		input(table, row).setError(REJECTED);
		assertTrue(table.session().isRowDirty(row));
		input(table, row).setError(null);
		checkRejectedInput(input(table, row));
	}

	private void checkRejectedInput(AbstractFieldModel input) {
		DirtyChannel scope = new DirtyChannel();
		_form.setScopeDirtyChannel(scope);
		input.setError(REJECTED);
		assertTrue(_form.isDirty());
		assertTrue(_form.hasErrors());
		assertTrue(scope.hasDirtyHandlers());
		input.setError(null);
		assertFalse("Corrected to the stored value.", _form.isDirty());
		assertFalse(scope.hasDirtyHandlers());

		input.setError(REJECTED);
		for (Runnable store : List.<Runnable> of(_form::executeApply, _form::executeSave, _form::executeStoreState,
			_form::leaveEditMode)) {
			try {
				store.run();
				fail("The rejected text must not be dropped.");
			} catch (TopLogicException expected) {
				assertTrue(_form.isEditMode());
				assertEquals(REJECTED, input.getInputError());
			}
		}
		assertEquals(1, _form.visibleErrorDetails().size());

		_form.executeCancel();
		assertFalse(_form.isEditMode());
		assertFalse(_form.isDirty());
		assertFalse(scope.hasDirtyHandlers());
	}

	/** A rejected input is dropped with the right to write the attribute, like any other input. */
	public void testRejectedTextWriteLost() {
		setRoles(_responsible, _responsible);
		editProject();
		AttributeFieldControl rating = field(_form, RATING);
		assertTrue(model(rating).isEditable());
		reject(rating);

		setRoles(_responsible, _outsider);
		assertFalse(model(rating).isEditable());
		assertNull(model(rating).getInputError());
		assertFalse(_form.isDirty());
	}

	/**
	 * A cell that is displayed only does not keep the value the user may not read any longer, while
	 * the rows are edited.
	 */
	public void testDisplayedCellReadLost() {
		TLObject first = newCategory(OWN_CATEGORIES);
		TLObject second = newObject(qualified(CATEGORY), "second");
		setReader(second, _responsible);
		set(_project, OWN_CATEGORIES, List.of(first, second));
		editProject();
		RowSetTableControl table = new RowSetTableControl(new DefaultViewContext(_reactContext), _form,
			new AttributeRowSetBinding(OWN_CATEGORIES), List.of(), RowEditPolicy.ALL);
		table.setRowEditable(row -> false);
		table.init();
		_controls.add(table);
		assertTrue(inputs(table).isEmpty());
		assertTrue(state(table).contains(CATEGORY));
		assertTrue(state(table).contains("second"));
		assertFalse(state(table).contains(MaskedValues.placeholder()));

		setReader(first, _outsider);
		assertFalse("The value is withheld.", state(table).contains(CATEGORY));
		assertTrue(state(table).contains(MaskedValues.placeholder()));
		assertTrue("The other row is displayed on.", state(table).contains("second"));

		setReader(first, _responsible);
		assertTrue(state(table).contains(CATEGORY));
		assertFalse(state(table).contains(MaskedValues.placeholder()));
	}

	/**
	 * A read-only cell is kept when a commit finds the objects of an unordered reference in another
	 * order, and built again when one of them is withheld.
	 */
	public void testShownInOtherOrder() throws ConfigurationException {
		TLObject own = newCategory(OWN_CATEGORIES);
		TLObject first = newObject(qualified(CATEGORY), "first");
		TLObject second = newObject(qualified(CATEGORY), "second");
		TLObject third = newObject(qualified(CATEGORY), "third");
		for (TLObject category : List.of(first, second, third)) {
			setReader(category, _responsible);
		}
		set(_project, CATEGORIES, Set.of(first, second, third));
		editProject();
		RowSetTableControl table = table(OWN_CATEGORIES, GroupSpec.NONE,
			computedColumn("all", CATEGORY, "multiple='true'", "$row.container().get(`" + qualified(PROJECT) + "#" + CATEGORIES + "`)"));
		ReactControl cell = cells(table, row(table, own)).get(0);
		assertTrue(state(cell), state(cell).contains("third"));
		assertTrue(state(cell), state(cell).contains("first"));

		List<Object> reversed = new ArrayList<>((Collection<?>) _form.getOverlay().tValueByName(CATEGORIES));
		Collections.reverse(reversed);
		_form.getOverlay().tUpdateByName(CATEGORIES, reversed);
		assertEquals(reversed, new ArrayList<>((Collection<?>) _form.getOverlay().tValueByName(CATEGORIES)));
		setRoles(_responsible, _responsible);
		assertSame(cell, cells(table, row(table, own)).get(0));

		setReader(third, _outsider);
		ReactControl rebuilt = cells(table, row(table, own)).get(0);
		assertNotSame(cell, rebuilt);
		assertFalse(state(rebuilt).contains("third"));
	}

	/**
	 * A read-only cell of a reference shows the placeholder for an object the user may no longer
	 * discover, and is kept when a commit finds the withheld objects in another order.
	 */
	public void testObjectsWithheldInCell() throws ConfigurationException {
		TLObject first = newObject(qualified(CATEGORY), "first");
		TLObject second = newObject(qualified(CATEGORY), "second");
		setReader(first, _responsible);
		setReader(second, _outsider);
		set(_project, CATEGORIES, Set.of(first, second));
		editProject();
		RowSetTableControl table = table(
			new QueryRowSetBinding(() -> List.of(_project), type(PROJECT), List.of(), RowSetBinding.RemoveMode.NONE),
			GroupSpec.NONE,
			column("column", AttributeColumn.Config.class, "<column attribute='" + CATEGORIES + "' readonly='true'/>"));
		ReactControl cell = cells(table, row(table, _project)).get(0);
		assertTrue(state(cell), state(cell).contains("first"));
		assertTrue(state(cell), state(cell).contains(MaskedValues.placeholder()));

		setReader(first, _outsider);
		ReactControl withheld = cells(table, row(table, _project)).get(0);
		assertNotSame(cell, withheld);
		assertFalse(state(withheld), state(withheld).contains("first"));

		TLObject row = row(table, _project);
		List<Object> reversed = new ArrayList<>((Collection<?>) row.tValueByName(CATEGORIES));
		Collections.reverse(reversed);
		row.tUpdateByName(CATEGORIES, reversed);
		assertEquals(reversed, new ArrayList<>((Collection<?>) row.tValueByName(CATEGORIES)));
		setRoles(_responsible, _responsible);
		assertSame(withheld, cells(table, row(table, _project)).get(0));
	}

	/**
	 * A subtotal in the header row of a group is withheld with the right to read the values it is
	 * computed from.
	 */
	public void testSubtotalReadLost() throws ConfigurationException {
		newCategory(OWN_CATEGORIES);
		TLObject other = newObject(qualified(CATEGORY), "first");
		setReader(other, _responsible);
		set(_project, CATEGORIES, Set.of(other));
		editProject();
		RowSetTableControl table = table(OWN_CATEGORIES, new GroupSpec(List.of("group")),
			computedColumn("group", null, "", "'group'"),
			computedColumn("names", null, "aggregate=\"$members.map(r -> $r.container().get(`" + qualified(PROJECT) + "#"
				+ CATEGORIES + "`).map(c -> $c.get(`" + qualified(CATEGORY) + "#" + NAME + "`))).flatten().join()\"", "''"));
		assertTrue(state(cells(table, null).get(1)), state(cells(table, null).get(1)).contains("first"));

		setReader(other, _outsider);
		assertFalse(state(cells(table, null).get(1)).contains("first"));

		setReader(other, _responsible);
		assertTrue(state(cells(table, null).get(1)), state(cells(table, null).get(1)).contains("first"));
	}

	/**
	 * A column script reading an attribute the user may not read delivers the placeholder for the row
	 * being edited, as it does for the stored object, whether the script reads the row itself or gets
	 * to it from another object.
	 */
	public void testScriptDeniedOnEditedRow() throws ConfigurationException {
		checkScriptDenied(true);
	}

	/** Like {@link #testScriptDeniedOnEditedRow()} for a row that is displayed only. */
	public void testScriptDeniedOnReadOnlyRow() throws ConfigurationException {
		checkScriptDenied(false);
	}

	private void checkScriptDenied(boolean editable) throws ConfigurationException {
		TLObject stored = newValuedCategory();
		editProject();
		RowSetTableControl table = table(new AttributeRowSetBinding(OWN_CATEGORIES), GroupSpec.NONE, editable,
			computedColumn("direct", null, "", "$row.get(" + VALUATION + ")"),
			computedColumn("navigated", null, "", "$row.container().get(" + PARTS + ").firstElement().get(" + VALUATION + ")"));
		TLObject row = row(table, stored);
		for (ReactControl cell : cells(table, row).subList(0, 2)) {
			assertTrue(state(cell), state(cell).contains(MaskedValues.placeholder()));
			assertFalse(state(cell), state(cell).contains(STORED));
		}

		row.tUpdateByName(VALUATION_NAME, ENTERED);
		grantValuation(stored);
		for (ReactControl cell : cells(table, row(table, stored)).subList(0, 2)) {
			assertTrue("The value of the form is shown: " + state(cell), state(cell).contains(ENTERED));
		}

		setRoles(_responsible, null);
		for (ReactControl cell : cells(table, row(table, stored)).subList(0, 2)) {
			assertTrue(state(cell), state(cell).contains(MaskedValues.placeholder()));
			assertFalse(state(cell), state(cell).contains(ENTERED));
		}
	}

	/**
	 * A subtotal computed from an attribute the user may not read is withheld, whether the aggregate
	 * reads the rows itself or gets to them from another object.
	 */
	public void testAggregateDenied() throws ConfigurationException {
		TLObject stored = newValuedCategory();
		editProject();
		RowSetTableControl table = table(OWN_CATEGORIES, new GroupSpec(List.of("group")),
			computedColumn("group", null, "", "'group'"),
			computedColumn("direct", null, "aggregate=\"$members.firstElement().get(" + VALUATION + ")\"", "''"),
			computedColumn("navigated", null, "aggregate=\"$members.firstElement().container().get(" + PARTS
				+ ").firstElement().get(" + VALUATION + ")\"", "''"));
		for (ReactControl subtotal : cells(table, null).subList(1, 3)) {
			assertTrue(state(subtotal), state(subtotal).contains(MaskedValues.placeholder()));
			assertFalse(state(subtotal), state(subtotal).contains(STORED));
		}

		grantValuation(stored);
		for (ReactControl subtotal : cells(table, null).subList(1, 3)) {
			assertTrue(state(subtotal), state(subtotal).contains(STORED));
		}
	}

	/**
	 * A cell whose class or color role is computed from an attribute the user may not read has none,
	 * and is displayed without an error.
	 */
	public void testCellClassAndRoleDenied() throws ConfigurationException {
		TLObject stored = newValuedCategory();
		editProject();
		String direct = "$row.get(" + VALUATION + ")";
		String navigated = "$row.container().get(" + PARTS + ").firstElement().get(" + VALUATION + ")";
		RowSetTableControl table = table(OWN_CATEGORIES, GroupSpec.NONE,
			computedColumn("directClass", null, "cell-class=\"" + direct + "\"", "'shown'"),
			computedColumn("navigatedClass", null, "cell-class=\"" + navigated + "\"", "'shown'"),
			computedColumn("directRole", null, "cell-role=\"" + direct + " == null ? null : 'warning'\"", "'shown'"),
			computedColumn("navigatedRole", null, "cell-role=\"" + navigated + " == null ? null : 'warning'\"", "'shown'"));
		assertStyles(table, Map.of(), Map.of());
		for (ReactControl cell : cells(table, row(table, stored)).subList(0, 4)) {
			assertTrue(state(cell), state(cell).contains("shown"));
		}

		grantValuation(stored);
		assertStyles(table, Map.of("directClass", STORED, "navigatedClass", STORED),
			Map.of("directRole", "warning", "navigatedRole", "warning"));
	}

	/**
	 * The class and the color role of a row follow the rights and the inputs like those of a cell,
	 * also where they are computed from an object the script gets to from the row.
	 */
	public void testRowClassAndRoleDenied() throws ConfigurationException {
		TLObject stored = newValuedCategory();
		editProject();
		String valuation = "$row.container().get(" + PARTS + ").firstElement().get(" + VALUATION + ")";
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestInputsFollowRights.class);
		AttributeTableElement.Config config = (AttributeTableElement.Config) read(context,
			AttributeTableElement.Config.TAG_NAME, AttributeTableElement.Config.class,
			"<" + AttributeTableElement.Config.TAG_NAME + " row-class=\"" + valuation + "\" row-role=\"" + valuation
				+ " == null ? null : 'warning'\" attribute='" + OWN_CATEGORIES + "'/>");
		RowSetTableControl table = new RowSetTableControl(new DefaultViewContext(_reactContext), _form,
			new AttributeRowSetBinding(OWN_CATEGORIES), List.of(computedColumn("text", null, "", "'shown'")),
			RowEditPolicy.ALL);
		table.setRowCssClass(RowFunction.rowClass(context, config).bind(List.of()));
		table.setRowColor(RowFunction.rowRole(context, config).bind(List.of()));
		table.init();
		table.attach();
		_controls.add(table);
		assertRowStyle(table, null, null);

		grantValuation(stored);
		assertRowStyle(table, STORED, "warning");

		row(table, stored).tUpdateByName(VALUATION_NAME, ENTERED);
		assertRowStyle(table, ENTERED, "warning");

		setRoles(_responsible, null);
		assertRowStyle(table, null, null);
	}

	private static void assertRowStyle(RowSetTableControl table, String cssClass, String role) {
		Map<?, ?> row = onlyRow(table);
		assertEquals(cssClass, row.get("cssClass"));
		assertEquals(role, row.get(ReactValueColor.ROLE));
	}

	private static void assertStyles(RowSetTableControl table, Map<?, ?> classes, Map<?, ?> roles) {
		Map<?, ?> row = onlyRow(table);
		assertEquals(classes, row.get("cellClasses") == null ? Map.of() : row.get("cellClasses"));
		assertEquals(roles, row.get("cellRoles") == null ? Map.of() : row.get("cellRoles"));
	}

	/** The state of the only row sent to the client. */
	private static Map<?, ?> onlyRow(RowSetTableControl table) {
		String json = table.getTableControl().stateAsJSON();
		try {
			List<?> rows = (List<?>) ((Map<?, ?>) JSON.fromString(json)).get("rows");
			assertEquals(json, 1, rows.size());
			return (Map<?, ?>) rows.get(0);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("Not the JSON state of a control: " + json, ex);
		}
	}

	/**
	 * An attribute derived from one the user may not read is computed with the rights of its
	 * definition and keeps showing its value, also the one computed from the input of the form.
	 */
	public void testDerivedAttributeNotDenied() throws ConfigurationException {
		TLObject stored = newValuedCategory();
		editProject();
		RowSetTableControl table = table(OWN_CATEGORIES, GroupSpec.NONE,
			computedColumn("script", null, "", "$row.get(`" + qualified(CATEGORY) + "#valuationSummary`)"),
			column("column", AttributeColumn.Config.class, "<column attribute='valuationSummary'/>"));
		TLObject row = row(table, stored);
		for (ReactControl cell : cells(table, row).subList(0, 2)) {
			assertTrue(state(cell), state(cell).contains(STORED));
		}

		row.tUpdateByName(VALUATION_NAME, ENTERED);
		for (ReactControl cell : cells(table, row).subList(0, 2)) {
			assertTrue(state(cell), state(cell).contains(ENTERED));
		}
	}

	/** The only category of the project's composition, with a valuation the user may not read. */
	private TLObject newValuedCategory() {
		TLObject result = newCategory(OWN_CATEGORIES);
		set(result, VALUATION_NAME, STORED);
		return result;
	}

	/** Lets the user read the valuation of the given category, as viewer of the project. */
	private void grantValuation(TLObject category) {
		set(_project, CATEGORY_REF, category);
		setRoles(_responsible, _responsible);
	}

	private RowSetTableControl table(String reference, GroupSpec grouping, ColumnDeclaration... columns) {
		return table(new AttributeRowSetBinding(reference), grouping, columns);
	}

	private RowSetTableControl table(RowSetBinding binding, GroupSpec grouping, ColumnDeclaration... columns) {
		return table(binding, grouping, true, columns);
	}

	private RowSetTableControl table(RowSetBinding binding, GroupSpec grouping, boolean editable,
			ColumnDeclaration... columns) {
		RowSetTableControl result = new RowSetTableControl(new DefaultViewContext(_reactContext), _form, binding,
			List.of(columns), RowEditPolicy.ALL);
		result.setRowEditable(row -> editable);
		result.setGrouping(x -> grouping);
		result.init();
		result.attach();
		_controls.add(result);
		return result;
	}

	private static TLObject row(RowSetTableControl table, TLObject stored) {
		return table.session().findRow(stored);
	}

	/** The cells of the given row, {@code null} for the header row of the only group. */
	private static List<ReactControl> cells(RowSetTableControl table, TLObject row) {
		for (ScriptingItem item : table.getTableControl().scriptingItems()) {
			if (item.object() == row) {
				return item.controls();
			}
		}
		throw new AssertionError("Not displayed: " + row);
	}

	/**
	 * A column computing its values.
	 *
	 * @param type
	 *        The name of the model type of the values, {@code null} for texts.
	 * @param attributes
	 *        Further XML attributes of the declaration.
	 */
	private static ColumnDeclaration computedColumn(String name, String type, String attributes, String value)
			throws ConfigurationException {
		return column(ComputedColumn.TAG_NAME, ComputedColumn.Config.class,
			"<" + ComputedColumn.TAG_NAME + " name='" + name + "' type='"
				+ (type == null ? "tl.core:String" : qualified(type)) + "' " + attributes + " value=\"" + value + "\"/>");
	}

	/** The column declaration read from the given tag. */
	private static ColumnDeclaration column(String tag, Class<? extends ConfigurationItem> type, String xml)
			throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestInputsFollowRights.class);
		ColumnDeclaration result =
			(ColumnDeclaration) context.getInstance((PolymorphicConfiguration<?>) read(context, tag, type, xml));
		context.checkErrors();
		return result;
	}

	private static ConfigurationItem read(DefaultInstantiationContext context, String tag,
			Class<? extends ConfigurationItem> type, String xml) throws ConfigurationException {
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(tag, TypedConfiguration.getConfigurationDescriptor(type)));
		reader.setSource(CharacterContents.newContent(xml));
		return reader.read();
	}

	/**
	 * After a commit, only the rows with cells are asked whether they can be edited.
	 */
	public void testOnlyDisplayedRowsChecked() {
		int rows = 200;
		List<TLObject> categories = new ArrayList<>();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			for (int n = 0; n < rows; n++) {
				TLObject category = DynamicModelService.getFactoryFor(MODULE).createObject(type(CATEGORY));
				category.tUpdateByName(NAME, "c" + n);
				category.tUpdateByName(READER, _responsible);
				categories.add(category);
			}
			_project.tUpdateByName(OWN_CATEGORIES, categories);
			tx.commit();
		}
		editProject();
		RowSetTableControl table = new RowSetTableControl(new DefaultViewContext(_reactContext), _form,
			new AttributeRowSetBinding(OWN_CATEGORIES), List.of(), RowEditPolicy.ALL);
		Map<Object, Object> asked = new IdentityHashMap<>();
		table.setRowEditable(row -> {
			asked.put(row, row);
			return true;
		});
		table.init();
		_controls.add(table);
		table.getTableControl().executeClientCommand("scroll",
			Map.of(ScrollArguments.START, Integer.valueOf(100), ScrollArguments.COUNT, Integer.valueOf(20)));

		asked.clear();
		setReader(_category, _outsider);
		assertEquals("The 20 rows of the viewport and the 20 kept ready on each side.", 60, asked.size());
	}

	// -- Helpers --

	private static final String SUBTASKS = "subtasks";

	/** A view with a field for the name. */
	private TLAttributeView nameView() {
		return TLModelUtil.<TLStructuredTypePart> findPart(model(), "TestViewAttributeView:Owner#note")
			.getAnnotation(TLAttributeView.class);
	}

	private static void reject(AttributeFieldControl field) {
		model(field).setError(REJECTED);
		assertRejected(field);
	}

	private static void assertRejected(AttributeFieldControl field) {
		assertEquals(REJECTED, model(field).getInputError());
	}

	/** Everything the client is told about the given table and its rows. */
	private static String state(ReactControl control) {
		StringBuilder result = new StringBuilder();
		collectState(result, control);
		return result.toString();
	}

	private static void collectState(StringBuilder result, ReactControl control) {
		result.append(control.scriptingScalarState());
		for (ReactControl child : control.visibleChildren()) {
			collectState(result, child);
		}
	}

	private void editProject() {
		_scope = CommittedModelChanges.modelScope();
		_messages = new RecordingErrorSink();
		SSEUpdateQueue queue = new SSEUpdateQueue() {
			@Override
			public void enqueue(SSEEvent event) {
				_sent.add(event);
				super.enqueue(event);
			}
		};
		_reactContext = new DefaultViewContext(new CommittedModelChanges.ScopedReactContext(_scope, queue))
			.withErrorSink(_messages);
		becomeUser(_responsible);
		_form = new FormControl(_reactContext, _project, "no model", NoTokenHandling.INSTANCE);
		_form.setModelScope(_scope);
		_form.attach();
		assertTrue(_form.enterEditMode());
	}

	private ObjectFieldsControl objectFields(FormModel form, String reference) {
		ObjectFieldsControl result = new ObjectFieldsControl(_reactContext, form, reference, false, _scope);
		result.attach();
		_controls.add(result);
		return result;
	}

	private AttributeFieldControl field(FormModel form, String attribute) {
		AttributeFieldControl result =
			new AttributeFieldControl(_reactContext, form, form.getFormControl(), attribute, null, false, null);
		result.createChromeControl();
		return result;
	}

	/** The only field of the object the given fields show. */
	private AttributeFieldControl nameOf(ObjectFieldsControl fields) {
		AttributeFieldControl result =
			new AttributeFieldControl(_reactContext, fields, _form, NAME, null, false, null);
		fields.setContent(List.of(result.createChromeControl()));
		return result;
	}

	private AttributeViewControl compositionField(String composition) {
		DefaultViewContext context = new DefaultViewContext(_reactContext);
		context.setFormModel(_form);
		AttributeViewControl result = new AttributeViewControl(context, _form, composition, x -> {
			throw new AssertionError("The composition is shown by a table.");
		}, false, null, true, null, false, null);
		result.attach();
		_controls.add(result);
		return result;
	}

	private RowSetTableControl table(String reference) {
		RowSetTableControl result = new RowSetTableControl(new DefaultViewContext(_reactContext), _form,
			new AttributeRowSetBinding(reference), List.of(), RowEditPolicy.ALL);
		result.init();
		_controls.add(result);
		return result;
	}

	private static AbstractFieldModel model(AttributeFieldControl field) {
		return (AbstractFieldModel) ((ReactFormFieldControl) field.getInnerControl()).getFieldModel();
	}

	private static void enter(AttributeFieldControl field, Object value) {
		enter(model(field), value);
	}

	private static void enter(AbstractFieldModel field, Object value) {
		assertNotNull(field);
		assertTrue(field.isEditable());
		field.setValue(value);
	}

	/**
	 * The model of the input the given table displays for the name of the given row, {@code null} if
	 * it displays none.
	 */
	private static AbstractFieldModel input(RowSetTableControl table, TLObject row) {
		ReactFormFieldControl control = inputs(table).get(row);
		return control == null ? null : (AbstractFieldModel) control.getFieldModel();
	}

	private static Map<Object, ReactFormFieldControl> inputs(RowSetTableControl table) {
		Map<Object, ReactFormFieldControl> result = new IdentityHashMap<>();
		collectInputs(result, table);
		return result;
	}

	private static void collectInputs(Map<Object, ReactFormFieldControl> result, ReactControl control) {
		if (control instanceof ReactFormFieldControl input && input.getFieldModel() instanceof AttributeFieldModel model
			&& model.isEditable() && model.getObject() instanceof TLObjectOverlay row
			&& model.getPart().getName().equals(NAME)) {
			result.put(row, input);
		}
		for (ReactControl child : control.visibleChildren()) {
			collectInputs(result, child);
		}
	}

	/** The model of the displayed field of the given attribute. */
	private static AttributeFieldModel shownModel(ReactControl control, String attribute) {
		if (control instanceof ReactFormFieldControl input && input.getFieldModel() instanceof AttributeFieldModel model
			&& model.getPart().getName().equals(attribute)) {
			return model;
		}
		for (ReactControl child : control.visibleChildren()) {
			AttributeFieldModel result = shownModel(child, attribute);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private static <T> T find(ReactControl control, Class<T> type) {
		if (type.isInstance(control)) {
			return type.cast(control);
		}
		for (ReactControl child : control.visibleChildren()) {
			T result = find(child, type);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private void setRoles(Person responsible, Person viewer) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(RESPONSIBLE, responsible);
			_project.tUpdateByName(VIEWER, viewer);
			tx.commit();
		}
		if (_scope != null) {
			_scope.synthesizeModelEvents();
		}
	}

	private void setReader(TLObject category, Person reader) {
		set(category, READER, reader);
		if (_scope != null) {
			_scope.synthesizeModelEvents();
		}
	}

	private void set(TLObject object, String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	/** Creates the only category in the given composition of the project, which the user may write. */
	private TLObject newCategory(String composition) {
		TLObject result = newPart(_project, composition, CATEGORY);
		setReader(result, _responsible);
		return result;
	}

	private TLObject addPart(String composition) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(TASK));
			result.tUpdateByName(NAME, TASK);
			List<Object> parts = new ArrayList<>((Collection<?>) _project.tValueByName(composition));
			parts.add(result);
			_project.tUpdateByName(composition, parts);
			tx.commit();
			return result;
		}
	}

	/**
	 * The test suite, starting the services the tables and fields need.
	 */
	public static Test suite() {
		return suiteWith(TestInputsFollowRights.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
