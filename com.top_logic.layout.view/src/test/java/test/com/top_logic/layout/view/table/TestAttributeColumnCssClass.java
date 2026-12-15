/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.table;

import static com.top_logic.layout.view.form.CssClassFixture.*;

import java.util.Collections;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.view.form.IdentifiedObject;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.form.CssClassFixture;
import com.top_logic.layout.view.table.AttributeColumn;
import com.top_logic.layout.view.table.ColumnDeclaration;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnResolution;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.model.annotate.ui.TLCssClass;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnAlignment;
import com.top_logic.util.model.ModelService;

/**
 * Tests that the cells of a column over an attribute carry the CSS class the model annotates to
 * that attribute ({@link TLCssClass}), next to the class the column computes itself.
 */
@SuppressWarnings("javadoc")
public class TestAttributeColumnCssClass extends BasicTestCase {

	private static final String TABLE = "table";

	/** The class the cell class of {@link #declared(String)} computes for an even amount. */
	private static final String EVEN = "even";

	private CssClassFixture _fixture;

	private ViewContext _context;

	private IdentifiedObject _small;

	private IdentifiedObject _large;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_fixture = new CssClassFixture();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		// An even amount at the limit, an odd one above it.
		_small = _fixture.newOrder(LIMIT);
		_large = _fixture.newOrder(LIMIT + 1);
	}

	@Override
	protected void tearDown() throws Exception {
		_fixture = null;
		_context = null;
		_small = null;
		_large = null;
		super.tearDown();
	}

	/** A static class is on every cell of the column. */
	public void testStaticClass() {
		Column<Object, ?> column = derived(FIXED);

		assertEquals(MARKED, column.cssClass(_small));
		assertEquals(MARKED, column.cssClass(_large));
	}

	/** A computed class is computed for the row and the value of the cell. */
	public void testComputedClass() {
		Column<Object, ?> column = derived(DYNAMIC);

		assertEquals(HIGH, column.cssClass(_large));
		assertSame(_large, Threshold.lastModel);
		assertSame(_fixture.part(DYNAMIC), Threshold.lastAttribute);
		assertNull(column.cssClass(_small));

		_small.tUpdateByName(DYNAMIC, LIMIT + 5);
		assertEquals("The class follows the value of the row.", HIGH, column.cssClass(_small));
	}

	/** The static and the computed class are on the cell next to each other. */
	public void testStaticAndComputedClass() {
		Column<Object, ?> column = derived(BOTH);

		assertEquals(MARKED + " " + HIGH, column.cssClass(_large));
		assertEquals(MARKED, column.cssClass(_small));
	}

	/** The cell class of the column comes on top of the classes of the attribute. */
	public void testCellClassOfColumn() throws Exception {
		Column<Object, ?> column = declared(BOTH);

		assertEquals("The static, the computed and the column's class.", MARKED + " " + HIGH + " " + EVEN,
			column.cssClass(_fixture.newOrder(LIMIT + 2)));
		assertEquals(MARKED + " " + HIGH, column.cssClass(_large));
		assertEquals(MARKED + " " + EVEN, column.cssClass(_small));

		Column<Object, ?> plain = declared(PLAIN);
		assertEquals("A column over an attribute without a class keeps its own.", EVEN, plain.cssClass(_small));
		assertNull(plain.cssClass(_large));
	}

	/** An annotation of the value type applies to the column of an attribute without its own. */
	public void testAnnotationOfValueType() {
		assertEquals(RATED, derived(TYPED).cssClass(_small));
	}

	/**
	 * A column over an attribute without an annotation, or with one stating no class, is as it is
	 * without the annotation: it computes no class at all.
	 */
	public void testNoClass() {
		assertNull(setup(PLAIN).cellClass());
		assertNull(derived(PLAIN).cssClass(_large));

		assertNull(setup(EMPTY).cellClass());
		assertNull(derived(EMPTY).cssClass(_large));
	}

	/**
	 * Replacing the default classes changes neither the classes of the cells nor the side the
	 * column puts its numbers on.
	 */
	public void testOverride() {
		ColumnSetup overriding = setup(OVERRIDING);
		ColumnSetup both = setup(BOTH);

		assertEquals(ColumnAlignment.END, both.alignment());
		assertEquals(ColumnAlignment.END, overriding.alignment());
		assertEquals(ColumnAlignment.END, overriding.buildColumn().alignment());
		assertEquals(both.buildColumn().cssClass(), overriding.buildColumn().cssClass());

		Column<Object, ?> column = overriding.buildColumn();
		assertEquals(MARKED + " " + HIGH, column.cssClass(_large));
		assertEquals(MARKED, column.cssClass(_small));
	}

	/** The column an attribute of the order type gets when no declaration covers it. */
	private Column<Object, ?> derived(String attribute) {
		return setup(attribute).buildColumn();
	}

	private ColumnSetup setup(String attribute) {
		return single(AttributeColumn.derived(_fixture.part(attribute)).resolve(scope()));
	}

	/**
	 * The column declared for the given attribute with a cell class computing {@link #EVEN} for an
	 * even amount.
	 */
	private Column<Object, ?> declared(String attribute) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestAttributeColumnCssClass.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(TABLE,
			TypedConfiguration.getConfigurationDescriptor(TableElement.Config.class)));
		reader.setSource(CharacterContents.newContent("<table rows='[]'><columns>"
			+ "<column attribute='" + attribute + "' cell-class=\"$value % 2 == 0 ? '" + EVEN + "' : null\"/>"
			+ "</columns></table>"));
		TableElement.Config table = (TableElement.Config) reader.read();
		ColumnDeclaration declaration = context.getInstance(table.getColumns().getColumns().get(0));
		context.checkErrors();
		return single(declaration.resolve(scope())).buildColumn();
	}

	private ColumnResolution scope() {
		return new ColumnResolution(_fixture.orderType(), _context);
	}

	private static ColumnSetup single(List<ColumnSetup> setups) {
		assertEquals(1, setups.size());
		return setups.get(0);
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The cell class of a column is compiled and evaluated against the application model
	 *           and the knowledge base; the columns are built by the {@link ColumnProviderService}.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestAttributeColumnCssClass.class,
			ServiceTestSetup.createStarterFactoryForModules(TypeIndex.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE, ColumnProviderService.Module.INSTANCE));
	}

}
