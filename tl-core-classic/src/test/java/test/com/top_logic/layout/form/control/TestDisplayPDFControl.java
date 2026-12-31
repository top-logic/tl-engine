/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.form.control;

import java.util.Locale;

import junit.framework.Test;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.TestControl;

import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.layout.form.control.DisplayPDFControl;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.util.TLContext;

/**
 * Tests that {@link DisplayPDFControl} tells the viewer the language of the user, which is not
 * necessarily the one of the browser.
 */
public class TestDisplayPDFControl extends TestControl {

	private Locale _before;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_before = TLContext.getContext().getCurrentLocale();
	}

	@Override
	protected void tearDown() throws Exception {
		TLContext.getContext().setCurrentLocale(_before);
		super.tearDown();
	}

	/** The frame carries the language of a user working in German. */
	public void testGermanUser() {
		assertEquals("de", viewerLanguage(Locale.GERMAN));
	}

	/** The frame carries the language of a user working in English. */
	public void testEnglishUser() {
		assertEquals("en", viewerLanguage(Locale.ENGLISH));
	}

	private String viewerLanguage(Locale locale) {
		TLContext.getContext().setCurrentLocale(locale);
		DisplayPDFControl control = new DisplayPDFControl(
			BinaryDataFactory.createBinaryData(new byte[0], DisplayPDFControl.PDF_CONTENT_TYPE, "document.pdf"));
		NodeList frames = getControlDocument(control).getElementsByTagName(HTMLConstants.IFRAME);
		assertEquals(1, frames.getLength());
		return ((Element) frames.item(0)).getAttribute(DisplayPDFControl.LANGUAGE_ATTR);
	}

	/** The suite of tests to execute, with the service knowing the content types. */
	public static Test suite() {
		return TestControl.suite(ServiceTestSetup.createSetup(TestDisplayPDFControl.class, MimeTypesModule.Module.INSTANCE));
	}

}
