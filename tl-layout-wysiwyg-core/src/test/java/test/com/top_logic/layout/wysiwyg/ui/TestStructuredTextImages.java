/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.wysiwyg.ui;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.Base64;
import java.util.Map;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamWriter;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.Settings;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.xml.XMLStreamUtil;
import com.top_logic.layout.wysiwyg.ui.StructuredText;
import com.top_logic.layout.wysiwyg.ui.StructuredTextImageXml;
import com.top_logic.layout.wysiwyg.ui.StructuredTextValueBinding;

import test.com.top_logic.ModuleLicenceTestSetup;

/**
 * Test case for the images of a {@link StructuredText}: named by their keys and kept with name and
 * content type in the XML form of {@link StructuredTextValueBinding}.
 */
@SuppressWarnings("javadoc")
public class TestStructuredTextImages extends TestCase {

	private static final String KEY = "k.png";

	private static final byte[] CONTENT = { 1, 2, 3, 4, 5, 6, 7 };

	private static BinaryData otherNamedImage() {
		return BinaryDataFactory.createBinaryData(CONTENT, "image/png", "upload.bin");
	}

	public void testAddImageNamedByKey() throws IOException {
		StructuredText text = new StructuredText("<img src='ref:k.png'/>");
		text.addImage(KEY, otherNamedImage());
		assertNamedByKey(text.getImages().get(KEY));
	}

	public void testConstructorNamedByKey() throws IOException {
		StructuredText text = new StructuredText("<img src='ref:k.png'/>", Map.of(KEY, otherNamedImage()));
		assertNamedByKey(text.getImages().get(KEY));
	}

	public void testSetImagesNamedByKey() throws IOException {
		StructuredText text = new StructuredText("<img src='ref:k.png'/>");
		text.setImages(Map.of(KEY, otherNamedImage()));
		assertNamedByKey(text.getImages().get(KEY));
	}

	public void testLiveMapNamedByKey() throws IOException {
		StructuredText text = new StructuredText("<img src='ref:k.png'/>");
		text.getImages().put(KEY, otherNamedImage());
		assertNamedByKey(text.getImages().get(KEY));

		text.getImages().clear();
		text.getImages().putAll(Map.of(KEY, otherNamedImage()));
		assertNamedByKey(text.getImages().get(KEY));

		text.getImages().clear();
		text.getImages().computeIfAbsent(KEY, key -> otherNamedImage());
		assertNamedByKey(text.getImages().get(KEY));

		text.getImages().replaceAll((key, image) -> otherNamedImage());
		assertNamedByKey(text.getImages().get(KEY));

		text.getImages().entrySet().iterator().next().setValue(otherNamedImage());
		assertNamedByKey(text.getImages().get(KEY));

		text.getImages().merge(KEY, otherNamedImage(), (a, b) -> b);
		assertNamedByKey(text.getImages().get(KEY));

		text.getImages().entrySet().removeIf(entry -> entry.getKey().equals(KEY));
		assertTrue(text.getImages().isEmpty());
	}

	public void testImageNamedByKeyKept() {
		BinaryData image = BinaryDataFactory.createBinaryData(CONTENT, "image/png", KEY);
		StructuredText text = new StructuredText("<img src='ref:k.png'/>");
		text.addImage(KEY, image);
		assertSame(image, text.getImages().get(KEY));
	}

	public void testEqualsWithImageNamedOtherwise() {
		StructuredText text1 = new StructuredText("<img src='ref:k.png'/>", Map.of(KEY, otherNamedImage()));
		StructuredText text2 = new StructuredText("<img src='ref:k.png'/>",
			Map.of(KEY, BinaryDataFactory.createBinaryData(CONTENT, "image/png", KEY)));
		assertEquals(text1, text2);
		assertEquals(text1.hashCode(), text2.hashCode());
		assertEquals(text1, text1.copy());
	}

	public void testValueBindingRoundTrip() throws Exception {
		StructuredText text = new StructuredText("<p><img src='ref:k.png'/><img src='ref:photo'/></p>");
		text.addImage(KEY, otherNamedImage());
		text.addImage("photo", BinaryDataFactory.createBinaryData(CONTENT, "image/jpeg", "photo.jpg"));

		StructuredText copy = readValue(writeValue(text));

		assertEquals(text, copy);
		assertEquals("image/jpeg", copy.getImages().get("photo").getContentType());
		assertEquals("photo", copy.getImages().get("photo").getName());
		assertNamedByKey(copy.getImages().get(KEY));
	}

	public void testReadWithoutContentType() throws Exception {
		String xml = "<text><source-code><![CDATA[<img src='ref:k.png'/>]]></source-code>"
			+ "<" + StructuredTextImageXml.IMAGE + " " + StructuredTextImageXml.NAME_ATTR + "='" + KEY + "'>"
			+ Base64.getEncoder().encodeToString(CONTENT)
			+ "</" + StructuredTextImageXml.IMAGE + ">"
			+ "</text>";

		StructuredText text = readValue(xml);

		assertNamedByKey(text.getImages().get(KEY));
	}

	public void testReadLargeImageWithComment() throws Exception {
		byte[] content = new byte[100000];
		for (int n = 0; n < content.length; n++) {
			content[n] = (byte) (n * 31);
		}
		String base64 = Base64.getEncoder().encodeToString(content);
		int split = base64.length() / 2;
		String xml = "<text><source-code>x</source-code>"
			+ "<image name='a.png' content-type='image/png'>" + base64.substring(0, split) + "<!-- c -->"
			+ base64.substring(split) + "</image>"
			+ "<image name='b.png' content-type='image/png'>" + Base64.getEncoder().encodeToString(CONTENT)
			+ "</image>"
			+ "</text>";

		StructuredText text = readValue(xml);

		assertEquals(2, text.getImages().size());
		assertTrue(StreamUtilities.equalsStreamContents(
			new ByteArrayInputStream(content), text.getImages().get("a.png").getStream()));
		assertTrue(StreamUtilities.equalsStreamContents(
			new ByteArrayInputStream(CONTENT), text.getImages().get("b.png").getStream()));
	}

	private static void assertNamedByKey(BinaryData image) throws IOException {
		assertNotNull(image);
		assertEquals(KEY, image.getName());
		assertEquals("image/png", image.getContentType());
		assertTrue(StreamUtilities.equalsStreamContents(new ByteArrayInputStream(CONTENT), image.getStream()));
	}

	private static String writeValue(StructuredText text) throws XMLStreamException {
		StringWriter buffer = new StringWriter();
		XMLStreamWriter out = XMLStreamUtil.getDefaultOutputFactory().createXMLStreamWriter(buffer);
		out.writeStartElement("text");
		StructuredTextValueBinding.INSTANCE.saveConfigItem(out, text);
		out.writeEndElement();
		out.close();
		return buffer.toString();
	}

	private static StructuredText readValue(String xml) throws XMLStreamException, ConfigurationException {
		XMLInputFactory factory = XMLStreamUtil.getDefaultInputFactory();
		XMLStreamReader in = factory.createXMLStreamReader(new StringReader(xml));
		assertEquals(XMLStreamConstants.START_ELEMENT, in.nextTag());
		StructuredText result = StructuredTextValueBinding.INSTANCE.loadConfigItem(in, null);
		assertEquals(XMLStreamConstants.END_ELEMENT, in.getEventType());
		assertEquals("text", in.getLocalName());
		return result;
	}

	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestStructuredTextImages.class, Settings.Module.INSTANCE,
				MimeTypesModule.Module.INSTANCE));
	}

}
