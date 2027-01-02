/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.util;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.I18NConstants;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassProperty;
import com.top_logic.model.TLModule;
import com.top_logic.model.annotate.TLI18NKey;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;

/**
 * Test case for {@link TLModelI18N}
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestTLModelI18N extends TestCase {

	private TLModelImpl _model;

	private TLModule _module;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_model = new TLModelImpl();
		_model.addCoreModule();
		_module = TLModelUtil.makeModule(_model, "myModule");
	}

	@Override
	protected void tearDown() throws Exception {
		_module = null;
		_model = null;
		super.tearDown();
	}

	public void testNameAsLabelFallback() {
		TLClassProperty property = property("MyClass", "myProperty", null);

		Resources bundle = Resources.getInstance(Locale.CHINESE);

		assertEquals("My property", TLModelI18N.getI18NName(bundle, property));
		assertEquals("My property", bundle.getString(TLModelI18N.getI18NKey(property)));
		assertEquals("My property", bundle.getString(TLModelI18N.getTableTitleKey(property)));
	}

	/** The attributes have the same label. */
	public void testCommonLabelOfEqualLabels() {
		TLClassProperty a = property("A", "name", I18NConstants.SUBSESSION_LOAD);
		TLClassProperty b = property("B", "name", I18NConstants.SUBSESSION_LOAD);

		assertCommonLabel(label(I18NConstants.SUBSESSION_LOAD), a);
		assertCommonLabel(label(I18NConstants.SUBSESSION_LOAD), a, b);
	}

	/** The attributes override a common one. */
	public void testCommonLabelOfOverrides() {
		TLClassProperty base = property("Base", "name", I18NConstants.SUBSESSION_LOAD);
		TLClassProperty middle = property("Middle", "name", null, base);
		TLClassProperty a = property("A", "name", I18NConstants.SUBSESSION_CANCEL, middle);
		TLClassProperty b = property("B", "name", null, middle);

		assertCommonLabel(label(I18NConstants.SUBSESSION_LOAD), a, base);
		assertCommonLabel(label(I18NConstants.SUBSESSION_LOAD), base, a);
		// The most specific common attribute.
		assertCommonLabel(locale -> label(locale, middle), a, b);
		assertCommonLabel(label(I18NConstants.SUBSESSION_CANCEL), a);
	}

	/** Attributes that have nothing in common but the name. */
	public void testCommonLabelOfUnrelatedAttributes() {
		TLClassProperty a = property("A", "name", I18NConstants.SUBSESSION_LOAD);
		TLClassProperty b = property("B", "name", I18NConstants.SUBSESSION_CANCEL);
		TLClassProperty c = property("C", "name", I18NConstants.SUBSESSION_LOAD);

		assertCommonLabel(locale -> label(locale, a) + TLModelI18N.LABEL_SEPARATOR + label(locale, b), a, b, c);
	}

	private TLClassProperty property(String className, String name, ResKey label, TLClassProperty... overridden) {
		TLClass type = TLModelUtil.makeClass(_module, className);
		for (TLClassProperty part : overridden) {
			type.getGeneralizations().add(part.getOwner());
		}
		TLClassProperty result =
			_model.addClassProperty(type, name, _model.getModule("tl.core").getType("String"));
		if (label != null) {
			TLI18NKey annotation = TypedConfiguration.newConfigItem(TLI18NKey.class);
			annotation.setValue(label);
			result.setAnnotation(annotation);
		}
		return result;
	}

	private static Function<Locale, String> label(ResKey key) {
		return locale -> Resources.getInstance(locale).getString(key);
	}

	private static String label(Locale locale, TLClassProperty property) {
		return TLModelI18N.getI18NName(Resources.getInstance(locale), property);
	}

	private static void assertCommonLabel(Function<Locale, String> expected, TLClassProperty... parts) {
		ResKey commonKey = TLModelI18N.getCommonI18NKey(List.of(parts));
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			assertEquals(expected.apply(locale), Resources.getInstance(locale).getString(commonKey));
		}
	}

	public static Test suite() {
		Test t = new TestSuite(TestTLModelI18N.class);
		t = ServiceTestSetup.createSetup(t, AttributeSettings.Module.INSTANCE);
		return TLTestSetup.createTLTestSetup(t);
	}

}
