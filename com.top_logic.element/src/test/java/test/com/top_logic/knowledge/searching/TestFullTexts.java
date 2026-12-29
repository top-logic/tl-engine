/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.searching;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.model.util.TLModelTest;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.security.util.Password;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.searching.FullTexts;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.mig.html.HTMLFormatter;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.factory.TLFactory;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.util.model.ModelService;

/**
 * Test for {@link FullTexts}.
 *
 * <p>
 * The class <code>Item</code> of <code>TestFullTexts.model.xml</code> has an attribute for each
 * case: a string, a number without annotation, a date, a value of the datatype <code>Code</code>
 * with a type annotation, an attribute of this type overriding the type annotation, a
 * multi-valued attribute, an attribute excluded from the full text, a password and a reference.
 * The further classes of the model, and of a module excluded from the full text, test which
 * classes have a full text.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestFullTexts extends TLModelTest {

	private static final String MODULE = "testFullTexts";

	private static final String OFF_MODULE = "testFullTextsOff";

	private Revision _preSetUpRevision;

	@Override
	protected TLModel setUpModel() {
		return ModelService.getApplicationModel();
	}

	@Override
	protected TLFactory setUpFactory() {
		return ModelService.getInstance().getFactory();
	}

	@Override
	protected void tearDownModel() {
		// Model changes are reverted in tearDown().
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_preSetUpRevision = HistoryUtils.getSessionRevision();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			extendModel(ClassRelativeBinaryContent.withSuffix(TestFullTexts.class, "model.xml"));
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		KBUtils.revert(kb(), _preSetUpRevision);
		super.tearDown();
	}

	/**
	 * A string attribute contributes its value as it is.
	 */
	public void testString() {
		assertEquals("Some Name", fullText("name", "Some Name"));
	}

	/**
	 * A number contributes its digits without grouping and its format in every supported language.
	 */
	public void testNumber() {
		Integer count = 4711;

		Set<String> expected = new LinkedHashSet<>();
		expected.add("4711");
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			expected.add(HTMLFormatter.getInstance(locale).formatNumber(count));
		}
		assertTrue(expected.toString(), expected.size() > 1);
		assertEquals(String.join(" ", expected), fullText("count", count));
	}

	/**
	 * A floating-point number contributes its digits without exponent and without an empty fraction.
	 */
	public void testFloatingPointNumber() {
		assertPlain("4711", 4711.0);
		assertPlain("12500000", 12500000.0);
		assertPlain("3.14159", 3.14159);
		assertPlain("0.00001", 0.00001);
		assertPlain("0", 0.0);
	}

	private void assertPlain(String expected, Double value) {
		String fullText = fullText("amount", value);
		assertEquals(fullText, expected, fullText.split(" ")[0]);
	}

	/**
	 * A date contributes its date in the format of every supported language.
	 */
	public void testDate() {
		Date date = new Date(1_700_000_000_000L);

		Set<String> expected = new LinkedHashSet<>();
		expected.add(HTMLFormatter
			.getInstance(TimeZones.defaultUserTimeZone(), ResourcesModule.getInstance().getDefaultLocale())
			.formatDate(date));
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			expected.add(HTMLFormatter.getInstance(TimeZones.defaultUserTimeZone(), locale).formatDate(date));
		}
		assertEquals(String.join(" ", expected), fullText("date", date));
	}

	/**
	 * The annotation of the value type defines the representation of the value.
	 */
	public void testTypeAnnotation() {
		assertEquals("ABC", fullText("code", "abc"));
	}

	/**
	 * The annotation of an attribute overrides the annotation of its value type.
	 */
	public void testAttributeAnnotation() {
		assertEquals("abc", fullText("rawCode", "abc"));
	}

	/**
	 * Each element of a multi-valued attribute is converted on its own.
	 */
	public void testMultipleValues() {
		assertEquals("X Y", fullText("tags", List.of("x", "y")));
	}

	/**
	 * An attribute that is not relevant for the full-text search contributes nothing.
	 */
	public void testNotRelevant() {
		assertEquals("", fullText("secret", "hidden"));
	}

	/**
	 * A password contributes nothing.
	 */
	public void testPassword() {
		assertEquals("", fullText("password", new Password("secret")));
	}

	/**
	 * A reference contributes the label of the referenced object, not its full text.
	 */
	public void testReference() {
		TLObject other = newItem();
		other.tUpdateByName("name", "Other");
		other.tUpdateByName("code", "ref");

		assertEquals(MetaLabelProvider.INSTANCE.getLabel(other), fullText("other", other));
		assertFalse(fullText("other", other).contains("REF"));
	}

	/**
	 * The type of an object is no part of its full text.
	 */
	public void testNoTypeInFullText() {
		assertEquals("", FullTexts.getFullText(newItem()));
		for (TLStructuredTypePart part : FullTexts.getFullTextParts(type(MODULE + ":Item"))) {
			assertFalse(part.getName().equals("tType"));
		}
	}

	/**
	 * The full-text parts of a type are its relevant attributes.
	 */
	public void testFullTextParts() {
		List<String> names = new ArrayList<>();
		for (TLStructuredTypePart part : FullTexts.getFullTextParts(type(MODULE + ":Item"))) {
			names.add(part.getName());
		}
		assertEquals(Set.of("name", "count", "amount", "date", "code", "rawCode", "tags", "password", "other"), Set.copyOf(names));
	}

	/**
	 * A class without annotation in a module without annotation has a full text.
	 */
	public void testClassWithoutAnnotation() {
		assertTrue(FullTexts.hasFullText(type(MODULE + ":Item")));
	}

	/**
	 * A class annotated as not relevant has no full text, nor have its specializations, unless they
	 * are annotated as relevant themselves.
	 */
	public void testClassAnnotation() {
		assertFalse(FullTexts.hasFullText(type(MODULE + ":Hidden")));
		assertFalse(FullTexts.hasFullText(type(MODULE + ":HiddenChild")));
		assertTrue(FullTexts.hasFullText(type(MODULE + ":ShownChild")));
	}

	/**
	 * The annotation of a module is the default for its classes: a class without annotation of its
	 * own and of its generalizations follows it, an annotation of the class or of a generalization
	 * overrides it.
	 */
	public void testModuleAnnotation() {
		assertFalse(FullTexts.hasFullText(type(OFF_MODULE + ":Off")));
		assertFalse(FullTexts.hasFullText(type(OFF_MODULE + ":OffItem")));
		assertTrue(FullTexts.hasFullText(type(OFF_MODULE + ":On")));
		assertTrue(FullTexts.hasFullText(type(OFF_MODULE + ":ShownGrandChild")));
	}

	/**
	 * The full text of an object consists of the texts of all its relevant attributes.
	 */
	public void testObject() {
		TLObject item = newItem();
		item.tUpdateByName("name", "n");
		item.tUpdateByName("code", "c");
		item.tUpdateByName("rawCode", "r");
		item.tUpdateByName("tags", List.of("t1", "t2"));
		item.tUpdateByName("secret", "s");

		assertEquals(Set.of("n", "C", "r", "T1", "T2"), Set.of(FullTexts.getFullText(item).split(" ")));
	}

	/**
	 * The full text of an <code>Item</code> with the given value.
	 */
	private String fullText(String attribute, Object value) {
		TLObject item = newItem();
		item.tUpdateByName(attribute, value);
		return FullTexts.getFullText(item);
	}

	private TLObject newItem() {
		TLClass item = type(MODULE + ":Item");
		return TransientObjectFactory.INSTANCE.createObject(item, null, null);
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	public static Test suite() {
		Test modelTest = ServiceTestSetup.createSetup(TestFullTexts.class, ModelService.Module.INSTANCE);
		Test kbTest = KBSetup.getSingleKBTest(modelTest);
		return TestUtils.doNotMerge(kbTest);
	}

}
