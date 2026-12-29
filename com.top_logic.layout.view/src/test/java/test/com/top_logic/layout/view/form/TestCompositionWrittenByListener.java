/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.base.locking.handler.LockHandler;
import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.element.LockHandlerOptions;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.QueryRowSetBinding;
import com.top_logic.layout.view.form.RowEditPolicy;
import com.top_logic.layout.view.form.RowSetBinding;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.AttributeValueListener;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests that a composition written by an {@link AttributeValueListener} is saved wherever the
 * attribute is edited: the parts the listener takes out are deleted, cancelling keeps them.
 *
 * <p>
 * The holder (<code>TestViewCompositionWrite.model.xml</code>) offers {@link #KINDS} and holds a
 * composition of {@link #PARTS}, one per kind; a change of the kinds writes the parts without the
 * parts of a kind no longer offered.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestCompositionWrittenByListener extends AbstractModelAccessTest {

	private static final String MODULE = "TestViewCompositionWrite";

	private static final String HOLDER = MODULE + ":Holder";

	private static final String PART = MODULE + ":Part";

	private static final String KIND = MODULE + ":Kind";

	private static final String KINDS = "kinds";

	private static final String PARTS = "parts";

	private static final String PART_KIND = "kind";

	private ViewContext _context;

	private final List<ReactControl> _controls = new ArrayList<>();

	private TLObject _a;

	private TLObject _b;

	private TLObject _holder;

	private TLObject _partA;

	private TLObject _partB;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_a = create(KIND);
			_b = create(KIND);
			_holder = create(HOLDER);
			_partA = create(PART);
			_partA.tUpdateByName(PART_KIND, _a);
			_partB = create(PART);
			_partB.tUpdateByName(PART_KIND, _b);
			_holder.tUpdateByName(KINDS, List.of(_a, _b));
			_holder.tUpdateByName(PARTS, List.of(_partA, _partB));
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		for (ReactControl control : _controls) {
			control.cleanupTree();
		}
		_controls.clear();
		_context = null;
		super.tearDown();
	}

	/**
	 * The tests are about the editing, not about the access rights.
	 */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	/**
	 * In a form presenting the parts through a {@link RowSetEditSession}, the session follows the
	 * parts the listener writes: the part of the removed kind leaves the rows at once, and the save
	 * deletes it.
	 */
	public void testFormWithPresentationDeletesPart() {
		FormControl form = form();
		RowSetProbe parts = probe(form);
		assertTrue(form.enterEditMode());
		assertEquals(2, parts.session().currentRows().size());

		form.getOverlay().tUpdate(attribute(HOLDER, KINDS), List.of(_a));

		List<TLObject> rows = parts.session().currentRows();
		assertEquals(1, rows.size());
		assertSame(_partA, ((TLObjectOverlay) rows.get(0)).getBase());
		assertEquals("The presentation shows the remaining part.", 1, parts.shownRows());
		assertTrue(form.isDirty());
		assertTrue(parts.session().isRemoved(_partB));
		assertTrue("Nothing is stored before the save.", _partB.tValid());

		form.executeSave();

		assertEquals(List.of(_a), _holder.tValueByName(KINDS));
		assertEquals(List.of(_partA), _holder.tValueByName(PARTS));
		assertFalse("The part taken out of the composition is deleted.", _partB.tValid());
	}

	/**
	 * Cancelling the form keeps the part the listener took out of the rows of the session; the next
	 * edit shows it again.
	 */
	public void testFormWithPresentationCancel() {
		FormControl form = form();
		RowSetProbe parts = probe(form);
		assertTrue(form.enterEditMode());

		form.getOverlay().tUpdate(attribute(HOLDER, KINDS), List.of(_a));
		assertEquals(1, parts.session().currentRows().size());

		form.executeCancel();

		assertEquals(List.of(_a, _b), _holder.tValueByName(KINDS));
		assertEquals(List.of(_partA, _partB), _holder.tValueByName(PARTS));
		assertTrue(_partB.tValid());

		assertTrue(form.enterEditMode());
		assertEquals(2, parts.session().currentRows().size());
		assertFalse(form.isDirty());
	}

	/**
	 * A part written back into the composition comes back into the rows of the session as it was
	 * edited, and the save keeps it.
	 */
	public void testFormWithPresentationPartComesBack() {
		FormControl form = form();
		RowSetProbe parts = probe(form);
		assertTrue(form.enterEditMode());
		TLObject rowB = parts.session().currentRows().get(1);
		TLStructuredTypePart partsAttribute = attribute(HOLDER, PARTS);
		List<?> before = new ArrayList<>((List<?>) form.getOverlay().tValue(partsAttribute));

		form.getOverlay().tUpdate(attribute(HOLDER, KINDS), List.of(_a));
		assertEquals(1, parts.session().currentRows().size());

		form.getOverlay().tUpdate(partsAttribute, before);

		assertEquals(2, parts.session().currentRows().size());
		assertSame("The part comes back in its buffer.", rowB, parts.session().currentRows().get(1));
		assertFalse(parts.session().isRemoved(_partB));

		form.executeSave();

		assertEquals(List.of(_partA, _partB), _holder.tValueByName(PARTS));
		assertTrue(_partB.tValid());
	}

	/**
	 * A new part written into the composition becomes a row of the session and is created on save.
	 */
	public void testFormWithPresentationNewPart() {
		FormControl form = form();
		RowSetProbe parts = probe(form);
		assertTrue(form.enterEditMode());
		TLStructuredTypePart partsAttribute = attribute(HOLDER, PARTS);
		TLObject newPart = parts.session().level().create(writeType(PART), form.getOverlay());
		newPart.tUpdateByName(PART_KIND, _a);
		List<Object> value = new ArrayList<>((List<?>) form.getOverlay().tValue(partsAttribute));
		value.add(newPart);

		form.getOverlay().tUpdate(partsAttribute, value);

		assertEquals(3, parts.session().currentRows().size());
		assertSame(newPart, parts.session().currentRows().get(2));

		form.executeSave();

		List<?> stored = (List<?>) _holder.tValueByName(PARTS);
		assertEquals(3, stored.size());
		assertEquals(_a, ((TLObject) stored.get(2)).tValueByName(PART_KIND));
	}

	/**
	 * In a form without a presentation of the parts, the save stores the parts the listener wrote
	 * and deletes the one taken out.
	 */
	public void testFormWithoutPresentationDeletesPart() {
		FormControl form = form();
		assertTrue(form.enterEditMode());

		form.getOverlay().tUpdate(attribute(HOLDER, KINDS), List.of(_a));
		assertEquals(List.of(_partA), form.getOverlay().tValue(attribute(HOLDER, PARTS)));

		form.executeSave();

		assertEquals(List.of(_partA), _holder.tValueByName(PARTS));
		assertFalse("The part taken out of the composition is deleted.", _partB.tValid());
	}

	/**
	 * Cancelling a form without a presentation of the parts keeps the part.
	 */
	public void testFormWithoutPresentationCancel() {
		FormControl form = form();
		assertTrue(form.enterEditMode());

		form.getOverlay().tUpdate(attribute(HOLDER, KINDS), List.of(_a));
		form.executeCancel();

		assertEquals(List.of(_partA, _partB), _holder.tValueByName(PARTS));
		assertTrue(_partB.tValid());
	}

	/**
	 * In a table editing its rows one by one, the listener runs with the buffer of the row: saving
	 * the row stores the parts it wrote and deletes the one taken out.
	 */
	public void testRowEditingTableSave() {
		RowSetTableControl table = rowByRowTable();
		TLObject row = single(table.session().currentRows());

		row.tUpdate(attribute(HOLDER, KINDS), List.of(_a));
		assertEquals(List.of(_partA), row.tValue(attribute(HOLDER, PARTS)));
		assertSame("The change starts the edit of the row.", row, table.getRowEdit().editedRow());

		table.getSaveRowCommand().executeCommand(_context);

		assertEquals(List.of(_a), _holder.tValueByName(KINDS));
		assertEquals(List.of(_partA), _holder.tValueByName(PARTS));
		assertFalse("The part taken out of the composition is deleted.", _partB.tValid());
	}

	/**
	 * Discarding the edited row keeps the part the listener took out.
	 */
	public void testRowEditingTableDiscard() {
		RowSetTableControl table = rowByRowTable();
		TLObject row = single(table.session().currentRows());

		row.tUpdate(attribute(HOLDER, KINDS), List.of(_a));
		table.getDiscardRowCommand().executeCommand(_context);

		assertEquals(List.of(_a, _b), _holder.tValueByName(KINDS));
		assertEquals(List.of(_partA, _partB), _holder.tValueByName(PARTS));
		assertTrue(_partB.tValid());
	}

	private FormControl form() {
		FormControl form = new FormControl(_context, _holder, "no model", NoTokenHandling.INSTANCE);
		_controls.add(form);
		return form;
	}

	private RowSetProbe probe(FormControl form) {
		RowSetProbe result = new RowSetProbe(_context, form, PARTS);
		result.init();
		_controls.add(result);
		return result;
	}

	/**
	 * A table of the holder editing its rows one by one, locking a row with the lock handler a
	 * table has by default.
	 */
	private RowSetTableControl rowByRowTable() {
		RowSetBinding binding = new QueryRowSetBinding(() -> List.of(_holder), writeType(HOLDER), List.of(),
			RowSetBinding.RemoveMode.NONE);
		LockHandler lockHandler =
			LockHandlerOptions.createLockHandler(TypedConfiguration.newConfigItem(TableElement.Config.class));
		RowSetTableControl table =
			RowSetTableControl.forTable(_context, lockHandler, binding, List.of(), RowEditPolicy.ALL);
		table.init();
		_controls.add(table);
		return table;
	}

	private static TLStructuredTypePart attribute(String typeName, String attribute) {
		return writeType(typeName).getPartOrFail(attribute);
	}

	private static TLClass writeType(String typeName) {
		return (TLClass) TLModelUtil.findType(model(), typeName);
	}

	private static TLObject create(String typeName) {
		TLClass type = writeType(typeName);
		return DynamicModelService.getFactoryFor(type.getModule().getName()).createObject(type);
	}

	private static <T> T single(List<T> list) {
		assertEquals(1, list.size());
		return list.get(0);
	}

	/**
	 * The test suite, starting the services creating the fields and the columns, compiling the
	 * scripts of the model, and locking the edited rows.
	 */
	public static Test suite() {
		return suiteWith(TestCompositionWrittenByListener.class, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE, LockService.Module.INSTANCE);
	}

}
