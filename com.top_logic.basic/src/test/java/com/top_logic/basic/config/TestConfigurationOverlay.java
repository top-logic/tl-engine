/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config;

import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import javax.xml.stream.XMLStreamException;

import org.w3c.dom.Document;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import junit.framework.AssertionFailedError;
import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.BasicTestSetup;
import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;

import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.copy.ConfigCopier;
import com.top_logic.basic.xml.DOMUtil;

/**
 * Test of {@link ConfigurationOverlay} and {@link ConfigurationOverlayWriter}.
 */
@SuppressWarnings("javadoc")
public class TestConfigurationOverlay extends AbstractTypedConfigurationTestCase {

	private static final String ROOT_TAG = "root";

	public interface Root extends ConfigurationItem {

		String NAME = "name";

		String COUNT = "count";

		String ENTRIES = "entries";

		String UNORDERED_ENTRIES = "unordered-entries";

		String ENTRY_MAP = "entry-map";

		String VALUES = "values";

		String HANDLERS = "handlers";

		String IMPL = "impl";

		@Name(NAME)
		String getName();

		void setName(String value);

		@Name(COUNT)
		@IntDefault(5)
		int getCount();

		void setCount(int value);

		@Name(ENTRIES)
		@Key(Entry.NAME)
		@EntryTag("entry")
		List<Entry> getEntries();

		@Name(UNORDERED_ENTRIES)
		@Key(Entry.NAME)
		@EntryTag("entry")
		Collection<Entry> getUnorderedEntries();

		@Name(ENTRY_MAP)
		@Key(Entry.NAME)
		@EntryTag("entry")
		Map<String, Entry> getEntryMap();

		@Name(VALUES)
		@EntryTag("value")
		List<Value> getValues();

		@Name(HANDLERS)
		@Key(Handler1.Config.NAME)
		@EntryTag("handler")
		List<Handler1.Config<?>> getHandlers();

		@Name(IMPL)
		Handler1.Config<?> getImpl();

		void setImpl(Handler1.Config<?> value);

	}

	public interface Entry extends ConfigurationItem {

		String NAME = "name";

		String A = "a";

		String B = "b";

		@Name(NAME)
		@Mandatory
		String getName();

		void setName(String value);

		@Name(A)
		String getA();

		void setA(String value);

		@Name(B)
		String getB();

		void setB(String value);

	}

	public interface Value extends ConfigurationItem {

		String VALUE = "value";

		@Name(VALUE)
		String getValue();

		void setValue(String value);

	}

	public static class Handler1 {

		public interface Config<I extends Handler1> extends PolymorphicConfiguration<I> {

			String NAME = "name";

			String X = "x";

			@Name(NAME)
			@Mandatory
			String getName();

			void setName(String value);

			@Name(X)
			String getX();

			void setX(String value);

		}

		public Handler1(InstantiationContext context, Config<?> config) {
			// Configuration only.
		}

	}

	public static class Handler2 extends Handler1 {

		public interface Config<I extends Handler2> extends Handler1.Config<I> {

			String Y = "y";

			@Name(Y)
			String getY();

			void setY(String value);

		}

		public Handler2(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

	}

	private static final String OPERATION =
		ConfigurationSchemaConstants.CONFIG_NS_PREFIX + ":" + ConfigurationSchemaConstants.LIST_OPERATION;

	private static final String OVERRIDE =
		ConfigurationSchemaConstants.CONFIG_NS_PREFIX + ":" + ConfigurationSchemaConstants.CONFIG_OVERLOADING_OVERRIDE;

	private static final String CLASS = PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME;

	private static final String HANDLER_1 = Handler1.class.getName();

	private static final String HANDLER_2 = Handler2.class.getName();

	private static final String BASE = "<root" + XML_CONFIG_NAMESPACE_DECLARATION + " name='base' count='7'>"
		+ "<entries>"
		+ "<entry name='e1' a='a1' b='b1'/>"
		+ "<entry name='e2' a='a2' b='b2'/>"
		+ "<entry name='e3' a='a3'/>"
		+ "</entries>"
		+ "<entry-map>"
		+ "<entry name='m1' a='x1' b='y1'/>"
		+ "<entry name='m2' a='x2'/>"
		+ "</entry-map>"
		+ "<values>"
		+ "<value value='v1'/>"
		+ "<value value='v2'/>"
		+ "</values>"
		+ "<handlers>"
		+ "<handler name='h1' class='" + HANDLER_1 + "' x='x1'/>"
		+ "<handler name='h2' class='" + HANDLER_1 + "' x='x2'/>"
		+ "</handlers>"
		+ "<impl name='i' class='" + HANDLER_1 + "' x='ix'/>"
		+ "</root>";

	@Override
	protected Map<String, ConfigurationDescriptor> getDescriptors() {
		return Collections.singletonMap(ROOT_TAG, TypedConfiguration.getConfigurationDescriptor(Root.class));
	}

	public void testNoChange() throws Exception {
		Root base = read(BASE);
		Root edited = ConfigCopier.copy(base);

		ConfigurationOverlay overlay = ConfigurationOverlay.create(base, edited);
		assertTrue(overlay.isEmpty());

		String xml = overlayXml(overlay);
		assertFalse(xml, xml.contains("name="));
		assertFalse(xml, xml.contains("<entries"));
		assertRoundTrip(base, edited, xml);
	}

	public void testChangedPlainProperty() throws Exception {
		Root base = read(BASE);
		Root edited = ConfigCopier.copy(base);
		edited.setName("edited");

		String xml = overlayXml(base, edited);
		assertTrue(xml, xml.contains("name=\"edited\""));
		// Unchanged properties are not part of the overlay.
		assertFalse(xml, xml.contains(Root.COUNT));
		assertFalse(xml, xml.contains(Root.ENTRIES));
		assertFalse(xml, xml.contains(Root.VALUES));
		assertFalse(xml, xml.contains(Root.IMPL));
		assertRoundTrip(base, edited, xml);
	}

	public void testPropertyResetToDefault() throws Exception {
		Root base = read(BASE);
		Root edited = ConfigCopier.copy(base);
		edited.setCount(5);

		String xml = overlayXml(base, edited);
		assertTrue(xml, xml.contains("count=\"5\""));
		assertRoundTrip(base, edited, xml);
	}

	public void testKeyedList() throws Exception {
		Root base = read(BASE);
		Root edited = ConfigCopier.copy(base);
		List<Entry> entries = edited.getEntries();
		entry(entries, "e2").setB("b2-edited");
		entries.remove(entry(entries, "e3"));
		entries.add(newEntry("e4", "a4"));

		String xml = overlayXml(base, edited);
		assertElement(xml, "entry", OPERATION, "addOrUpdate", Entry.NAME, "e4", Entry.A, "a4");
		// Only the changed property of the updated entry.
		assertElement(xml, "entry", OPERATION, "update", Entry.NAME, "e2", Entry.B, "b2-edited");
		assertElement(xml, "entry", OPERATION, "remove", Entry.NAME, "e3");
		assertFalse(xml, xml.contains("e1"));
		assertFalse(xml, xml.contains("override"));
		assertRoundTrip(base, edited, xml);

		// Entries added to the base later on show up, entries removed in the overlay stay removed.
		Root changedBase = read(BASE.replace("<entry name='e3' a='a3'/>",
			"<entry name='e3' a='a3'/><entry name='e5' a='a5'/>"));
		Root effective = apply(changedBase, xml);
		assertEquals(Arrays.asList("e1", "e2", "e5", "e4"), names(effective.getEntries()));
		assertEquals("b2-edited", entry(effective.getEntries(), "e2").getB());
		assertEquals("a2", entry(effective.getEntries(), "e2").getA());
	}

	public void testKeyedListOrder() throws Exception {
		Root base = read(BASE);
		Root edited = ConfigCopier.copy(base);
		List<Entry> entries = edited.getEntries();
		Entry e3 = entry(entries, "e3");
		entries.remove(e3);
		entries.add(0, e3);
		entries.add(2, newEntry("e4", "a4"));
		entries.add(0, newEntry("e0", "a0"));

		String xml = overlayXml(base, edited);
		assertTrue(xml, xml.contains("config:position=\"begin\""));
		assertTrue(xml, xml.contains("config:position=\"after\""));
		assertRoundTrip(base, edited, xml);
		assertEquals(Arrays.asList("e0", "e3", "e1", "e4", "e2"), names(apply(base, xml).getEntries()));
	}

	/**
	 * The entries of a property without order are added and updated without a position, wherever they
	 * are in the edited configuration, and another order alone is no change.
	 */
	public void testUnorderedEntriesHaveNoPosition() throws Exception {
		Root base = read("<root><unordered-entries>"
			+ "<entry name='e1' a='a1'/><entry name='e2' a='a2'/><entry name='e3' a='a3'/>"
			+ "</unordered-entries></root>");
		Root edited = ConfigCopier.copy(base);
		List<Entry> entries = new ArrayList<>(edited.getUnorderedEntries());
		Entry e1 = entries.remove(0);
		entries.add(e1);
		edited.getUnorderedEntries().clear();
		edited.getUnorderedEntries().addAll(entries);
		assertEquals(Arrays.asList("e2", "e3", "e1"), names(edited.getUnorderedEntries()));
		assertTrue(ConfigurationOverlay.create(base, edited).isEmpty());

		e1.setA("a1-edited");
		entries.add(0, newEntry("e0", "a0"));
		entries.add(2, newEntry("e4", "a4"));
		edited.getUnorderedEntries().clear();
		edited.getUnorderedEntries().addAll(entries);

		String xml = overlayXml(base, edited);
		assertFalse(xml, xml.contains("config:position"));
		assertFalse(xml, xml.contains("config:reference"));
		assertElement(xml, "entry", OPERATION, "addOrUpdate", Entry.NAME, "e0", Entry.A, "a0");
		assertElement(xml, "entry", OPERATION, "addOrUpdate", Entry.NAME, "e4", Entry.A, "a4");
		assertElement(xml, "entry", OPERATION, "update", Entry.NAME, "e1", Entry.A, "a1-edited");
		assertFalse(xml, xml.contains("e2"));

		Root effective = apply(base, xml);
		assertEquals(Arrays.asList("e1", "e2", "e3", "e0", "e4"), names(effective.getUnorderedEntries()));
		assertEquals("a1-edited", entry(effective.getUnorderedEntries(), "e1").getA());
	}

	public void testMap() throws Exception {
		Root base = read(BASE);
		Root edited = ConfigCopier.copy(base);
		Map<String, Entry> map = edited.getEntryMap();
		map.get("m1").setA("x1-edited");
		map.remove("m2");
		map.put("m3", newEntry("m3", "x3"));

		String xml = overlayXml(base, edited);
		assertElement(xml, "entry", OPERATION, "addOrUpdate", Entry.NAME, "m3", Entry.A, "x3");
		assertElement(xml, "entry", OPERATION, "update", Entry.NAME, "m1", Entry.A, "x1-edited");
		assertElement(xml, "entry", OPERATION, "remove", Entry.NAME, "m2");
		assertRoundTrip(base, edited, xml);
	}

	/**
	 * An entry the overlay adds that has become part of the base is no conflict: it exists once, with
	 * the values of the overlay where it has some.
	 */
	public void testAddedEntryBecomesPartOfBase() throws Exception {
		Root base = read(BASE);
		Root edited = ConfigCopier.copy(base);
		edited.getEntries().add(newEntry("e4", "a4"));
		edited.getEntryMap().put("m3", newEntry("m3", "x3"));
		String xml = overlayXml(base, edited);

		Root changedBase = read(BASE
			.replace("<entry name='e2'", "<entry name='e4' a='base' b='base'/><entry name='e2'")
			.replace("<entry name='m2'", "<entry name='m3' a='base' b='base'/><entry name='m2'"));
		Root effective = apply(changedBase, xml);

		// Without a position in the overlay, the entry stays where the base has it.
		assertEquals(Arrays.asList("e1", "e4", "e2", "e3"), names(effective.getEntries()));
		assertEquals("a4", entry(effective.getEntries(), "e4").getA());
		assertEquals("base", entry(effective.getEntries(), "e4").getB());
		assertEquals(Arrays.asList("m1", "m3", "m2"), new ArrayList<>(effective.getEntryMap().keySet()));
		assertEquals("x3", effective.getEntryMap().get("m3").getA());
		assertEquals("base", effective.getEntryMap().get("m3").getB());
	}

	/**
	 * Entries the overlay adds at a position keep the order of the overlay, wherever the base has
	 * them meanwhile.
	 */
	public void testAddedEntryBecomesPartOfBaseKeepsOrder() throws Exception {
		Root base = read(BASE);
		Root edited = ConfigCopier.copy(base);
		edited.getEntries().add(0, newEntry("e0", "a0"));
		edited.getEntries().add(2, newEntry("e4", "a4"));
		edited.getEntries().add(3, newEntry("e5", "a5"));
		String xml = overlayXml(base, edited);
		List<String> expected = Arrays.asList("e0", "e1", "e4", "e5", "e2", "e3");
		assertEquals(expected, names(apply(base, xml).getEntries()));

		String e0 = "<entry name='e0' a='base'/>";
		String e4 = "<entry name='e4' a='base'/>";
		String e5 = "<entry name='e5' a='base'/>";
		for (String delivered : Arrays.asList(e0, e4, e5, e5 + e4, e4 + e0, e5 + e4 + e0)) {
			Root atEnd = read(BASE.replace("</entries>", delivered + "</entries>"));
			assertEquals(delivered, expected, names(apply(atEnd, xml).getEntries()));
			Root atStart = read(BASE.replace("<entries>", "<entries>" + delivered));
			assertEquals(delivered, expected, names(apply(atStart, xml).getEntries()));
		}
	}

	/**
	 * An entry the overlay updates that is no longer part of the base is an error, for a list and a
	 * map.
	 */
	public void testUpdatedEntryVanishedFromBase() throws Exception {
		Root base = read(BASE);

		Root editedList = ConfigCopier.copy(base);
		entry(editedList.getEntries(), "e2").setA("edited");
		assertApplyFails("No list entry to update with key 'e2'",
			read(BASE.replace("<entry name='e2' a='a2' b='b2'/>", "")), overlayXml(base, editedList));

		Root editedMap = ConfigCopier.copy(base);
		editedMap.getEntryMap().get("m2").setA("edited");
		assertApplyFails("No value to update for value with key 'm2'",
			read(BASE.replace("<entry name='m2' a='x2'/>", "")), overlayXml(base, editedMap));
	}

	private void assertApplyFails(String expectedError, Root base, String xml) {
		try {
			apply(base, xml);
		} catch (AssertionFailedError | ConfigurationException | RuntimeException ex) {
			BasicTestCase.assertErrorMessage("Unexpected error message.",
				Pattern.compile(Pattern.quote(expectedError)), ex);
			return;
		} finally {
			// The context remembers the error.
			initDefaultTest();
		}
		fail("Must not be applied: " + xml);
	}

	public void testUnkeyedListChanged() throws Exception {
		Root base = read(BASE);
		Root edited = ConfigCopier.copy(base);
		edited.getValues().get(1).setValue("v2-edited");

		String xml = overlayXml(base, edited);
		// The list is replaced as a whole.
		assertElement(xml, Root.VALUES, OVERRIDE, "true");
		assertElement(xml, "value", Value.VALUE, "v1");
		assertElement(xml, "value", Value.VALUE, "v2-edited");
		assertRoundTrip(base, edited, xml);
	}

	public void testUnkeyedListUnchanged() throws Exception {
		Root base = read(BASE);
		Root edited = ConfigCopier.copy(base);
		edited.setName("edited");

		String xml = overlayXml(base, edited);
		assertFalse(xml, xml.contains(Root.VALUES));
		assertRoundTrip(base, edited, xml);
	}

	public void testUpdatedItem() throws Exception {
		Root base = read(BASE);
		Root edited = ConfigCopier.copy(base);
		edited.getImpl().setX("ix-edited");

		String xml = overlayXml(base, edited);
		assertElement(xml, Root.IMPL, Handler1.Config.X, "ix-edited");
		assertRoundTrip(base, edited, xml);
	}

	public void testChangedImplementationClass() throws Exception {
		Root base = read(BASE);
		Root edited = ConfigCopier.copy(base);
		List<Handler1.Config<?>> handlers = edited.getHandlers();
		handlers.remove(1);
		handlers.add(newHandler2("h2", "x2", "y2"));
		edited.setImpl(newHandler2("i", "ix", "iy"));

		String xml = overlayXml(base, edited);
		// The entry is written completely and replaces the base entry.
		assertElement(xml, "handler", OPERATION, "update", OVERRIDE, "true", CLASS, HANDLER_2,
			Handler1.Config.NAME, "h2", Handler1.Config.X, "x2", Handler2.Config.Y, "y2");
		assertFalse(xml, xml.contains("h1"));
		assertElement(xml, Root.IMPL, OVERRIDE, "true", CLASS, HANDLER_2,
			Handler1.Config.NAME, "i", Handler1.Config.X, "ix", Handler2.Config.Y, "iy");
		assertRoundTrip(base, edited, xml);
	}

	public void testUpdatedPolymorphicEntry() throws Exception {
		Root base = read(BASE);
		Root edited = ConfigCopier.copy(base);
		edited.getHandlers().get(1).setX("x2-edited");

		String xml = overlayXml(base, edited);
		assertElement(xml, "handler", OPERATION, "update", Handler1.Config.NAME, "h2", CLASS, HANDLER_1,
			Handler1.Config.X, "x2-edited");
		assertRoundTrip(base, edited, xml);
	}

	public void testDifferentTypeRejected() throws Exception {
		Root base = read(BASE);
		try {
			ConfigurationOverlay.create(base.getImpl(), newHandler2("i", "ix", "iy"));
			fail("An overlay cannot change the type.");
		} catch (IllegalArgumentException ex) {
			// Expected.
		}
	}

	private void assertRoundTrip(Root base, Root edited, String xml) throws ConfigurationException {
		assertEquals(xml, edited, apply(base, xml));
	}

	private Root apply(Root base, String xml) throws ConfigurationException {
		return read(getDescriptors(), base, xml);
	}

	private static String overlayXml(Root base, Root edited) throws XMLStreamException {
		return overlayXml(ConfigurationOverlay.create(base, edited));
	}

	private static String overlayXml(ConfigurationOverlay overlay) throws XMLStreamException {
		StringWriter buffer = new StringWriter();
		try (ConfigurationOverlayWriter writer = new ConfigurationOverlayWriter(buffer)) {
			writer.writeOverlay(ROOT_TAG, overlay);
		}
		return buffer.toString();
	}

	/**
	 * Asserts that the given XML contains an element with the given tag and exactly the given
	 * attributes.
	 */
	private static void assertElement(String xml, String tag, String... attributes) {
		Map<String, String> expected = new HashMap<>();
		for (int n = 0; n < attributes.length; n += 2) {
			expected.put(attributes[n], attributes[n + 1]);
		}
		Document document = DOMUtil.parse(xml);
		NodeList elements = document.getElementsByTagName(tag);
		for (int n = 0, cnt = elements.getLength(); n < cnt; n++) {
			NamedNodeMap elementAttributes = elements.item(n).getAttributes();
			Map<String, String> actual = new HashMap<>();
			for (int i = 0, size = elementAttributes.getLength(); i < size; i++) {
				Node attribute = elementAttributes.item(i);
				if (attribute.getNodeName().startsWith("xmlns")) {
					continue;
				}
				actual.put(attribute.getNodeName(), attribute.getNodeValue());
			}
			if (actual.equals(expected)) {
				return;
			}
		}
		fail("No element '" + tag + "' with attributes " + expected + " in: " + xml);
	}

	private static Entry newEntry(String name, String a) {
		Entry result = TypedConfiguration.newConfigItem(Entry.class);
		result.setName(name);
		result.setA(a);
		return result;
	}

	@SuppressWarnings("unchecked")
	private static Handler2.Config<?> newHandler2(String name, String x, String y) {
		Handler2.Config<Handler2> result = TypedConfiguration.newConfigItem(Handler2.Config.class);
		result.setImplementationClass(Handler2.class);
		result.setName(name);
		result.setX(x);
		result.setY(y);
		return result;
	}

	private static Entry entry(Collection<Entry> entries, String name) {
		for (Entry entry : entries) {
			if (name.equals(entry.getName())) {
				return entry;
			}
		}
		throw new AssertionError("No entry '" + name + "'.");
	}

	private static List<String> names(Collection<Entry> entries) {
		List<String> result = new ArrayList<>();
		for (Entry entry : entries) {
			result.add(entry.getName());
		}
		return result;
	}

	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(new TestSuite(TestConfigurationOverlay.class));
	}

}
