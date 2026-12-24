/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.form.model.SelectFieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactNumberInputControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.AttributeModeTracker;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.Row;
import com.top_logic.table.TableView;

/**
 * Tests that what a {@link FormControl} computes from an attribute follows the changes of this
 * attribute, whether the computation reads the attribute itself or the one it overrides, and
 * whichever of them a value is written through.
 *
 * <p>
 * In the test model (<code>TestViewOverrideDependencies.model.xml</code>), {@link #SUB} overrides
 * the {@link #KIND} of the class {@link #BASE}. The options of {@link #CHOICE_BY_BASE}, the mode of
 * {@link #DETAIL}, the unit of the {@link #AMOUNT} and the derived {@link #SUMMARY} read the
 * overridden attribute, the options of {@link #CHOICE_BY_SUB} the overriding one.
 * </p>
 *
 * <p>
 * The same attribute may also be read from other objects of the form, whose changes are no changes
 * of the own field: a {@link #GROUP} derives its {@link #REMARK} from the one of its
 * {@link #PARTS}. A {@link #TASK} has parts of its own type. Its {@link #TOTAL} is the sum of their
 * totals, the options and the mode of its {@link #PHASE} are computed from their phases and its own.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestOverrideDependencies extends AbstractModelAccessTest {

	private static final String BASE = "TestViewOverrideDependencies:Base";

	/** The type of the edited object. */
	private static final String SUB = "TestViewOverrideDependencies:Sub";

	/** The type overriding the {@link #REMARK} with the one of the first of its {@link #PARTS}. */
	private static final String GROUP = "TestViewOverrideDependencies:Group";

	/** The type whose {@link #PARTS} are of the same type. */
	private static final String TASK = "TestViewOverrideDependencies:Task";

	/**
	 * The attribute offering its own value and the ones of the {@link #PARTS}, read-only while one of
	 * them is {@link #CLOSED}.
	 */
	private static final String PHASE = "phase";

	/** The number entered for a {@link #TASK} without parts. */
	private static final String EFFORT = "effort";

	/** The {@link #EFFORT} of a {@link #TASK} without parts, the sum of the totals of its parts otherwise. */
	private static final String TOTAL = "total";

	/** The attribute of {@link #BASE} that {@link #SUB} overrides. */
	private static final String KIND = "kind";

	/** An attribute only a {@link #GROUP} computes something from. */
	private static final String REMARK = "remark";

	/** The composition of {@link #BASE} holding the children of a tree row. */
	private static final String PARTS = "parts";

	/** The attribute whose only option is the {@link #KIND}, read as attribute of {@link #BASE}. */
	private static final String CHOICE_BY_BASE = "choiceByBase";

	/** The attribute whose only option is the {@link #KIND}, read as attribute of {@link #SUB}. */
	private static final String CHOICE_BY_SUB = "choiceBySub";

	/** The attribute that is read-only while the {@link #KIND} is {@link #CLOSED}. */
	private static final String DETAIL = "detail";

	/** The number whose unit is the {@link #KIND}. */
	private static final String AMOUNT = "amount";

	/** The attribute derived from the {@link #KIND}. */
	private static final String SUMMARY = "summary";

	private static final String OPEN = "open";

	private static final String CLOSED = "closed";

	private static final String TREE_TABLE = "tree-table";

	/** Name of the input channel holding the object a tree is built from. */
	private static final String ROOT = "root";

	private ReactContext _reactContext;

	private TLObject _part;

	private TLObject _nestedPart;

	private TLObject _object;

	private FormControl _form;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_reactContext = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_nestedPart = newSub();
			_part = newSub(_nestedPart);
			_object = newSub(_part);
			tx.commit();
		}
		_form = newForm();
	}

	private FormControl newForm() {
		FormControl result = new FormControl(_reactContext, _object, "no model", NoTokenHandling.INSTANCE);
		result.setModelScope(new RecordingScope());
		return result;
	}

	@Override
	protected void tearDown() throws Exception {
		_form = null;
		_object = null;
		_part = null;
		_nestedPart = null;
		_reactContext = null;
		super.tearDown();
	}

	/**
	 * The tests are about the computations, not about the access rights.
	 */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	/**
	 * The options reading the overridden attribute follow the field of the overriding one.
	 */
	public void testOptionsReadingOverriddenAttribute() {
		assertOptionsFollowField(CHOICE_BY_BASE);
	}

	/**
	 * The options reading the overriding attribute follow its field.
	 */
	public void testOptionsReadingOverridingAttribute() {
		assertOptionsFollowField(CHOICE_BY_SUB);
	}

	private void assertOptionsFollowField(String choice) {
		AttributeFieldControl kind = field(KIND);
		AttributeFieldControl select = field(choice);
		edit();
		assertEquals(List.of(OPEN), options(select));

		model(kind).setValue(CLOSED);

		assertEquals(List.of(CLOSED), options(select));
	}

	/**
	 * The mode computed from the overridden attribute follows the field of the overriding one.
	 */
	public void testDynamicModeFollowsOverridingAttribute() {
		AttributeFieldControl kind = field(KIND);
		AttributeFieldControl detail = field(DETAIL);
		edit();
		assertTrue(model(detail).isEditable());

		model(kind).setValue(CLOSED);
		assertFalse(model(detail).isEditable());

		model(kind).setValue(OPEN);
		assertTrue(model(detail).isEditable());
	}

	/**
	 * The field of an attribute derived from the overridden attribute follows the field of the
	 * overriding one.
	 */
	public void testDerivedFieldFollowsOverridingAttribute() {
		AttributeFieldControl kind = field(KIND);
		AttributeFieldControl summary = field(SUMMARY);
		edit();
		List<Object> announced = recordValues(summary);

		model(kind).setValue(CLOSED);

		assertEquals(List.of(CLOSED), announced);
		assertFalse("A derived field holds no change to save.", summary.isDirty());
	}

	/**
	 * The unit computed from the overridden attribute follows the field of the overriding one.
	 */
	public void testUnitFollowsOverridingAttribute() {
		AttributeFieldControl kind = field(KIND);
		ReactNumberInputControl amount = (ReactNumberInputControl) field(AMOUNT).getInnerControl();
		edit();
		assertEquals(OPEN, amount.getUnit());

		model(kind).setValue(CLOSED);

		assertEquals(CLOSED, amount.getUnit());
	}

	/**
	 * The field of a derived attribute follows the attribute it overrides on another object: the
	 * change of a part edited in a table is no change of the field of the group.
	 */
	public void testDerivedFieldFollowsOverriddenAttributeOfOtherObject() throws Exception {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_part = newSub();
			_part.tUpdateByName(REMARK, "before");
			_object = newObject(GROUP, _part);
			tx.commit();
		}
		_form = newForm();
		AttributeFieldControl remark = field(REMARK);
		RowSetTableControl table = treeTable(BASE);
		edit();
		assertEquals("before", model(remark).getValue());
		List<Object> announced = recordValues(remark);

		table.session().findRow(_part).tUpdateByName(REMARK, "after");

		assertEquals(List.of("after"), announced);
	}

	/**
	 * The derived field of a parent follows the same attribute of a child of the same type, which is
	 * edited in a table.
	 */
	public void testDerivedFieldFollowsSameAttributeOfChild() throws Exception {
		AttributeFieldControl total = taskField(TOTAL);
		RowSetTableControl table = treeTable(BASE);
		edit();
		assertEquals(1.0, model(total).getValue());
		List<Object> announced = recordValues(total);

		table.session().findRow(_part).tUpdateByName(EFFORT, 5L);

		assertEquals(List.of(5.0), announced);
	}

	/**
	 * The options of the field of a parent follow the same attribute of a child of the same type,
	 * which is edited in a table.
	 */
	public void testOptionsFollowSameAttributeOfChild() throws Exception {
		AttributeFieldControl phase = taskField(PHASE);
		RowSetTableControl table = treeTable(BASE);
		edit();
		assertEquals(List.of("a", "b"), options(phase));

		table.session().findRow(_part).tUpdateByName(PHASE, "c");

		assertEquals(List.of("c", "b"), options(phase));
	}

	/**
	 * The options of the field of a parent leave out a child deleted elsewhere. The field of a deleted
	 * object keeps its options, as it keeps its value.
	 */
	public void testOptionsWithDeletedObject() throws Exception {
		AttributeFieldControl phase = taskField(PHASE);
		RowSetTableControl table = treeTable(BASE);
		edit();
		TLObject row = table.session().findRow(_part);
		TLStructuredTypePart part = row.tType().getPartOrFail(PHASE);
		assertEquals(List.of("a", "b"), options(phase));

		delete(_part);
		_form.notifyFieldChanged(row, part);
		assertEquals(List.of("b"), options(phase));
		assertTrue(model(phase).isEditable());

		delete(_object);
		_form.notifyFieldChanged(row, part);
		assertEquals(List.of("b"), options(phase));
		assertEquals("b", model(phase).getValue());
	}

	/**
	 * The mode of the attribute of a parent is outdated by a change of the same attribute of a child
	 * of the same type, but not by its own change.
	 */
	public void testModeTrackerNoticesSameAttributeOfChild() throws Exception {
		taskField(PHASE);
		RowSetTableControl table = treeTable(BASE);
		edit();
		AtomicInteger notified = new AtomicInteger();
		AttributeModeTracker tracker = new AttributeModeTracker(_form, notified::incrementAndGet);
		TLObject overlay = _form.getOverlay();
		tracker.attach(overlay.tType().getPartOrFail(PHASE));
		assertTrue(tracker.computeMode(overlay, true, false).editable());

		overlay.tUpdateByName(PHASE, "d");
		assertEquals(0, notified.get());

		table.session().findRow(_part).tUpdateByName(PHASE, "c");
		assertEquals(1, notified.get());
		tracker.detach();
	}

	/**
	 * The mode of the field of a parent follows the same attribute of a child of the same type,
	 * which is edited in a table.
	 */
	public void testModeFollowsSameAttributeOfChild() throws Exception {
		AttributeFieldControl phase = taskField(PHASE);
		RowSetTableControl table = treeTable(BASE);
		edit();
		assertTrue(model(phase).isEditable());

		TLObject row = table.session().findRow(_part);
		row.tUpdateByName(PHASE, CLOSED);
		assertFalse(model(phase).isEditable());

		row.tUpdateByName(PHASE, "a");
		assertTrue(model(phase).isEditable());
	}

	/**
	 * A value entered in a field computes neither its options nor its mode again, although both read
	 * it: the field would be locked while the user types. The same holds for a value code writes.
	 */
	public void testOwnChangeKeepsOptionsAndMode() throws Exception {
		AttributeFieldControl phase = taskField(PHASE);
		edit();
		List<List<?>> computed = recordOptions(phase);

		model(phase).setValue(CLOSED);
		assertEquals(List.of(), computed);
		assertTrue(model(phase).isEditable());

		_form.getOverlay().tUpdateByName(PHASE, "d");
		_form.getOverlay().tUpdateByName(PHASE, CLOSED);
		assertEquals(CLOSED, model(phase).getValue());
		assertEquals(List.of(), computed);
		assertTrue(model(phase).isEditable());
	}

	/**
	 * The given field of a form editing a {@link #TASK} with a single part of the same type.
	 */
	private AttributeFieldControl taskField(String attribute) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_part = newObject(TASK);
			_part.tUpdateByName(PHASE, "a");
			_part.tUpdateByName(EFFORT, 1L);
			_object = newObject(TASK, _part);
			_object.tUpdateByName(PHASE, "b");
			tx.commit();
		}
		_form = newForm();
		return field(attribute);
	}

	/**
	 * A value code writes through the overridden attribute is announced for this attribute if no
	 * field displays it. What was computed from the overriding attribute follows.
	 */
	public void testWriteThroughOverriddenAttributeWithoutField() {
		AttributeFieldControl byBase = field(CHOICE_BY_BASE);
		AttributeFieldControl bySub = field(CHOICE_BY_SUB);
		AttributeFieldControl summary = field(SUMMARY);
		edit();
		List<Object> announced = recordValues(summary);

		_form.getOverlay().tUpdate(kindOf(BASE), CLOSED);

		assertEquals(List.of(CLOSED), options(byBase));
		assertEquals(List.of(CLOSED), options(bySub));
		assertEquals(List.of(CLOSED), announced);
	}

	/**
	 * A value code writes through the overridden attribute is a change of the field displaying the
	 * overriding one: the field shows it, and the dependent fields are computed again once.
	 */
	public void testWriteThroughOverriddenAttributeIsChangeOfField() {
		AttributeFieldControl kind = field(KIND);
		AttributeFieldControl byBase = field(CHOICE_BY_BASE);
		AttributeFieldControl summary = field(SUMMARY);
		edit();
		List<List<?>> computed = recordOptions(byBase);
		List<Object> announced = recordValues(summary);

		_form.getOverlay().tUpdate(kindOf(BASE), CLOSED);

		assertEquals(CLOSED, model(kind).getValue());
		assertTrue(kind.isDirty());
		assertEquals("Computed once.", List.of(List.of(CLOSED)), computed);
		assertEquals(List.of(CLOSED), announced);
	}

	/**
	 * The change of an attribute the options do not read computes no options.
	 */
	public void testUnrelatedAttributeComputesNoOptions() {
		AttributeFieldControl remark = field(REMARK);
		AttributeFieldControl byBase = field(CHOICE_BY_BASE);
		AttributeFieldControl bySub = field(CHOICE_BY_SUB);
		edit();
		List<List<?>> computedByBase = recordOptions(byBase);
		List<List<?>> computedBySub = recordOptions(bySub);

		model(remark).setValue("changed");

		assertEquals(List.of(), computedByBase);
		assertEquals(List.of(), computedBySub);
	}

	/**
	 * While a tree table is edited, the child lists reading the overridden attribute follow a
	 * change of the overriding one, both in the field of the form and in a row.
	 */
	public void testTreeRowsFollowOverridingAttribute() throws Exception {
		assertTreeRowsFollow(BASE, SUB);
	}

	/**
	 * While a tree table is edited, the child lists reading the overriding attribute follow a value
	 * written through the overridden one.
	 */
	public void testTreeRowsFollowWriteThroughOverriddenAttribute() throws Exception {
		assertTreeRowsFollow(SUB, BASE);
	}

	/**
	 * Tests a tree showing the parts of an object only while its {@link #KIND} is {@link #OPEN}.
	 *
	 * @param readType
	 *        The type whose {@link #KIND} the children function reads.
	 * @param writtenType
	 *        The type whose {@link #KIND} the values are written through.
	 */
	private void assertTreeRowsFollow(String readType, String writtenType) throws Exception {
		RowSetTableControl table = treeTable(readType);
		edit();
		assertEquals(List.of(_part, _nestedPart), rowKeys(table));

		TLObject row = table.session().findRow(_part);
		row.tUpdate(kindOf(writtenType), CLOSED);
		assertEquals("The children of the row follow.", List.of(_part), rowKeys(table));

		_form.getOverlay().tUpdate(kindOf(writtenType), CLOSED);
		assertEquals("The top-level rows follow.", List.of(), rowKeys(table));

		_form.getOverlay().tUpdate(kindOf(writtenType), OPEN);
		assertEquals(List.of(_part), rowKeys(table));
	}

	private RowSetTableControl treeTable(String readType) throws ConfigurationException {
		DefaultViewContext context = new DefaultViewContext(_reactContext);
		DefaultViewChannel root = new DefaultViewChannel(ROOT);
		root.set(_object);
		context.registerChannel(ROOT, root);
		context.setFormModel(_form);

		String xml = "<" + TREE_TABLE + " initial-expansion-depth='5' inputs='" + ROOT + "' root='$" + ROOT + "'"
			+ " row-edit='ALL' types='" + SUB + "'>"
			+ "<children>if($node.get(`" + readType + "#" + KIND + "`) == '" + OPEN + "', $node.get(`" + BASE + "#"
			+ PARTS + "`), [])</children>"
			+ "<columns><column attribute='" + REMARK + "'/></columns>"
			+ "</" + TREE_TABLE + ">";
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestOverrideDependencies.class);
		ConfigurationReader reader = new ConfigurationReader(instantiation, Collections.singletonMap(TREE_TABLE,
			TypedConfiguration.getConfigurationDescriptor(TreeTableElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		TreeTableElement element =
			(TreeTableElement) instantiation.getInstance((PolymorphicConfiguration<?>) reader.read());
		instantiation.checkErrors();
		return (RowSetTableControl) element.createControl(context);
	}

	private static List<Object> rowKeys(RowSetTableControl table) {
		TableView<TLObject> view = table.getTableControl().getView();
		List<Object> result = new ArrayList<>();
		for (Row<TLObject> row : view.rows(0, view.rowCount())) {
			result.add(row.key());
		}
		return result;
	}

	private void edit() {
		_form.attach();
		assertTrue(_form.enterEditMode());
	}

	private TLObject newSub(TLObject... parts) {
		return newObject(SUB, parts);
	}

	private TLObject newObject(String typeName, TLObject... parts) {
		TLClass type = (TLClass) TLModelUtil.findType(model(), typeName);
		TLObject result = DynamicModelService.getFactoryFor(type.getModule().getName()).createObject(type);
		result.tUpdateByName(KIND, OPEN);
		result.tUpdateByName(PARTS, List.of(parts));
		return result;
	}

	/** The {@link #KIND} as attribute of the given type. */
	private TLStructuredTypePart kindOf(String type) {
		return ((TLClass) TLModelUtil.findType(model(), type)).getPartOrFail(KIND);
	}

	private AttributeFieldControl field(String attribute) {
		AttributeFieldControl result =
			new AttributeFieldControl(_reactContext, _form, _form, attribute, null, false, null);
		result.createChromeControl();
		return result;
	}

	private static AbstractFieldModel model(AttributeFieldControl field) {
		return (AbstractFieldModel) ((ReactFormFieldControl) field.getInnerControl()).getFieldModel();
	}

	private static List<?> options(AttributeFieldControl field) {
		return ((SelectFieldModel) model(field)).getOptions();
	}

	/**
	 * The values the given field announces from now on. Its {@link AbstractFieldModel#getValue()
	 * value} is read anew each time, so it does not tell whether the display follows.
	 */
	private static List<Object> recordValues(AttributeFieldControl field) {
		List<Object> result = new ArrayList<>();
		model(field).addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				result.add(newValue);
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// Not recorded.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// Not recorded.
			}
		});
		return result;
	}

	/**
	 * The options computed for the given field from now on.
	 */
	private static List<List<?>> recordOptions(AttributeFieldControl field) {
		List<List<?>> result = new ArrayList<>();
		((SelectFieldModel) model(field)).addOptionsListener((source, options) -> result.add(options));
		return result;
	}

	/**
	 * The test suite, starting the services building the fields and the table and compiling the
	 * scripts of the model.
	 */
	public static Test suite() {
		return suiteWith(TestOverrideDependencies.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
