/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.element.meta.form.constraint.UniqueConstraint;
import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.EditLevel;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.QueryRowSetBinding;
import com.top_logic.layout.view.form.RowSetBinding;
import com.top_logic.layout.view.form.RowSetBinding.RemoveMode;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetOwner;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests a {@link UniqueConstraint} on the rows of a form: the values entered in all rows are
 * compared, a value used twice is reported at both rows before the form is saved, and the message
 * goes away at both once the conflict is resolved.
 *
 * <p>
 * The model is the one of {@link TestCheckDependencies}: the <code>name</code> of a <code>Slot</code>
 * is unique among all slots, its <code>label</code> within its <code>Rack</code>.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestUniqueInForm extends AbstractModelAccessTest {

	private static final String MODULE_NAME = "TestViewCheckDependencies";

	private static final String RACK = "Rack";

	private static final String SLOT = "Slot";

	/** The composition of the slots of a rack. */
	private static final String SLOTS = "slots";

	/** The composition of the racks within a rack. */
	private static final String RACKS = "racks";

	/** The attribute of a slot that is unique within its rack. */
	private static final String LABEL = "label";

	private final List<TLObject> _created = new ArrayList<>();

	private TLObject _rack;

	private TLObject _a;

	private TLObject _b;

	private TLObject _c;

	@Override
	protected Person initialUser() {
		return _root;
	}

	@Override
	protected boolean checksSecurity() {
		return false;
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_a = slot("a", "1");
			_b = slot("b", "2");
			_c = slot("c", "3");
			_rack = rack("rack", _a, _b, _c);
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			for (TLObject object : _created) {
				if (object.tValid()) {
					object.tDelete();
				}
			}
			tx.commit();
		}
		_created.clear();
		super.tearDown();
	}

	/** Two new rows with the same value. */
	public void testNewAndNew() {
		FormRows rows = edit(_rack, SLOTS);
		TLObject first = add(rows, "x");
		TLObject second = add(rows, "x");
		assertConflict(rows, first, second);

		second.tUpdateByName(NAME, "y");
		assertConflict(rows);

		save(rows);
		assertEquals(List.of("a", "b", "c", "x", "y"), names(_rack));
	}

	/** A new row with the value entered in a stored one. */
	public void testNewAndChanged() {
		FormRows rows = edit(_rack, SLOTS);
		TLObject added = add(rows, "x");
		row(rows, _a).tUpdateByName(NAME, "x");
		assertConflict(rows, added, row(rows, _a));

		added.tUpdateByName(NAME, "a");
		assertConflict(rows);

		save(rows);
		assertEquals(List.of("x", "b", "c", "a"), names(_rack));
	}

	/** Two stored rows changed to the same value. */
	public void testChangedAndChanged() {
		FormRows rows = edit(_rack, SLOTS);
		row(rows, _a).tUpdateByName(NAME, "x");
		row(rows, _b).tUpdateByName(NAME, "x");
		assertConflict(rows, row(rows, _a), row(rows, _b));
		try {
			rows.form().executeSave();
			fail("The form refuses the save.");
		} catch (TopLogicException ex) {
			// Expected.
		}

		row(rows, _a).tUpdateByName(NAME, "y");
		assertConflict(rows);
	}

	/** Stored rows swap their values, and pass them on in a circle. */
	public void testSwap() {
		FormRows rows = edit(_rack, SLOTS);
		row(rows, _a).tUpdateByName(NAME, "b");
		assertConflict(rows, row(rows, _a), row(rows, _b));
		row(rows, _b).tUpdateByName(NAME, "c");
		assertConflict(rows, row(rows, _b), row(rows, _c));
		row(rows, _c).tUpdateByName(NAME, "a");
		assertConflict(rows);

		save(rows);
		assertEquals(List.of("b", "c", "a"), names(_rack));
	}

	/**
	 * With three equal values, the two remaining rows stay in conflict when one is corrected; each check
	 * runs at most once per change.
	 */
	public void testThreeEqualValues() {
		FormRows rows = edit(_rack, SLOTS);
		TLObject a = row(rows, _a);
		TLObject b = row(rows, _b);
		TLObject c = row(rows, _c);
		b.tUpdateByName(NAME, "a");
		assertRunsOnce(() -> c.tUpdateByName(NAME, "a"));
		assertConflict(rows, a, b, c);

		assertRunsOnce(() -> a.tUpdateByName(NAME, "x"));
		assertConflict(rows, b, c);

		assertRunsOnce(() -> c.tUpdateByName(NAME, "y"));
		assertConflict(rows);
	}

	/**
	 * In a table of several hundred edited rows, a change checks the changed row and the one in
	 * conflict only.
	 */
	public void testCostOfChange() {
		TLObject rack;
		int count = 300;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject[] slots = new TLObject[count];
			for (int n = 0; n < count; n++) {
				slots[n] = slot("many-" + n, "many-" + n);
			}
			rack = rack("many", slots);
			tx.commit();
		}
		FormRows rows = edit(rack, SLOTS);
		List<TLObject> buffers = rows.session().currentRows();
		assertEquals(count, buffers.size());
		TLObject first = buffers.get(0);
		TLObject last = buffers.get(count - 1);

		assertEquals(List.of(first), checked(() -> first.tUpdateByName(NAME, "unused")));
		assertEquals(Set.of(first, last), Set.copyOf(assertRunsOnce(() -> first.tUpdateByName(NAME, "many-299"))));
		assertConflict(rows, first, last);
		assertEquals(Set.of(first, last), Set.copyOf(assertRunsOnce(() -> first.tUpdateByName(NAME, "many-0"))));
		assertConflict(rows);
	}

	/** A removed row gives its value up, also the ones of its parts, and claims it when it comes back. */
	public void testRemovedRow() {
		FormRows rows = edit(_rack, SLOTS);
		TLObject added = add(rows, "a");
		TLObject a = row(rows, _a);
		assertConflict(rows, a, added);

		List<TLObject> before = rows.session().currentRows();
		rows.removeRow(a);
		assertConflict(rows);

		rows.form().getOverlay().tUpdateByName(SLOTS, before);
		assertConflict(rows, a, added);

		rows.removeRow(added);
		assertConflict(rows);

		TLObject again = add(rows, "a");
		assertConflict(rows, a, again);
		rows.removeRow(a);
		save(rows);
		assertFalse(_a.tValid());
		assertEquals(List.of("b", "c", "a"), names(_rack));
	}

	/** Removing a row frees the values of its parts, which are no rows. */
	public void testPartsOfRemovedRow() {
		TLObject outer;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			outer = rack("outer", slot("o", "o"));
			outer.tUpdateByName(RACKS, List.of(rack("inner", slot("i", "i"))));
			tx.commit();
		}
		FormControl form = form(outer);
		RowSetProbe slots = new RowSetProbe(context(), form, SLOTS);
		RowSetProbe racks = new RowSetProbe(context(), form, RACKS);
		slots.init();
		racks.init();
		assertTrue(form.enterEditMode());
		TLObject added = add(slots, "i");
		assertFalse(valid(form, added));

		racks.removeRow(racks.session().currentRows().get(0));
		assertTrue(valid(form, added));
		form.executeSave();
		assertEquals(List.of("o", "i"), names(outer));
	}

	/**
	 * A part moved out of a removed row is saved and keeps its value, while the parts that stay in the
	 * row give theirs up.
	 */
	public void testPartMovedOutOfRemovedRow() {
		TLObject moved;
		TLObject inner;
		TLObject outer;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			outer = rack("outer", slot("o", "o"));
			moved = slot("i", "i");
			inner = rack("inner", moved, slot("j", "j"));
			outer.tUpdateByName(RACKS, List.of(inner));
			tx.commit();
		}
		FormControl form = form(outer);
		FormRows slots = new FormRows(form, new AttributeRowSetBinding(SLOTS));
		RowSetProbe racks = new RowSetProbe(context(), form, RACKS);
		slots.init();
		racks.init();
		assertTrue(form.enterEditMode());
		TLObject first = add(slots, "i");
		TLObject second = add(slots, "j");
		assertFalse(valid(form, first));
		assertFalse(valid(form, second));

		TLObject innerRow = row(racks, inner);
		innerRow.tUpdateByName(SLOTS, List.of());
		List<TLObject> rows = new ArrayList<>(slots.session().currentRows());
		rows.add(moved);
		form.getOverlay().tUpdateByName(SLOTS, rows);
		racks.removeRow(innerRow);
		assertTrue("Deleted with the row.", valid(form, second));
		assertConflict(slots, first, row(slots, moved));

		first.tUpdateByName(NAME, "x");
		assertConflict(slots);
		form.executeSave();
		assertFalse(inner.tValid());
		assertEquals(outer, moved.tContainer());
		assertEquals(List.of("o", "x", "j", "i"), names(outer));
	}

	/**
	 * A value unique within the container is compared with the ones in the container the row is moved
	 * to, whichever container changes first, until the move is taken back.
	 */
	public void testScopeOfMovedRow() {
		TLObject moved;
		TLObject inner;
		TLObject outer;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			outer = rack("outer", slot("o", "same"));
			moved = slot("i", "same");
			inner = rack("inner", moved);
			outer.tUpdateByName(RACKS, List.of(inner));
			tx.commit();
		}
		for (boolean sourceFirst : new boolean[] { true, false }) {
			FormControl form = form(outer);
			FormRows slots = new FormRows(form, new AttributeRowSetBinding(SLOTS));
			RowSetProbe racks = new RowSetProbe(context(), form, RACKS);
			slots.init();
			racks.init();
			assertTrue(form.enterEditMode());
			assertConflict(slots);
			TLObject innerRow = row(racks, inner);
			TLObject target = form.getOverlay();
			List<TLObject> before = slots.session().currentRows();
			List<TLObject> after = new ArrayList<>(before);
			after.add(moved);

			inOrder(sourceFirst, () -> innerRow.tUpdateByName(SLOTS, List.of()),
				() -> target.tUpdateByName(SLOTS, after));
			assertConflict(slots, before.get(0), row(slots, moved));

			inOrder(sourceFirst, () -> innerRow.tUpdateByName(SLOTS, List.of(moved)),
				() -> target.tUpdateByName(SLOTS, before));
			assertConflict(slots);

			// The container it leaves does not count any more.
			TLObject added = add(slots, "new");
			added.tUpdateByName(LABEL, "free");
			target.tUpdateByName(SLOTS, List.of(added));
			innerRow.tUpdateByName(SLOTS, List.of(moved, before.get(0)));
			added.tUpdateByName(LABEL, "same");
			assertTrue(valid(form, added));
			form.executeCancel();
		}
	}

	private static void inOrder(boolean keep, Runnable first, Runnable second) {
		(keep ? first : second).run();
		(keep ? second : first).run();
	}

	/** A row only taken out of a table keeps its object, and with it the value. */
	public void testUnlinkedRowKeepsValue() {
		for (RemoveMode mode : List.of(RemoveMode.UNLINK, RemoveMode.DELETE)) {
			FormControl form = form(_rack);
			FormRows rows = new FormRows(form,
				new QueryRowSetBinding(() -> List.of(_a, _b), slotType(SLOT), List.of(), mode));
			rows.init();
			assertTrue(form.enterEditMode());
			TLObject b = row(rows, _b);
			b.tUpdateByName(NAME, "a");
			rows.removeRow(row(rows, _a));
			assertEquals(mode == RemoveMode.DELETE, valid(form, b));
			form.executeCancel();
		}
	}

	/** The scope of a new row is the rack it is created in, stored or new. */
	public void testScope() {
		TLObject other;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			other = rack("other", slot("o", "o"));
			tx.commit();
		}
		FormRows rows = edit(other, SLOTS);
		TLObject first = add(rows, "x");
		TLObject second = add(rows, "y");
		first.tUpdateByName(LABEL, "1");
		assertConflict(rows);

		second.tUpdateByName(LABEL, "1");
		assertConflict(rows, first, second);
		second.tUpdateByName(LABEL, "o");
		assertConflict(rows, second, rows.session().currentRows().get(0));
		second.tUpdateByName(LABEL, "2");
		assertConflict(rows);
		save(rows);
	}

	/** In a form over an object not stored yet, as in a create dialog. */
	public void testUnsavedObject() {
		TLObject draft = TransientObjectFactory.INSTANCE.createObject(slotType(RACK), null);
		FormRows rows = edit(draft, SLOTS);
		TLObject first = add(rows, "x");
		TLObject second = add(rows, "x");
		first.tUpdateByName(LABEL, "1");
		second.tUpdateByName(LABEL, "2");
		assertConflict(rows, first, second);

		second.tUpdateByName(NAME, "a");
		assertConflict(rows, second);
		second.tUpdateByName(NAME, "y");
		assertConflict(rows);
		second.tUpdateByName(LABEL, "1");
		assertConflict(rows, first, second);
	}

	/** Rows joining the edit later, as the rows of a tree do when their parent is opened. */
	public void testAdoptedRow() {
		FormControl form = form(_rack);
		FormRows rows = new FormRows(form,
			new QueryRowSetBinding(() -> List.of(_a), slotType(SLOT), List.of(), RemoveMode.DELETE));
		rows.init();
		assertTrue(form.enterEditMode());
		TLObject a = row(rows, _a);
		a.tUpdateByName(NAME, "b");
		assertFalse("In conflict with a stored object.", valid(form, a));

		TLObject b = rows.session().adoptRow(_b);
		assertConflict(rows, a, b);
		b.tUpdateByName(NAME, "a");
		assertConflict(rows);
	}

	/** The parts edited in a dialog of a row, on top of the form. */
	public void testDialogOfRow() {
		TLObject outer;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			outer = rack("outer");
			outer.tUpdateByName(RACKS, List.of(rack("r1"), rack("r2")));
			tx.commit();
		}
		FormControl form = form(outer);
		RowSetProbe slots = new RowSetProbe(context(), form, SLOTS);
		RowSetProbe racks = new RowSetProbe(context(), form, RACKS);
		slots.init();
		racks.init();
		assertTrue(form.enterEditMode());
		TLObject row = add(slots, "x");
		TLObject r1 = racks.session().currentRows().get(0);
		TLObject r2 = racks.session().currentRows().get(1);

		RowSetEditSession cancelled = dialog(form, racks, r1);
		TLObject part = cancelled.addRow(added -> added.tUpdateByName(NAME, "x"));
		assertFalse(valid(form, part));
		assertFalse(valid(form, row));
		cancelled.end();
		assertTrue("The part is gone with the dialog.", valid(form, row));

		RowSetEditSession confirmed = dialog(form, racks, r1);
		assertNotNull(confirmed.addRow(added -> added.tUpdateByName(NAME, "y")));
		confirmed.commit();
		row.tUpdateByName(NAME, "y");
		assertFalse("The part of the closed dialog is saved as well.", valid(form, row));
		row.tUpdateByName(NAME, "x");
		assertTrue(valid(form, row));

		RowSetEditSession second = dialog(form, racks, r2);
		TLObject other = second.addRow(added -> added.tUpdateByName(NAME, "y"));
		assertFalse("In conflict with the part of the other dialog.", valid(form, other));
		second.end();

		row.tUpdateByName(NAME, "y");
		RowSetEditSession removing = dialog(form, racks, r1);
		removing.removeRow(removing.currentRows().get(0));
		assertTrue(valid(form, row));
		removing.end();
		assertFalse("The removal was cancelled.", form.getValidationModel().isValid() && revalidated(form, row));

		removing = dialog(form, racks, r1);
		removing.removeRow(removing.currentRows().get(0));
		removing.commit();
		assertTrue(valid(form, row));
		form.executeSave();
		assertEquals(List.of("y"), names(outer));
	}

	/** A dialog with a form of its own on top of the row sees what the form edits. */
	public void testFormOnTopOfRow() {
		FormRows rows = edit(_rack, SLOTS);
		TLObject added = add(rows, "x");
		FormControl dialog = form(row(rows, _a));
		dialog.setParentLevel(rows.session().level());
		assertTrue(dialog.enterEditMode());
		TLObject buffer = dialog.getOverlay();

		buffer.tUpdateByName(NAME, "x");
		assertFalse(valid(dialog, buffer));
		buffer.tUpdateByName(NAME, "b");
		assertFalse(valid(dialog, buffer));
		buffer.tUpdateByName(NAME, "a2");
		assertTrue(valid(dialog, buffer));
		dialog.executeSave();
		assertConflict(rows);

		added.tUpdateByName(NAME, "a2");
		assertConflict(rows, row(rows, _a), added);
		dialog.cleanupTree();
	}

	/** A mandatory value stays missing when the conflict it was in before is resolved elsewhere. */
	public void testMandatoryErrorKept() {
		FormRows rows = edit(_rack, SLOTS);
		TLObject added = add(rows, "a");
		TLObject a = row(rows, _a);
		added.tUpdateByName(NAME, null);
		assertConflict(rows, added);
		a.tUpdateByName(NAME, "z");
		assertConflict(rows, added);
	}

	/**
	 * The commit refuses the same value twice, two empty ones included, and names the object holding it.
	 */
	public void testCommitRefuses() {
		assertRefused("new slot", "same", "same");
		assertRefused("new slot", null, null);
	}

	private void assertRefused(String name, String label1, String label2) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			rack("refused", slot(name + " 1", label1), slot(name + " 2", label2));
			tx.commit();
			fail("The label is used twice in the rack.");
		} catch (TopLogicException ex) {
			String message = "";
			for (Throwable problem = ex; problem instanceof I18NFailure failure; problem = problem.getCause()) {
				message += Resources.getInstance().getString(failure.getErrorKey()) + "\n";
			}
			assertTrue(message, message.contains(name + " 1"));
			assertTrue(message, message.contains(name + " 2"));
			assertFalse(message, message.contains("Invalid object"));
			assertTrue("Names the other object: " + message, message.contains("already used by \"" + name));
		}
	}

	private static boolean revalidated(FormControl form, TLObject row) {
		form.getValidationModel().revalidateAll();
		return valid(form, row);
	}

	private static List<TLObject> assertRunsOnce(Runnable change) {
		List<TLObject> checked = checked(change);
		for (int n = 0; n < checked.size(); n++) {
			for (int m = 0; m < n; m++) {
				assertNotSame("Checked twice.", checked.get(m), checked.get(n));
			}
		}
		return checked;
	}

	private static List<TLObject> checked(Runnable change) {
		return CountingUniqueConstraint.checkedBy(change);
	}

	/** Asserts that exactly the given rows have an error. */
	private static void assertConflict(FormRows rows, TLObject... expected) {
		FormValidationModel validation = rows.form().getValidationModel();
		for (TLObject row : rows.session().currentRows()) {
			boolean conflict = false;
			for (TLObject inConflict : expected) {
				conflict |= inConflict == row;
			}
			assertEquals("Row " + row.tValueByName(NAME), !conflict, valid(rows.form(), row));
		}
		assertEquals(expected.length == 0, validation.isValid());
	}

	private static boolean valid(FormControl form, TLObject row) {
		FormValidationModel validation = form.getValidationModel();
		return validation.getValidation(row, row.tType().getPartOrFail(NAME)).isValid()
			&& validation.getValidation(row, row.tType().getPartOrFail(LABEL)).isValid();
	}

	private int _labels;

	/** Adds a row with the given name and a label no other row has. */
	private TLObject add(RowSetProbe rows, String name) {
		String label = "label-" + _labels++;
		TLObject result = rows.addRow();
		result.tUpdateByName(LABEL, label);
		result.tUpdateByName(NAME, name);
		return result;
	}

	private static TLObject row(RowSetProbe rows, TLObject stored) {
		TLObject result = rows.session().findRow(stored);
		assertNotNull(result);
		return result;
	}

	private FormRows edit(TLObject object, String attribute) {
		FormRows result = new FormRows(form(object), new AttributeRowSetBinding(attribute));
		result.init();
		assertTrue(result.form().enterEditMode());
		return result;
	}

	private static void save(FormRows rows) {
		rows.form().executeSave();
		assertFalse(rows.form().isEditMode());
	}

	private static FormControl form(TLObject object) {
		return new FormControl(context(), object, "no model", NoTokenHandling.INSTANCE);
	}

	private static RowSetEditSession dialog(FormControl form, RowSetProbe racks, TLObject row) {
		AttributeRowSetBinding binding = new AttributeRowSetBinding(SLOTS);
		assertTrue(binding.resolve(row));
		EditLevel level = racks.session().level();
		RowSetEditSession result =
			new RowSetEditSession(RowSetOwner.ofRow(RowSetOwner.ofForm(form), row), binding, level);
		result.start();
		return result;
	}

	private static List<String> names(TLObject rack) {
		return ((Collection<?>) rack.tValueByName(SLOTS)).stream()
			.map(slot -> (String) ((TLObject) slot).tValueByName(NAME)).toList();
	}

	private TLObject rack(String name, TLObject... slots) {
		TLObject result = create(RACK);
		result.tUpdateByName(NAME, name);
		result.tUpdateByName(SLOTS, List.of(slots));
		return result;
	}

	private TLObject slot(String name, String label) {
		TLObject result = create(SLOT);
		result.tUpdateByName(NAME, name);
		result.tUpdateByName(LABEL, label);
		return result;
	}

	private TLObject create(String type) {
		TLObject result = DynamicModelService.getFactoryFor(MODULE_NAME).createObject(slotType(type));
		_created.add(result);
		return result;
	}

	private static TLClass slotType(String name) {
		return (TLClass) TLModelUtil.findType(model(), MODULE_NAME + ":" + name);
	}

	private static ReactContext context() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/** The rows of a table in a form. */
	private static final class FormRows extends RowSetProbe {

		private final FormControl _form;

		FormRows(FormControl form, RowSetBinding binding) {
			super(context(), form, binding);
			_form = form;
		}

		FormControl form() {
			return _form;
		}
	}

	/**
	 * The test suite, starting the service naming the objects in messages.
	 */
	public static Test suite() {
		return suiteWith(TestUniqueInForm.class, LabelProviderService.Module.INSTANCE);
	}

}
