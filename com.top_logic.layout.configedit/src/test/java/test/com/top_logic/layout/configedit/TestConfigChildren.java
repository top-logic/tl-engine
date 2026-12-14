/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.configedit;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.configedit.ConfigChildren;

/**
 * Tests for {@link ConfigChildren}.
 */
public class TestConfigChildren extends TestCase {

	/**
	 * Configuration holding one list-valued and one single-valued structural property.
	 */
	public interface Container extends ConfigurationItem {

		/** Property name for {@link #getItems()}. */
		String ITEMS = "items";

		/** Property name for {@link #getSingle()}. */
		String SINGLE = "single";

		/** Property name for {@link #getLabel()}. */
		String LABEL = "label";

		/** Property name for {@link #getKeyed()}. */
		String KEYED = "keyed";

		/** Property name for {@link #getOptionallyKeyed()}. */
		String OPTIONALLY_KEYED = "optionally-keyed";

		@Name(ITEMS)
		List<Item> getItems();

		@Name(KEYED)
		@Key(Keyed.ID)
		List<Keyed> getKeyed();

		@Name(OPTIONALLY_KEYED)
		@Key(OptionallyKeyed.ID)
		List<OptionallyKeyed> getOptionallyKeyed();

		@Name(SINGLE)
		Item getSingle();

		/** @see #getSingle() */
		void setSingle(Item value);

		@Name(LABEL)
		String getLabel();
	}

	/**
	 * An element of {@link Container#getItems()}.
	 */
	public interface Item extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		@Name(NAME)
		String getName();

		/** @see #getName() */
		void setName(String value);
	}

	/**
	 * An element of the keyed list {@link Container#getKeyed()}, whose key is mandatory.
	 */
	@TagName("keyed")
	public interface Keyed extends ConfigurationItem {

		/** Property name for {@link #getId()}. */
		String ID = "id";

		@Name(ID)
		@Mandatory
		String getId();

		/** @see #getId() */
		void setId(String value);
	}

	/**
	 * An element of the keyed list {@link Container#getOptionallyKeyed()}, whose key is optional.
	 */
	@TagName("optional")
	public interface OptionallyKeyed extends ConfigurationItem {

		/** Property name for {@link #getId()}. */
		String ID = "id";

		@Name(ID)
		String getId();

		/** @see #getId() */
		void setId(String value);
	}

	/**
	 * A configuration keeping a {@link Container} that need not be set.
	 */
	public interface Holder extends ConfigurationItem {

		/** Property name for {@link #getContainer()}. */
		String CONTAINER = "container";

		@Name(CONTAINER)
		Container getContainer();
	}

	private Container _container;

	private ConfigChildren _list;

	private ConfigChildren _item;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_container = TypedConfiguration.newConfigItem(Container.class);
		_list = ConfigChildren.create(_container, property(Container.ITEMS));
		_item = ConfigChildren.create(_container, property(Container.SINGLE));
	}

	private PropertyDescriptor property(String name) {
		return _container.descriptor().getProperty(name);
	}

	private static Item item(String name) {
		Item result = TypedConfiguration.newConfigItem(Item.class);
		result.setName(name);
		return result;
	}

	/**
	 * Only LIST and ITEM properties are structural.
	 */
	public void testStructuralKinds() {
		assertTrue("A list property is structural", ConfigChildren.isStructural(property(Container.ITEMS)));
		assertTrue("An item property is structural", ConfigChildren.isStructural(property(Container.SINGLE)));
		assertFalse("A string property is not structural", ConfigChildren.isStructural(property(Container.LABEL)));
		assertNull("No accessor is created for a non-structural property",
			ConfigChildren.create(_container, property(Container.LABEL)));
	}

	/**
	 * Adding to a list property appends to the configuration.
	 */
	public void testAddToList() {
		assertTrue("A list always accepts another element", _list.canAdd());
		assertTrue(_list.isList());

		Item first = item("first");
		Item second = item("second");
		assertTrue(_list.add(first));
		assertTrue(_list.add(second));

		assertEquals("Both elements reached the configuration", List.of(first, second), _container.getItems());
		assertEquals(0, _list.indexOf(first));
		assertEquals(1, _list.indexOf(second));
		assertEquals(List.of(first, second), _list.elements());
	}

	/**
	 * Removing from a list property removes from the configuration.
	 */
	public void testRemoveFromList() {
		Item first = item("first");
		Item second = item("second");
		_list.add(first);
		_list.add(second);

		assertTrue(_list.remove(first));
		assertEquals("Only the removed element is gone", List.of(second), _container.getItems());
		assertEquals("The removed element is no longer an element", -1, _list.indexOf(first));
		assertFalse("Removing a non-element fails", _list.remove(first));
	}

	/**
	 * Moving within a list property reorders the configuration.
	 */
	public void testMoveInList() {
		Item first = item("first");
		Item second = item("second");
		Item third = item("third");
		_list.add(first);
		_list.add(second);
		_list.add(third);

		assertTrue(_list.move(second, -1));
		assertEquals(List.of(second, first, third), _container.getItems());

		assertTrue(_list.move(second, 2));
		assertEquals(List.of(first, third, second), _container.getItems());
	}

	/**
	 * A move beyond either end of the list is rejected and changes nothing.
	 */
	public void testMoveOutOfBounds() {
		Item first = item("first");
		Item second = item("second");
		_list.add(first);
		_list.add(second);

		assertFalse("Cannot move the first element up", _list.move(first, -1));
		assertFalse("Cannot move the last element down", _list.move(second, 1));
		assertFalse("Cannot move a non-element", _list.move(item("other"), 1));
		assertEquals("The order is unchanged", List.of(first, second), _container.getItems());
	}

	/**
	 * Replacing keeps the position of the replaced element.
	 */
	public void testReplaceInList() {
		Item first = item("first");
		Item second = item("second");
		Item replacement = item("replacement");
		_list.add(first);
		_list.add(second);

		assertTrue(_list.replace(first, replacement));
		assertEquals(List.of(replacement, second), _container.getItems());
		assertFalse("Replacing a non-element fails", _list.replace(first, replacement));
	}

	/**
	 * A single-valued property holds at most one element.
	 */
	public void testSingleValuedProperty() {
		assertFalse("A single-valued property is not a list", _item.isList());
		assertTrue("An unset property accepts an element", _item.canAdd());
		assertEquals(List.of(), _item.elements());

		Item value = item("only");
		assertTrue(_item.add(value));
		assertSame("The element reached the configuration", value, _container.getSingle());
		assertEquals(List.of(value), _item.elements());
		assertEquals(0, _item.indexOf(value));

		assertFalse("An occupied property accepts no further element", _item.canAdd());
		assertFalse("Adding a second element fails", _item.add(item("other")));
		assertSame("The occupied value is untouched", value, _container.getSingle());

		assertFalse("A single-valued property cannot be reordered", _item.move(value, 1));
	}

	/**
	 * Removing the value of a single-valued property leaves it unset, so that it is not serialized.
	 */
	public void testRemoveSingleValue() {
		Item value = item("only");
		_item.add(value);

		assertTrue(_item.remove(value));
		assertNull("The value is gone", _container.getSingle());
		assertFalse("The property is unset again",
			_container.valueSet(property(Container.SINGLE)));
		assertTrue("The property accepts an element again", _item.canAdd());
	}

	/**
	 * A property whose element type has no subtypes offers exactly that type, and a new element has
	 * it whether or not the type is passed explicitly.
	 */
	public void testNewElement() {
		List<Object> options = _list.allowedTypes().options();
		assertEquals("The declared element type is the only choice", List.of(Item.class), options);

		assertTrue("The declared type is created without an explicit choice",
			_list.newElement(null) instanceof Item);
		assertTrue("The declared type is created for the explicit choice",
			_list.newElement(options.get(0)) instanceof Item);
	}

	/**
	 * An element added to a list keyed by a mandatory key is given a unique key, so that elements do
	 * not collapse into one when the configuration is read again.
	 */
	public void testKeyedListGetsUniqueKeys() {
		Container container = TypedConfiguration.newConfigItem(Container.class);
		ConfigChildren keyed = ConfigChildren.create(container, container.descriptor().getProperty(Container.KEYED));

		Keyed first = TypedConfiguration.newConfigItem(Keyed.class);
		Keyed second = TypedConfiguration.newConfigItem(Keyed.class);
		Keyed third = TypedConfiguration.newConfigItem(Keyed.class);
		assertTrue(keyed.add(first));
		assertTrue(keyed.add(second));
		assertTrue(keyed.add(third));

		assertEquals("keyed", first.getId());
		assertEquals("keyed2", second.getId());
		assertEquals("keyed3", third.getId());
	}

	/**
	 * An explicitly set key is kept.
	 */
	public void testKeyedListKeepsGivenKey() {
		Container container = TypedConfiguration.newConfigItem(Container.class);
		ConfigChildren keyed = ConfigChildren.create(container, container.descriptor().getProperty(Container.KEYED));

		Keyed given = TypedConfiguration.newConfigItem(Keyed.class);
		given.setId("chosen");
		assertTrue(keyed.add(given));

		assertEquals("chosen", given.getId());
	}

	/**
	 * An element added without key to a list keyed by an optional key stays anonymous, and any
	 * number of anonymous elements can be added.
	 */
	public void testOptionallyKeyedListKeepsElementsAnonymous() {
		Container container = TypedConfiguration.newConfigItem(Container.class);
		ConfigChildren keyed =
			ConfigChildren.create(container, container.descriptor().getProperty(Container.OPTIONALLY_KEYED));

		OptionallyKeyed first = TypedConfiguration.newConfigItem(OptionallyKeyed.class);
		OptionallyKeyed second = TypedConfiguration.newConfigItem(OptionallyKeyed.class);
		assertTrue(keyed.add(first));
		assertTrue(keyed.add(second));

		PropertyDescriptor id = first.descriptor().getProperty(OptionallyKeyed.ID);
		assertFalse("An optional key is not generated", first.valueSet(id));
		assertFalse("An optional key is not generated", second.valueSet(id));
		assertEquals("", first.getId());
		assertEquals(List.of(first, second), container.getOptionallyKeyed());
	}

	/**
	 * A keyed element can be added next to anonymous ones, and anonymous ones next to it.
	 */
	public void testOptionallyKeyedListMixesKeyedAndAnonymous() {
		Container container = TypedConfiguration.newConfigItem(Container.class);
		ConfigChildren keyed =
			ConfigChildren.create(container, container.descriptor().getProperty(Container.OPTIONALLY_KEYED));

		OptionallyKeyed anonymous = TypedConfiguration.newConfigItem(OptionallyKeyed.class);
		OptionallyKeyed named = TypedConfiguration.newConfigItem(OptionallyKeyed.class);
		named.setId("named");
		OptionallyKeyed emptyKey = TypedConfiguration.newConfigItem(OptionallyKeyed.class);
		emptyKey.setId("");
		assertTrue(keyed.add(anonymous));
		assertTrue(keyed.add(named));
		assertTrue(keyed.add(emptyKey));

		assertEquals("", anonymous.getId());
		assertEquals("named", named.getId());
		assertEquals("", emptyKey.getId());
		assertEquals(List.of(anonymous, named, emptyKey), container.getOptionallyKeyed());
	}

	/**
	 * The elements of the configuration another one keeps are edited without that configuration
	 * being set: the first element added creates it, of the declared type, and later accessors
	 * edit the created one.
	 */
	public void testNestedCreatesContainerWithFirstElement() {
		Holder holder = TypedConfiguration.newConfigItem(Holder.class);
		PropertyDescriptor containerProperty = holder.descriptor().getProperty(Holder.CONTAINER);
		ConfigChildren nested = ConfigChildren.createNested(holder, containerProperty, Container.ITEMS);
		assertNotNull(nested);
		assertNull("Nothing is created before an element is added.", holder.getContainer());
		assertEquals(List.of(), nested.elements());

		Item first = item("first");
		assertTrue(nested.add(first));
		assertNotNull("The container is created with the first element.", holder.getContainer());
		assertSame(Container.class, holder.getContainer().descriptor().getConfigurationInterface());
		assertEquals(List.of(first), holder.getContainer().getItems());

		ConfigChildren again = ConfigChildren.createNested(holder, containerProperty, Container.ITEMS);
		Item second = item("second");
		assertTrue(again.add(second));
		assertEquals(List.of(first, second), holder.getContainer().getItems());
		assertNull("A property of another kind is not edited.",
			ConfigChildren.createNested(holder, containerProperty, Container.LABEL));
	}

	/**
	 * A list that is not keyed is left alone.
	 */
	public void testUnkeyedListKeepsEmptyValues() {
		Item added = item("");
		assertTrue(_list.add(added));
		assertEquals("", added.getName());
	}

	/**
	 * Test suite requiring the {@link TypeIndex} module, used to resolve property options.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestConfigChildren.class, TypeIndex.Module.INSTANCE));
	}
}
