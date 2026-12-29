/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.wysiwyg.storage;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.Base64;

import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamWriter;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.Settings;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.xml.XMLStreamUtil;
import com.top_logic.layout.wysiwyg.ui.StructuredText;
import com.top_logic.model.wysiwyg.storage.StructuredTextAttributeValueBinding;

import test.com.top_logic.ModuleLicenceTestSetup;

/**
 * Test case for the XML form of {@link StructuredTextAttributeValueBinding}.
 */
@SuppressWarnings("javadoc")
public class TestStructuredTextAttributeValueBinding extends TestCase {

	private static final byte[] CONTENT = { 1, 2, 3, 4, 5, 6, 7 };

	public void testRoundTrip() throws Exception {
		StructuredText text = new StructuredText("<p><img src='ref:k.png'/><img src='ref:photo'/></p>");
		text.addImage("k.png", BinaryDataFactory.createBinaryData(CONTENT, "image/png", "upload.bin"));
		text.addImage("photo", BinaryDataFactory.createBinaryData(CONTENT, "image/jpeg", "photo.jpg"));

		BufferingProtocol log = new BufferingProtocol();
		StringWriter buffer = new StringWriter();
		XMLStreamWriter out = XMLStreamUtil.getDefaultOutputFactory().createXMLStreamWriter(buffer);
		out.writeStartElement("value");
		StructuredTextAttributeValueBinding.INSTANCE.storeValue(log, out, null, text);
		out.writeEndElement();
		out.close();
		assertFalse(log.hasErrors());

		StructuredText copy = readValue(buffer.toString());

		assertEquals(text, copy);
		BinaryData photo = copy.getImages().get("photo");
		assertEquals("photo", photo.getName());
		assertEquals("image/jpeg", photo.getContentType());
	}

	public void testReadWithoutContentType() throws Exception {
		String xml = "<value><text img-count='1'><![CDATA[<img src='ref:k.png'/>]]></text>"
			+ "<image name='k.png'>" + Base64.getEncoder().encodeToString(CONTENT) + "</image>"
			+ "</value>";

		StructuredText text = readValue(xml);

		BinaryData image = text.getImages().get("k.png");
		assertEquals("k.png", image.getName());
		assertEquals("image/png", image.getContentType());
		assertEquals(BinaryDataFactory.createBinaryData(CONTENT, "image/png", "k.png"), image);
	}

	private static StructuredText readValue(String xml) throws XMLStreamException {
		XMLStreamReader in = XMLStreamUtil.getDefaultInputFactory().createXMLStreamReader(new StringReader(xml));
		assertEquals(XMLStreamConstants.START_ELEMENT, in.nextTag());
		StructuredText result = StructuredTextAttributeValueBinding.INSTANCE.loadValue(null, in, null);
		assertEquals(XMLStreamConstants.END_ELEMENT, in.getEventType());
		assertEquals("value", in.getLocalName());
		return result;
	}

	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestStructuredTextAttributeValueBinding.class, Settings.Module.INSTANCE,
				MimeTypesModule.Module.INSTANCE));
	}

}
