/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.model;

import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import junit.framework.Test;

import test.com.top_logic.demo.DemoSetup;

import com.top_logic.contact.business.AddressHolder;
import com.top_logic.contact.business.ContactFactory;
import com.top_logic.demo.model.types.A;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.SimpleEditContext;
import com.top_logic.element.meta.form.AttributeFormContext;
import com.top_logic.element.meta.form.AttributeFormFactory;
import com.top_logic.element.meta.form.overlay.TLFormObject;
import com.top_logic.element.structured.StructuredElement;
import com.top_logic.layout.ResPrefix;
import com.top_logic.layout.form.model.SelectField;
import com.top_logic.layout.form.model.utility.ListOptionModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContextManager;

/**
 * Tests the options that the attributes of the demo types offer.
 */
@SuppressWarnings("javadoc")
public class TestDemoOptions extends AbstractDemoModelTest {

	/** Only siblings with an even number in their name are offered. */
	public void testEvenSiblings() {
		TLObject[] objects = new TLObject[6];
		inTransaction(() -> {
			objects[0] = objectOfTypeA("Node 2");
			objects[1] = objectOfTypeA("Node 4");
			objects[2] = objectOfTypeA("Node 12 x");
			objects[3] = objectOfTypeA("Node 13");
			objects[4] = objectOfTypeA("Node");
			objects[5] = ((StructuredElement) objects[0]).createChild("Node 6", type("DemoTypes:B"));
		});

		assertOptions(List.of(objects[1], objects[2]), "DemoTypes:DemoTypes.A#list", objects[0], objects);
		assertOptions(List.of(objects[0], objects[1], objects[2]), "DemoTypes:DemoTypes.A#list", objects[3], objects);
	}

	/** Only objects with an even number in their name are offered, wherever they are in the tree. */
	public void testEvenObjects() {
		TLObject[] objects = new TLObject[4];
		inTransaction(() -> {
			objects[0] = objectOfTypeA("Node 2");
			objects[1] = objectOfTypeA("Node 13");
			objects[2] = ((StructuredElement) objects[1]).createChild("Node 6", type("DemoTypes:B"));
			objects[3] = newDemoPlain("Plain 2");
		});

		assertOptions(List.of(objects[0], objects[2]), "DemoPlain:DemoPlain.A#list", objects[3], objects);
	}

	/** Only objects that are marked as assignable are offered. */
	public void testAssignable() {
		TLObject[] objects = new TLObject[5];
		// The type of the children is created with the commit of their parent.
		inTransaction(() -> objects[0] = objectOfTypeA("container"));
		inTransaction(() -> {
			StructuredElement a = (StructuredElement) objects[0];
			objects[1] = a.createChild("assignable", A.childTypeAt(a));
			objects[1].tUpdateByName("isAssignable", Boolean.TRUE);
			objects[2] = a.createChild("notAssignable", A.childTypeAt(a));
			objects[2].tUpdateByName("isAssignable", Boolean.FALSE);
			objects[3] = a.createChild("undecided", A.childTypeAt(a));
			objects[4] = a.createChild("computed", type("DemoTypes:X"));
		});

		assertOptions(List.of(objects[1]), "DemoTypes:DemoTypes.A#typedWrapperFiltered", objects[0], objects);
		assertOptions(List.of(objects[1]), "DemoTypes:DemoTypes.X#typedWrapperFiltered", objects[4], objects);
	}

	/** All other children of the same parent are offered. */
	public void testSiblings() {
		TLObject[] objects = new TLObject[3];
		inTransaction(() -> {
			objects[0] = objectOfTypeA("first");
			objects[1] = objectOfTypeA("second");
			objects[2] = ((StructuredElement) objects[1]).createChild("child", type("DemoTypes:B"));
		});

		for (String attribute : List.of("priorityTable", "typedWrapperGenerated")) {
			assertOptions(List.of(objects[1]), "DemoTypes:DemoTypes.A#" + attribute, objects[0], objects);
			assertOptions(List.of(objects[0]), "DemoTypes:DemoTypes.A#" + attribute, objects[1], objects);
		}
	}

	/** Only plain objects of type A whose checkbox is set are offered. */
	public void testCheckedPlainObjects() {
		TLObject[] objects = new TLObject[4];
		inTransaction(() -> {
			objects[0] = newDemoPlain("checked");
			objects[0].tUpdateByName("boolean", Boolean.TRUE);
			objects[1] = newDemoPlain("unchecked");
			objects[1].tUpdateByName("boolean", Boolean.FALSE);
			objects[2] = newDemoPlain("undecided");
			objects[3] = newObject("DemoPlain:B");
			objects[3].tUpdateByName("name", "other type");
		});

		assertOptions(List.of(objects[0]), "DemoPlain:DemoPlain.A#typedWrapperFiltered", objects[1], objects);
	}

	/** Only the objects below the object selected in another attribute are offered. */
	public void testDependency() {
		TLObject[] objects = dependencyObjects();
		String attribute = "DemoTypes:DemoTypes.A#dependency2";

		assertOptions(List.of(), attribute, objects[0], objects);
		inTransaction(() -> objects[0].tUpdateByName("dependency1", objects[0]));
		assertOptions(List.of(objects[2], objects[3]), attribute, objects[0], objects);
		inTransaction(() -> objects[0].tUpdateByName("dependency1", objects[1]));
		assertOptions(List.of(objects[4]), attribute, objects[0], objects);
	}

	/** In a form, the displayed value of the other field counts, not the stored one. */
	public void testDependencyOnDisplayedValue() {
		TLObject[] objects = dependencyObjects();
		inTransaction(() -> objects[0].tUpdateByName("dependency1", objects[1]));

		assertDependentOptions(Set.of(objects[2], objects[3]), objects[0], List.of(objects[0]));
		assertDependentOptions(Set.of(objects[4]), objects[0], List.of(objects[1]));
		assertDependentOptions(Set.of(), objects[0], List.of());
	}

	private static void assertDependentOptions(Set<?> expected, TLObject edited, List<?> selection) {
		inForm(edited, (selected, dependent) -> {
			selected.setValue(selection);
			assertEquals(expected, Set.copyOf(dependent.getOptions()));
		});
	}

	/** In an open form, the options follow each change of the other field. */
	public void testDependencyFollowsChange() {
		TLObject[] objects = dependencyObjects();

		inForm(objects[0], (selected, dependent) -> {
			assertEquals(Set.of(), Set.copyOf(dependent.getOptions()));
			selected.setValue(List.of(objects[0]));
			assertEquals(Set.of(objects[2], objects[3]), Set.copyOf(dependent.getOptions()));
			selected.setValue(List.of(objects[1]));
			assertEquals(Set.of(objects[4]), Set.copyOf(dependent.getOptions()));
			selected.setValue(List.of());
			assertEquals(Set.of(), Set.copyOf(dependent.getOptions()));
		});
	}

	/** Runs the test with the fields of the two dependent attributes in a form editing the given object. */
	private static void inForm(TLObject edited, BiConsumer<SelectField, SelectField> test) {
		inSystem(() -> TLContextManager.<Void, RuntimeException, RuntimeException> inPersonContext(root(), () -> {
			AttributeFormContext form = new AttributeFormContext(ResPrefix.forTest("TestDemoOptions"));
			TLFormObject overlay = form.editObject(edited);
			test.accept(editField(form, overlay, "DemoTypes:DemoTypes.A#dependency1"),
				editField(form, overlay, "DemoTypes:DemoTypes.A#dependency2"));
			return null;
		}));
	}

	private static SelectField editField(AttributeFormContext form, TLFormObject overlay, String attribute) {
		TLStructuredTypePart part = (TLStructuredTypePart) TLModelUtil.resolveQualifiedName(attribute);
		return (SelectField) AttributeFormFactory.getInstance()
			.toFormMember(overlay.newEditUpdateDefault(part, false), form.getAttributeUpdateContainer());
	}

	/** Two objects of type A, and objects of type C: below the first, deeper below it, below the second. */
	private TLObject[] dependencyObjects() {
		TLObject[] objects = new TLObject[5];
		// The type of the children is created with the commit of their parent.
		inTransaction(() -> {
			objects[0] = objectOfTypeA("parent");
			objects[1] = objectOfTypeA("other");
		});
		inTransaction(() -> {
			StructuredElement a = (StructuredElement) objects[0];
			StructuredElement other = (StructuredElement) objects[1];
			StructuredElement b = a.createChild("b", type("DemoTypes:B"));
			objects[2] = a.createChild("direct", A.childTypeAt(a));
			objects[3] = b.createChild("indirect", A.childTypeAt(b));
			objects[4] = other.createChild("foreign", A.childTypeAt(other));
		});
		return objects;
	}

	/** The person contacts are offered, but no company. */
	public void testPersonContacts() {
		TLObject[] objects = new TLObject[2];
		AddressHolder address = new AddressHolder();
		address.setProperty(AddressHolder.STREET, "Street 1");
		address.setProperty(AddressHolder.ZIP_CODE, "12345");
		address.setProperty(AddressHolder.CITY, "City");
		address.setProperty(AddressHolder.COUNTRY, "DE");
		inTransaction(() -> {
			objects[0] = created(ContactFactory.getInstance().createNewPersonContact("Person", "P"));
			objects[1] = created(ContactFactory.getInstance().createNewCompanyContact("Company", address));
		});

		assertOptions(List.of(objects[0]), "DemoSecurity:DemoSecurity.All#singlePersonContact", null, objects);
		assertOptions(List.of(objects[0]), "DemoSecurity:DemoSecurity.All#personContactList", null, objects);
	}

	/**
	 * Checks which of the created objects an attribute offers.
	 */
	private static void assertOptions(List<TLObject> expected, String attribute, TLObject edited, TLObject... created) {
		Set<TLObject> offered = inSystem(() -> {
			TLStructuredTypePart part = (TLStructuredTypePart) TLModelUtil.resolveQualifiedName(attribute);
			List<?> options = ((ListOptionModel<?>) AttributeOperations
				.allOptions(SimpleEditContext.createContext(edited, part))).getBaseModel();
			return Stream.of(created).filter(options::contains).collect(Collectors.toSet());
		});
		assertEquals(attribute, Set.copyOf(expected), offered);
	}

	/** The test in the running demo application. */
	public static Test suite() {
		return DemoSetup.createDemoSetup(TestDemoOptions.class);
	}

}
