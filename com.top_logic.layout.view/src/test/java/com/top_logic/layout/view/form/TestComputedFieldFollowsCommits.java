/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactNumberInputControl;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.AttributeViewControl;
import com.top_logic.layout.view.model.TracedComputationObserver;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ui.CssClassProvider;
import com.top_logic.model.listen.ModelListener;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.listen.impl.DefaultModelScope;
import com.top_logic.model.listen.impl.ModelChangeSummary;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests that the field of a computed value in a {@link FormControl} shows the current value after a
 * commit has changed another object the computation has read, see {@link TracedComputationObserver}.
 *
 * <p>
 * An order has a composition of {@link #PARTS}, each with an {@link #AMOUNT}. Its {@link #AMOUNTS}
 * are the amounts of its parts, computed by {@link Amounts}; its {@link #HEADLINE} is computed from
 * its name and its {@link #AMOUNTS}; its {@link #MAIN_AMOUNT} is the amount of its
 * {@link #MAIN_PART}. The {@link #AMOUNTS} are the fallback of its {@link #OFFER}. The changes are
 * committed to the knowledge base and delivered by a {@link GlobalModelEventForwarder}, as the
 * scope of a browser window delivers them.
 * </p>
 */
public class TestComputedFieldFollowsCommits extends AbstractModelAccessTest {

	private static final String ORDERS_MODULE = "TestViewComputedField";

	private static final String ORDER_TYPE = ORDERS_MODULE + ":Order";

	private static final String PART_TYPE = ORDERS_MODULE + ":Part";

	/** The composition of the parts of an order. */
	private static final String PARTS = "parts";

	/** The reference of an order to one part. */
	private static final String MAIN_PART = "mainPart";

	/** The attribute of an order listing the {@link #AMOUNT} of each of its {@link #PARTS}. */
	private static final String AMOUNTS = "amounts";

	/** The attribute of an order computed from its name and its {@link #AMOUNTS}. */
	private static final String HEADLINE = "headline";

	/** The attribute of an order delivering the {@link #AMOUNT} of its {@link #MAIN_PART}. */
	private static final String MAIN_AMOUNT = "mainAmount";

	/** The attribute of an order with the {@link #AMOUNTS} as fallback. */
	private static final String OFFER = "offer";

	/** An attribute of an order hidden while the {@link #PART_NOTE} of its {@link #MAIN_PART} says so. */
	private static final String REMARK = "remark";

	/** A composition of an order with the visibility of the {@link #REMARK}. */
	private static final String EXTRAS = "extras";

	/** A reference of an order with the visibility of the {@link #REMARK}. */
	private static final String SUPPLEMENT = "supplement";

	/**
	 * A number of an order, whose unit and CSS class are the {@link #PART_NOTE} of its
	 * {@link #MAIN_PART}.
	 */
	private static final String WEIGHT = "weight";

	/** The {@link #PART_NOTE} hiding the {@link #REMARK}. */
	private static final String HIDDEN = "hidden";

	/** The attribute of a part read by the computations. */
	private static final String AMOUNT = "amount";

	/** An attribute of a part that the computation of the {@link #AMOUNTS} does not read. */
	private static final String PART_NOTE = "note";

	private GlobalModelEventForwarder _scope;

	private ReactContext _context;

	private TLObject _order;

	private TLObject _first;

	private TLObject _second;

	private DefaultViewChannel _input;

	private FormControl _form;

	/** The objects observed through the {@link #recordingScope()}, each once for each listener. */
	private final List<ObjectKey> _observed = new ArrayList<>();

	private final List<AttributeFieldControl> _fields = new ArrayList<>();

	private AssertNoErrorLogListener _errors;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_first = newPart("first", "1");
		_second = newPart("second", "2");
		_order = newOrder("order", _first, _second);

		_scope = CommittedModelChanges.modelScope();
		_context = new CommittedModelChanges.ScopedReactContext(_scope);
		_input = new DefaultViewChannel("input");
		_input.set(_order);
		_form = new FormControl(_context, _order, "no model", NoTokenHandling.INSTANCE);
		_form.setModelScope(recordingScope());
		_form.setInputChannel(_input);
		_form.attach();
		_errors = new AssertNoErrorLogListener(false);
	}

	@Override
	protected void tearDown() throws Exception {
		_errors.deactivate();
		for (AttributeFieldControl field : _fields) {
			field.getChromeControl().cleanupTree();
		}
		_fields.clear();
		_form.cleanupTree();
		_errors = null;
		_form = null;
		_input = null;
		_context = null;
		_scope = null;
		_order = null;
		_first = null;
		_second = null;
		super.tearDown();
	}

	/**
	 * The tests are about the computed values, not about the access rights.
	 */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	/** A changed part changes the value computed from it, in view mode. */
	public void testPartChangedInViewMode() {
		checkPartChanged();
	}

	/** A changed part changes the value computed from it, in edit mode. */
	public void testPartChangedInEditMode() {
		assertTrue(_form.enterEditMode());
		checkPartChanged();
	}

	private void checkPartChanged() {
		AttributeFieldControl amounts = field(AMOUNTS);
		assertEquals("1 2", shown(amounts));

		update(_first, AMOUNT, "10");
		assertEquals("10 2", shown(amounts));

		update(_second, AMOUNT, "20");
		assertEquals("The parts are observed after the first change as well.", "10 20", shown(amounts));
		assertUntouched(amounts);
	}

	/** A created part is part of the computed value and is observed from then on, in view mode. */
	public void testPartCreatedInViewMode() {
		checkPartCreated();
	}

	/** A created part is part of the computed value and is observed from then on, in edit mode. */
	public void testPartCreatedInEditMode() {
		assertTrue(_form.enterEditMode());
		checkPartCreated();
	}

	private void checkPartCreated() {
		AttributeFieldControl amounts = field(AMOUNTS);

		TLObject third = newPart("third", "3");
		update(_order, PARTS, List.of(_first, _second, third));
		assertEquals("1 2 3", shown(amounts));

		update(third, AMOUNT, "30");
		assertEquals("1 2 30", shown(amounts));
		assertUntouched(amounts);
	}

	/** A deleted part is no longer part of the computed value, in view mode. */
	public void testPartDeletedInViewMode() {
		checkPartDeleted();
	}

	/** A deleted part is no longer part of the computed value, in edit mode. */
	public void testPartDeletedInEditMode() {
		assertTrue(_form.enterEditMode());
		checkPartDeleted();
	}

	private void checkPartDeleted() {
		AttributeFieldControl amounts = field(AMOUNTS);

		delete(_first);
		_scope.synthesizeModelEvents();

		assertEquals("2", shown(amounts));
		assertUntouched(amounts);
	}

	/** A value computed from another computed value follows, in view mode. */
	public void testChainInViewMode() {
		checkChain();
	}

	/** A value computed from another computed value follows, in edit mode. */
	public void testChainInEditMode() {
		assertTrue(_form.enterEditMode());
		checkChain();
	}

	private void checkChain() {
		AttributeFieldControl headline = field(HEADLINE);
		assertEquals("order: 1 2", shown(headline));

		update(_first, AMOUNT, "10");

		assertEquals("order: 10 2", shown(headline));
		assertUntouched(headline);
	}

	/** An input not yet saved is kept, and the value computed again is computed from it. */
	public void testUnsavedInputIsKept() {
		AttributeFieldControl name = field(NAME);
		AttributeFieldControl headline = field(HEADLINE);
		assertTrue(_form.enterEditMode());
		model(name).setValue("entered");
		assertEquals("entered: 1 2", shown(headline));

		update(_first, AMOUNT, "10");

		assertEquals("entered: 10 2", shown(headline));
		assertEquals("entered", shown(name));
		assertTrue(name.isDirty());
		assertFalse(headline.isDirty());
		assertFalse(model(headline).isRevealed());
		assertEquals("Nothing is stored.", "order", _order.tValueByName(NAME));

		_form.executeCancel();
		assertEquals("order: 10 2", shown(headline));

		update(_first, AMOUNT, "100");
		assertEquals("order: 100 2", shown(headline));
	}

	/** An input making the computation read another object makes the field observe that object. */
	public void testInputChangesReadObject() {
		update(_order, MAIN_PART, _first);
		AttributeFieldControl mainAmount = field(MAIN_AMOUNT);
		assertTrue(_form.enterEditMode());
		assertEquals("1", shown(mainAmount));

		_form.getOverlay().tUpdate(_order.tType().getPartOrFail(MAIN_PART), _second);
		assertEquals("2", shown(mainAmount));

		update(_second, AMOUNT, "20");
		assertEquals("20", shown(mainAmount));
		assertFalse("The part no longer read is not observed.", observed(_first));
	}

	/** After another object is selected, the field observes what is computed for that object. */
	public void testOtherObjectSelected() {
		TLObject otherPart = newPart("other", "5");
		TLObject otherOrder = newOrder("otherOrder", otherPart);
		AttributeFieldControl amounts = field(AMOUNTS);

		_input.set(otherOrder);
		assertEquals("5", shown(amounts));
		assertFalse("The parts of the former order are not observed.", observed(_first));

		update(otherPart, AMOUNT, "50");
		assertEquals("50", shown(amounts));

		_input.set(null);
		assertFalse("Without an object, nothing is observed.", observed(otherPart));

		_input.set(_order);
		update(_first, AMOUNT, "10");
		assertEquals("10 2", shown(amounts));
	}

	/**
	 * An object displayed before its creation is delivered is changed by someone else: the form and
	 * its computed fields show the change, although the window is told about the creation only.
	 */
	public void testJustCreatedObjectChangedInViewMode() {
		checkJustCreatedObjectChanged(false);
	}

	/** As {@link #testJustCreatedObjectChangedInViewMode()}, in edit mode. */
	public void testJustCreatedObjectChangedInEditMode() {
		checkJustCreatedObjectChanged(true);
	}

	private void checkJustCreatedObjectChanged(boolean edit) {
		AttributeFieldControl name = field(NAME);
		AttributeFieldControl amounts = field(AMOUNTS);
		_scope.synthesizeModelEvents();

		TLObject newPart = newPart("new", "5");
		TLObject newOrder = newOrder("newOrder", newPart);
		_input.set(newOrder);
		assertEquals("5", shown(amounts));
		if (edit) {
			assertTrue(_form.enterEditMode());
		}

		commit(newOrder, NAME, "renamed");
		update(newPart, AMOUNT, "50");
		assertEquals("renamed", shown(name));
		assertEquals("50", shown(amounts));
		assertUntouched(amounts);

		update(newPart, AMOUNT, "500");
		assertEquals("500", shown(amounts));
	}

	/** The fields of a just created referenced object show a change of that object. */
	public void testJustCreatedReferencedObjectChanged() {
		TLObject third = newPart("third", "3");
		commit(_order, SUPPLEMENT, third);
		// A form that observes nothing itself, so that only the control of the reference reacts.
		FormControl form = new FormControl(_context, _order, "no model", NoTokenHandling.INSTANCE);
		ObjectFieldsControl supplement = new ObjectFieldsControl(_context, form, SUPPLEMENT, false, _scope);
		supplement.attach();
		AttributeFieldControl amount =
			new AttributeFieldControl(_context, supplement, form, AMOUNT, null, false, null);
		amount.createChromeControl().attach();
		_fields.add(amount);
		assertEquals("3", shown(amount));

		update(third, AMOUNT, "30");
		assertEquals("30", shown(amount));
		supplement.cleanupTree();
	}

	/** An object displayed before its creation is delivered is deleted again. */
	public void testJustCreatedObjectDeleted() {
		AttributeFieldControl amounts = field(AMOUNTS);
		_scope.synthesizeModelEvents();

		TLObject newOrder = newOrder("newOrder", newPart("new", "5"));
		_input.set(newOrder);
		delete(newOrder);
		_scope.synthesizeModelEvents();

		assertFalse(amounts.getChromeControl().isVisible());
		assertNull(_form.getCurrentObject());
		_errors.assertNoErrorLogged("The deletion must not fail the field.");
	}

	/** A field displayed again shows the value changed while it was not displayed. */
	public void testFieldDisplayedAgain() {
		AttributeFieldControl amounts = field(AMOUNTS);

		amounts.getChromeControl().detach();
		assertFalse("A field that is not displayed observes nothing.", observed(_first));
		update(_first, AMOUNT, "10");

		amounts.getChromeControl().attach();
		assertEquals("10 2", shown(amounts));

		update(_first, AMOUNT, "100");
		assertEquals("100 2", shown(amounts));
	}

	/**
	 * A field that is not editable shows the fallback of its attribute as its value and follows it;
	 * an explicit value is not replaced.
	 */
	public void testReadOnlyFallback() {
		AttributeFieldControl offer = field(OFFER);
		assertEquals("1 2", shown(offer));
		update(_first, AMOUNT, "10");
		assertEquals("10 2", shown(offer));

		update(_order, OFFER, "explicit");
		assertEquals("explicit", shown(offer));
		update(_first, AMOUNT, "100");
		assertEquals("explicit", shown(offer));
	}

	/**
	 * The editable field of an attribute with a fallback holds the explicit value only, which is
	 * not computed.
	 */
	public void testEditableFallbackFieldStaysEmpty() {
		AttributeFieldControl offer = field(OFFER);
		assertTrue(_form.enterEditMode());
		assertNull(shown(offer));

		update(_first, AMOUNT, "10");
		assertNull(shown(offer));
		assertFalse(offer.isDirty());

		_form.executeCancel();
		update(_first, AMOUNT, "100");
		assertEquals("100 2", shown(offer));
	}

	/** The placeholder of an empty field follows the parts the fallback is computed from. */
	public void testPlaceholderFollows() {
		AttributeFieldControl offer = field(OFFER);
		assertTrue(_form.enterEditMode());
		assertEquals("1 2", placeholder(offer));

		update(_first, AMOUNT, "10");
		assertEquals("10 2", placeholder(offer));
		update(_second, AMOUNT, "20");
		assertEquals("10 20", placeholder(offer));
		assertNull(shown(offer));
		assertUntouched(offer);

		model(offer).setValue("entered");
		update(_first, AMOUNT, "100");
		assertEquals("The entered value stays.", "entered", shown(offer));
		assertTrue(offer.isDirty());

		model(offer).setValue(null);
		assertEquals("100 20", placeholder(offer));

		offer.getChromeControl().cleanupTree();
		assertFalse("No listener is left.", observed(_first));
	}

	/** The visibility of a field follows the object it is computed from, in view mode. */
	public void testVisibilityInViewMode() {
		checkVisibility();
	}

	/** The visibility of a field follows the object it is computed from, in edit mode. */
	public void testVisibilityInEditMode() {
		assertTrue(_form.enterEditMode());
		checkVisibility();
	}

	private void checkVisibility() {
		update(_order, MAIN_PART, _first);
		AttributeFieldControl remark = field(REMARK);
		assertTrue(remark.getChromeControl().isVisible());

		update(_first, PART_NOTE, HIDDEN);
		assertFalse(remark.getChromeControl().isVisible());

		update(_first, PART_NOTE, "other");
		assertTrue(remark.getChromeControl().isVisible());
		assertUntouched(remark);

		remark.getChromeControl().detach();
		assertFalse("A field that is not displayed observes nothing.", observed(_first));
		update(_first, PART_NOTE, HIDDEN);
		remark.getChromeControl().attach();
		assertFalse("Displayed again, the field catches up.", remark.getChromeControl().isVisible());
	}

	/** A value entered in a field stays in the form while the field is hidden by its mode. */
	public void testInputStaysWhileHidden() {
		update(_order, MAIN_PART, _first);
		AttributeFieldControl remark = field(REMARK);
		assertTrue(_form.enterEditMode());
		model(remark).setValue("entered");

		update(_first, PART_NOTE, HIDDEN);
		assertFalse(remark.getChromeControl().isVisible());
		update(_first, PART_NOTE, "other");
		assertTrue(remark.getChromeControl().isVisible());
		assertEquals("entered", shown(remark));
		assertTrue(remark.isDirty());

		_form.executeSave();
		assertEquals("entered", _order.tValueByName(REMARK));
	}

	/** A field without anything computed observes nothing but the form's object. */
	public void testPlainFieldObservesNothing() {
		update(_order, MAIN_PART, _first);
		assertTrue(_form.enterEditMode());
		field(NAME);

		assertFalse(observed(_first));
	}

	/** The table of a composition follows the visibility computed from another object. */
	public void testCompositionVisibility() {
		update(_order, MAIN_PART, _first);
		RowSetTableControl table = new RowSetTableControl(new DefaultViewContext(_context), _form,
			new AttributeRowSetBinding(EXTRAS), List.of(), RowEditPolicy.ALL);
		table.init();
		checkVisibility(table);
	}

	/** The view of an attribute follows the visibility computed from another object. */
	public void testAttributeViewVisibility() {
		update(_order, MAIN_PART, _first);
		checkVisibility(new AttributeViewControl(new DefaultViewContext(_context), _form, EXTRAS,
			context -> field(NAME).getChromeControl(), false, null, false, null, false, true));
	}

	/** The fields of a referenced object follow the visibility computed from another object. */
	public void testObjectFieldsVisibility() {
		update(_order, MAIN_PART, _first);
		update(_order, SUPPLEMENT, _second);
		checkVisibility(new ObjectFieldsControl(_context, _form, SUPPLEMENT, false, _scope));
	}

	private void checkVisibility(ReactControl control) {
		control.attach();
		assertFalse(control.isHidden());

		update(_first, PART_NOTE, HIDDEN);
		assertTrue(control.isHidden());

		assertTrue(_form.enterEditMode());
		update(_first, PART_NOTE, "other");
		assertFalse(control.isHidden());
		_errors.assertNoErrorLogged("Delivering a change must not fail.");

		control.cleanupTree();
		update(_first, PART_NOTE, HIDDEN);
		assertFalse("A removed control is not changed any more.", control.isHidden());
		assertFalse("No listener is left.", observed(_first));
		_errors.assertNoErrorLogged("Delivering a change must not fail.");
	}

	/** The unit and the CSS class of a field follow the object they are computed from. */
	public void testUnitAndCssClass() {
		update(_order, MAIN_PART, _first);
		update(_first, PART_NOTE, "kg");
		AttributeFieldControl weight = field(WEIGHT);
		assertUnitAndCssClass("kg", weight);

		update(_first, PART_NOTE, "g");
		assertUnitAndCssClass("g", weight);

		assertTrue(_form.enterEditMode());
		update(_first, PART_NOTE, "t");
		assertUnitAndCssClass("t", weight);

		_form.getOverlay().tUpdate(_order.tType().getPartOrFail(MAIN_PART), _second);
		assertUnitAndCssClass(null, weight);
		update(_second, PART_NOTE, "mg");
		assertUnitAndCssClass("mg", weight);
		assertFalse(weight.isDirty());

		weight.getChromeControl().cleanupTree();
		assertFalse("No listener is left.", observed(_second));
	}

	private static void assertUnitAndCssClass(String expected, AttributeFieldControl field) {
		assertEquals(expected, ((ReactNumberInputControl) field.getInnerControl()).getUnit());
		assertEquals(expected, field.getChromeControl().getCssClass());
	}

	/** Nothing is computed for a change the computation does not depend on, in view mode. */
	public void testUnreadChangeInViewMode() {
		checkUnreadChange();
	}

	/** Nothing is computed for a change the computation does not depend on, in edit mode. */
	public void testUnreadChangeInEditMode() {
		assertTrue(_form.enterEditMode());
		checkUnreadChange();
	}

	private void checkUnreadChange() {
		TLObject foreign = newPart("foreign", "7");
		AttributeFieldControl amounts = field(AMOUNTS);
		List<Object> changes = recordChanges(amounts);
		Amounts._computations = 0;

		update(foreign, AMOUNT, "70");
		assertEquals("An object not read.", 0, Amounts._computations);

		update(_first, PART_NOTE, "noted");
		assertEquals("An attribute not read.", 0, Amounts._computations);
		assertEquals(List.of(), changes);

		update(_first, AMOUNT, "10");
		assertTrue(Amounts._computations > 0);
		assertEquals(List.of("10 2"), changes);
	}

	/** A field removed from the display observes nothing and is not changed any more. */
	public void testRemovedField() {
		AttributeFieldControl amounts = field(AMOUNTS);
		List<Object> changes = recordChanges(amounts);
		assertTrue(observed(_first));

		amounts.getChromeControl().cleanupTree();

		assertFalse("No listener is left.", observed(_first));
		update(_first, AMOUNT, "10");
		assertEquals(List.of(), changes);
	}

	/** A form that is not displayed is not reached by any change. */
	public void testHiddenFormObservesNothing() {
		ModelChangeSummary change = new ModelChangeSummary(Set.of(_first.tId()), Set.of());
		assertTrue("A change of any object may change the rights.", _scope.isAffectedBy(change));

		_form.detach();
		assertFalse(_scope.isAffectedBy(change));

		_form.attach();
		assertTrue(_scope.isAffectedBy(change));

		_form.cleanupTree();
		assertFalse(_scope.isAffectedBy(change));
	}

	/** The displayed order is deleted together with its parts: the field is hidden without error. */
	public void testDisplayedObjectDeleted() {
		AttributeFieldControl amounts = field(AMOUNTS);

		delete(_order);
		_scope.synthesizeModelEvents();

		assertFalse(amounts.getChromeControl().isVisible());
		_errors.assertNoErrorLogged("The deletion must not fail the field.");
	}

	private void assertUntouched(AttributeFieldControl field) {
		assertFalse("A computed value is no input.", field.isDirty());
		assertFalse("A computed value does not reveal errors.", model(field).isRevealed());
		assertFalse(_form.isDirty());
		_errors.assertNoErrorLogged("Delivering a change must not fail.");
	}

	/**
	 * The {@link #_scope} recording in {@link #_observed} which objects are observed.
	 */
	private ModelScope recordingScope() {
		return new DefaultModelScope(_scope.settings()) {
			@Override
			public Registration addModelListener(ModelListener listener) {
				return _scope.addModelListener(listener);
			}

			@Override
			public Registration addModelListener(TLStructuredType type, ModelListener listener) {
				return _scope.addModelListener(type, listener);
			}

			@Override
			public Registration addModelListener(TLObject object, ModelListener listener) {
				Registration registration = _scope.addModelListener(object, listener);
				_observed.add(object.tId());
				return Registration.onDispose(() -> {
					registration.dispose();
					_observed.remove(object.tId());
				});
			}
		};
	}

	/**
	 * Whether a listener for the given object is registered. The observation of all changes the form
	 * follows the rights of the user with does not count.
	 */
	private boolean observed(TLObject object) {
		return _observed.contains(object.tId());
	}

	private AttributeFieldControl field(String attribute) {
		AttributeFieldControl result =
			new AttributeFieldControl(_context, _form, _form, attribute, null, false, null);
		result.createChromeControl().attach();
		_fields.add(result);
		return result;
	}

	private static AbstractFieldModel model(AttributeFieldControl field) {
		return (AbstractFieldModel) ((ReactFormFieldControl) field.getInnerControl()).getFieldModel();
	}

	private static Object shown(AttributeFieldControl field) {
		return field.getInnerControl().scriptingScalarState().get(FieldState.VALUE__PROP);
	}

	private static Object placeholder(AttributeFieldControl field) {
		return field.getInnerControl().scriptingScalarState().get(FieldState.PLACEHOLDER__PROP);
	}

	/** The values the model of the given field changes to, from now on. */
	private static List<Object> recordChanges(AttributeFieldControl field) {
		List<Object> result = new ArrayList<>();
		model(field).addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				result.add(newValue);
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// Records values only.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// Records values only.
			}
		});
		return result;
	}

	private TLObject newOrder(String name, TLObject... parts) {
		TLObject result = newObject(ORDER_TYPE, name);
		commit(result, PARTS, List.of(parts));
		return result;
	}

	private TLObject newPart(String name, String amount) {
		TLObject result = newObject(PART_TYPE, name);
		commit(result, AMOUNT, amount);
		return result;
	}

	/** Commits the given value and delivers the change to the window. */
	private void update(TLObject object, String attribute, Object value) {
		commit(object, attribute, value);
		_scope.synthesizeModelEvents();
	}

	private static void commit(TLObject object, String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction()) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	/**
	 * Storage of {@link TestComputedFieldFollowsCommits#AMOUNTS}: the amounts of the parts,
	 * separated by a blank. Counts its computations.
	 */
	public static class Amounts<C extends AbstractDerivedStorage.Config<?>> extends AbstractDerivedStorage<C> {

		static int _computations;

		/**
		 * Creates an {@link Amounts} from configuration.
		 */
		public Amounts(InstantiationContext context, C config) {
			super(context, config);
		}

		@Override
		public Object getAttributeValue(TLObject object, TLStructuredTypePart attribute) {
			_computations++;
			TLStructuredTypePart parts = attribute.getOwner().getPart(PARTS);
			TLStructuredTypePart amount = ((TLClass) TLModelUtil.findType(model(), PART_TYPE)).getPart(AMOUNT);
			List<String> result = new ArrayList<>();
			for (Object part : (Iterable<?>) object.tValue(parts)) {
				result.add(String.valueOf(((TLObject) part).tValue(amount)));
			}
			return String.join(" ", result);
		}
	}

	/**
	 * CSS class of {@link TestComputedFieldFollowsCommits#WEIGHT}: the note of the main part.
	 */
	public static class NoteOfMainPart implements CssClassProvider {

		@Override
		public String getCssClass(TLObject model, TLStructuredTypePart attribute, Object value) {
			TLObject mainPart = (TLObject) model.tValueByName(MAIN_PART);
			return mainPart == null ? null : (String) mainPart.tValueByName(PART_NOTE);
		}
	}

	/**
	 * The test suite, starting the services building the fields and tables.
	 */
	public static Test suite() {
		return suiteWith(TestComputedFieldFollowsCommits.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, ColumnProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
