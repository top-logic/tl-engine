/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.Date;
import java.util.Locale;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import junit.framework.Test;

import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.util.ResKey;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.basic.exception.ErrorSeverity;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.util.Resources;
import com.top_logic.base.locking.Lock;
import com.top_logic.base.locking.LockService;
import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.base.locking.token.Token;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelVetoException;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.AttributeFieldModel;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.ComputedObjectSource;
import com.top_logic.layout.view.form.EditLevel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.FormModelListener;
import com.top_logic.layout.view.form.ObjectFieldsControl;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetOwner;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the {@link ObjectFieldsControl}: the fields of the object a single-valued reference of the
 * form's object points to, or of a computed object, edited in the edit session of the form.
 *
 * @see TestInputsFollowRights The rights on the displayed object.
 */
@SuppressWarnings("javadoc")
public class TestObjectFields extends AbstractModelAccessTest {

	private static final String OBJECT_FIELDS_MODULE = "TestViewObjectFields";

	private static final String HOLDER = OBJECT_FIELDS_MODULE + ":Holder";

	private static final String DETAIL_TYPE = OBJECT_FIELDS_MODULE + ":Detail";

	/** The forward reference of a holder to its detail. */
	private static final String DETAIL = "detail";

	/** A forward reference of a holder that is read-only by its visibility. */
	private static final String FIXED_DETAIL = "fixedDetail";

	/** A forward reference of a holder that is hidden by its visibility. */
	private static final String HIDDEN_DETAIL = "hiddenDetail";

	/** The backward reference of a detail to its holder, the inverse of {@link #DETAIL}. */
	private static final String HOLDER_REF = "holder";

	/** The channel {@link #_selection}. */
	private static final String SELECTION = "selection";

	/** The channel with the object of a configured form. */
	private static final String INPUT = "input";

	private static final String FORM = "form";

	private ReactContext _reactContext;

	private RecordingScope _scope;

	/** The messages of the forms displayed from their configuration. */
	private final RecordingErrorSink _messages = new RecordingErrorSink();

	private TLObject _holder;

	private TLObject _detail;

	/** An object of the type {@link #DETAIL_TYPE} nothing refers to. */
	private TLObject _other;

	/** The input of the computed objects. */
	private DefaultViewChannel _selection;

	/** The channel with the object of the form displayed last from its configuration. */
	private DefaultViewChannel _input;

	/** The controls to dispose after the test. */
	private final List<ReactControl> _controls = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_reactContext = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_scope = new RecordingScope();
		_holder = newObject(HOLDER, "holder");
		_detail = newObject(DETAIL_TYPE, "detail");
		store(_holder, DETAIL, _detail);
		_other = newObject(DETAIL_TYPE, "other");
		_selection = new DefaultViewChannel(SELECTION);
		_selection.set(_other);
	}

	/**
	 * The tests are about the edit session, not about the access rights.
	 */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	@Override
	protected void tearDown() throws Exception {
		_controls.forEach(ReactControl::cleanupTree);
		_controls.clear();
		_selection = null;
		_input = null;
		_other = null;
		_reactContext = null;
		_scope = null;
		_holder = null;
		_detail = null;
		super.tearDown();
	}

	/**
	 * Values entered for the form's object and for the referenced object are stored by one save.
	 */
	public void testSaveStoresBoth() {
		FormControl form = newForm(_holder);
		AttributeFieldControl holderName = field(form, NAME);
		ObjectFieldsControl nested = objectFields(form, DETAIL);
		AttributeFieldControl detailName = field(nested, NAME);

		assertFalse(nested.isHidden());
		assertSame(_detail, nested.getCurrentObject());

		assertTrue(form.enterEditMode());
		assertTrue(nested.isEditMode());
		assertTrue(nested.getCurrentObject() instanceof TLObjectOverlay);

		setValue(holderName, "new holder");
		setValue(detailName, "new detail");
		assertEquals("Not stored before the save.", "detail", _detail.tValueByName(NAME));

		form.executeSave();

		assertFalse(form.isEditMode());
		assertFalse(nested.isEditMode());
		assertEquals("new holder", _holder.tValueByName(NAME));
		assertEquals("new detail", _detail.tValueByName(NAME));
		assertSame(_detail, nested.getCurrentObject());
	}

	/**
	 * A change of the referenced object alone makes the form dirty, and is stored.
	 */
	public void testNestedChangeMakesFormDirty() {
		FormControl form = newForm(_holder);
		ObjectFieldsControl nested = objectFields(form, DETAIL);
		AttributeFieldControl detailName = field(nested, NAME);

		assertTrue(form.enterEditMode());
		assertFalse(form.isDirty());

		setValue(detailName, "changed");
		assertTrue(form.isDirty());
		assertTrue(nested.isDirty());

		form.executeSave();
		assertEquals("changed", _detail.tValueByName(NAME));
		assertFalse(form.isDirty());
	}

	/**
	 * Storing the form state without leaving the edit mode starts a fresh edit session of the
	 * referenced object as well.
	 */
	public void testApplyKeepsEditing() {
		FormControl form = newForm(_holder);
		ObjectFieldsControl nested = objectFields(form, DETAIL);
		AttributeFieldControl detailName = field(nested, NAME);

		assertTrue(form.enterEditMode());
		setValue(detailName, "first");
		form.executeApply();
		assertEquals("first", _detail.tValueByName(NAME));
		assertTrue(nested.isEditMode());
		assertFalse(form.isDirty());

		setValue(detailName, "second");
		assertTrue(form.isDirty());
		form.executeSave();
		assertEquals("second", _detail.tValueByName(NAME));
	}

	/**
	 * A validation error of the referenced object refuses the save, and neither object is stored.
	 */
	public void testNestedValidationErrorBlocksSave() {
		FormControl form = newForm(_holder);
		AttributeFieldControl holderName = field(form, NAME);
		ObjectFieldsControl nested = objectFields(form, DETAIL);
		AttributeFieldControl detailName = field(nested, NAME);

		assertTrue(form.enterEditMode());
		setValue(holderName, "new holder");
		setValue(detailName, null);

		try {
			form.executeSave();
			fail("A missing mandatory value of the referenced object must refuse the save.");
		} catch (TopLogicException ex) {
			assertEquals(com.top_logic.layout.view.command.I18NConstants.ERROR_FORM_HAS_VALIDATION_ERRORS,
				ex.getErrorKey());
		}

		assertTrue(form.isEditMode());
		assertEquals("holder", _holder.tValueByName(NAME));
		assertEquals("detail", _detail.tValueByName(NAME));
	}

	/**
	 * Cancelling the edit discards the changes of both objects.
	 */
	public void testCancelDiscardsBoth() {
		FormControl form = newForm(_holder);
		AttributeFieldControl holderName = field(form, NAME);
		ObjectFieldsControl nested = objectFields(form, DETAIL);
		AttributeFieldControl detailName = field(nested, NAME);

		assertTrue(form.enterEditMode());
		setValue(holderName, "new holder");
		setValue(detailName, "new detail");

		form.executeCancel();

		assertFalse(form.isEditMode());
		assertFalse(form.isDirty());
		assertEquals("holder", _holder.tValueByName(NAME));
		assertEquals("detail", _detail.tValueByName(NAME));
		assertSame(_detail, nested.getCurrentObject());
		assertEquals("detail", fieldValue(detailName));

		assertTrue(form.enterEditMode());
		assertFalse("A new edit session starts without the discarded changes.", form.isDirty());
		assertEquals("detail", fieldValue(detailName));
	}

	/**
	 * Without a referenced object nothing is displayed, and nothing is edited.
	 */
	public void testNoReferencedObject() {
		TLObject empty = newObject(HOLDER, "empty");
		FormControl form = newForm(empty);
		ObjectFieldsControl nested = objectFields(form, DETAIL);
		field(nested, NAME);

		assertTrue(nested.isHidden());
		assertNull(nested.getCurrentObject());

		assertTrue(form.enterEditMode());
		assertTrue(nested.isHidden());
		assertFalse(nested.isEditMode());
		assertFalse(form.isDirty());
		form.executeSave();
	}

	/**
	 * A reference that is read-only by its visibility displays the referenced object, but does
	 * not edit it.
	 */
	public void testReadOnlyReference() {
		store(_holder, FIXED_DETAIL, _detail);
		FormControl form = newForm(_holder);
		ObjectFieldsControl nested = objectFields(form, FIXED_DETAIL);
		AttributeFieldControl detailName = field(nested, NAME);

		assertTrue(form.enterEditMode());
		assertFalse(nested.isHidden());
		assertFalse(nested.isEditMode());
		assertSame(_detail, TLFormObjectBase.editedObject(nested.getCurrentObject()));
		assertFalse(isEditable(detailName));
	}

	/**
	 * A configured read-only display does not edit the referenced object.
	 */
	public void testReadOnlyConfigured() {
		FormControl form = newForm(_holder);
		ObjectFieldsControl nested = new ObjectFieldsControl(_reactContext, form, DETAIL, true, _scope);
		AttributeFieldControl detailName = field(nested, NAME);

		assertTrue(form.enterEditMode());
		assertFalse(nested.isEditMode());
		assertFalse(isEditable(detailName));
	}

	/**
	 * A reference that is hidden by its visibility displays nothing.
	 */
	public void testHiddenReference() {
		store(_holder, HIDDEN_DETAIL, _detail);
		FormControl form = newForm(_holder);
		ObjectFieldsControl nested = objectFields(form, HIDDEN_DETAIL);

		assertTrue(nested.isHidden());
		assertTrue(form.enterEditMode());
		assertTrue(nested.isHidden());
		assertNull(nested.getCurrentObject());
	}

	/**
	 * The object of a backward reference is edited and stored like that of a forward reference.
	 */
	public void testBackwardReference() {
		FormControl form = newForm(_detail);
		AttributeFieldControl detailName = field(form, NAME);
		ObjectFieldsControl nested = objectFields(form, HOLDER_REF);
		AttributeFieldControl holderName = field(nested, NAME);

		assertSame(_holder, nested.getCurrentObject());

		assertTrue(form.enterEditMode());
		assertTrue(nested.isEditMode());
		assertTrue(isEditable(holderName));
		setValue(detailName, "new detail");
		setValue(holderName, "new holder");

		form.executeSave();
		assertEquals("new detail", _detail.tValueByName(NAME));
		assertEquals("new holder", _holder.tValueByName(NAME));
	}

	/**
	 * A referenced object created outside the form - here: an object of a backward reference - is
	 * displayed as soon as its creation is reported, and is gone after its deletion is reported.
	 */
	public void testFollowsReferenceChangedOutside() {
		TLObject lonely = newObject(DETAIL_TYPE, "lonely");
		FormControl form = newForm(lonely);
		ObjectFieldsControl nested = objectFields(form, HOLDER_REF);
		AttributeFieldControl holderName = field(nested, NAME);
		form.attach();
		nested.attach();
		assertTrue(nested.isHidden());

		TLObject holder = newObject(HOLDER, "created outside");
		store(holder, DETAIL, lonely);
		_scope.reportCreation(holder);

		assertFalse(nested.isHidden());
		assertSame(holder, nested.getCurrentObject());
		assertEquals("created outside", fieldValue(holderName));

		TLStructuredType holderType = holder.tType();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			holder.tDelete();
			tx.commit();
		}
		_scope.reportDeletion(holder, holderType);
		assertTrue(nested.isHidden());
		assertNull(nested.getCurrentObject());
	}

	/**
	 * A change of the referenced object stored outside the form is displayed in view mode.
	 */
	public void testFollowsStoredChangeOfReferencedObject() {
		FormControl form = newForm(_holder);
		ObjectFieldsControl nested = objectFields(form, DETAIL);
		AttributeFieldControl detailName = field(nested, NAME);
		form.attach();
		nested.attach();

		store(_detail, NAME, "stored outside");
		_scope.reportUpdate(_detail);

		assertEquals("stored outside", fieldValue(detailName));
	}

	/**
	 * A constraint check of the form's object sees the value entered for the referenced object.
	 */
	public void testOverlayVisibleToForm() {
		FormControl form = newForm(_holder);
		ObjectFieldsControl nested = objectFields(form, DETAIL);
		assertTrue(form.enterEditMode());

		assertSame(nested.getCurrentObject(), form.getValidationModel().getExistingOverlay(_detail));
	}

	// -- A computed object --

	/**
	 * The fields show a computed object the form's object does not refer to, and a save stores the
	 * changes of both.
	 */
	public void testComputedObject() {
		FormControl form = newForm(_holder);
		AttributeFieldControl holderName = field(form, NAME);
		ObjectFieldsControl computed = computedFields(form);
		AttributeFieldControl otherName = field(computed, NAME);
		assertFalse(computed.isHidden());
		assertEquals("other", fieldValue(otherName));
		assertFalse(isEditable(otherName));

		assertTrue(form.enterEditMode());
		assertTrue(isEditable(otherName));
		setValue(holderName, "new holder");
		setValue(otherName, "new other");
		assertEquals("other", _other.tValueByName(NAME));
		long before = kb().getHistoryManager().getLastRevision();

		form.executeSave();
		assertFalse(form.isEditMode());
		assertEquals("new holder", _holder.tValueByName(NAME));
		assertEquals("new other", _other.tValueByName(NAME));
		assertEquals("Stored in one transaction.", before + 1, kb().getHistoryManager().getLastRevision());
	}

	/** An invalid value of the computed object prevents that anything is stored. */
	public void testComputedObjectInvalid() {
		FormControl form = newForm(_holder);
		AttributeFieldControl holderName = field(form, NAME);
		AttributeFieldControl otherName = field(computedFields(form), NAME);
		assertTrue(form.enterEditMode());
		setValue(holderName, "new holder");
		setValue(otherName, null);

		try {
			form.executeSave();
			fail("The name is mandatory.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		assertTrue(form.isEditMode());
		assertEquals("holder", _holder.tValueByName(NAME));
		assertEquals("other", _other.tValueByName(NAME));
	}

	/** A cancel discards the changes of both objects. */
	public void testComputedObjectCancel() {
		FormControl form = newForm(_holder);
		AttributeFieldControl holderName = field(form, NAME);
		AttributeFieldControl otherName = field(computedFields(form), NAME);
		assertTrue(form.enterEditMode());
		setValue(holderName, "new holder");
		setValue(otherName, "new other");

		form.executeCancel();
		assertEquals("holder", _holder.tValueByName(NAME));
		assertEquals("other", _other.tValueByName(NAME));
		assertEquals("other", fieldValue(otherName));

		assertTrue(form.enterEditMode());
		assertFalse(form.isDirty());
		assertEquals("other", fieldValue(otherName));
	}

	/** Without a result, or without an object of the form, nothing is displayed. */
	public void testComputedObjectMissing() {
		_selection.set(null);
		FormControl form = newForm(_holder);
		ObjectFieldsControl computed = computedFields(form);
		AttributeFieldControl otherName = field(computed, NAME);
		assertTrue(computed.isHidden());
		assertNull(computed.getCurrentObject());
		assertTrue(form.enterEditMode());
		assertTrue(computed.isHidden());

		_selection.set(_other);
		assertFalse(computed.isHidden());
		assertTrue(isEditable(otherName));
		form.executeCancel();

		_selection.set(List.of(_other));
		assertSame(_other, computed.getDisplayedObject());

		ObjectFieldsControl withoutOwner = computedFields(newForm(null));
		assertTrue(withoutOwner.isHidden());
	}

	/** A result that is no single object is reported. */
	public void testComputedObjectAmbiguous() {
		for (Object value : new Object[] { List.of(_other, _detail), "text" }) {
			_selection.set(value);
			FormControl form = newForm(_holder);
			try {
				computedFields(form);
				fail("No single object: " + value);
			} catch (TopLogicException ex) {
				assertEquals(com.top_logic.layout.view.I18NConstants.ERROR_OBJECT_FIELDS_NEED_SINGLE_OBJECT,
					ex.getErrorKey());
			}
			assertTrue(form.enterEditMode());
		}
	}

	/** The fields of a read-only element are not edited. */
	public void testComputedObjectReadOnly() {
		FormControl form = newForm(_holder);
		ObjectFieldsControl computed = new ObjectFieldsControl(_reactContext, form, selection(), true, _scope);
		AttributeFieldControl otherName = field(computed, NAME);
		assertTrue(form.enterEditMode());
		assertFalse(computed.isHidden());
		assertFalse(isEditable(otherName));
	}

	/** A form creating an object stores the computed object along with it. */
	public void testComputedObjectOfNewObject() {
		TLObject created = TransientObjectFactory.INSTANCE.createObject((TLClass) _holder.tType());
		FormControl form = newForm(created);
		AttributeFieldControl holderName = field(form, NAME);
		AttributeFieldControl otherName = field(computedFields(form), NAME);
		assertTrue(form.enterEditMode());
		setValue(holderName, "created");
		setValue(otherName, "new other");

		form.executeStoreState();
		assertEquals("created", created.tValueByName(NAME));
		assertEquals("new other", _other.tValueByName(NAME));
	}

	/** Computed objects nest in the fields of another object. */
	public void testComputedObjectNested() {
		FormControl form = newForm(_holder);
		ObjectFieldsControl detail = objectFields(form, DETAIL);
		AttributeFieldControl detailName = field(detail, NAME);
		ObjectFieldsControl computed = computedFields(detail);
		AttributeFieldControl otherName = field(computed, NAME);
		TLObject outerHolder = newObject(HOLDER, "outer");
		store(outerHolder, DETAIL, _other);
		ObjectFieldsControl reference = objectFields(computed, HOLDER_REF);
		AttributeFieldControl outerName = field(reference, NAME);

		assertTrue(form.enterEditMode());
		setValue(detailName, "new detail");
		setValue(otherName, "new other");
		setValue(outerName, "new outer");
		form.executeSave();
		assertEquals("new detail", _detail.tValueByName(NAME));
		assertEquals("new other", _other.tValueByName(NAME));
		assertEquals("new outer", outerHolder.tValueByName(NAME));
	}

	/**
	 * Another input displays another object. Before input in the fields is lost, the form asks.
	 */
	public void testComputedObjectInputChanged() {
		FormControl form = newForm(_holder);
		AttributeFieldControl holderName = field(form, NAME);
		ObjectFieldsControl computed = computedFields(form);
		AttributeFieldControl otherName = field(computed, NAME);
		TLObject next = newObject(DETAIL_TYPE, "next");
		_selection.set(next);
		assertEquals("next", fieldValue(otherName));

		assertTrue(form.enterEditMode());
		setValue(holderName, "new holder");
		_selection.set(_other);
		assertEquals("Input for the form's object is not affected.", "new holder", fieldValue(holderName));
		assertEquals("other", fieldValue(otherName));
		assertTrue(isEditable(otherName));

		setValue(otherName, "new other");
		assertEquals(List.of(form), _selection.dirtyHandlers());
		try {
			_selection.set(next);
			fail("The input would be lost.");
		} catch (ChannelVetoException ex) {
			assertEquals(List.of(form), ex.getDirtyHandlers());
			assertEquals("new other", fieldValue(otherName));

			form.executeSave();
			ex.getContinuation().run();
		}
		assertEquals("new other", _other.tValueByName(NAME));
		assertSame(next, computed.getDisplayedObject());
	}

	/** A rejected input is input as well. */
	public void testComputedObjectRejectedInput() {
		FormControl form = newForm(_holder);
		AttributeFieldControl otherName = field(computedFields(form), NAME);
		assertTrue(form.enterEditMode());
		fieldModel(otherName).setError(com.top_logic.layout.react.I18NConstants.ERROR_COMMAND_FAILED);
		assertEquals(List.of(form), _selection.dirtyHandlers());
	}

	/** Input in fields nested deeper is lost with the computed object as well. */
	public void testComputedObjectNestedInput() {
		TLObject outerHolder = newObject(HOLDER, "outer");
		store(outerHolder, DETAIL, _other);
		FormControl form = newForm(_holder);
		ObjectFieldsControl reference = objectFields(computedFields(form), HOLDER_REF);
		AttributeFieldControl outerName = field(reference, NAME);
		assertTrue(form.enterEditMode());
		assertEquals(List.of(), _selection.dirtyHandlers());
		setValue(outerName, "new outer");
		assertEquals(List.of(form), _selection.dirtyHandlers());
	}

	/** A disposed control does not ask any longer. */
	public void testComputedObjectDisposed() {
		FormControl form = newForm(_holder);
		ObjectFieldsControl computed = computedFields(form);
		AttributeFieldControl otherName = field(computed, NAME);
		assertTrue(form.enterEditMode());
		setValue(otherName, "new other");
		computed.cleanupTree();
		_controls.remove(computed);
		assertEquals(List.of(), _selection.dirtyHandlers());
		_selection.set(null);
	}

	/** A commit changing what the computation read displays another object. */
	public void testComputedObjectFollowsCommits() {
		TLObject source = newObject(HOLDER, "source");
		store(source, DETAIL, _detail);
		GlobalModelEventForwarder scope = CommittedModelChanges.modelScope();
		FormControl form = newForm(_holder);
		form.setModelScope(scope);
		ObjectFieldsControl computed = new ObjectFieldsControl(_reactContext, form,
			new ComputedObjectSource(List.of(), () -> source.tValueByName(DETAIL)), false, scope);
		AttributeFieldControl name = field(computed, NAME);
		display(form, computed);
		assertEquals("detail", fieldValue(name));

		store(source, DETAIL, _other);
		scope.synthesizeModelEvents();
		assertEquals("other", fieldValue(name));

		store(_other, NAME, "stored outside");
		scope.synthesizeModelEvents();
		assertEquals("stored outside", fieldValue(name));

		// Nobody can be asked: the edited object stays until its input is stored.
		assertTrue(form.enterEditMode());
		setValue(name, "entered");
		store(source, DETAIL, _detail);
		scope.synthesizeModelEvents();
		assertSame(_other, computed.getDisplayedObject());
		assertEquals("entered", fieldValue(name));
		form.executeSave();
		scope.synthesizeModelEvents();
		assertEquals("entered", _other.tValueByName(NAME));
		assertSame(_detail, computed.getDisplayedObject());

		// Without input, the other object is displayed at once.
		assertTrue(form.enterEditMode());
		store(source, DETAIL, _other);
		scope.synthesizeModelEvents();
		assertSame(_other, computed.getDisplayedObject());
		assertTrue(isEditable(name));
	}

	/** Input for a computed object that was deleted is lost, which is told once. */
	public void testComputedObjectDeleted() {
		for (boolean twice : new boolean[] { false, true }) {
			TLObject deleted = newObject(DETAIL_TYPE, "deleted");
			_selection.set(deleted);
			GlobalModelEventForwarder scope = CommittedModelChanges.modelScope();
			RecordingErrorSink messages = new RecordingErrorSink();
			_reactContext = new DefaultViewContext(new CommittedModelChanges.ScopedReactContext(scope))
				.withErrorSink(messages);
			FormControl form = newForm(_holder);
			form.setModelScope(scope);
			ObjectFieldsControl computed = new ObjectFieldsControl(_reactContext, form, selection(), false, scope);
			AttributeFieldControl name = field(computed, NAME);
			display(form, computed);
			if (twice) {
				ObjectFieldsControl second = new ObjectFieldsControl(_reactContext, form, selection(), false, scope);
				field(second, NAME);
				display(form, second);
			}
			assertTrue(form.enterEditMode());
			setValue(name, "entered");
			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				deleted.tDelete();
				tx.commit();
			}
			scope.synthesizeModelEvents();
			assertNull(computed.getDisplayedObject());
			assertEquals(1, messages.shown().size());
			assertFalse(form.isDirty());
			form.executeCancel();
		}
	}

	/**
	 * Input for a computed object that was deleted is lost as well when the form leaves the edit before
	 * it is told about the deletion: the user is told, and nothing stays locked.
	 */
	public void testComputedObjectDeletedBeforeEditEnds() throws ConfigurationException {
		TLObject nextHolder = newObject(HOLDER, "next holder");
		for (Consumer<FormControl> end : List.<Consumer<FormControl>> of(FormControl::detach,
			FormControl::leaveEditMode, form -> _input.set(nextHolder))) {
			_messages.shown().clear();
			TLObject deleted = newObject(DETAIL_TYPE, "deleted");
			_selection.set(deleted);
			FormControl form = displayForm("", SELECTED_FIELDS);
			assertTrue(form.enterEditMode());
			input(form, deleted).setValue("entered");
			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				deleted.tDelete();
				tx.commit();
			}

			end.accept(form);
			assertFalse(form.isEditMode());
			TestFormLocking.assertNotLocked(_holder);
			assertEquals(List.of("info: "
				+ Resources.getInstance().getString(com.top_logic.layout.view.I18NConstants.INPUT_LOST_OBJECT_DELETED)),
				_messages.shown());
		}
	}

	/** Without input for the deleted object, there is nothing to tell. */
	public void testComputedObjectDeletedWithoutInput() throws ConfigurationException {
		TLObject deleted = newObject(DETAIL_TYPE, "deleted");
		_selection.set(deleted);
		FormControl form = displayForm("", SELECTED_FIELDS);
		assertTrue(form.enterEditMode());
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			deleted.tDelete();
			tx.commit();
		}
		form.detach();
		assertFalse(form.isEditMode());
		assertEquals(List.of(), _messages.shown());
	}

	// -- One object in several places --

	/** Two elements displaying the same object edit it through one buffer. */
	public void testSameObjectTwice() {
		_selection.set(_detail);
		FormControl form = newForm(_holder);
		ObjectFieldsControl reference = objectFields(form, DETAIL);
		AttributeFieldControl referenceName = field(reference, NAME);
		ObjectFieldsControl computed = computedFields(form);
		AttributeFieldControl computedName = field(computed, NAME);
		assertTrue(form.enterEditMode());
		assertSame(reference.getCurrentObject(), computed.getCurrentObject());

		setValue(referenceName, "first");
		assertEquals("first", fieldValue(computedName));
		setValue(computedName, "second");
		assertEquals("second", fieldValue(referenceName));
		form.executeApply();
		assertEquals("second", _detail.tValueByName(NAME));
		assertFalse(form.isDirty());

		// One of them turns to another object, the other one goes on.
		setValue(referenceName, "third");
		form.executeCancel();
		assertTrue(form.enterEditMode());
		_selection.set(_other);
		assertEquals("other", fieldValue(computedName));
		assertSame("Still checked.", reference.getCurrentObject(),
			form.getValidationModel().getExistingOverlay(_detail));
		setValue(referenceName, null);
		try {
			form.executeSave();
			fail("The name is mandatory.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		setValue(referenceName, "fourth");
		form.executeSave();
		assertEquals("fourth", _detail.tValueByName(NAME));
		assertEquals("other", _other.tValueByName(NAME));
	}

	/** Fields of the form's object itself edit the buffer of the form. */
	public void testFormObjectItself() {
		_selection.set(_holder);
		FormControl form = newForm(_holder);
		AttributeFieldControl name = field(form, NAME);
		ObjectFieldsControl computed = computedFields(form);
		AttributeFieldControl computedName = field(computed, NAME);
		assertTrue(form.enterEditMode());
		assertSame(form.getOverlay(), computed.getCurrentObject());

		setValue(name, "first");
		assertEquals("first", fieldValue(computedName));
		setValue(computedName, "second");
		assertEquals("second", fieldValue(name));
		assertTrue(form.isDirty());

		computed.cleanupTree();
		_controls.remove(computed);
		assertEquals("second", fieldValue(name));
		assertSame(form.getOverlay(), form.getValidationModel().getExistingOverlay(_holder));

		form.executeSave();
		assertEquals("second", _holder.tValueByName(NAME));
	}

	/** A row of a table in the form is edited through the same buffer in the fields next to it. */
	public void testRowOfTable() throws ConfigurationException {
		_selection.set(_task);
		FormControl form = display(_project, """
			<form input='input'>
				<object-fields inputs='selection' object='$selection'>
					<field attribute='name'/>
				</object-fields>
				<attribute-table attribute='tasks'/>
			</form>""");
		assertTrue(form.enterEditMode());
		ObjectFieldsControl computed = find(form, ObjectFieldsControl.class);
		AttributeFieldModel name = input(computed, _task);
		AttributeFieldModel cell = input(find(form, RowSetTableControl.class), _task);
		assertNotNull(cell);
		assertSame(name.getObject(), cell.getObject());

		name.setValue("first");
		assertEquals("first", cell.getValue());
		cell.setValue("second");
		assertEquals("second", name.getValue());

		form.executeSave();
		assertEquals("second", _task.tValueByName(NAME));

		// The row stays checked and stored when the fields turn to another object.
		assertTrue(form.enterEditMode());
		_selection.set(null);
		assertTrue(computed.isHidden());
		input(form, _task).setValue("third");
		form.executeSave();
		assertEquals("third", _task.tValueByName(NAME));
	}

	/**
	 * A form editing on top of the level of its object, as a dialog does, commits the computed object
	 * into that level.
	 */
	public void testComputedObjectInDialog() {
		EditLevel level = new EditLevel();
		TLObject buffer = level.buffer(_holder);
		FormControl form = newForm(buffer);
		form.setParentLevel(level);
		AttributeFieldControl holderName = field(form, NAME);
		AttributeFieldControl otherName = field(computedFields(form), NAME);
		assertTrue(form.enterEditMode());
		setValue(holderName, "new holder");
		setValue(otherName, "new other");

		form.executeStoreState();
		assertEquals("new holder", buffer.tValueByName(NAME));
		assertEquals("new other", level.current(_other).tValueByName(NAME));
		assertEquals("Stored with the outer level.", "other", _other.tValueByName(NAME));
	}

	/** A table listing the object of the form edits it in the buffer of the form. */
	public void testFormObjectAsRow() throws ConfigurationException {
		for (boolean tableFirst : new boolean[] { false, true }) {
			TLObject other = newObject(HOLDER, "other holder");
			store(_holder, "related", List.of(_holder, other));
			String field = "<field attribute='name'/>";
			String table = "<table inputs='input' rows='$input.get(`" + HOLDER + "#related`)' types='" + HOLDER
				+ "' row-edit='ALL'><columns><column attribute='name'/></columns></table>";
			FormControl form = display(_holder,
				"<form input='input'>" + (tableFirst ? table + field : field + table) + "</form>");
			assertTrue(form.enterEditMode());
			RowSetTableControl rows = find(form, RowSetTableControl.class);
			AttributeFieldModel name = fieldOf(form, NAME);
			AttributeFieldModel cell = input(rows, _holder);
			assertNotNull(cell);
			assertSame(form.getOverlay(), name.getObject());
			assertSame(form.getOverlay(), cell.getObject());

			name.setValue("first");
			assertEquals("first", cell.getValue());
			cell.setValue("second");
			assertEquals("second", name.getValue());
			input(rows, other).setValue("new other");
			form.executeSave();
			assertEquals("second", _holder.tValueByName(NAME));
			assertEquals("new other", other.tValueByName(NAME));
			assertEquals(Set.of(_holder, other), Set.copyOf((Collection<?>) _holder.tValueByName("related")));

			// The form still checks its object when the table is gone.
			assertTrue(form.enterEditMode());
			find(form, RowSetTableControl.class).cleanupTree();
			assertSame(form.getOverlay(), form.getValidationModel().getExistingOverlay(_holder));
			form.executeCancel();
			store(_holder, NAME, "holder");
		}
	}

	/** The same in a form editing on top of the level of its object. */
	public void testFormObjectAsRowInDialog() {
		store(_holder, "related", List.of(_holder));
		EditLevel level = new EditLevel();
		FormControl form = newForm(level.buffer(_holder));
		form.setParentLevel(level);
		AttributeRowSetBinding binding = new AttributeRowSetBinding("related");
		assertTrue(binding.resolve(_holder));
		RowSetEditSession session = new RowSetEditSession(RowSetOwner.ofForm(form), binding);
		assertTrue(form.enterEditMode());
		session.start();
		assertSame(form.getOverlay(), session.findRow(_holder));
		session.end();
		assertSame(form.getOverlay(), form.getValidationModel().getExistingOverlay(form.getOverlay()));
	}

	/** The fields that are not edited show what is entered for their object elsewhere in the form. */
	public void testReadOnlyShowsInput() {
		_selection.set(_detail);
		for (boolean readOnlyFirst : new boolean[] { false, true }) {
			FormControl form = newForm(_holder);
			ObjectFieldsControl readOnly = readOnlyFirst ? readOnlyFields(form) : null;
			ObjectFieldsControl edited = objectFields(form, DETAIL);
			AttributeFieldControl name = field(edited, NAME);
			if (!readOnlyFirst) {
				readOnly = readOnlyFields(form);
			}
			AttributeFieldControl shown = field(readOnly, NAME);
			assertTrue(form.enterEditMode());
			assertFalse(readOnly.isEditMode());
			setValue(name, "entered");
			assertEquals("entered", fieldValue(shown));
			assertFalse(isEditable(shown));

			form.executeCancel();
			assertEquals("detail", fieldValue(shown));
		}
	}

	/** The object of the form displayed read-only shows what is entered in the form. */
	public void testReadOnlyShowsInputForFormObject() {
		_selection.set(_holder);
		FormControl form = newForm(_holder);
		AttributeFieldControl name = field(form, NAME);
		AttributeFieldControl shown = field(readOnlyFields(form), NAME);
		assertTrue(form.enterEditMode());
		setValue(name, "entered");
		assertEquals("entered", fieldValue(shown));
		assertFalse(isEditable(shown));
	}

	private ObjectFieldsControl readOnlyFields(FormModel form) {
		ObjectFieldsControl result = new ObjectFieldsControl(_reactContext, form, selection(), true, _scope);
		_controls.add(result);
		return result;
	}

	// -- Values written by others --

	/**
	 * The value listeners of an attribute of the object are called once, also when the object is
	 * edited in several places.
	 */
	public void testValueListeners() throws ConfigurationException {
		_selection.set(_task);
		String fields = "<object-fields inputs='selection' object='$selection'><field attribute='kind'/></object-fields>";
		String table = "<attribute-table attribute='tasks'><columns><column attribute='name'/></columns></attribute-table>";
		for (String content : List.of(fields, fields + fields, fields + table, table + fields)) {
			FormControl form = display(_project, "<form input='input'>" + content + "</form>");
			assertTrue(form.enterEditMode());
			TLObject buffer = find(form, ObjectFieldsControl.class).getCurrentObject();
			int[] calls = { 0 };
			form.addFieldChangeListener((object, part) -> {
				if (object == buffer && part.getName().equals("detail")) {
					calls[0]++;
				}
			});
			fieldOf(form, "kind").setValue("x");
			assertEquals(content, "for x", buffer.tValueByName("detail"));
			assertTrue(calls[0] > 0);
			form.executeCancel();
		}
	}

	/** A value written to an attribute without a field updates the form. */
	public void testValueWrittenWithoutField() {
		FormControl form = newForm(_holder);
		ObjectFieldsControl detail = objectFields(form, DETAIL);
		assertTrue(form.enterEditMode());
		List<Object> changed = new ArrayList<>();
		form.addFieldChangeListener((object, part) -> changed.add(object));
		assertFalse(form.isDirty());
		detail.getCurrentObject().tUpdateByName(NAME, null);
		assertEquals(List.of(detail.getCurrentObject()), changed);
		assertTrue(form.isDirty());
		assertFalse("The name is mandatory.", form.getValidationModel().isValid());
	}

	// -- Another referenced object during the edit --

	/** A commit changing the reference keeps the edited object as long as it holds input. */
	public void testReferenceChangedByCommit() {
		GlobalModelEventForwarder scope = CommittedModelChanges.modelScope();
		for (TLObject next : new TLObject[] { _other, null }) {
			store(_holder, DETAIL, _detail);
			scope.synthesizeModelEvents();
			FormControl form = newForm(_holder);
			form.setModelScope(scope);
			ObjectFieldsControl detail = new ObjectFieldsControl(_reactContext, form, DETAIL, false, scope);
			AttributeFieldControl name = field(detail, NAME);
			display(form, detail);
			assertTrue(form.enterEditMode());
			setValue(name, "entered " + next);
			store(_holder, DETAIL, next);
			scope.synthesizeModelEvents();
			assertSame(_detail, detail.getDisplayedObject());
			assertEquals("entered " + next, fieldValue(name));

			form.executeSave();
			scope.synthesizeModelEvents();
			assertEquals("entered " + next, _detail.tValueByName(NAME));
			assertSame(next, detail.getDisplayedObject());
			assertSame(next, _holder.tValueByName(DETAIL));

			// Without input, the other object is displayed at once.
			assertTrue(form.enterEditMode());
			store(_holder, DETAIL, _detail);
			scope.synthesizeModelEvents();
			assertSame(_detail, detail.getDisplayedObject());
			form.executeCancel();
		}
	}

	/** Input of a computed object nested in the fields of a reference that becomes empty. */
	public void testReferenceEmptiedWithNestedInput() {
		GlobalModelEventForwarder scope = CommittedModelChanges.modelScope();
		FormControl form = newForm(_holder);
		form.setModelScope(scope);
		ObjectFieldsControl detail = new ObjectFieldsControl(_reactContext, form, DETAIL, false, scope);
		ObjectFieldsControl computed = new ObjectFieldsControl(_reactContext, detail, selection(), false, scope);
		AttributeFieldControl otherName = field(computed, NAME);
		detail.setContent(List.of(computed));
		display(form, detail);
		assertTrue(form.enterEditMode());
		setValue(otherName, "entered");
		store(_holder, DETAIL, null);
		scope.synthesizeModelEvents();
		assertEquals("entered", fieldValue(otherName));
		form.executeSave();
		assertEquals("entered", _other.tValueByName(NAME));
		scope.synthesizeModelEvents();
		assertTrue(detail.isHidden());
	}

	/** Without input, the fields follow the reference the user selects in the same form at once. */
	public void testReferenceSelected() {
		FormControl form = newForm(_holder);
		AttributeFieldControl reference = field(form, DETAIL);
		ObjectFieldsControl detail = objectFields(form, DETAIL);
		AttributeFieldControl name = field(detail, NAME);
		assertTrue(form.enterEditMode());
		setValue(reference, _other);
		assertSame(_other, detail.getDisplayedObject());
		assertEquals("other", fieldValue(name));
		assertTrue(isEditable(name));

		// Nothing is shown for an empty reference.
		setValue(reference, null);
		assertTrue(detail.isHidden());
		assertNull(detail.getDisplayedObject());

		setValue(reference, _other);
		assertFalse(detail.isHidden());
		setValue(name, "entered");
		form.executeSave();
		assertEquals("entered", _other.tValueByName(NAME));
		assertEquals("detail", _detail.tValueByName(NAME));
		assertSame(_other, _holder.tValueByName(DETAIL));
	}

	/**
	 * With input, the edited object stays when the user selects another one: the save stores the input
	 * with the new reference, and then the fields show the new object.
	 */
	public void testReferenceSelectedWithInput() {
		for (TLObject next : new TLObject[] { _other, null }) {
			store(_holder, DETAIL, _detail);
			FormControl form = newForm(_holder);
			AttributeFieldControl reference = field(form, DETAIL);
			ObjectFieldsControl detail = objectFields(form, DETAIL);
			AttributeFieldControl name = field(detail, NAME);
			assertTrue(form.enterEditMode());
			setValue(name, "entered " + next);
			setValue(reference, next);
			assertSame(_detail, detail.getDisplayedObject());
			assertEquals("entered " + next, fieldValue(name));

			// Selecting the first object again changes nothing.
			setValue(reference, _detail);
			assertSame(_detail, detail.getDisplayedObject());
			assertEquals("entered " + next, fieldValue(name));

			setValue(reference, next);
			form.executeSave();
			assertEquals("entered " + next, _detail.tValueByName(NAME));
			assertSame(next, _holder.tValueByName(DETAIL));
			assertSame(next, detail.getDisplayedObject());
			assertEquals(next == null, detail.isHidden());
		}
	}

	/** The fields follow the selected reference as soon as the user takes back the input. */
	public void testReferenceFollowedWhenInputIsTakenBack() {
		FormControl form = newForm(_holder);
		AttributeFieldControl reference = field(form, DETAIL);
		ObjectFieldsControl detail = objectFields(form, DETAIL);
		AttributeFieldControl name = field(detail, NAME);
		assertTrue(form.enterEditMode());
		setValue(name, "entered");
		setValue(reference, _other);
		assertSame(_detail, detail.getDisplayedObject());
		setValue(name, "detail");
		assertSame(_other, detail.getDisplayedObject());
		assertEquals("other", fieldValue(name));
	}

	/** The same for a table in the fields whose new row is removed again. */
	public void testReferenceFollowedWhenRowsAreDropped() throws ConfigurationException {
		FormControl form = display(_holder, "<form input='input'><field attribute='detail'/>"
			+ "<object-fields attribute='detail'><attribute-table attribute='parts'/></object-fields></form>");
		assertTrue(form.enterEditMode());
		ObjectFieldsControl detail = find(form, ObjectFieldsControl.class);
		RowSetEditSession rows = find(form, RowSetTableControl.class).session();
		TLObject row = rows.addRow(null);
		AttributeFieldModel reference = fieldOf(form, DETAIL);
		reference.setValue(_other);
		assertSame(_detail, detail.getDisplayedObject());
		rows.removeRow(row);
		assertSame(_other, detail.getDisplayedObject());
	}

	/** An object created in the form that is not stored yet. */
	public void testNewObjectSelected() {
		TLObject created = TransientObjectFactory.INSTANCE.createObject((TLClass) _detail.tType());
		assertTrue(created.tTransient());
		created.tUpdateByName(NAME, "created");
		FormControl form = newForm(_holder);
		AttributeFieldControl reference = field(form, DETAIL);
		ObjectFieldsControl detail = objectFields(form, DETAIL);
		AttributeFieldControl name = field(detail, NAME);
		assertTrue(form.enterEditMode());
		setValue(reference, created);
		assertSame(created, detail.getDisplayedObject());
		assertEquals("created", fieldValue(name));
		assertTrue(isEditable(name));
		setValue(name, "entered");
		form.executeSave();
		TLObject stored = (TLObject) _holder.tValueByName(DETAIL);
		assertFalse(stored.tTransient());
		assertEquals("entered", stored.tValueByName(NAME));
	}

	/** The fields turn to another object once, at the end of the interaction. */
	public void testReferenceFollowedAtEndOfInteraction() {
		FormControl form = newForm(_holder);
		AttributeFieldControl reference = field(form, DETAIL);
		ObjectFieldsControl detail = objectFields(form, DETAIL);
		assertTrue(form.enterEditMode());
		List<TLObject> shown = new ArrayList<>();
		detail.addFormModelListener(new FormModelListener() {
			@Override
			public void onFormStateChanged(FormModel source) {
				shown.add(detail.getDisplayedObject());
			}
		});
		DeliveryScope.enter();
		try {
			setValue(reference, null);
			setValue(reference, _other);
			assertEquals(List.of(), shown);
			assertSame(_detail, detail.getDisplayedObject());
		} finally {
			DeliveryScope.exit();
		}
		assertEquals(List.of(_other), shown);
	}

	/** The listeners of a value are called once, in however many places the object is edited. */
	public void testValueListenersCalledOnce() throws ConfigurationException {
		TLObject part = newObject(DETAIL_TYPE, "part");
		store(_detail, "parts", List.of(part));
		_selection.set(part);
		String fields = "<object-fields inputs='selection' object='$selection'><field attribute='code'/></object-fields>";
		String table = "<attribute-table attribute='parts'><columns><column attribute='name'/></columns></attribute-table>";
		for (String content : List.of(fields, fields + fields, fields + table, table + fields, table + table)) {
			FormControl form = display(_detail, "<form input='input'>" + content + "</form>");
			assertTrue(form.enterEditMode());
			TLObject buffer = (TLObject) form.rowLevel().current(part);
			TestFallbackValueChanges.CALLS.clear();
			buffer.tUpdateByName("code", "x");
			assertEquals(content, List.of("code:null->x"), TestFallbackValueChanges.CALLS);
			form.executeCancel();
		}
	}

	// -- Locks --

	private static final String SELECTED_FIELDS =
		"<object-fields inputs='selection' object='$selection'><field attribute='name'/></object-fields>";

	/** The form locks its object and the computed one, and releases both. */
	public void testLocks() throws ConfigurationException {
		FormControl form = displayForm("", SELECTED_FIELDS + SELECTED_FIELDS);
		TestFormLocking.assertNotLocked(_other);
		for (Runnable end : List.<Runnable> of(form::executeCancel, form::executeSave, form::cleanupTree)) {
			assertTrue(form.enterEditMode());
			TestFormLocking.assertLocked(_holder);
			TestFormLocking.assertLocked(_other);

			// A further edit session is no new edit.
			fieldOf(form, NAME).setValue("applied " + System.identityHashCode(end));
			form.executeApply();
			assertTrue(form.isEditMode());
			TestFormLocking.assertLocked(_holder);
			TestFormLocking.assertLocked(_other);

			end.run();
			TestFormLocking.assertNotLocked(_holder);
			TestFormLocking.assertNotLocked(_other);
		}
		assertEquals(List.of(), _messages.shown());
	}

	/** Someone else edits the computed object: the edit does not start, and nothing stays locked. */
	public void testLockedByOther() throws ConfigurationException {
		Lock foreign = lock(_other);
		FormControl form = displayForm("", SELECTED_FIELDS);
		try {
			form.enterEditMode();
			fail("The computed object is locked.");
		} catch (TopLogicException ex) {
			assertEquals(com.top_logic.layout.view.I18NConstants.ERROR_LOCK_CONFLICT__TYPE_OBJECT.getKey(), ex.getErrorKey().getKey());
			assertNamed(ex, _other);
		}
		assertFalse(form.isEditMode());
		assertFalse(find(form, ObjectFieldsControl.class).isEditMode());
		TestFormLocking.assertNotLocked(_holder);

		// The form starting the edit by itself shows its object read-only.
		assertFalse(form.enterEditModeByItself());
		assertEquals(List.of(TestFormLocking.namedReadOnly(_other)), _messages.shown());
		TestFormLocking.assertNotLocked(_holder);

		foreign.unlock();
		assertTrue(form.enterEditMode());
		TestFormLocking.assertLocked(_other);
	}

	/** Someone else edits the object of the form: it is named, and the computed one is not locked. */
	public void testFormObjectLockedByOther() throws ConfigurationException {
		Lock foreign = lock(_holder);
		FormControl form = displayForm("", SELECTED_FIELDS);
		assertFalse(form.enterEditModeByItself());
		assertEquals(List.of(TestFormLocking.namedReadOnly(_holder)), _messages.shown());
		TestFormLocking.assertNotLocked(_other);

		// Without a further object, there is nothing to tell apart.
		_selection.set(null);
		assertFalse(form.enterEditModeByItself());
		assertEquals(TestFormLocking.shownReadOnly(_holder), _messages.shown().get(1));
		foreign.unlock();
	}

	/** Every message of the token service about a conflict gets a counterpart naming the object. */
	public void testConflictNamesObject() {
		TLObject owner = _detail;
		for (ResKey conflict : List.of(
			com.top_logic.base.locking.token.I18NConstants.ERROR_LOCK_CONFLICT,
			com.top_logic.base.locking.token.I18NConstants.ERROR_LOCK_CONFLICT_OWN,
			com.top_logic.base.locking.token.I18NConstants.ERROR_LOCK_CONFLICT__OWNER_TIMEOUT_NODE.fill(owner,
				new Date(), Long.valueOf(1)))) {
			TopLogicException original = new TopLogicException(conflict);
			original.initSeverity(ErrorSeverity.INFO);
			TopLogicException named = ViewMessages.namingObject(original, _other);
			assertNamed(named, _other);
			assertEquals(ErrorSeverity.INFO, named.getSeverity());
			assertNull("Would be listed as well.", named.getCause());
			for (Locale locale : List.of(Locale.ENGLISH, Locale.GERMAN)) {
				assertEquals(Resources.getInstance(locale).getString(conflict),
					Resources.getInstance(locale).getString(named.getErrorKey()));
				if (conflict.arguments().length > 0) {
					String details = Resources.getInstance(locale).getString(named.getDetails());
					assertTrue(details, details.contains(MetaLabelProvider.INSTANCE.getLabel(owner)));
				}
			}
		}

		TopLogicException own = new TopLogicException(com.top_logic.layout.view.I18NConstants.FORM_SHOWN_READ_ONLY);
		assertSame("A message of the application stays.", own, ViewMessages.namingObject(own, _other));
	}

	/** The details name the type and the label of the object, in each language. */
	private static void assertNamed(TopLogicException conflict, TLObject object) {
		for (Locale locale : List.of(Locale.ENGLISH, Locale.GERMAN)) {
			String details = Resources.getInstance(locale).getString(conflict.getDetails());
			assertTrue(details, details.contains((String) object.tValueByName(NAME)));
			assertTrue(details,
				details.contains(Resources.getInstance(locale).getString(TLModelNamingConvention.getTypeLabelKey(object.tType()))));
		}
	}

	/** The lock follows the computed object during the edit. */
	public void testLockFollowsObject() throws ConfigurationException {
		FormControl form = displayForm("", SELECTED_FIELDS + SELECTED_FIELDS);
		assertTrue(form.enterEditMode());
		_selection.set(_detail);
		TestFormLocking.assertNotLocked(_other);
		TestFormLocking.assertLocked(_detail);
		_selection.set(null);
		TestFormLocking.assertNotLocked(_detail);
		_selection.set(_holder);
		TestFormLocking.assertLocked(_holder);
		_selection.set(_other);
		TestFormLocking.assertLocked(_holder);
		TestFormLocking.assertLocked(_other);
		assertTrue(find(form, ObjectFieldsControl.class).isEditMode());
		form.executeCancel();
		TestFormLocking.assertNotLocked(_other);
		TestFormLocking.assertNotLocked(_holder);
		assertEquals(List.of(), _messages.shown());
	}

	/** The next object is locked by someone else: it is displayed read-only, the edit goes on. */
	public void testNextObjectLockedByOther() throws ConfigurationException {
		Lock foreign = lock(_detail);
		FormControl form = displayForm("", "<field attribute='name'/>" + SELECTED_FIELDS);
		ObjectFieldsControl fields = find(form, ObjectFieldsControl.class);
		assertTrue(form.enterEditMode());
		_selection.set(_detail);
		assertTrue(form.isEditMode());
		assertFalse(fields.isEditMode());
		assertSame(_detail, fields.getDisplayedObject());
		assertFalse(fieldOf(fields, NAME).isEditable());
		TestFormLocking.assertNotLocked(_other);
		assertEquals(List.of(TestFormLocking.namedReadOnly(_detail)), _messages.shown());

		// Told once, also in the next edit session.
		fieldOf(form, NAME).setValue("applied");
		form.executeApply();
		assertFalse(fields.isEditMode());
		assertEquals(1, _messages.shown().size());

		// Back to the first object, and once more to the locked one: a conflict of its own.
		_selection.set(_other);
		assertTrue(fields.isEditMode());
		TestFormLocking.assertLocked(_other);
		_selection.set(_detail);
		assertFalse(fields.isEditMode());
		assertEquals(2, _messages.shown().size());

		// Nothing written to the object meanwhile is stored.
		fields.getCurrentObject().tUpdateByName(NAME, "not locked");
		form.executeApply();
		assertEquals("detail", _detail.tValueByName(NAME));

		_selection.set(_other);
		assertTrue(fields.isEditMode());
		foreign.unlock();
		_selection.set(_detail);
		assertTrue(fields.isEditMode());
		TestFormLocking.assertLocked(_detail);
	}

	/** An object another place in the form edits stays locked, and editable there. */
	public void testObjectUsedElsewhereStaysLocked() throws ConfigurationException {
		String detailFields = "<object-fields inputs='input' object='$input.get(`" + HOLDER
			+ "#detail`)'><field attribute='name'/></object-fields>";
		FormControl form = displayForm("", SELECTED_FIELDS + detailFields);
		assertTrue(form.enterEditMode());
		_selection.set(_detail);
		assertTrue(find(form, ObjectFieldsControl.class).isEditMode());
		TestFormLocking.assertNotLocked(_other);
		_selection.set(_other);
		TestFormLocking.assertLocked(_detail);
		TestFormLocking.assertLocked(_other);
		form.executeCancel();
		TestFormLocking.assertNotLocked(_detail);

		// Someone else locks the object of a reference, which the form edits without a lock.
		Lock foreign = lock(_detail);
		form = displayForm("", SELECTED_FIELDS
			+ "<object-fields attribute='detail'><field attribute='name'/></object-fields>");
		assertTrue(form.enterEditMode());
		_selection.set(_detail);
		assertFalse(find(form, ObjectFieldsControl.class).isEditMode());
		AttributeFieldModel elsewhere = input(form, _detail);
		assertNotNull("Still edited through the reference.", elsewhere);
		elsewhere.setValue("entered");
		form.executeSave();
		assertEquals("entered", _detail.tValueByName(NAME));
		foreign.unlock();
	}

	/** Closing the page and the end of the session release all locks, whatever was entered. */
	public void testLocksReleasedWithWindow() throws ConfigurationException {
		for (boolean endOfSession : new boolean[] { false, true }) {
			ReactWindowRegistry registry = new ReactWindowRegistry("locks");
			FormControl form = displayForm("", SELECTED_FIELDS);
			registry.getOrCreateWindow("window").setRootControl(form);
			assertTrue(form.enterEditMode());
			fieldOf(form, NAME).setValue("entered");
			TestFormLocking.assertLocked(_holder);
			TestFormLocking.assertLocked(_other);
			if (endOfSession) {
				registry.valueUnbound(null);
			} else {
				registry.windowClosed("window");
			}
			TestFormLocking.assertNotLocked(_holder);
			TestFormLocking.assertNotLocked(_other);
		}
	}

	/** Nothing is locked that is not edited, or that is not stored yet. */
	public void testNotLocked() throws ConfigurationException {
		String readOnly =
			"<object-fields inputs='selection' object='$selection' readonly='true'><field attribute='name'/></object-fields>";
		for (String content : List.of(readOnly, "<object-fields attribute='detail' readonly='true'>" + SELECTED_FIELDS + "</object-fields>",
			"<object-fields attribute='fixedDetail'>" + SELECTED_FIELDS + "</object-fields>")) {
			FormControl form = displayForm("", content);
			assertTrue(form.enterEditMode());
			TestFormLocking.assertNotLocked(_other);
			form.executeCancel();
		}

		_selection.set(_detail);
		FormControl form = displayForm("", "<object-fields attribute='detail'><field attribute='name'/></object-fields>");
		assertTrue(form.enterEditMode());
		TestFormLocking.assertNotLocked(_detail);
		form.executeCancel();

		_selection.set(TransientObjectFactory.INSTANCE.createObject((TLClass) _detail.tType()));
		form = displayForm("", SELECTED_FIELDS);
		assertTrue(form.enterEditMode());
		assertTrue(find(form, ObjectFieldsControl.class).isEditMode());
		form.executeCancel();

		_selection.set(_other);
		form = displayForm("<lockHandler class='" + NoTokenHandling.class.getName() + "'/>", SELECTED_FIELDS);
		assertTrue(form.enterEditMode());
		TestFormLocking.assertNotLocked(_other);
	}

	/** The computed object nested in another one, and the one in the form of a new object. */
	public void testLockedNestedAndWithNewObject() throws ConfigurationException {
		FormControl form = displayForm("", "<object-fields attribute='detail'>" + SELECTED_FIELDS + "</object-fields>");
		Lock foreign = lock(_other);
		assertFalse(form.enterEditModeByItself());
		foreign.unlock();
		assertTrue(form.enterEditMode());
		TestFormLocking.assertLocked(_other);
		form.executeCancel();

		TLObject created = TransientObjectFactory.INSTANCE.createObject((TLClass) _holder.tType());
		form = display(created, "<form input='input'>" + SELECTED_FIELDS + "</form>");
		assertTrue(form.enterEditMode());
		TestFormLocking.assertLocked(_other);
		form.executeCancel();
		TestFormLocking.assertNotLocked(_other);
	}

	private FormControl displayForm(String options, String content) throws ConfigurationException {
		return display(_holder, "<form input='input'>" + options + content + "</form>");
	}

	/** Locks the given object as someone else does. */
	private static Lock lock(TLObject object) {
		Lock result = LockService.getInstance().createLock(Token.DEFAULT_OPERATION, object);
		result.lock();
		return result;
	}

	/** The model of the displayed field of the given attribute. */
	private static AttributeFieldModel fieldOf(ReactControl control, String attribute) {
		if (control instanceof RowSetTableControl) {
			return null;
		}
		if (control instanceof ReactFormFieldControl field && field.getFieldModel() instanceof AttributeFieldModel model
			&& model.getPart().getName().equals(attribute)) {
			return model;
		}
		for (ReactControl child : control.visibleChildren()) {
			AttributeFieldModel result = fieldOf(child, attribute);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	// -- Configuration --

	/** The content of the element displays and stores the attributes of the computed object. */
	public void testConfiguredContent() throws ConfigurationException {
		_selection.set(_project);
		FormControl form = display(_holder, """
			<form input='input'>
				<field attribute='name'/>
				<object-fields inputs='selection' object='$selection'>
					<group><field attribute='name'/></group>
					<fields/>
					<attribute-table attribute='tasks'/>
				</object-fields>
			</form>""");
		assertTrue(form.enterEditMode());
		ObjectFieldsControl computed = find(form, ObjectFieldsControl.class);
		assertSame(_project, computed.getDisplayedObject());

		AttributeFieldModel projectName = input(form, _project);
		assertNotNull("The field of the computed object.", projectName);
		projectName.setValue("new project");
		AttributeFieldModel taskName = input(form, _task);
		assertNotNull("The row of the table.", taskName);
		taskName.setValue("new task");
		assertEquals("The input of a table is lost with the object.", List.of(form), _selection.dirtyHandlers());

		form.executeSave();
		assertEquals("new project", _project.tValueByName(NAME));
		assertEquals("new task", _task.tValueByName(NAME));
	}

	/** Exactly one of the reference and the expression is configured, and inputs have a reader. */
	public void testConfigurationErrors() throws ConfigurationException {
		formElement("<form input='input'><object-fields attribute='detail'/></form>");
		formElement("<form input='input'><object-fields object='null'/></form>");
		formElement("<form input='input'><object-fields inputs='selection' object='$selection'/></form>");

		assertRefused("exactly one of them is required", "<object-fields/>");
		assertRefused("exactly one of them is required", "<object-fields attribute='detail' object='null'/>");
		assertRefused("expression only, which is missing", "<object-fields attribute='detail' inputs='selection'/>");
	}

	private static void assertRefused(String message, String element) {
		try {
			formElement("<form input='input'>" + element + "</form>");
		} catch (Exception ex) {
			for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
				if (cause.getMessage() != null && cause.getMessage().contains(message)) {
					return;
				}
			}
			throw new AssertionError("Expected '" + message + "'.", ex);
		}
		fail("Expected '" + message + "': " + element);
	}

	/** Displays the given form on the given object. */
	private FormControl display(TLObject object, String xml) throws ConfigurationException {
		ViewContext context = new DefaultViewContext(_reactContext).withErrorSink(_messages);
		_input = new DefaultViewChannel(INPUT);
		_input.set(object);
		context.registerChannel(INPUT, _input);
		context.registerChannel(SELECTION, _selection);
		FormControl result = (FormControl) formElement(xml).createControl(context);
		_controls.add(result);
		result.attach();
		return result;
	}

	private static FormElement formElement(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestObjectFields.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(FORM, TypedConfiguration.getConfigurationDescriptor(FormElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		FormElement.Config config = (FormElement.Config) reader.read();
		context.checkErrors();
		FormElement result = (FormElement) context.getInstance(config);
		context.checkErrors();
		return result;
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

	/** The editable input displayed for the name of the given object. */
	private static AttributeFieldModel input(ReactControl control, TLObject object) {
		if (control instanceof ReactFormFieldControl field && field.getFieldModel() instanceof AttributeFieldModel model
			&& model.isEditable() && model.getPart().getName().equals(NAME)
			&& TLFormObjectBase.editedObject(model.getObject()) == object) {
			return model;
		}
		for (ReactControl child : control.visibleChildren()) {
			AttributeFieldModel result = input(child, object);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/** Computes the value of {@link #_selection}. */
	private ComputedObjectSource selection() {
		return new ComputedObjectSource(List.of(_selection), _selection::get);
	}

	private ObjectFieldsControl computedFields(FormModel form) {
		ObjectFieldsControl result = new ObjectFieldsControl(_reactContext, form, selection(), false, _scope);
		_controls.add(result);
		return result;
	}

	private void display(FormControl form, ObjectFieldsControl fields) {
		form.attach();
		fields.attach();
		_controls.add(fields);
		if (!_controls.contains(form)) {
			_controls.add(form);
		}
	}

	private FormControl newForm(TLObject object) {
		FormControl result = new FormControl(_reactContext, object, "no model", NoTokenHandling.INSTANCE);
		result.setModelScope(_scope);
		return result;
	}

	private ObjectFieldsControl objectFields(FormModel form, String reference) {
		return new ObjectFieldsControl(_reactContext, form, reference, false, _scope);
	}

	private AttributeFieldControl field(FormModel form, String attribute) {
		AttributeFieldControl result =
			new AttributeFieldControl(_reactContext, form, form.getFormControl(), attribute, null, false, null);
		result.createChromeControl();
		return result;
	}

	private void store(TLObject object, String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	private static AbstractFieldModel fieldModel(AttributeFieldControl field) {
		return (AbstractFieldModel) ((ReactFormFieldControl) field.getInnerControl()).getFieldModel();
	}

	/**
	 * Enters the given value into the input of the given field, as the user does.
	 */
	private static void setValue(AttributeFieldControl field, Object value) {
		fieldModel(field).setValue(value);
	}

	private static Object fieldValue(AttributeFieldControl field) {
		return fieldModel(field).getValue();
	}

	private static boolean isEditable(AttributeFieldControl field) {
		return fieldModel(field).isEditable();
	}

	/**
	 * The test suite, starting the services building the fields and the scripting the model
	 * computes with.
	 */
	public static Test suite() {
		return suiteWith(TestObjectFields.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, LockService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}

}
