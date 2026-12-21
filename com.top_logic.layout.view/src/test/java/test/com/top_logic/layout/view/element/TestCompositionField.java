/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.control.form.ReactValueListControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.select.SelectDisplay;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.AttributeTableElement;
import com.top_logic.layout.view.element.FieldElement;
import com.top_logic.layout.view.element.AttributeViewControl;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.layout.view.element.ObjectFieldsElement;
import com.top_logic.layout.view.element.TypeFieldsElement;
import com.top_logic.layout.view.form.AttributeFieldModel;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.form.SelectControlProvider;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.util.Resources;
import com.top_logic.table.CellContent;
import com.top_logic.table.ColumnView;
import com.top_logic.table.Row;
import com.top_logic.table.TableView;

/**
 * Tests the field of a composition without view of its own, and the field of a reference asking
 * for a table: the table of its values, the same table an {@link AttributeTableElement
 * <code>&lt;attribute-table&gt;</code>} without column declaration shows.
 *
 * <p>
 * The types of the test model {@value #MODULE_NAME}:
 * </p>
 * <ul>
 * <li><code>Entry</code>, the parts, with the attributes <code>name</code> (mandatory) and
 * <code>amount</code>.</li>
 * <li><code>Cart</code> with the multi-valued composition <code>entries</code>.</li>
 * <li><code>Shop</code> with the reference <code>cart</code> to a <code>Cart</code>, which is no
 * composition.</li>
 * <li><code>Basket</code> with the single-valued composition <code>single</code>, the read-only
 * composition <code>fixedEntries</code>, the hidden composition <code>secretEntries</code> and the
 * composition <code>viewEntries</code> naming the view
 * <code>test/attribute-view/entries.view.xml</code> (a field for <code>viewEntries</code> and one for
 * <code>name</code>).</li>
 * <li><code>Contact</code> with <code>name</code>, <code>email</code> and <code>city</code>;
 * <code>Listed</code> with <code>name</code>, annotated <code>&lt;reference-display value="table"/&gt;</code>
 * at the type.</li>
 * <li><code>Club</code> with the references <code>members</code> (annotated
 * <code>&lt;reference-display value="table"/&gt;</code> and <code>&lt;main-properties
 * properties="email,name"/&gt;</code>), <code>listed</code>, <code>guests</code> (without
 * annotation) and <code>favorites</code> (annotated <code>&lt;reference-display
 * value="radio"/&gt;</code>), all multi-valued and no compositions.</li>
 * </ul>
 */
public class TestCompositionField extends AbstractModelAccessTest {

	private static final String MODULE_NAME = "TestViewAttributeView";

	private static final String ENTRY = "Entry";

	private static final String CART = "Cart";

	private static final String SHOP = "Shop";

	private static final String BASKET = "Basket";

	private static final String OWNER = "Owner";

	private static final String ENTRIES = "entries";

	private static final String AMOUNT = "amount";

	private static final String CART_REF = "cart";

	private static final String SINGLE = "single";

	private static final String FIXED_ENTRIES = "fixedEntries";

	private static final String SECRET_ENTRIES = "secretEntries";

	private static final String VIEW_ENTRIES = "viewEntries";

	private static final String TITLE = "title";

	private static final String CONTACT = "Contact";

	private static final String CLUB = "Club";

	private static final String MEMBERS = "members";

	private static final String LISTED = "listed";

	private static final String GUESTS = "guests";

	private static final String FAVORITES = "favorites";

	private static final String EMAIL = "email";

	private static final String CITY = "city";

	private static final String FORM = "form";

	private static final String INPUT = "item";

	private DefaultViewChannel _input;

	private ViewContext _context;

	private List<ReactControl> _controls;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_input = new DefaultViewChannel(INPUT);
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_context.registerChannel(INPUT, _input);
		_controls = new ArrayList<>();
	}

	@Override
	protected void tearDown() throws Exception {
		for (ReactControl control : _controls) {
			control.cleanupTree();
		}
		_controls = null;
		_context = null;
		_input = null;
		super.tearDown();
	}

	/**
	 * The tests are about the content shown, not about the access rights.
	 */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	/**
	 * <code>&lt;type-fields/&gt;</code> shows a multi-valued composition as the table of its parts
	 * in the main columns of the type of the parts, titled with the label of the composition in its
	 * own title bar, as an <code>&lt;attribute-table&gt;</code> is, not in a group.
	 */
	public void testTypeFieldsShowTableOfParts() throws Exception {
		TLObject cart = newCart("cart", "first", "second");
		_input.set(cart);
		FormControl form = display(form("<" + TypeFieldsElement.Config.TAG_NAME + "/>"));

		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertNotNull("The composition is shown by the table of its parts.", table);
		assertEquals("The table is the field of the composition only.", 1, count(form, RowSetTableControl.class));
		assertEquals("The main columns of the type of the parts.", Set.of(NAME, AMOUNT), Set.copyOf(dataColumns(table)));
		assertEquals(2, table.getTableControl().getView().rowCount());
		assertEquals("The table is titled with the label of the composition.",
			MetaLabelProvider.INSTANCE.getLabel(typePart(CART, ENTRIES)), table.scriptingScalarState().get(TITLE));
		assertNull("No group of its own around the table.", groupOf(form, table));
	}

	/**
	 * The <code>label</code> of the field titles the table.
	 */
	public void testLabelOfFieldTitlesTable() throws Exception {
		_input.set(newCart("cart", "first"));
		ResKey label = com.top_logic.layout.view.I18NConstants.FORM_EDIT;
		FormControl form = display(field(ENTRIES, " " + FieldElement.Config.LABEL + "='" + label.getKey() + "'"));

		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertEquals(Resources.getInstance().getString(label), table.scriptingScalarState().get(TITLE));
	}

	/**
	 * With <code>frame="false"</code>, the table stands without group, still without title.
	 */
	public void testWithoutFrame() throws Exception {
		_input.set(newCart("cart", "first"));
		FormControl form = display(field(ENTRIES, " " + FieldElement.Config.FRAME + "='false'"));

		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertNotNull(table);
		assertNull("No group around the table.", find(form, ReactFormGroupControl.class));
		assertNull(table.scriptingScalarState().get(TITLE));
	}

	/**
	 * A row added in the table of the composition becomes a part of the object when the form is
	 * saved; a row added and cancelled does not.
	 */
	public void testAddSaveAndCancel() throws Exception {
		TLObject cart = newCart("cart");
		_input.set(cart);
		FormControl form = display(field(ENTRIES, ""));

		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertTrue("The composition is editable.", table.getAddRowCommand().isExecutable());
		TLObject row = table.addRow();
		assertNotNull(row);
		cell(table, row, NAME).setValue("added");
		form.executeCommand(FormControl.CMD_SAVE, Map.of());

		assertFalse(form.isEditMode());
		assertEquals(List.of("added"), names(cart.tValueByName(ENTRIES)));

		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		table = find(form, RowSetTableControl.class);
		TLObject discarded = table.addRow();
		cell(table, discarded, NAME).setValue("discarded");
		form.executeCommand(FormControl.CMD_CANCEL, Map.of());

		assertFalse(form.isEditMode());
		assertEquals("Cancel adds no part.", List.of("added"), names(cart.tValueByName(ENTRIES)));
	}

	/**
	 * A single-valued composition is shown by the same table, which takes no further row after the
	 * first; the row saved is the value of the composition.
	 */
	public void testSingleValued() throws Exception {
		TLObject basket = newObject(qualifiedType(BASKET), "basket");
		_input.set(basket);
		FormControl form = display(field(SINGLE, ""));

		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertNotNull("A single-valued composition is shown by the table of its part.", table);
		assertEquals(Set.of(NAME, AMOUNT), Set.copyOf(dataColumns(table)));
		assertTrue(table.getAddRowCommand().isExecutable());

		TLObject row = table.addRow();
		assertNotNull(row);
		assertFalse("No further row after the first.", table.getAddRowCommand().isExecutable());
		assertNull("No further row after the first.", table.addRow());
		cell(table, row, NAME).setValue("only");
		form.executeCommand(FormControl.CMD_SAVE, Map.of());

		assertFalse(form.isEditMode());
		Object value = basket.tValueByName(SINGLE);
		assertTrue("The part is the value of the composition: " + value, value instanceof TLObject);
		assertEquals("only", ((TLObject) value).tValueByName(NAME));

		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		table = find(form, RowSetTableControl.class);
		assertEquals(1, table.getTableControl().getView().rowCount());
		assertFalse("The stored part takes the place of the only row.", table.getAddRowCommand().isExecutable());
		form.executeCommand(FormControl.CMD_CANCEL, Map.of());
	}

	/**
	 * The field of a composition of an object a reference of the form's object points to shows the
	 * parts of that object and saves the parts added there with the form.
	 */
	public void testInObjectFields() throws Exception {
		TLObject cart = newCart("cart", "first");
		TLObject shop = newShop(cart);
		_input.set(shop);
		FormControl form = display(objectFields("<" + FieldElement.Config.TAG_NAME + " "
			+ FieldElement.Config.ATTRIBUTE + "='" + ENTRIES + "'/>"));

		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertNotNull(table);
		assertEquals("The parts of the referenced object.", 1, table.getTableControl().getView().rowCount());

		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		table = find(form, RowSetTableControl.class);
		TLObject row = table.addRow();
		assertNotNull("The parts of the referenced object are edited.", row);
		cell(table, row, NAME).setValue("second");
		assertTrue("The new part is an unsaved change of the form.", form.isDirty());
		form.executeCommand(FormControl.CMD_SAVE, Map.of());

		assertFalse(form.isEditMode());
		assertEquals(List.of("first", "second"), names(cart.tValueByName(ENTRIES)));
	}

	/**
	 * An <code>&lt;attribute-table&gt;</code> inside <code>&lt;object-fields&gt;</code> shows
	 * the parts of the referenced object.
	 */
	public void testAttributeTableInObjectFields() throws Exception {
		TLObject cart = newCart("cart", "first", "second");
		_input.set(newShop(cart));
		FormControl form = display(objectFields("<" + AttributeTableElement.Config.TAG_NAME + " "
			+ AttributeTableElement.Config.ATTRIBUTE + "='" + ENTRIES + "'/>"));

		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertNotNull(table);
		assertEquals(2, table.getTableControl().getView().rowCount());
	}

	/**
	 * The table of a composition that may not be edited, by its mode or by the field, displays the
	 * parts without offering new ones while the form is edited; a hidden composition shows nothing.
	 */
	public void testFollowsModeOfComposition() throws Exception {
		TLObject basket = newObject(qualifiedType(BASKET), "basket");
		_input.set(basket);
		FormControl fixed = display(field(FIXED_ENTRIES, ""));
		fixed.executeCommand(FormControl.CMD_EDIT, Map.of());
		RowSetTableControl fixedTable = find(fixed, RowSetTableControl.class);
		assertNotNull("A read-only composition shows its parts.", fixedTable);
		assertFalse("A read-only composition offers no new part.", fixedTable.getAddRowCommand().isExecutable());
		fixed.executeCommand(FormControl.CMD_CANCEL, Map.of());

		_input.set(newCart("cart", "first"));
		FormControl readOnly = display(field(ENTRIES, " " + FieldElement.Config.READONLY + "='true'"));
		readOnly.executeCommand(FormControl.CMD_EDIT, Map.of());
		RowSetTableControl readOnlyTable = find(readOnly, RowSetTableControl.class);
		assertNotNull(readOnlyTable);
		assertEquals(1, readOnlyTable.getTableControl().getView().rowCount());
		assertFalse("A field displaying the values only offers no new part.",
			readOnlyTable.getAddRowCommand().isExecutable());
		readOnly.executeCommand(FormControl.CMD_CANCEL, Map.of());

		_input.set(basket);
		FormControl secret = display(field(SECRET_ENTRIES, ""));
		AttributeViewControl secretField = find(secret, AttributeViewControl.class);
		assertNotNull(secretField);
		assertTrue("A hidden composition shows nothing.", secretField.isHidden());
		assertNull("Nothing of the table is built.", find(secret, RowSetTableControl.class));
	}

	/**
	 * A composition with an attribute view shows its view; a field of the same composition inside the
	 * view shows the table of the parts, without group and title.
	 */
	public void testAttributeViewWins() throws Exception {
		_input.set(newObject(qualifiedType(BASKET), "basket"));
		FormControl form = display(field(VIEW_ENTRIES, ""));

		assertEquals("The view is framed, the table inside not again.", 1, count(form, ReactFormGroupControl.class));
		ReactFormGroupControl frame = find(form, ReactFormGroupControl.class);
		assertNotNull("The view shows its field of the basket.", find(frame, ReactFormFieldChromeControl.class));
		RowSetTableControl table = find(frame, RowSetTableControl.class);
		assertNotNull("The field of the composition inside its view is the table of its parts.", table);
		assertEquals(1, count(form, RowSetTableControl.class));
		assertNull("The place of use names the composition.", table.scriptingScalarState().get(TITLE));
	}

	/**
	 * No reference is edited by a list of text inputs: the generated fields of types with
	 * compositions and references show no {@link ReactValueListControl} while edited, and a plain
	 * field of an object value is refused.
	 */
	public void testNoTextInputForReferences() throws Exception {
		Collection<String> types = List.of(CART, SHOP, BASKET, OWNER);
		for (String typeName : types) {
			TLObject object = typeName.equals(SHOP) ? newShop(newCart("cart")) : newObject(qualifiedType(typeName), typeName);
			_input.set(object);
			FormControl form = display(form("<" + TypeFieldsElement.Config.TAG_NAME + "/>"));
			form.executeCommand(FormControl.CMD_EDIT, Map.of());
			assertEquals("No list of inputs in the fields of " + typeName, 0, count(form, ReactValueListControl.class));
			for (TLStructuredTypePart part : object.tType().getAllParts()) {
				if (!(part instanceof TLReference)) {
					continue;
				}
				ReactFormFieldChromeControl field = chrome(form, part.getName());
				if (field != null) {
					assertFalse("No text input for the reference " + part, field.getField() instanceof ReactTextInputControl);
				}
			}
			form.executeCommand(FormControl.CMD_CANCEL, Map.of());
		}

		TLObject cart = newCart("cart");
		TLStructuredTypePart entries = typePart(CART, ENTRIES);
		try {
			ReactControl control = FieldControlService.getInstance().createFieldControl(_context, entries,
				new AttributeFieldModel(cart, entries));
			_controls.add(control);
			fail("A composition held by a plain field has no input.");
		} catch (IllegalArgumentException ex) {
			// Expected.
		}
	}

	// -- The field of a reference asking for a table --

	/**
	 * A <code>&lt;reference-display value="table"/&gt;</code> at the reference makes its field the
	 * table of the referenced objects, in the main properties the reference names, titled with the
	 * label of the reference. Objects chosen in the table and removed from it are stored
	 * with the form; cancelling keeps the stored value.
	 */
	public void testTableByAnnotationAtAttribute() throws Exception {
		TLObject first = newContact("first");
		TLObject second = newContact("second");
		TLObject club = newClub(MEMBERS, first);
		_input.set(club);
		FormControl form = display(field(MEMBERS, ""));

		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertNotNull("The reference is shown by a table.", table);
		assertEquals("The main properties of the reference.", List.of(EMAIL, NAME), dataColumns(table));
		assertEquals(1, table.getTableControl().getView().rowCount());
		assertFalse("Nothing to choose in view mode.", table.offersRowChoice());
		assertEquals(MetaLabelProvider.INSTANCE.getLabel(typePart(CLUB, MEMBERS)), table.scriptingScalarState().get(TITLE));
		assertNull(groupOf(form, table));

		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		table = find(form, RowSetTableControl.class);
		assertTrue(table.offersRowChoice());
		table.session().chooseRows(List.of(second));
		table.removeRow(table.session().findRow(first));
		form.executeCommand(FormControl.CMD_SAVE, Map.of());
		assertEquals(List.of(second), SearchExpression.asList(club.tValueByName(MEMBERS)));
		assertTrue("Unlinked, not deleted.", first.tValid());

		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		table = find(form, RowSetTableControl.class);
		table.session().chooseRows(List.of(first));
		form.executeCommand(FormControl.CMD_CANCEL, Map.of());
		assertEquals(List.of(second), SearchExpression.asList(club.tValueByName(MEMBERS)));
	}

	/**
	 * The table of a field is as high as its rows in view mode, freshly displayed as after saving
	 * and after cancelling - not kept at the height of its edit mode -, as the table of an
	 * <code>&lt;attribute-table&gt;</code> is.
	 */
	public void testNaturalHeightAfterSaveAndCancel() throws Exception {
		TLObject club = newClub(MEMBERS, newContact("first"));
		_input.set(club);
		FormControl form = display(field(MEMBERS, ""));
		assertNaturalHeight("Freshly displayed.", form);

		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		assertNaturalHeight("Edited.", form);
		form.executeCommand(FormControl.CMD_SAVE, Map.of());
		assertFalse(form.isEditMode());
		assertNaturalHeight("Saved.", form);
		assertEquals(1, find(form, RowSetTableControl.class).getTableControl().getView().rowCount());

		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		form.executeCommand(FormControl.CMD_CANCEL, Map.of());
		assertNaturalHeight("Cancelled.", form);

		_input.set(newCart("cart", "first"));
		FormControl element = display(form("<" + AttributeTableElement.Config.TAG_NAME + " "
			+ AttributeTableElement.Config.ATTRIBUTE + "='" + ENTRIES + "'/>"));
		assertNaturalHeight("The table of an attribute-table element.", element);
	}

	private static void assertNaturalHeight(String message, FormControl form) {
		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertNotNull(message, table);
		assertTrue(message, table.getTableControl().isNaturalHeight());
	}

	/**
	 * A <code>&lt;reference-display value="table"/&gt;</code> at the type of the referenced objects
	 * makes the field of a reference to them the table, in the main columns of that type.
	 */
	public void testTableByAnnotationAtType() throws Exception {
		_input.set(newClub(LISTED));
		FormControl form = display(field(LISTED, ""));

		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertNotNull("The reference is shown by a table.", table);
		assertEquals(List.of(NAME), dataColumns(table));
	}

	/**
	 * <code>display="table"</code> at the selection chosen as input control makes the field of a
	 * reference without annotation the table, in the main columns of the referenced type.
	 */
	public void testTableByDisplay() throws Exception {
		_input.set(newClub(GUESTS, newContact("guest")));
		FormControl form = display(form("<" + FieldElement.Config.TAG_NAME + " " + FieldElement.Config.ATTRIBUTE
			+ "='" + GUESTS + "'><" + FieldElement.Config.INPUT_CONTROL + " class='"
			+ SelectControlProvider.class.getName() + "' " + SelectControlProvider.Config.DISPLAY + "='"
			+ SelectDisplay.TABLE.getExternalName() + "'/></" + FieldElement.Config.TAG_NAME + ">"));

		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertNotNull("The reference is shown by a table.", table);
		assertEquals(List.of(NAME, EMAIL, CITY), dataColumns(table));
		assertEquals(1, table.getTableControl().getView().rowCount());
	}

	/**
	 * A reference without annotation is chosen in a list that opens on demand, one asking for radio
	 * buttons in radio buttons, and a selection chosen as input control with a display of its own
	 * wins over the annotation of the reference.
	 */
	public void testSelectWithoutTable() throws Exception {
		_input.set(newClub(GUESTS));
		checkSelect(field(GUESTS, ""), SelectDisplay.DROPDOWN);
		checkSelect(field(FAVORITES, ""), SelectDisplay.RADIO);
		checkSelect(form("<" + FieldElement.Config.TAG_NAME + " " + FieldElement.Config.ATTRIBUTE + "='" + MEMBERS
			+ "'><" + FieldElement.Config.INPUT_CONTROL + " class='" + SelectControlProvider.class.getName() + "' "
			+ SelectControlProvider.Config.DISPLAY + "='" + SelectDisplay.CHIPS.getExternalName() + "'/></"
			+ FieldElement.Config.TAG_NAME + ">"), SelectDisplay.CHIPS);
	}

	/**
	 * A value of a reference asking for a table edited outside a form field - in a value input of
	 * its own, in the cell of a table - is chosen in a list that opens on demand.
	 */
	public void testTableShapeOfSelectControl() {
		assertEquals(SelectDisplay.DROPDOWN, SelectDisplay.TABLE.controlShape());
		assertFalse(SelectDisplay.TABLE.showsAllOptions());
		assertEquals(SelectDisplay.TABLE, FieldControlService.selectDisplay(typePart(CLUB, MEMBERS)));
		assertEquals(SelectDisplay.TABLE, FieldControlService.selectDisplay(typePart(CLUB, LISTED)));
		assertEquals(SelectDisplay.DROPDOWN, FieldControlService.selectDisplay(typePart(CLUB, GUESTS)));
		assertEquals(SelectDisplay.RADIO, FieldControlService.selectDisplay(typePart(CLUB, FAVORITES)));
	}

	private void checkSelect(String xml, SelectDisplay expected) throws ConfigurationException {
		FormControl form = display(xml);
		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		assertNull("No table.", find(form, RowSetTableControl.class));
		ReactDropdownSelectControl select = find(form, ReactDropdownSelectControl.class);
		assertNotNull("A selection.", select);
		assertEquals(expected, select.getDisplay());
		form.executeCommand(FormControl.CMD_CANCEL, Map.of());
	}

	private TLObject newContact(String name) {
		return newObject(qualifiedType(CONTACT), name);
	}

	private TLObject newClub(String reference, TLObject... values) {
		TLObject club = newObject(qualifiedType(CLUB), "club");
		try (Transaction tx = kb().beginTransaction()) {
			club.tUpdateByName(reference, List.of(values));
			tx.commit();
		}
		return club;
	}

	private TLObject newCart(String name, String... entryNames) {
		TLObject cart = newObject(qualifiedType(CART), name);
		if (entryNames.length > 0) {
			TLClass entryType = (TLClass) TLModelUtil.findType(model(), qualifiedType(ENTRY));
			try (Transaction tx = kb().beginTransaction()) {
				List<TLObject> entries = new ArrayList<>();
				for (String entryName : entryNames) {
					TLObject entry = DynamicModelService.getFactoryFor(MODULE_NAME).createObject(entryType, cart);
					entry.tUpdateByName(NAME, entryName);
					entries.add(entry);
				}
				cart.tUpdateByName(ENTRIES, entries);
				tx.commit();
			}
		}
		return cart;
	}

	private TLObject newShop(TLObject cart) {
		TLObject shop = newObject(qualifiedType(SHOP), "shop");
		try (Transaction tx = kb().beginTransaction()) {
			shop.tUpdateByName(CART_REF, cart);
			tx.commit();
		}
		return shop;
	}

	private static List<String> names(Object parts) {
		List<String> result = new ArrayList<>();
		for (Object part : SearchExpression.asList(parts)) {
			result.add((String) ((TLObject) part).tValueByName(NAME));
		}
		return result;
	}

	private static List<String> dataColumns(RowSetTableControl table) {
		List<String> result = new ArrayList<>();
		for (ColumnView column : table.getTableControl().getView().columns()) {
			if (!column.name().startsWith("_")) {
				result.add(column.name());
			}
		}
		return result;
	}

	/** The model of the cell of the given row and column, built as displaying the cell builds it. */
	private BoundFieldModel cell(RowSetTableControl table, TLObject rowObject, String column) {
		TableView<TLObject> view = table.getTableControl().getView();
		for (Row<TLObject> row : view.rows(0, view.rowCount())) {
			if (row.key() == rowObject) {
				CellContent cell = view.cell(row, column);
				if (cell instanceof CellContent.Raw raw && raw.payload() instanceof CellControlFactory factory) {
					_controls.add(factory.create(_context));
				}
				return table.session().findRowModel(rowObject).getColumnModels().get(column);
			}
		}
		throw new AssertionError("No row " + rowObject);
	}

	private static TLStructuredTypePart typePart(String typeName, String attribute) {
		return ((TLClass) TLModelUtil.findType(model(), qualifiedType(typeName))).getPart(attribute);
	}

	private static String title(ReactFormGroupControl group) {
		return group.getHeader() instanceof ReactTextControl text ? text.getText() : null;
	}

	/** The innermost group containing the given control. */
	private static ReactFormGroupControl groupOf(ReactControl root, ReactControl control) {
		if (root == control) {
			return null;
		}
		for (ReactControl child : root.displayedChildren()) {
			if (contains(child, control)) {
				ReactFormGroupControl inner = groupOf(child, control);
				if (inner != null) {
					return inner;
				}
				return child instanceof ReactFormGroupControl group ? group : null;
			}
		}
		return null;
	}

	private static boolean contains(ReactControl root, ReactControl control) {
		if (root == control) {
			return true;
		}
		for (ReactControl child : root.displayedChildren()) {
			if (contains(child, control)) {
				return true;
			}
		}
		return false;
	}

	private static ReactFormFieldChromeControl chrome(ReactControl control, String name) {
		if (control instanceof ReactFormFieldChromeControl field) {
			return name.equals(field.scriptingName()) ? field : null;
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactFormFieldChromeControl result = chrome(child, name);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private static String form(String content) {
		return "<" + FORM + " input='" + INPUT + "'>" + content + "</" + FORM + ">";
	}

	/** A form with the given content inside the fields of the cart of the form's object. */
	private static String objectFields(String content) {
		return form("<" + ObjectFieldsElement.Config.TAG_NAME + " " + ObjectFieldsElement.Config.ATTRIBUTE + "='"
			+ CART_REF + "'>" + content + "</" + ObjectFieldsElement.Config.TAG_NAME + ">");
	}

	private static String field(String attribute, String moreAttributes) {
		return form("<" + FieldElement.Config.TAG_NAME + " " + FieldElement.Config.ATTRIBUTE + "='" + attribute
			+ "'" + moreAttributes + "/>");
	}

	private FormControl display(String xml) throws ConfigurationException {
		FormControl result = (FormControl) formElement(xml).createControl(_context);
		_controls.add(result);
		result.attach();
		return result;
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

	private static int count(ReactControl control, Class<? extends ReactControl> type) {
		int result = type.isInstance(control) ? 1 : 0;
		for (ReactControl child : control.displayedChildren()) {
			result += count(child, type);
		}
		return result;
	}

	private static FormElement formElement(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestCompositionField.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(FORM, TypedConfiguration.getConfigurationDescriptor(FormElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		FormElement.Config config = (FormElement.Config) reader.read();
		context.checkErrors();
		FormElement result = (FormElement) context.getInstance(config);
		context.checkErrors();
		return result;
	}

	private static String qualifiedType(String name) {
		return MODULE_NAME + TLModelUtil.QUALIFIED_NAME_SEPARATOR + name;
	}

	/**
	 * The test suite, starting the services building the fields and locking the edited objects.
	 */
	public static Test suite() {
		return suiteWith(TestCompositionField.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, LockService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}

}
