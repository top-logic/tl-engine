/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.element.config.annotation.TLOptions;
import com.top_logic.element.meta.kbbased.storage.mappings.DoubleMapping;
import com.top_logic.element.meta.kbbased.storage.mappings.JavaEnumMapping;
import com.top_logic.element.meta.kbbased.storage.mappings.LongMapping;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.react.control.select.OptionGroups;
import com.top_logic.layout.react.control.select.OptionOrder;
import com.top_logic.layout.react.control.select.ValueOrder;
import com.top_logic.layout.view.form.AttributeOptions;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.config.annotation.UnorderedEnum;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.providers.OptionsByExpression;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.CompatibilityService;
import com.top_logic.util.model.ModelService;

/**
 * Tests for {@link AttributeOptions} without instances: the order the options of an attribute are
 * offered in, decided by the source of the options, and the Java type of computed numbers.
 */
public class TestAttributeOptionsOrder extends TestCase {

	/** Name of the module the types under test live in. */
	private static final String MODULE = "test.order";

	/** The expression computing the options of the annotated attributes. */
	private static final String OPTIONS_FUNCTION = "x -> []";

	private TLModelImpl _model;

	private TLModule _module;

	private TLClass _row;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_model = new TLModelImpl();
		_module = TLModelUtil.addModule(_model, MODULE);
		_row = _model.addClass(_module, _module, "Row");
	}

	@Override
	protected void tearDown() throws Exception {
		_row = null;
		_module = null;
		_model = null;

		super.tearDown();
	}

	/**
	 * Runs the test in the system context: an options expression is compiled against the application
	 * model, which reads the knowledge base.
	 */
	@Override
	protected void runTest() throws Throwable {
		ThreadContext.<Void, Throwable, RuntimeException> inSystemContext(TestAttributeOptionsOrder.class,
			() -> {
				super.runTest();
				return null;
			});
	}

	/** The classifiers of an enumeration are offered in their own order. */
	public void testAnEnumerationKeepsTheOrderOfItsClassifiers() {
		TLEnumeration status = _model.addEnumeration(_module, _module, "Status");
		TLModelUtil.addClassifier(status, "open");
		TLModelUtil.addClassifier(status, "closed");

		assertNull(AttributeOptions.orderFor(_model.addClassProperty(_row, "status", status)));
		assertNull(AttributeOptions.orderFor(status));
	}

	/** The instances of a class have no order of their own and are sorted by their labels. */
	public void testAReferenceSortsItsOptionsByLabel() {
		assertNotNull(AttributeOptions.orderFor(_model.addClassProperty(_row, "other", _row)));
		assertNotNull(AttributeOptions.orderFor(_row));
	}

	/** A configured {@link OptionOrder} sorts by label or keeps the order as given. */
	public void testAConfiguredOrderStandsForItsComparator() {
		assertNotNull(AttributeOptions.comparator(OptionOrder.BY_LABEL));
		assertNull(AttributeOptions.comparator(OptionOrder.AS_GIVEN));
	}

	/** An options expression that is not asked to sort keeps the order it computes. */
	public void testAnOptionsExpressionKeepsItsOrderWhereAsked() throws Exception {
		TLStructuredTypePart part = _model.addClassProperty(_row, "computed", _row);
		part.setAnnotation(options(OPTIONS_FUNCTION, false));

		assertNull(AttributeOptions.orderFor(part));
	}

	/** An options expression sorts its options alphabetically by default. */
	public void testAnOptionsExpressionSortsByDefault() throws Exception {
		TLStructuredTypePart part = _model.addClassProperty(_row, "sorted", _row);
		part.setAnnotation(options(OPTIONS_FUNCTION, null));

		assertNotNull(AttributeOptions.orderFor(part));
	}

	/**
	 * The numbers an options expression computes are offered as the Java type the attribute stores, so
	 * that its value is recognized among them; another value is offered as it is.
	 */
	public void testComputedNumbersAreValuesOfTheAttribute() throws Exception {
		TLStructuredTypePart days = _model.addClassProperty(_row, "days",
			TLModelUtil.addDatatype(_module, _module, "Number", Kind.INT, LongMapping.INSTANCE));
		days.setAnnotation(options("x -> [7, 30 * 1.0, 'all']", false));
		assertEquals(List.of(Long.valueOf(7), Long.valueOf(30), "all"), options(days));

		TLStructuredTypePart share = _model.addClassProperty(_row, "share",
			TLModelUtil.addDatatype(_module, _module, "Share", Kind.FLOAT, DoubleMapping.INSTANCE));
		share.setAnnotation(options("x -> [1, 0.5]", false));
		assertEquals(List.of(Double.valueOf(1), Double.valueOf(0.5)), options(share));
	}

	private static List<?> options(TLStructuredTypePart part) {
		return AttributeOptions.optionsFor(null, part, null, dependency -> {
			// The expressions read no attribute.
		});
	}

	/**
	 * The classifiers chosen as values follow the position in their enumeration, also where the
	 * options are computed in an order of their own.
	 */
	public void testTheValuesOfAnEnumerationFollowItsOrder() throws Exception {
		TLEnumeration status = _model.addEnumeration(_module, _module, "Status");
		TLClassifier open = TLModelUtil.addClassifier(status, "open");
		TLClassifier closed = TLModelUtil.addClassifier(status, "closed");
		TLStructuredTypePart part = _model.addClassProperty(_row, "status", status);
		List<TLClassifier> expected = List.of(open, closed);

		assertEquals(expected, ValueOrder.sorted(List.of(closed, open), AttributeOptions.valueOrderFor(status)));
		assertEquals(expected, ValueOrder.sorted(List.of(closed, open), AttributeOptions.valueOrderFor(part)));

		part.setAnnotation(options(OPTIONS_FUNCTION, false));
		assertEquals(expected, ValueOrder.sorted(List.of(closed, open), AttributeOptions.valueOrderFor(part)));
	}

	/**
	 * The classifiers an expression computes are offered in the order of their enumeration, the order
	 * the values stand in, while an alphabetical order asked for explicitly applies to both.
	 */
	public void testClassifiersOfAnExpressionAreOfferedAsTheValuesAreDisplayed() throws Exception {
		TLEnumeration status = _model.addEnumeration(_module, _module, "Status");
		TLClassifier open = TLModelUtil.addClassifier(status, "open");
		TLClassifier closed = TLModelUtil.addClassifier(status, "closed");
		TLStructuredTypePart byDefault = _model.addClassProperty(_row, "byDefault", status);
		byDefault.setAnnotation(options(OPTIONS_FUNCTION, null));
		TLStructuredTypePart explicit = _model.addClassProperty(_row, "explicit", status);
		explicit.setAnnotation(options(OPTIONS_FUNCTION, true));

		assertOptionsAndValues(List.of(open, closed), byDefault);
		assertOptionsAndValues(List.of(closed, open), explicit);
	}

	/** The groups of options offered in the order of what they are, are sorted by their headings. */
	public void testGroupsOfClassifiersAreSortedByHeading() throws Exception {
		TLStructuredTypePart part =
			_model.addClassProperty(_row, "status", _model.addEnumeration(_module, _module, "Status"));
		part.setAnnotation(options(OPTIONS_FUNCTION, null));

		assertTrue(OptionGroups.sortsByLabel(AttributeOptions.orderFor(part)));
	}

	/** The classifiers of an enumeration without order are offered and displayed by label. */
	public void testAnUnorderedEnumerationIsOfferedAsItsValuesAreDisplayed() {
		TLEnumeration tag = _model.addEnumeration(_module, _module, "Tag");
		tag.setAnnotation(TypedConfiguration.newConfigItem(UnorderedEnum.class));
		TLClassifier zebra = TLModelUtil.addClassifier(tag, "zebra");
		TLClassifier ant = TLModelUtil.addClassifier(tag, "ant");

		assertOptionsAndValues(List.of(ant, zebra), _model.addClassProperty(_row, "tag", tag));
		assertEquals(List.of(ant, zebra), ValueOrder.sorted(List.of(zebra, ant), AttributeOptions.orderFor(tag)));
	}

	/** The constants of an enum datatype are offered and displayed in the order they are declared in. */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	public void testTheConstantsOfAnEnumDatatypeFollowTheirDeclaration() throws Exception {
		JavaEnumMapping.Config<?> mapping = TypedConfiguration.newConfigItem(JavaEnumMapping.Config.class);
		mapping.update(mapping.descriptor().getProperty("enum"), OptionOrder.class);
		TLStructuredTypePart part = _model.addClassProperty(_row, "orders", TLModelUtil.addDatatype(_module, _module,
			"Order", Kind.CUSTOM, new JavaEnumMapping(null, mapping)));

		List<OptionOrder> declared = List.of(OptionOrder.values());
		assertEquals(declared, options(part));
		assertNull(AttributeOptions.orderFor(part));
		assertEquals(declared, ValueOrder.sorted(reversed(declared), AttributeOptions.valueOrderFor(part)));
	}

	private static void assertOptionsAndValues(List<?> expected, TLStructuredTypePart part) {
		for (Comparator<?> order : List.of(AttributeOptions.orderFor(part), AttributeOptions.valueOrderFor(part))) {
			assertEquals(expected, ValueOrder.sorted(reversed(expected), order));
		}
	}

	private static List<Object> reversed(List<?> values) {
		List<Object> result = new ArrayList<>(values);
		Collections.reverse(result);
		return result;
	}

	/** An order the options expression is asked for also applies to the values. */
	public void testAStatedOrderOfTheOptionsAppliesToTheValues() throws Exception {
		TLStructuredTypePart part = _model.addClassProperty(_row, "sorted", _row);
		part.setAnnotation(options(OPTIONS_FUNCTION, true));

		assertTrue(AttributeOptions.valueOrderFor(part) instanceof LabelComparator);
	}

	/**
	 * An options annotation computing the options by the given function.
	 *
	 * @param function
	 *        The TL-Script function computing the options.
	 * @param alphabetical
	 *        Whether the expression is asked to sort its options alphabetically, or {@code null} to
	 *        leave that to its default.
	 */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	private static TLOptions options(String function, Boolean alphabetical) throws ConfigurationException {
		OptionsByExpression.Config<?> generator = TypedConfiguration.newConfigItem(OptionsByExpression.Config.class);
		generator.update(generator.descriptor().getProperty(OptionsByExpression.Config.FUNCTION),
			ExprFormat.INSTANCE.getValue(OptionsByExpression.Config.FUNCTION, function));
		if (alphabetical != null) {
			generator.update(generator.descriptor().getProperty(OptionsByExpression.Config.ALPHABETICAL_ORDER),
				alphabetical);
		}
		TLOptions result = TypedConfiguration.newConfigItem(TLOptions.class);
		result.setGenerator((PolymorphicConfiguration) generator);
		return result;
	}

	/**
	 * Test suite requiring the {@link TypeIndex} module, the services a model part consults while
	 * answering for an annotation, and the model an options expression is compiled against.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestAttributeOptionsOrder.class,
			ServiceTestSetup.createStarterFactoryForModules(
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE,
				CompatibilityService.Module.INSTANCE, AttributeSettings.Module.INSTANCE,
				ModelService.Module.INSTANCE));
	}

}
