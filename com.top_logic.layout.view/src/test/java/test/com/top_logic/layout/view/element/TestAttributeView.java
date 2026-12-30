/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactAlertControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.AttributeViewControl;
import com.top_logic.layout.view.element.FieldElement;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.TLAttributeView;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.state.FormFieldState;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.model.TLClass;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.table.CellContent;
import com.top_logic.table.Row;
import com.top_logic.table.TableView;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;

/**
 * Tests the attribute annotation {@link TLAttributeView <code>&lt;attribute-view&gt;</code>} shown by a
 * {@link FieldElement <code>&lt;field&gt;</code>} of a form.
 *
 * <p>
 * The test model {@value #ATTRIBUTE_VIEW_MODULE}:
 * </p>
 * <ul>
 * <li><code>Owner</code> with the attributes <code>name</code> and <code>plain</code> without
 * annotation, <code>note</code> naming the view <code>test/attribute-view/note.view.xml</code> (a field
 * for <code>note</code> and one for <code>name</code>), and <code>secret</code> naming the same view
 * but hidden by its display annotation.</li>
 * <li><code>Other</code> with the attributes <code>name</code> and <code>note</code>, neither
 * annotated.</li>
 * <li><code>Broken</code> with the attribute <code>note</code> naming a view file that does not
 * exist.</li>
 * <li><code>Owner#tracked</code> names the view <code>test/attribute-view/self.view.xml</code>
 * (declaring the channel <code>self</code>, a field for <code>name</code>) with the self channel
 * <code>self</code>. <code>Tracker</code> names the same view without self channel for its attribute
 * <code>unbound</code>, and the view <code>test/attribute-view/undeclared.view.xml</code>, which
 * declares no channel, with the self channel <code>self</code> for its attribute
 * <code>undeclared</code>.</li>
 * </ul>
 */
public class TestAttributeView extends AbstractModelAccessTest {

	private static final String ATTRIBUTE_VIEW_MODULE = "TestViewAttributeView";

	private static final String OWNER = "Owner";

	private static final String OTHER = "Other";

	private static final String BROKEN = "Broken";

	private static final String NOTE = "note";

	private static final String PLAIN = "plain";

	private static final String SECRET = "secret";

	private static final String REMARK = "remark";

	private static final String PARTS = "parts";

	private static final String TITLE = "title";

	private static final String TRACKER = "Tracker";

	private static final String TRACKED = "tracked";

	private static final String UNBOUND = "unbound";

	private static final String UNDECLARED = "undeclared";

	/** The channel the view {@code test/attribute-view/self.view.xml} declares. */
	private static final String SELF = "self";

	/** The view of {@link #UNDECLARED}, declaring no channel. */
	private static final String UNDECLARED_VIEW = "test/attribute-view/undeclared.view.xml";

	private static final String PARTS_TABLE =
		"<attribute-table attribute='" + PARTS + "'><columns><column attribute='" + NAME
			+ "'/></columns></attribute-table>";

	private static final String FORM = "form";

	private static final String INPUT = "item";

	private static final String HIDDEN_LABEL =
		com.top_logic.layout.react.control.layout.LabelPosition.HIDDEN.getExternalName();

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
	 * A field for an annotated attribute embeds the view the annotation names, framed by a group;
	 * inside the view, the field for the same attribute shows its input instead of the view again.
	 */
	public void testAttributeViewEmbedded() throws Exception {
		_input.set(newObject(attributeViewType(OWNER), "owner"));
		FormControl form = display(field(NOTE, ""));

		ReactFormGroupControl frame = find(form, ReactFormGroupControl.class);
		assertNotNull("The view is framed by a group.", frame);
		assertEquals("The view shows the fields it declares, the annotated attribute by its input.",
			List.of(NOTE, NAME), List.copyOf(fields(frame).keySet()));
		assertEquals("The view is embedded once, not again for its own field of the attribute.", 1,
			count(form, ReactFormGroupControl.class));
	}

	/**
	 * A field for an attribute without annotation shows the input of the attribute, as always.
	 */
	public void testWithoutAnnotation() throws Exception {
		_input.set(newObject(attributeViewType(OWNER), "owner"));
		FormControl form = display(field(PLAIN, ""));

		assertNull("No frame for an attribute without attribute view.", find(form, ReactFormGroupControl.class));
		assertEquals(List.of(PLAIN), List.copyOf(fields(form).keySet()));
	}

	/**
	 * With <code>frame="false"</code>, the view is embedded without a group.
	 */
	public void testWithoutFrame() throws Exception {
		_input.set(newObject(attributeViewType(OWNER), "owner"));
		FormControl form = display(field(NOTE, " " + FieldElement.Config.FRAME + "='false'"));

		assertNull("No frame around the view.", find(form, ReactFormGroupControl.class));
		assertEquals("The view is embedded.", List.of(NOTE, NAME), List.copyOf(fields(form).keySet()));
	}

	/**
	 * When the form shows an object of a type whose attribute of the same name has no attribute view,
	 * the field shows the input of that attribute, and the view again for an object whose attribute
	 * has one.
	 */
	public void testFollowsTypeOfObject() throws Exception {
		TLObject owner = newObject(attributeViewType(OWNER), "owner");
		TLObject other = newObject(attributeViewType(OTHER), "other");
		_input.set(owner);
		FormControl form = display(field(NOTE, ""));
		assertNotNull(find(form, ReactFormGroupControl.class));

		_input.set(other);
		assertNull("The attribute of the other type has no attribute view.", find(form, ReactFormGroupControl.class));
		assertEquals(List.of(NOTE), List.copyOf(fields(form).keySet()));

		_input.set(owner);
		assertNotNull("The view again.", find(form, ReactFormGroupControl.class));
		assertEquals(List.of(NOTE, NAME), List.copyOf(fields(form).keySet()));
	}

	/**
	 * While the page of the form is covered, an object whose attribute is displayed another way builds
	 * nothing; what is needed is built when the page is displayed again.
	 */
	public void testFollowsTypeOfObjectWhileCovered() throws Exception {
		TLObject owner = newObject(attributeViewType(OWNER), "owner");
		TLObject other = newObject(attributeViewType(OTHER), "other");
		_input.set(owner);
		FormControl form = display(field(NOTE, ""));
		AttributeViewControl attributeView = find(form, AttributeViewControl.class);

		form.detach();
		_input.set(other);
		assertEquals("Nothing is built while the page is covered.", List.of(), attributeView.visibleChildren());
		form.attach();
		assertNull(find(form, ReactFormGroupControl.class));
		assertEquals(List.of(NOTE), List.copyOf(fields(form).keySet()));

		form.detach();
		_input.set(owner);
		assertEquals("Nothing is built while the page is covered.", List.of(), attributeView.visibleChildren());
		form.attach();
		assertNotNull("The view again.", find(form, ReactFormGroupControl.class));
		assertEquals(List.of(NOTE, NAME), List.copyOf(fields(form).keySet()));

		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		setValue(fields(form).get(NAME), "renamed");
		form.executeSave();
		assertEquals("The view built on the return edits the object of the form.", "renamed",
			owner.tValueByName(NAME));
	}

	/**
	 * The fields of the embedded view edit the object of the form: a value entered there is stored
	 * by the form's save command.
	 */
	public void testViewEditsFormObject() throws Exception {
		TLObject owner = newObject(attributeViewType(OWNER), "before");
		_input.set(owner);
		FormControl form = display(field(NOTE, ""));

		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		assertTrue(form.isEditMode());
		Map<String, ReactFormFieldChromeControl> fields = fields(form);
		setValue(fields.get(NAME), "after");
		setValue(fields.get(NOTE), "noted");
		assertSame("Entering edit mode keeps the view.", fields.get(NAME), fields(form).get(NAME));

		form.executeCommand(FormControl.CMD_SAVE, Map.of());

		assertFalse(form.isEditMode());
		assertEquals("after", owner.tValueByName(NAME));
		assertEquals("noted", owner.tValueByName(NOTE));
	}

	/**
	 * For an attribute hidden by its display annotation, nothing of its view is built.
	 */
	public void testHiddenAttribute() throws Exception {
		_input.set(newObject(attributeViewType(OWNER), "owner"));
		FormControl form = display(field(SECRET, ""));

		AttributeViewControl attributeView = find(form, AttributeViewControl.class);
		assertNotNull(attributeView);
		assertTrue("A hidden attribute shows nothing.", attributeView.isHidden());
		assertTrue("Nothing of the view is built.", fields(form).isEmpty());
	}

	/**
	 * An attribute view naming a view file that does not exist is shown as the placeholder of a view
	 * that cannot be loaded, as for <code>&lt;view-ref&gt;</code>.
	 */
	public void testMissingView() throws Exception {
		_input.set(newObject(attributeViewType(BROKEN), "broken"));
		FormControl form = display(field(NOTE, ""));

		assertNotNull("A missing view renders the error placeholder.", find(form, ReactAlertControl.class));
		assertTrue(fields(form).isEmpty());
	}

	/**
	 * With a self channel, the channel of the view holds the object of the form: the stored object
	 * also while the form is edited, and the other object when the form shows another one.
	 */
	public void testSelfChannel() throws Exception {
		TLObject owner = newObject(attributeViewType(OWNER), "owner");
		TLObject other = newObject(attributeViewType(OWNER), "other");
		_input.set(owner);
		FormControl form = display(field(TRACKED, ""));

		ViewChannel self = embeddedChannel(form, SELF);
		assertSame("The channel holds the object of the form.", owner, self.get());
		assertFalse("The view cannot write the object of the form.", self.isWritable());

		List<Object> seen = new ArrayList<>();
		self.addListener((sender, oldValue, newValue) -> seen.add(newValue));
		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		assertTrue(form.isEditMode());
		assertSame("The view is kept in edit mode.", self, embeddedChannel(form, SELF));
		assertSame("The stored object, not the buffer of the edit.", owner, self.get());
		setValue(fields(form).get(NAME), "typed");
		assertSame(owner, self.get());
		assertEquals("Neither editing nor typing changes the channel.", List.of(), seen);
		form.executeCommand(FormControl.CMD_CANCEL, Map.of());

		_input.set(other);
		assertSame("The channel follows the object of the form.", other, self.get());
		assertEquals(List.of(other), seen);
	}

	/**
	 * Without self channel, no channel of the view is bound: a channel of the name declared by the
	 * view is its own.
	 */
	public void testWithoutSelfChannel() throws Exception {
		_input.set(newObject(attributeViewType(TRACKER), "tracker"));
		FormControl form = display(field(UNBOUND, ""));

		ViewChannel self = embeddedChannel(form, SELF);
		assertNull("The channel of the view holds nothing.", self.get());
		assertTrue("The channel is the view's own.", self.isWritable());
	}

	/**
	 * A self channel the view does not declare shows the placeholder of a view that cannot be
	 * loaded.
	 */
	public void testUndeclaredSelfChannel() throws Exception {
		_input.set(newObject(attributeViewType(TRACKER), "tracker"));
		FormControl form = display(field(UNDECLARED, ""));

		ReactAlertControl alert = find(form, ReactAlertControl.class);
		assertNotNull("The view not declaring its self channel renders the error placeholder.", alert);
		String reason = Resources.getInstance().getString(com.top_logic.layout.view.I18NConstants
			.ERROR_UNDECLARED_CHANNEL__CHANNEL_VIEW.fill(SELF, ViewLoader.fullPath(UNDECLARED_VIEW)));
		assertTrue("The placeholder names the channel and the view.", alert.getMessage().contains(reason));
		assertTrue("Nothing of the view is built.", fields(form).isEmpty());
	}

	/**
	 * The channel of the given name in the context of the view embedded in the given control.
	 */
	static ViewChannel embeddedChannel(ReactControl control, String name) {
		ViewUnitControl unit = find(control, ViewUnitControl.class);
		assertNotNull("A view is embedded.", unit);
		return ((ViewContext) unit.getReactContext()).resolveChannel(new ChannelRef(name));
	}

	/**
	 * Inside the view of an attribute, the field of the attribute itself shows its input without
	 * label: the frame around the view names the attribute. A field of another attribute keeps its
	 * label.
	 */
	public void testInnerFieldWithoutLabel() throws Exception {
		_input.set(newObject(attributeViewType(OWNER), "owner"));
		FormControl form = display(field(NOTE, ""));

		Map<String, ReactFormFieldChromeControl> fields = fields(form);
		assertEquals("The label of the attribute is not repeated inside its view.", HIDDEN_LABEL,
			labelPosition(fields.get(NOTE)));
		assertNull("Another attribute keeps its label.", labelPosition(fields.get(NAME)));
	}

	/**
	 * A label configured for the field of the attribute inside its view is shown.
	 */
	public void testExplicitLabelInsideView() throws Exception {
		_input.set(newObject(attributeViewType(OWNER), "owner"));
		FormControl form = display(field(REMARK, ""));

		ReactFormFieldChromeControl remark = fields(form).get(REMARK);
		assertNotNull(remark);
		assertNull("The configured label wins.", labelPosition(remark));
	}

	/**
	 * Inside the view of a composition, the composition table of that composition shows no title:
	 * the frame around the view names the attribute. Outside a view, the table is titled as before.
	 */
	public void testInnerAttributeTableWithoutTitle() throws Exception {
		_input.set(newObject(attributeViewType(OWNER), "owner"));

		RowSetTableControl inner = find(display(field(PARTS, "")), RowSetTableControl.class);
		assertNotNull(inner);
		assertNull("No title inside the view of the attribute.", inner.scriptingScalarState().get(TITLE));

		RowSetTableControl plain = find(display(form(PARTS_TABLE)), RowSetTableControl.class);
		assertNotNull("A table outside an attribute view keeps its title.", plain.scriptingScalarState().get(TITLE));
	}

	/**
	 * In the form of a new (transient) object, a value entered in the mandatory cell of a row added
	 * to a composition table leaves the cell without error - whether the table stands in the form
	 * itself or in the view of the composition.
	 */
	public void testNewRowOfTransientOwner() throws Exception {
		assertNoErrorAfterInput(form(PARTS_TABLE));
		assertNoErrorAfterInput(field(PARTS, ""));
	}

	private void assertNoErrorAfterInput(String xml) throws Exception {
		TLClass ownerType = (TLClass) TLModelUtil.findType(model(), attributeViewType(OWNER));
		TLObject owner = TransientObjectFactory.INSTANCE.createObject(ownerType, null);
		_input.set(owner);
		FormControl form = display(xml);
		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		assertTrue(form.isEditMode());
		assertEquals("The table is built once.", 1, count(form, RowSetTableControl.class));
		RowSetTableControl table = find(form, RowSetTableControl.class);

		TLObject row = table.addRow();
		BoundFieldModel name = nameCell(table, row);
		name.setValue("entered");

		assertNull("No error after a value is entered: " + xml, name.getError());

		form.executeCommand(FormControl.CMD_CANCEL, Map.of());
	}

	/** The model of the name cell of the given row, built as displaying the cell builds it. */
	private BoundFieldModel nameCell(RowSetTableControl table, TLObject rowObject) {
		TableView<TLObject> view = table.getTableControl().getView();
		for (Row<TLObject> row : view.rows(0, view.rowCount())) {
			if (row.key() == rowObject) {
				CellContent cell = view.cell(row, NAME);
				if (cell instanceof CellContent.Raw raw && raw.payload() instanceof CellControlFactory factory) {
					_controls.add(factory.create(_context));
				}
				return table.session().findRowModel(rowObject).getColumnModels().get(NAME);
			}
		}
		throw new AssertionError("No row " + rowObject);
	}

	private static Object labelPosition(ReactFormFieldChromeControl chrome) {
		return chrome.scriptingScalarState().get(FormFieldState.LABEL_POSITION__PROP);
	}

	private static String form(String content) {
		return "<form input='" + INPUT + "'>" + content + "</form>";
	}

	private static String field(String attribute, String moreAttributes) {
		return "<form input='" + INPUT + "'><" + FieldElement.Config.TAG_NAME + " "
			+ FieldElement.Config.ATTRIBUTE + "='" + attribute + "'" + moreAttributes + "/></form>";
	}

	private FormControl display(String xml) throws ConfigurationException {
		FormControl result = (FormControl) formElement(xml).createControl(_context);
		_controls.add(result);
		result.attach();
		return result;
	}

	/**
	 * The fields shown inside the given control by the names of their attributes.
	 */
	private static Map<String, ReactFormFieldChromeControl> fields(ReactControl control) {
		Map<String, ReactFormFieldChromeControl> result = new LinkedHashMap<>();
		collectFields(control, result);
		return result;
	}

	private static void collectFields(ReactControl control, Map<String, ReactFormFieldChromeControl> result) {
		if (control instanceof ReactFormFieldChromeControl field) {
			if (field.isVisible()) {
				result.put(field.scriptingName(), field);
			}
			return;
		}
		for (ReactControl child : control.displayedChildren()) {
			collectFields(child, result);
		}
	}

	private static AbstractFieldModel fieldModel(ReactFormFieldChromeControl field) {
		assertNotNull("Field exists.", field);
		return (AbstractFieldModel) ((ReactFormFieldControl) field.getField()).getFieldModel();
	}

	/**
	 * Enters the given value into the input of the given field, as the user does.
	 */
	private static void setValue(ReactFormFieldChromeControl field, Object value) {
		fieldModel(field).setValue(value);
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
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestAttributeView.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(FORM, TypedConfiguration.getConfigurationDescriptor(FormElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		FormElement.Config config = (FormElement.Config) reader.read();
		context.checkErrors();
		FormElement result = (FormElement) context.getInstance(config);
		context.checkErrors();
		return result;
	}

	private static String attributeViewType(String name) {
		return ATTRIBUTE_VIEW_MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + name;
	}

	/**
	 * The test suite, starting the services building the fields and locking the edited objects.
	 */
	public static Test suite() {
		return suiteWith(TestAttributeView.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, LockService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}

}
