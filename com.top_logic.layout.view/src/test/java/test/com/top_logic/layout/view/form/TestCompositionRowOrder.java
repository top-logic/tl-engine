/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.CompositionEditing;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowEditPolicy;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetOwner;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.Row;
import com.top_logic.table.SortColumn;
import com.top_logic.table.SortSpec;
import com.top_logic.table.TableView;

/**
 * Tests the order of the rows of a {@link RowSetTableControl} showing the parts of a composition:
 * that of their labels for an unordered composition, the stored one for an ordered composition, in
 * view and in edit mode alike.
 */
public class TestCompositionRowOrder extends AbstractModelAccessTest {

	private static final String ATTACHMENT = "Attachment";

	private static final String ATTACHMENTS = "attachments";

	private static final List<String> SORTED = List.of("alpha", "beta", "delta", "gamma");

	private ReactContext _reactContext;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_reactContext = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_category.tUpdateByName(ATTACHMENTS, List.of(
				named(ATTACHMENT, "a"), named(ATTACHMENT, "b"), named(ATTACHMENT, "c"), named(ATTACHMENT, "d")));
			tx.commit();
		}
		// Named against the order the parts are read in, which for an unordered reference is
		// not the one they were written in.
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			int index = SORTED.size();
			for (Object attachment : attachments()) {
				((TLObject) attachment).tUpdateByName(NAME, SORTED.get(--index));
			}
			tx.commit();
		}
		assertEquals(reversed(SORTED), names(attachments()));
	}

	@Override
	protected void tearDown() throws Exception {
		_reactContext = null;
		super.tearDown();
	}

	/**
	 * The rows stand in the order of their labels before, during and after editing, as the read-only
	 * display names them; arranging them is no change.
	 */
	public void testUnorderedComposition() {
		becomeUser(_root);
		FormControl form = form(_category);
		RowSetTableControl table = table(form, ATTACHMENTS, SortSpec.NONE);
		assertEquals(SORTED, shownNames(table));
		assertEquals(String.join(", ", SORTED),
			CompositionEditing.previewText(_category.tType().getPart(ATTACHMENTS), attachments()));

		List<?> stored = attachments();
		assertTrue(form.enterEditMode());
		assertEquals(SORTED, shownNames(table));
		assertFalse(table.session().isDirty());
		assertFalse(form.isDirty());

		form.executeSave();
		assertEquals(SORTED, shownNames(table));
		assertEquals(stored, attachments());
	}

	/**
	 * While the rows are edited, they keep their places and an added row follows at the end; the
	 * saved rows are arranged again.
	 */
	public void testRowsKeepTheirPlaceWhileEdited() {
		becomeUser(_root);
		FormControl form = form(_category);
		RowSetTableControl table = table(form, ATTACHMENTS, SortSpec.NONE);
		assertTrue(form.enterEditMode());

		assertNotNull(table.addRow(row -> row.tUpdateByName(NAME, "added")));
		assertEquals(List.of("alpha", "beta", "delta", "gamma", "added"), shownNames(table));
		table.session().currentRows().get(0).tUpdateByName(NAME, "zeta");
		assertNotNull(table.addRow(row -> row.tUpdateByName(NAME, "aaa")));
		assertEquals(List.of("zeta", "beta", "delta", "gamma", "added", "aaa"), shownNames(table));

		form.executeSave();
		assertEquals(List.of("aaa", "added", "beta", "delta", "gamma", "zeta"), shownNames(table));
	}

	/** A sort the table states or the user chooses goes before the order of the labels. */
	public void testSortOfTheTableWins() {
		becomeUser(_root);
		FormControl form = form(_category);
		RowSetTableControl table =
			table(form, ATTACHMENTS, new SortSpec(List.of(new SortColumn(NAME, false))));
		assertEquals(reversed(SORTED), shownNames(table));
		assertTrue(form.enterEditMode());
		assertEquals(reversed(SORTED), shownNames(table));

		table.getTableControl().getView().sort(SortSpec.ascending(NAME));
		assertEquals(SORTED, shownNames(table));
		table.getTableControl().getView().sort(SortSpec.NONE);
		assertEquals(SORTED, shownNames(table));
	}

	/** The rows of an ordered composition stand as they are stored. */
	public void testOrderedComposition() {
		List<String> stored = List.of("second", "third", "first");
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(STEPS, stored.stream().map(name -> named(STEP, name)).toList());
			tx.commit();
		}
		becomeUser(_root);
		FormControl form = form(_project);
		RowSetTableControl table = table(form, STEPS, SortSpec.NONE);
		assertEquals(stored, shownNames(table));
		assertTrue(form.enterEditMode());
		assertEquals(stored, shownNames(table));
	}

	/**
	 * The rows of an ordered composition are moved while edited; the new order is stored with the
	 * form, a cancel restores the stored one. The rows of an unordered composition are not moved.
	 */
	public void testReorderOrderedComposition() {
		List<String> stored = List.of("second", "third", "first");
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(STEPS, stored.stream().map(name -> named(STEP, name)).toList());
			tx.commit();
		}
		becomeUser(_root);
		FormControl form = form(_project);
		RowSetTableControl table = table(form, STEPS, SortSpec.NONE);
		assertFalse("No drag outside edit mode.", table.getTableControl().isDragEnabled());
		assertTrue(form.enterEditMode());
		assertTrue(table.session().offersReorder());

		List<TLObject> rows = table.session().currentRows();
		assertTrue(table.session().moveRows(List.of(rows.get(2)), rows.get(0)));
		assertEquals(List.of("first", "second", "third"), shownNames(table));
		assertTrue(form.isDirty());
		form.executeSave();
		assertEquals(List.of("first", "second", "third"), names((Collection<?>) _project.tValueByName(STEPS)));
		assertEquals(List.of("first", "second", "third"), shownNames(table));

		assertTrue(form.enterEditMode());
		rows = table.session().currentRows();
		assertTrue(table.session().moveRows(List.of(rows.get(0), rows.get(1)), null));
		assertEquals(List.of("third", "first", "second"), shownNames(table));
		form.executeCancel();
		assertEquals(List.of("first", "second", "third"), names((Collection<?>) _project.tValueByName(STEPS)));
		assertEquals(List.of("first", "second", "third"), shownNames(table));

		FormControl categoryForm = form(_category);
		RowSetTableControl attachments = table(categoryForm, ATTACHMENTS, SortSpec.NONE);
		assertTrue(categoryForm.enterEditMode());
		assertFalse("An unordered composition is not reordered.", attachments.session().offersReorder());
		List<TLObject> attachmentRows = attachments.session().currentRows();
		assertFalse(attachments.session().moveRows(List.of(attachmentRows.get(1)), attachmentRows.get(0)));
		assertEquals(SORTED, shownNames(attachments));
	}

	/**
	 * A dialog editing the parts of a row starts with them in the order of their labels, each time it
	 * is opened; opening it or committing it unchanged does not change the row.
	 */
	public void testNestedSession() {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(CATEGORIES, List.of(_category));
			tx.commit();
		}
		becomeUser(_root);
		FormControl form = form(_project);
		RowSetTableControl table = table(form, CATEGORIES, SortSpec.NONE);
		assertTrue(form.enterEditMode());
		TLObject row = table.session().currentRows().get(0);

		RowSetEditSession dialog = dialog(form, table, row);
		assertEquals(SORTED, names(dialog.currentRows()));
		dialog.commit();
		assertFalse(form.isDirty());

		RowSetEditSession adding = dialog(form, table, row);
		assertNotNull(adding.addRow(part -> part.tUpdateByName(NAME, "added")));
		assertEquals("added", names(adding.currentRows()).get(SORTED.size()));
		adding.commit();
		assertTrue(form.isDirty());

		assertEquals(List.of("added", "alpha", "beta", "delta", "gamma"),
			names(dialog(form, table, row).currentRows()));
	}

	private static RowSetEditSession dialog(FormControl form, RowSetTableControl table, TLObject row) {
		AttributeRowSetBinding binding = new AttributeRowSetBinding(ATTACHMENTS);
		assertTrue(binding.resolve(row));
		RowSetEditSession session = new RowSetEditSession(RowSetOwner.ofRow(RowSetOwner.ofForm(form), row), binding,
			table.session().level());
		session.start();
		assertTrue(session.isNested());
		return session;
	}

	private List<?> attachments() {
		return new ArrayList<>((Collection<?>) _category.tValueByName(ATTACHMENTS));
	}

	private static List<String> names(Collection<?> objects) {
		return objects.stream().map(object -> (String) ((TLObject) object).tValueByName(NAME)).toList();
	}

	private static List<String> shownNames(RowSetTableControl table) {
		TableView<TLObject> view = table.getTableControl().getView();
		return names(view.rows(0, view.rowCount()).stream().map(Row::data).toList());
	}

	private static List<String> reversed(List<String> names) {
		List<String> result = new ArrayList<>(names);
		Collections.reverse(result);
		return result;
	}

	private static TLObject named(String type, String name) {
		TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(type));
		result.tUpdateByName(NAME, name);
		return result;
	}

	private FormControl form(TLObject object) {
		return new FormControl(_reactContext, object, "no model", NoTokenHandling.INSTANCE);
	}

	private RowSetTableControl table(FormControl form, String composition, SortSpec sort) {
		RowSetTableControl table = new RowSetTableControl(new DefaultViewContext(_reactContext), form,
			new AttributeRowSetBinding(composition), List.of(), RowEditPolicy.ALL);
		table.setDefaultSort(sort);
		table.init();
		return table;
	}

	/**
	 * The test suite, starting the theme and resources the table needs for its icons and the
	 * services building its data columns and their cells.
	 */
	public static Test suite() {
		return suiteWith(TestCompositionRowOrder.class, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
