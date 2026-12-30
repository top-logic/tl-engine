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
import com.top_logic.basic.config.misc.TypedConfigUtil;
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
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewFunctions;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.FieldElement;
import com.top_logic.layout.view.element.FieldsElement;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.layout.view.element.TypeFieldsControl;
import com.top_logic.layout.view.element.TypeFieldsElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.TLFormView;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests the fields generated for the type of an object: {@link ViewFunctions#fields(TLClass, TLClass)} and
 * the element {@link TypeFieldsElement <code>&lt;type-fields/&gt;</code>} with the annotation
 * {@link TLFormView <code>&lt;form-view&gt;</code>}.
 *
 * <p>
 * The test model {@value #TYPE_FIELDS_MODULE}:
 * </p>
 * <ul>
 * <li><code>Base</code> with the attributes <code>name</code>, <code>internalNote</code> (hidden
 * by its display annotation) and <code>remark</code>, and its subtype <code>Sub</code> with the attribute
 * <code>extra</code>; neither is annotated.</li>
 * <li><code>Documented</code> with the attribute <code>name</code>, naming the view
 * <code>test/type-fields/documented.view.xml</code> (a field for <code>name</code>) as its form;
 * its subtype <code>DocumentedSub</code> with the attribute <code>extra</code>, not annotated; and
 * its subtype <code>Specific</code> with the attribute <code>code</code>, naming the view
 * <code>test/type-fields/specific.view.xml</code> (a field for <code>code</code>).</li>
 * <li><code>Undocumented</code>, naming a view file that does not exist.</li>
 * <li><code>Tracked</code> with the attribute <code>name</code>, naming the view
 * <code>test/type-fields/self.view.xml</code> (a field for <code>name</code>) as its form, which
 * gets the object of the form in its channel <code>self</code>.</li>
 * </ul>
 */
public class TestTypeFields extends AbstractModelAccessTest {

	private static final String TYPE_FIELDS_MODULE = "TestViewTypeFields";

	private static final String BASE = "Base";

	private static final String SUB = "Sub";

	private static final String DOCUMENTED_SUB = "DocumentedSub";

	private static final String SPECIFIC = "Specific";

	private static final String UNDOCUMENTED = "Undocumented";

	private static final String EXTRA = "extra";

	private static final String TRACKED = "Tracked";

	/** The channel the form view of {@link #TRACKED} binds to the object of the form. */
	private static final String SELF = "self";

	private static final String REMARK = "remark";

	private static final String FORM = "form";

	private static final String INPUT = "item";

	private static final String TYPE_FIELDS_FORM =
		"<form input='" + INPUT + "'><" + TypeFieldsElement.Config.TAG_NAME + "/></form>";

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
	 * The tests are about the fields shown, not about the access rights.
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
	 * {@link ViewFunctions#fields(TLClass, TLClass)} writes a field for each attribute of the type, the
	 * inherited ones first, each type's attributes in declaration order, and none for an attribute
	 * the model hides.
	 */
	public void testViewFieldsIncludesInheritedAttributes() {
		ViewElement.Config view = ViewFunctions.fields(typeFieldsType(SUB), null);

		assertEquals("The inherited attributes first in declaration order, then the own ones, the hidden one left out.",
			List.of(NAME, REMARK, EXTRA), fieldAttributes(view));
	}

	/**
	 * {@link ViewFunctions#fields(TLClass, TLClass)} with a generalization to leave out writes no
	 * field for the attributes that generalization declares.
	 */
	public void testViewFieldsWithoutGeneralization() {
		ViewElement.Config view = ViewFunctions.fields(typeFieldsType(SUB), typeFieldsType(BASE));

		assertEquals("Only the attribute the type declares itself.", List.of(EXTRA), fieldAttributes(view));
	}

	private static List<String> fieldAttributes(ViewElement.Config view) {
		FieldsElement.Config grid = (FieldsElement.Config) view.getContent();
		return grid.getChildren().stream()
			.map(FieldElement.Config.class::cast)
			.map(FieldElement.Config::getAttribute)
			.toList();
	}

	/**
	 * For an object of a type without <code>&lt;form-view&gt;</code>, a field is shown for each
	 * attribute, the inherited ones included, but none for a hidden attribute.
	 */
	public void testAllAttributesWithoutFormView() throws Exception {
		_input.set(newObject(qualifiedTypeFields(SUB), "sub"));
		TypeFieldsControl typeFields = typeFields(display());

		assertEquals(List.of(NAME, REMARK, EXTRA), List.copyOf(fields(typeFields).keySet()));
	}

	/**
	 * For an object of a type without <code>&lt;form-view&gt;</code> of its own, the view its
	 * annotated generalization names is embedded.
	 */
	public void testFormViewOfGeneralization() throws Exception {
		_input.set(newObject(qualifiedTypeFields(DOCUMENTED_SUB), "documentedSub"));
		TypeFieldsControl typeFields = typeFields(display());

		assertEquals("The view of the generalization shows the name only.", List.of(NAME),
			List.copyOf(fields(typeFields).keySet()));
	}

	/**
	 * The <code>&lt;form-view&gt;</code> of the type itself wins over the one of its
	 * generalization.
	 */
	public void testOwnFormViewWins() throws Exception {
		_input.set(newObject(qualifiedTypeFields(SPECIFIC), "specific"));
		TypeFieldsControl typeFields = typeFields(display());

		assertEquals("The own view shows the code only.", List.of("code"),
			List.copyOf(fields(typeFields).keySet()));
	}

	/**
	 * Another object of the same type keeps the content, whose fields show the new object; an
	 * object of another type rebuilds the content with the fields of that type; without an object,
	 * nothing is shown.
	 */
	public void testRebuildOnTypeChangeOnly() throws Exception {
		TLObject first = newObject(qualifiedTypeFields(SUB), "first");
		TLObject second = newObject(qualifiedTypeFields(SUB), "second");
		TLObject documented = newObject(qualifiedTypeFields(DOCUMENTED_SUB), "documented");
		_input.set(first);
		TypeFieldsControl typeFields = typeFields(display());
		ReactControl content = content(typeFields);
		assertEquals("first", value(fields(typeFields).get(NAME)));

		_input.set(second);
		assertSame("An object of the same type keeps the content.", content, content(typeFields));
		assertEquals("The fields show the new object.", "second", value(fields(typeFields).get(NAME)));

		_input.set(documented);
		assertNotSame("An object of another type rebuilds the content.", content, content(typeFields));
		assertEquals(List.of(NAME), List.copyOf(fields(typeFields).keySet()));
		assertEquals("documented", value(fields(typeFields).get(NAME)));

		_input.set(null);
		assertTrue("Without an object, nothing is shown.", typeFields.isHidden());
		assertTrue(fields(typeFields).isEmpty());

		_input.set(first);
		assertFalse(typeFields.isHidden());
		assertEquals(List.of(NAME, REMARK, EXTRA), List.copyOf(fields(typeFields).keySet()));
	}

	/**
	 * While the page of the form is covered, an object of another type builds nothing: the fields of the
	 * former type are given up, and those needed are built when the page is displayed again.
	 */
	public void testTypeChangeWhileCovered() throws Exception {
		TLObject first = newObject(qualifiedTypeFields(SUB), "first");
		TLObject second = newObject(qualifiedTypeFields(SUB), "second");
		TLObject documented = newObject(qualifiedTypeFields(DOCUMENTED_SUB), "documented");
		_input.set(first);
		FormControl form = display();
		TypeFieldsControl typeFields = typeFields(form);
		ReactControl content = content(typeFields);

		form.detach();
		_input.set(second);
		assertSame("An object of the same type keeps the content.", content, content(typeFields));
		_input.set(documented);
		assertTrue(content.isDisposed());
		assertEquals("Nothing is built while the page is covered.", List.of(), typeFields.visibleChildren());

		form.attach();
		assertEquals(List.of(NAME), List.copyOf(fields(typeFields).keySet()));
		assertEquals("documented", value(fields(typeFields).get(NAME)));
	}

	/**
	 * The fields of an embedded <code>&lt;form-view&gt;</code> edit the object of the form: a value
	 * entered there is stored by the form's save command.
	 */
	public void testFormViewFieldsEditFormObject() throws Exception {
		TLObject object = newObject(qualifiedTypeFields(DOCUMENTED_SUB), "before");
		_input.set(object);
		FormControl form = display();
		TypeFieldsControl typeFields = typeFields(form);

		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		assertTrue(form.isEditMode());
		setValue(fields(typeFields).get(NAME), "after");
		assertEquals("Not stored before the save.", "before", object.tValueByName(NAME));

		form.executeCommand(FormControl.CMD_SAVE, Map.of());

		assertFalse(form.isEditMode());
		assertEquals("after", object.tValueByName(NAME));
	}

	/**
	 * The fields generated for a type without <code>&lt;form-view&gt;</code> edit the object of the
	 * form, an inherited attribute as well as an own one.
	 */
	public void testGeneratedFieldsEditFormObject() throws Exception {
		TLObject object = newObject(qualifiedTypeFields(SUB), "before");
		_input.set(object);
		FormControl form = display();
		TypeFieldsControl typeFields = typeFields(form);

		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		Map<String, ReactFormFieldChromeControl> fields = fields(typeFields);
		setValue(fields.get(NAME), "after");
		setValue(fields.get(EXTRA), "more");
		assertSame("Entering edit mode keeps the content of the type.", fields.get(NAME),
			fields(typeFields).get(NAME));

		form.executeCommand(FormControl.CMD_SAVE, Map.of());

		assertEquals("after", object.tValueByName(NAME));
		assertEquals("more", object.tValueByName(EXTRA));
	}

	/**
	 * The self channel of a <code>&lt;form-view&gt;</code> holds the object of the form: the stored
	 * object also while the form is edited, and the other object when the form shows another one
	 * of the same type, whose content stays.
	 */
	public void testSelfChannel() throws Exception {
		TLObject first = newObject(qualifiedTypeFields(TRACKED), "first");
		TLObject second = newObject(qualifiedTypeFields(TRACKED), "second");
		_input.set(first);
		FormControl form = display();
		TypeFieldsControl typeFields = typeFields(form);

		ViewChannel self = TestAttributeView.embeddedChannel(typeFields, SELF);
		assertSame("The channel holds the object of the form.", first, self.get());
		assertFalse("The view cannot write the object of the form.", self.isWritable());

		form.executeCommand(FormControl.CMD_EDIT, Map.of());
		assertSame("The stored object, not the buffer of the edit.", first, self.get());
		form.executeCommand(FormControl.CMD_CANCEL, Map.of());

		_input.set(second);
		assertSame("The content of the same type stays.", self, TestAttributeView.embeddedChannel(typeFields, SELF));
		assertSame("The channel follows the object of the form.", second, self.get());
	}

	/**
	 * A <code>&lt;form-view&gt;</code> naming a view file that does not exist is shown as the
	 * placeholder of a view that cannot be loaded, as for <code>&lt;view-ref&gt;</code>.
	 */
	public void testMissingFormView() throws Exception {
		_input.set(newObject(qualifiedTypeFields(UNDOCUMENTED), "undocumented"));
		TypeFieldsControl typeFields = typeFields(display());

		assertNotNull("A missing view renders the error placeholder.",
			find(content(typeFields), ReactAlertControl.class));
		assertTrue(fields(typeFields).isEmpty());
	}

	/**
	 * Outside a <code>&lt;form&gt;</code>, the element cannot be built.
	 */
	public void testOutsideForm() {
		TypeFieldsElement element =
			(TypeFieldsElement) TypedConfigUtil.createInstance(
				TypedConfiguration.newConfigItem(TypeFieldsElement.Config.class));
		try {
			element.createControl(_context);
			fail("<type-fields/> outside a form must be refused.");
		} catch (IllegalStateException ex) {
			// expected
		}
	}

	private FormControl display() throws ConfigurationException {
		FormControl result = (FormControl) formElement(TYPE_FIELDS_FORM).createControl(_context);
		_controls.add(result);
		result.attach();
		return result;
	}

	private static TypeFieldsControl typeFields(FormControl form) {
		TypeFieldsControl result = find(form, TypeFieldsControl.class);
		assertNotNull("The form contains the type fields.", result);
		return result;
	}

	private static ReactControl content(TypeFieldsControl typeFields) {
		List<ReactControl> children = typeFields.displayedChildren();
		assertEquals(1, children.size());
		return children.get(0);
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
			result.put(field.scriptingName(), field);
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

	private static Object value(ReactFormFieldChromeControl field) {
		return fieldModel(field).getValue();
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

	private static FormElement formElement(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestTypeFields.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(FORM, TypedConfiguration.getConfigurationDescriptor(FormElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		FormElement.Config config = (FormElement.Config) reader.read();
		context.checkErrors();
		FormElement result = (FormElement) context.getInstance(config);
		context.checkErrors();
		return result;
	}

	private static String qualifiedTypeFields(String name) {
		return TYPE_FIELDS_MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + name;
	}

	private static TLClass typeFieldsType(String name) {
		return (TLClass) TLModelUtil.findType(model(), qualifiedTypeFields(name));
	}

	/**
	 * The test suite, starting the services building the fields and locking the edited objects.
	 */
	public static Test suite() {
		return suiteWith(TestTypeFields.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, LockService.Module.INSTANCE);
	}

}
