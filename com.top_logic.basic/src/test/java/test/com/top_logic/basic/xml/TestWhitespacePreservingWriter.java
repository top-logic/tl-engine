/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.xml;

import java.io.StringReader;
import java.io.StringWriter;

import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamWriter;

import junit.framework.TestCase;

import com.top_logic.basic.xml.WhitespacePreservingWriter;
import com.top_logic.basic.xml.XMLStreamUtil;

/**
 * Test for {@link WhitespacePreservingWriter}.
 */
@SuppressWarnings("javadoc")
public class TestWhitespacePreservingWriter extends TestCase {

	public void testAttributes() throws XMLStreamException {
		String value = "\na\r\n\tb & \"c\" <d> &#10; \u00e4\ud83d\ude00\t";

		StringWriter buffer = new StringWriter();
		XMLStreamWriter out = WhitespacePreservingWriter.create(XMLStreamUtil.getDefaultOutputFactory(), buffer);
		out.writeStartElement("root");
		out.writeAttribute("plain", value);
		out.writeAttribute("p", "urn:test", "qualified", value);
		out.writeCharacters("line\nbreak & \u00e4");
		out.writeEndElement();
		out.flush();

		XMLStreamReader in =
			XMLStreamUtil.getDefaultInputFactory().createXMLStreamReader(new StringReader(buffer.toString()));
		in.nextTag();
		assertEquals(value, in.getAttributeValue(null, "plain"));
		assertEquals(value, in.getAttributeValue("urn:test", "qualified"));
		assertEquals("line\nbreak & \u00e4", in.getElementText());
		assertTrue(buffer.toString(), buffer.toString().contains("line\nbreak"));
	}

}
